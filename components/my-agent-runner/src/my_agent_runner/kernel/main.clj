(ns my-agent-runner.kernel.main
  "Native per-Thread kernel. A private socket separates control from user output."
  (:require [agent.files] [agent.process] [agent.media] [agent.web] [agent.skills] [agent.rlm] [agent.compact] [agent.kernel]
            [babashka.fs] [clojure.edn :as edn] [clojure.string]
            [clojure.set] [clojure.java.io] [clojure.walk] [clojure.pprint]
            [jolt.http.net :as net]
            [my-agent-runner.kernel.bridge :as bridge]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.kernel.evaluation :as evaluation]))

(defmacro build-jolt-version [] (System/getProperty "jolt.version"))
(def compiled-jolt-version (build-jolt-version))

(defonce active (atom nil))
(defonce wire-gate (Object.))
(defonce incoming (atom (byte-array 0)))

(defn- send! [fd message]
  (locking wire-gate
    (binding [*print-length* nil *print-level* nil *print-readably* true
              *print-meta* false *print-dup* false]
      (net/send-bytes fd (.getBytes (str (pr-str message) "\n") "UTF-8")))))

(defn- read-message! [fd]
  (let [line (java.io.ByteArrayOutputStream.)]
    (loop []
      (let [buffer @incoming
            n (alength buffer)
            newline (loop [i 0]
                      (cond (= i n) nil
                            (= 10 (aget buffer i)) i
                            :else (recur (inc i))))]
        (when (> (+ (.size line) (or newline n)) (* 4 1024 1024))
          (throw (ex-info "Kernel control message too large" {:code :message-limit})))
        (if newline
          (do
            (.write line buffer 0 newline)
            (reset! incoming (java.util.Arrays/copyOfRange buffer (inc newline) n))
            (edn/read-string (String. (.toByteArray line) "UTF-8")))
          (do
            (.write line buffer 0 n)
            (reset! incoming (byte-array 0))
            (when-let [bytes (net/recv-bytes fd)]
              (reset! incoming bytes)
              (recur))))))))

(defn- append-error! [collector error]
  (bounded/append! collector (.getName (class error)))
  (bounded/append! collector ": ")
  (bounded/append! collector (or (ex-message error) "Evaluation failed"))
  (doseq [frame (take 8 (.getStackTrace error))]
    (bounded/append! collector "\n")
    (bounded/append! collector (str frame))))

(defn- cell-writer [cell collector]
  (let [sink (bounded/writer collector)]
    (reify java.io.Writer
      (write [_ & args]
        (when @(:open? cell)
          (case (count args)
            1 (.write sink (first args))
            3 (.write sink (first args) (second args) (nth args 2)))))
      (flush [_] nil)
      (close [_] nil))))

(defn- run-cell! [send! cell code]
  (let [collector (bounded/collector)
        sink (cell-writer cell collector)
        outcome (atom nil)]
    (try
      (binding [*ns* (the-ns 'agent.user) *out* sink *err* sink
                *print-length* 64 *print-level* 8
                bridge/*cell* cell]
        (try
          (let [form-count (evaluation/top-level-form-count code)
                value (load-string code)]
            (prn value)
            (when-let [note (evaluation/result-note form-count)]
              (bounded/append! collector note))
            (reset! outcome {:kind :done :id (:id cell)}))
          (catch Throwable error
            (append-error! collector error)
            (reset! outcome {:kind :error :id (:id cell)
                             :code :eval-error
                             :message "Evaluation failed; see bounded cell output"}))))
      (finally
        (reset! (:open? cell) false)
        (reset! active nil)))
    (try
      (send! (assoc @outcome :output (bounded/snapshot collector)))
      (catch Throwable _ (System/exit 1)))))

(defn- admit! [send! id code]
  (if @active
    (send! {:kind :error :id id :code :kernel-busy
            :message "Kernel already has an active cell" :output {:text "" :truncated false :total-bytes 0 :dropped-bytes 0}})
    (let [cell {:id id :open? (atom true)}
          worker (Thread. #(run-cell! send! cell code))]
      (reset! active (assoc cell :thread worker))
      (.start worker))))

(defn- dispatch! [send! message]
  (let [{:keys [op id code]} message]
    (case op
      :eval (admit! send! id code)
      :reply (bridge/reply! message)
      :interrupt (when-let [cell @active]
                   (when (= id (:id cell)) (.interrupt (:thread cell))))
      :ping (send! {:kind :pong :id id})
      :shutdown (System/exit 0)
      (throw (ex-info "Unknown kernel control message" {:code :invalid-control})))))

(defn -main [port token workdir kernel-id generation]
  (let [fd (net/connect "127.0.0.1" (parse-long port))
        transmit! #(send! fd %)]
    (try
      (bridge/configure! {:send! transmit! :pending (atom {})
                          :kernel-id kernel-id :generation generation :workdir workdir
                          :jolt-version compiled-jolt-version :interface-version 1})
      (create-ns 'agent.user)
      (binding [*ns* (the-ns 'agent.user)] (refer 'clojure.core))
      (transmit! {:kind :ready :token token :kernel-id kernel-id :generation generation})
      ;; This thread never evaluates user code. EOF terminates even when a cell
      ;; is blocked in ordinary IO or ignores its cooperative interrupt.
      (loop []
        (if-let [message (read-message! fd)]
          (do (dispatch! transmit! message) (recur))
          (System/exit 0)))
      (catch Throwable _ (System/exit 1))
      (finally (net/close fd)))))
