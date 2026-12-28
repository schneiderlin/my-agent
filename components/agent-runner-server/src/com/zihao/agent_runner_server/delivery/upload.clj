(ns com.zihao.agent-runner-server.delivery.upload
  "Transient FIFO admission. Only the delivery row survives a restart."
  (:require [missionary.core :as m]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-runner-server.delivery.store :as store]
            [com.zihao.agent-runner-server.registry :as registry]
            [com.zihao.agent-runner-wire.interface :as wire])
  (:import [java.io InputStream]
           [java.nio ByteBuffer]
           [java.nio.charset StandardCharsets]))

(defn scheduler [db runners timeout-task]
  {:db db :runners runners :tails (atom {}) :active (atom {})
   :timeout-task (or timeout-task #(m/sleep 120000))})

(defn shutdown! [{:keys [active]}]
  (reset! active nil))

(defn- retire! [active runner-id ticket]
  ;; Fence late readers against timeout; never hold this lock during body IO.
  (locking ticket
    (swap! active #(if (identical? ticket (get % runner-id)) (dissoc % runner-id) %))))

(defn- instruction [request-task key id done]
  (m/sp
    (let [reply (try (m/? (request-task {:op :upload :key key :query {:upload_id id}}))
                     (catch Exception _ {:state :disconnected}))]
      ;; Even a lost RPC reply can mean the Runner already started the PUT.
      (when (#{:uploading :disconnected} (:state reply))
        (m/? (async/task done))))))

(defn transfer [{:keys [runners tails active timeout-task]} runner-id key size connection]
  (m/sp
    ;; At most three UTF-8 bytes per UTF-16 unit under the shared decoder limit.
    (when-not (and (integer? size) (<= 1 size (* 3 32 1024 1024)))
      (throw (ex-info "Invalid upload size" {:code :runner_protocol})))
    (let [release (m/dfv)
          [before _] (swap-vals! tails assoc runner-id release)]
      (try
        (when-let [previous (get before runner-id)] (m/? (async/task previous)))
        ;; A queued availability belongs to the connection that negotiated it.
        ;; Probe again on a replacement link instead of carrying over its policy.
        (when (identical? connection (:request-task (registry/lookup runners runner-id)))
          (let [id (str (random-uuid)) done (m/dfv)
                ticket {:id id :size size :key key :done done :claimed (atom false)}]
            (when (swap! active #(when % (assoc % runner-id ticket)))
              (try
                (m/? (m/race (async/task done)
                             (instruction connection key id done)
                             (async/task (timeout-task))))
                (finally (retire! active runner-id ticket))))))
        (finally
          (swap! tails #(if (identical? release (get % runner-id)) (dissoc % runner-id) %))
          (release nil))))))

(defn- read-result [size content-length ^InputStream body]
  (when (= size content-length)
    (let [bytes (.readNBytes body (int size))]
      (when (and (= size (alength bytes)) (= -1 (.read body)))
        (-> (.decode (.newDecoder StandardCharsets/UTF_8) (ByteBuffer/wrap bytes))
            str wire/decode wire/validate!)))))

(defn receive! [{:keys [db active]} runner-id upload-id content-length body]
  (let [{:keys [id claimed size key done] :as ticket} (get @active runner-id)]
    (cond
      (or (nil? ticket) (not= id upload-id)) {:status 404}
      (not (compare-and-set! claimed false true)) {:status 409}
      :else
      (try
        (if-let [result (try (read-result size content-length body)
                             (catch Exception _ nil))]
          (locking ticket
            (if (identical? ticket (get @active runner-id))
              ;; The pending-only UPDATE is the authority, not a pre-write read.
              (let [write (first (store/complete! db key result))]
                (if (= 1 (:next.jdbc/update-count write)) {:status 204} {:status 409}))
              {:status 410}))
          {:status 400})
        (catch Exception _ {:status 503})
        (finally (done nil))))))
