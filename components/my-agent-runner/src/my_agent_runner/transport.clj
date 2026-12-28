(ns my-agent-runner.transport
  "Native Jolt HTTP/TLS/WebSocket adapter. Loss/rejection never stops tools."
  (:require [jolt.http.platform]
            [babashka.http-client :as http]
            [babashka.http-client.websocket :as ws]
            [clojure.string :as str]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.inbound :as inbound]
            [my-agent-runner.logging :as log]
            [my-agent-runner.reconnect :as reconnect]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.version :as version]
            [my-agent-runner.websocket-frames :as websocket-frames]
            [com.zihao.agent-runner-wire.wire :as wire])
  (:import [java.util.concurrent ArrayBlockingQueue TimeUnit]))

(defn- log!
  "Logging output failure must not change connection lifecycle. Keep schema
   errors visible: only writer I/O failures are best-effort diagnostics."
  [event fields]
  (try
    (log/log! event fields)
    (catch java.io.IOException _ nil)))

(defn- ws-diagnostic [stage attempt & fields]
  (let [data (into {} fields)
        phase (:phase data)]
    (case stage
      :connect-started (log! :transport-connecting {:attempt attempt})
      :welcome-received (log! :transport-connected {:attempt attempt})
      :connection-ending (log! :transport-disconnected {:attempt attempt :phase phase})
      :reconnect-scheduled (log! :transport-reconnect-scheduled
                                     {:attempt attempt :delay-ms (:delay_ms data)})
      (:ack-failed :receive-failed :send-timeout :write-failed :socket-error
       :peer-timeout :authorization-rejected :connection-failed)
      (log! :transport-error
                (cond-> {:attempt attempt :code stage}
                  phase (assoc :phase phase)
                  (:exception data) (assoc :exception-class (:exception data))))
      (log! :transport-detail
                (cond-> {:attempt attempt :stage stage}
                  phase (assoc :phase phase))))))

(defn- cleanup!
  "Attempt every cleanup step. A failed abort must not skip durable ACK drain."
  [attempt phase steps]
  (doseq [[step run!] steps]
    (try
      (run!)
      (catch Exception error
        (try
          (log! :transport-error
                    {:attempt attempt :phase phase :code step
                     :exception-class (.getName (class error))})
          (catch Exception _))))))

(defn- signal! [control state]
  (when-let [on-state (:on-state control)]
    (try (on-state state)
         (catch Exception _))))

(defn- await-welcome!
  "Poll until message, stop, disconnect or the fixed handshake deadline.
   Clock/poll callbacks keep the wait boundary deterministic in tests."
  [poll! stopped? now-ns]
  (let [deadline (+ (now-ns) 10000000000)]
    (loop []
      (when-not (stopped?)
        (let [remaining (- deadline (now-ns))]
          (when (pos? remaining)
            (if-let [message (poll! (min 100 (quot (+ remaining 999999) 1000000)))]
              message
              (recur))))))))

(def ^:private upload-capability "http_result_upload")

