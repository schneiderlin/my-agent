(ns com.zihao.agent-runner-execution.client
  "JVM runner WebSocket adapter. Tool execution is supplied by the runner host."
  (:require [missionary.core :as m]
            [com.zihao.agent-net.interface :as channel]
            [com.zihao.agent-runner-execution.interface :as execution]
            [com.zihao.agent-runner-wire.interface :as wire])
  (:import [java.net URI]
           [java.net.http HttpClient WebSocket WebSocket$Listener]
           [java.util.concurrent CompletableFuture]))

(def ^:private default-connect-ws
  (fn [uri listener]
    (-> (HttpClient/newHttpClient) .newWebSocketBuilder
        (.buildAsync (URI/create uri) listener))))

(defn- reply-task
  "One protocol reply task for a received request. Building the task outside the
   coroutine keeps every `m/?` lexically inside `m/sp`, which cloroutine
   requires; parking here instead would break the transform at run time."
  [{:keys [handle!]} message request-id send-task]
  (let [response (try
                   (handle! message)
                   (catch Throwable error
                     {:state :rejected
                      :error {:message (or (ex-message error) (str error))
                              :code (let [code (:code (ex-data error))]
                                      (if (keyword? code) code :execution_rejected))}}))]
    (send-task {:op :reply :request-id request-id :response response})))

(defn connection-task
  "Cold task owning one WS connection and its receive/write flows. The URI
   identifies the runner. execution-service belongs to the process; cancelling
   this connection never cancels accepted tools. Replies are only on demand.
   The channel carries JSON, so everything above it deals in protocol messages
   and conditions could sit under it without this adapter changing.

   :connect-ws [uri listener] opens the socket. It must complete only after the
   listener's onOpen ran, which is the platform's own guarantee because the
   WebSocket is the future's value; a fake adapter has to keep that ordering."
  ([uri execution-service] (connection-task uri execution-service {}))
  ([uri execution-service {:keys [connect-ws] :or {connect-ws default-connect-ws}}]
   (m/sp
     (let [socket (atom nil) welcomed? (atom false)
           runner-channel (channel/encode (channel/jvm-channel socket) wire/encode)
           link (wire/connection
                  runner-channel
                  (fn [send-task {:keys [request-id] :as message}]
                    (m/sp
                      (if-not @welcomed?
                        (if (= {:kind "welcome" :protocol 2} (select-keys message [:kind :protocol]))
                          (reset! welcomed? true)
                          (throw (ex-info "Runner protocol v2 required; upgrade peer"
                                          {:code :runner_upgrade_required})))
                        (m/? (reply-task execution-service message request-id send-task))))))
           text (StringBuilder.)
           listener
           (reify WebSocket$Listener
             (onOpen [_ ws] (reset! socket ws) (.request ^WebSocket ws 1))
             (onText [_ ws data last?]
               (try
                 ;; One message may arrive as several frames; the buffer is only
                 ;; cleared after a complete decode.
                 (.append text ^CharSequence data)
                 (when last?
                   (let [message (wire/decode (str text))]
                     (.setLength text 0)
                     ((:receive! link) message)))
                 (catch Throwable error ((:fail! link) error)))
               (.request ^WebSocket ws 1)
               (CompletableFuture/completedFuture nil))
             (onClose [_ _ status reason]
               ((:fail! link) (ex-info "Server closed runner connection"
                                       {:status status :reason reason}))
               (CompletableFuture/completedFuture nil))
             (onError [_ _ error] ((:fail! link) error)))]
       (try
         (m/? (channel/future-task (connect-ws uri listener)))
         (m/? (channel/future-task (.sendText ^WebSocket @socket
                                 (wire/encode {:kind "hello" :protocol 2
                                               :name "Fixture Runner" :directories []})
                                 true)))
         (m/? (:task link))
         (finally ((:close! runner-channel))))))))

(defn fixture-tool-task [{:keys [call]}]
  (m/sp
    (when-not (= "read_file" (:name call))
      (throw (ex-info "Fixture runner does not support this tool" {:name (:name call)})))
    (m/? (m/sleep 700))
    {:kind "succeeded" :output (str "runner fixture content of " (or (get-in call [:args "path"])
                                                                    (get-in call [:args :path])))
     :truncated false}))

(defn reconnect-task
  "Own network attempts only, with delay bounded at two seconds. The caller owns
   the execution service and shuts it down only when the process stops."
  [uri execution-service]
  (m/sp
    (loop [delay-ms 250]
      (let [attempt (m/? (m/attempt (connection-task uri execution-service)))
            error (try (attempt) nil (catch Throwable error error))]
        (when (instance? missionary.Cancelled error) (throw error))
        (m/? (m/sleep delay-ms))
        (recur (min 2000 (* 2 delay-ms)))))))

(defn -main [& [uri ledger-path]]
  (let [runtime (execution/service (or ledger-path "data/fixture-runner-v2-executions.sqlite") fixture-tool-task)
        done (promise)
        cancel ((reconnect-task (or uri "ws://127.0.0.1:3479/runners/fixture") runtime)
                #(deliver done [:ok %]) #(deliver done [:error %]))
        stop! #(try (cancel) (finally ((:shutdown! runtime))))
        hook (Thread. ^Runnable stop! "runner-execution-shutdown")]
    (.addShutdownHook (Runtime/getRuntime) hook)
    (try
      (let [[outcome result] @done]
        (when (= :error outcome) (throw result)))
      (finally
        (stop!)
        (try (.removeShutdownHook (Runtime/getRuntime) hook)
             (catch IllegalStateException _))))))