(defn- result-transport [server token {:keys [capabilities inline_result_max_bytes]}]
  (when (and (vector? capabilities) (some #{upload-capability} capabilities)
             (integer? inline_result_max_bytes) (<= 0 inline_result_max_bytes))
    {:inline-limit inline_result_max_bytes
     :upload! (fn [id result]
                (http/put (str server "/api/runner/results/" id)
                          {:client (http/client {:follow-redirects :never :connect-timeout 10000})
                           :headers {"Authorization" (str "Bearer " token)
                                     "Content-Type" "application/json"}
                           :body (wire/encode result) :timeout 120000}))}))

(defn- connection! [rt {:keys [server token]} control attempt]
  (let [outgoing (ArrayBlockingQueue. 128)
        ended (promise) active (atom true) socket (atom nil)
        stage (atom :connect-started)
        connected? (atom false)
        mcp-pending (atom {})
        frame-state (atom websocket-frames/initial-state)
        last-message (atom (System/nanoTime))
        fail! (fn [] (deliver ended :disconnected))
        inbound-state (inbound/start!
                        rt
                        (fn [_]
                          (ws-diagnostic :ack-failed attempt [:phase @stage])
                          (fail!)))
        receive! (fn [sock data last?]
                   ;; No DB, filesystem, tools or blocking sends on reader thread.
                   (try
                     ;; Some native adapters may invoke callbacks concurrently.
                     ;; Keep each fragment transition atomic while the pure
                     ;; decoder remains directly testable without a socket.
                     (when-let [message
                                (locking frame-state
                                  (let [[next-state message]
                                        (websocket-frames/accept @frame-state data last?)]
                                    (reset! frame-state next-state)
                                    (when message (wire/decode-message message))))]
                       (reset! last-message (System/nanoTime))
                       (cond
                         (= "agent.mcp.reply" (:kind message))
                         (when-let [reply-p (get @mcp-pending (:request_id message))]
                           (deliver reply-p (:response message)))

                         (= :connected @stage)
                         (inbound/enqueue! inbound-state message)

                         :else
                         (inbound/enqueue-message! inbound-state message)))
                     (catch Exception _
                       (ws-diagnostic :receive-failed attempt [:phase @stage])
                       (fail!)
                       (ws/abort! sock))))
        send! (fn [message]
                (let [done (promise)]
                  (when-not (and @active (not (realized? ended))
                                 (.offer outgoing {:message message :done done}))
                    (throw (ex-info "Runner connection unavailable" {})))
                  ;; Also bounds waiting for other queued writes. The writer is
                  ;; single/serialized, not one potentially stuck thread per send.
                  (when-not (= :sent (deref done 5000 :timeout))
                    (ws-diagnostic :send-timeout attempt [:phase @stage])
                    (fail!)
                    (when-let [sock @socket] (ws/abort! sock))
                    (throw (ex-info "Runner send failed or timed out" {})))))
        writer (future
                 (while (and @active (not (realized? ended)))
                   (when-let [{:keys [message done]} (.poll outgoing 100 TimeUnit/MILLISECONDS)]
                     (try
                       ;; Decode persisted results and encode JSON here too, so
                       ;; large diff payloads cannot strand the delivery caller.
                       (deref (ws/send! @socket (wire/encode message)))
                       (deliver done :sent)
                       (catch Exception _
                         (ws-diagnostic :write-failed attempt [:phase @stage])
                         (deliver done :failed)
                         (fail!))))))]
    (try
      (ws-diagnostic :connect-started attempt)
      (let [connecting (ws/websocket
                         {:uri (str (str/replace-first server #"^http" "ws") "/api/runner/ws")
                          :headers {"Authorization" (str "Bearer " token)}
                          :async true :connect-timeout 5000
                          :on-open (fn [sock]
                                     (reset! stage :socket-open)
                                     (ws-diagnostic :socket-open attempt)
                                     (reset! socket sock)
                                     (if (or (not @active) @(:stop control)) (ws/abort! sock)
                                       (reset! (:socket control) sock)))
                          :on-message receive!
                          :on-close (fn [_ _ _]
                                      (ws-diagnostic :socket-closed attempt [:phase @stage])
                                      (fail!))
                          :on-error (fn [_ _]
                                      (ws-diagnostic :socket-error attempt [:phase @stage])
                                      (fail!))})
            ;; This pinned Jolt adapter's CompletableFuture implements IDeref
            ;; and isDone, but not IBlockingDeref or timed get.
            sock (loop [left 100]
                   (cond
                     (.isDone connecting) (deref connecting)
                     (or (zero? left) @(:stop control)) ::timeout
                     :else (do (Thread/sleep 100) (recur (dec left)))))]
        (when (= ::timeout sock) (throw (ex-info "Runner connection timeout" {})))
        (reset! stage :hello-sending)
        (ws-diagnostic :hello-sending attempt)
        (send! {:kind "hello"
                :protocol 2
                :capabilities [upload-capability]
                ;; The Server admits on protocol alone; the version is reported so
                ;; it can tell a stale Runner from a rejected one.
                :version version/version
                :device-name (:device-name rt)
                :directories (directories/directories (:directories rt))})
        (reset! stage :welcome-wait)
        (ws-diagnostic :hello-sent attempt)
        (let [welcome (await-welcome! #(inbound/poll-message! inbound-state %)
                                      #(or @(:stop control) (realized? ended))
                                      #(System/nanoTime))
              outcome (reconnect/welcome-outcome welcome)]
          (case (:outcome outcome)
            :rejected
            (do
              (ws-diagnostic :welcome-rejected attempt)
              (reconnect/rejection-outcome (:code outcome)))

            :retry
            (do
              (ws-diagnostic :welcome-timeout attempt)
              outcome)

            :connected
            (let [rt (assoc rt :result-transport (result-transport server token welcome))]
              (reset! connected? true)
              (reset! stage :connected)
              (ws-diagnostic :welcome-received attempt)
              (signal! control :connected)
              (runtime/set-transport! rt
                {:send-directories! #(send! {:kind "directories"
                                             :directories %})
                 :send-agent-report! send!
                 :send-mcp-request!
                 (fn [payload timeout-ms]
                   (let [req-id (str (random-uuid))
                         reply-p (promise)]
                     (swap! mcp-pending assoc req-id reply-p)
                     (try
                       (send! (assoc payload :kind "agent.mcp.request" :request_id req-id))
                       (let [res (deref reply-p (or timeout-ms 60000) ::timeout)]
                         (if (= ::timeout res)
                           {:state :error :error {:code "mcp_timeout" :message "Server MCP request timed out"}}
                           res))
                       (finally
                         (swap! mcp-pending dissoc req-id)))))})
              (loop []
                (let [outcome (reconnect/session-outcome
                                @(:stop control) (realized? ended)
                                (System/nanoTime) @last-message)]
                  (if (= :continue (:outcome outcome))
                    (if-let [message (inbound/poll-message! inbound-state 100)]
                      (if (= "error" (:kind message))
                        (reconnect/rejection-outcome (:code message))
                        (do (if (contains? #{:plugin-install :agent-presets} (:op message))
                              (future (try (inbound/dispatch! rt send! message)
                                           (catch Exception _ nil)))
                              (inbound/dispatch! rt send! message))
                            (recur)))
                      (recur))
                    (do
                      (when (= :peer-timeout (:reason outcome))
                        (ws-diagnostic :peer-timeout attempt))
                      outcome))))))))
      (catch Exception error
        (let [outcome (reconnect/failure-outcome (ex-message error) @connected?)]
          (ws-diagnostic (if (= :rejected (:outcome outcome))
                           :authorization-rejected :connection-failed)
                         attempt
                         [:phase @stage]
                         [:exception (.getName (class error))])
          outcome))
      (finally
        (reset! active false)
        (cleanup! attempt @stage
                  [[:disconnect-log #(ws-diagnostic :connection-ending attempt [:phase @stage])]
                   [:detach-transport #(runtime/set-transport! rt nil)]
                   [:fail-mcp-pending #(let [pending (first (swap-vals! mcp-pending (constantly {})))]
                                         (doseq [p (vals pending)]
                                           (deliver p {:state :error :error {:code "runner_disconnected"
                                                                             :message "Runner disconnected"}})))]
                   [:abort-socket #(when-let [sock @socket] (ws/abort! sock))]
                   [:clear-socket #(reset! (:socket control) nil)]
                   ;; Never cancel or time out the ACK worker. Received ACKs
                   ;; must finish durable settlement before reconnect/shutdown.
                   [:drain-acks #(inbound/stop! inbound-state)]
                   [:stop-writer #(future-cancel writer)]])))))

(defn- wait-for-retry! [control delay-ms]
  (loop [left delay-ms]
    (when (and (pos? left) (not @(:stop control)))
      (Thread/sleep (min 100 left))
      (recur (- left 100)))))

(defn start!
  "Start reconnect loop. Only explicit rejection or owner stop ends retries.
   Connection/cleanup exceptions never silently terminate the loop."
  ([rt identity] (start! rt identity nil))
  ([rt {:keys [server] :as identity} {:keys [on-state]}]
   (credentials/server-url server)
   (let [control {:stop (atom false) :socket (atom nil) :on-state on-state}
         _ (signal! control :connecting)
         worker (future
                  (loop [{:keys [attempt] :as state} reconnect/initial-state]
                    (when-not @(:stop control)
                      (let [step (try
                                   (let [result (connection! rt identity control attempt)]
                                     (reconnect/transition state
                                       (if @(:stop control) reconnect/stopped result)))
                                   (catch Exception error
                                     (log! :transport-error
                                               {:attempt attempt :code :reconnect-failed
                                                :exception-class (.getName (class error))})
                                     (reconnect/transition state
                                       (if @(:stop control) reconnect/stopped
                                         (reconnect/retry :reconnect-failed false)))))]
                        (case (:action step)
                          :stopped nil
                          :rejected (do
                                      (signal! control (:state step))
                                      (log! :transport-error
                                                {:attempt attempt :code (:state step)}))
                          :retry (do
                                   (signal! control :reconnecting)
                                   (ws-diagnostic :reconnect-scheduled attempt
                                                  [:delay_ms (:delay-ms step)])
                                   (wait-for-retry! control (:delay-ms step))
                                   (recur (:next-state step))))))))]
     (assoc control :worker worker))))

(defn stop! [control]
  (reset! (:stop control) true)
  (when-let [sock @(:socket control)]
    (try (ws/abort! sock) (catch Exception _)))
  ;; The worker observes stop at connect/session/retry boundaries and performs
  ;; cleanup itself. Interrupting it could abandon an in-flight durable ACK.
  ;; Late handshake on-open callbacks still abort their own socket. Wait for
  ;; cleanup before the caller closes the runtime store or starts a replacement.
  (when-let [worker (:worker control)] @worker)
  nil)
