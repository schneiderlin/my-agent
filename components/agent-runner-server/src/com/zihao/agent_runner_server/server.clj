(ns com.zihao.agent-runner-server.server
  "Connection-scoped RPC only. Durable delivery lives outside this socket."
  (:require [missionary.core :as m]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-net.interface :as channel]
            [com.zihao.agent-runner-server.registry :as registry]
            [com.zihao.agent-runner-wire.interface :as wire]))

(def ^:private ping-interval-ms
  "The Runner treats 90s without an inbound message as a dead peer, so the host
   keeps every authenticated connection alive with the v2 ping operation."
  30000)

(def ^:private default-request-timeout-ms
  "One RPC attempt, not one execution. A slower reply retires the link so the
   durable retry can probe the Runner instead of waiting behind a dead socket."
  5000)

(defn connect!
  "Register one connection for runner-id. Duplicate live ids are rejected.
   Disconnect fails RPC attempts, not durable executions. request-id identifies
   one transport attempt; the message's :key identifies the durable execution.
   `wire-channel` is a value channel whose :send! takes one protocol message.
   :request-timeout-ms bounds a single attempt; the delivery layer owns retries."
  ([runners runner-id wire-channel] (connect! runners runner-id wire-channel {}))
  ([runners runner-id wire-channel {:keys [request-timeout-ms]
                                    :or {request-timeout-ms default-request-timeout-ms}}]
   (let [pending (atom {})
        uploads? (some #{"http_result_upload"} (:capabilities wire-channel))
        active? (atom true)
        token (Object.)
        link (wire/connection wire-channel
               (fn [_send-task {:keys [op request-id response]}]
                 (m/sp
                   (when-not (= :reply op)
                     (throw (ex-info "Unexpected runner message" {:op op})))
                   (when-let [reply (get @pending request-id)]
                     (reply [:ok response])))))
        request-task
        (fn [message]
          (m/sp
            (when (and (= :upload (:op message)) (not uploads?))
              (throw (ex-info "Result upload not negotiated" {:code :runner_protocol})))
            (let [request-id (str (random-uuid)) reply (m/dfv)]
              ;; Keep JVM monitor operations outside the coroutine transform.
              ((fn []
                 (locking pending
                   (when-not @active?
                     (throw (ex-info "Runner disconnected" {:code :runner_disconnected})))
                   (swap! pending assoc request-id reply))))
              (try
                (let [result
                      (m/? (m/race
                             (m/attempt
                               (m/sp
                                 (m/? ((:send-task link) (assoc message :request-id request-id)))
                                 (let [[outcome value] (m/? (async/task reply))]
                                   (if (= :ok outcome) value (throw value)))))
                             (m/sp
                               (m/? (async/task (m/sleep (max request-timeout-ms
                                                  (case (:op message)
                                                    :agent-presets 22000
                                                    :agent-capabilities 12000
                                                    :agent-rename 17000
                                                    :plugin-install 60000
                                                    0)))))
                               (let [error (ex-info "Runner RPC timed out" {:code :runner_timeout})]
                                 ;; Retire a stalled writer as well as this wait;
                                 ;; retries must not accumulate behind its socket.
                                 ((:fail! link) error)
                                 #(throw error)))))
                      response (result)]
                  (when (and (= :result-available (:state response)) (not uploads?))
                    (throw (ex-info "Unexpected result availability" {:code :runner_protocol})))
                  response)
                (finally (swap! pending dissoc request-id))))))
        entry (assoc (select-keys wire-channel [:credential-id]) :token token :request-task request-task)
        keepalive
        (m/sp
          (loop []
            (m/? (async/task (m/sleep ping-interval-ms)))
            (when @active?
              (try (m/? (request-task {:op :ping :query {}}))
                   (catch Throwable _ nil))
              (recur))))]
     (registry/register! runners runner-id entry)
     (let [task (m/sp
                  (try
                    (m/? (m/join (fn [result _keepalive] result) (:task link) keepalive))
                    (finally
                      (let [replies ((fn []
                                       (locking pending
                                         (reset! active? false)
                                         (let [replies (vals @pending)]
                                           (reset! pending {}) replies))))
                            error (ex-info "Runner disconnected" {:code :runner_disconnected})]
                        (registry/unregister! runners runner-id token)
                        (doseq [reply replies] (reply [:error error]))))))
           cancel (task (fn [_]) (fn [_]))]
       (assoc (select-keys link [:receive! :fail!]) :cancel! cancel)))))

(defn json-connection
  "Authenticated host boundary for ONE v2 WS. Host supplies trusted, bound
   connect! [wire-channel] and report! [metadata] (e.g. catalogue/for-user).
   Optional agent-report! receives one-way execution reports on this same
   authenticated ingress. It must check execution ownership before applying them.
   `text-channel` is a `com.zihao.agent-net.channel` link; this boundary owns only the JSON codec
   and the handshake, while conditions and the platform adapter stay below it.
   Invoke receive-text! off the socket reader: report! may persist metadata. Host
   owns its bounded ingress. Call fail! on socket close/error, including before
   hello; no auth is inferred from hello fields. Registry presence is installed
   only after welcome write."
  [{:keys [connect! report! agent-report! agent-mcp!]} text-channel]
  (let [wire-channel (channel/encode text-channel wire/encode)
        send! (:send! wire-channel)
        close! (:close! wire-channel)
        state (atom {:phase :hello})
        gate (Object.)
        fail! (fn [error]
                (locking gate
                  (let [link (:link @state)]
                    (reset! state {:phase :closed})
                    (if link ((:fail! link) error) (close!)))))
        report (fn [message]
                 (report! (cond-> (select-keys message [:directories])
                            (= "hello" (:kind message))
                            ;; Installed runners used :name in hello.
                            (assoc :device-name (get message :device-name (:name message))))))]
    {:receive-text!
     (fn [text]
       (try
         (locking gate
           (let [message (wire/decode text)]
             (case (:phase @state)
               :hello
               (let [welcome (wire/welcome message)]
                 (if (= "error" (:kind welcome))
                   (do (reset! state {:phase :closed})
                       (send! welcome (fn [& _] (close!)) (fn [_] (close!))))
                   (do
                     (report message)
                     (reset! state {:phase :welcoming})
                     (send! welcome
                       (fn [& _]
                         (locking gate
                           (when (= :welcoming (:phase @state))
                             (try (reset! state {:phase :connected
                                                 :link (connect! (assoc wire-channel :capabilities (:capabilities welcome)))})
                                  (catch Throwable error (fail! error))))))
                       fail!))))
               :connected (case (:kind message)
                            "directories" (report message)
                            "agent.report" (when agent-report! (agent-report! message))
                            "agent.mcp.request"
                            (when agent-mcp!
                              (let [req-id (:request_id message)]
                                (agent-mcp! message
                                            (fn [response]
                                              (when (and (string? req-id) (= :connected (:phase @state)))
                                                (send! {:kind "agent.mcp.reply"
                                                        :request_id req-id
                                                        :response response}
                                                       (fn [& _] nil)
                                                       (fn [_] nil)))))))
                            ((:receive! (:link @state)) message))
               (throw (ex-info "Runner connection is not ready" {:code :runner_protocol})))))
         (catch Throwable error (fail! error))))
     :fail! fail!
     :cancel! #(fail! (ex-info "Runner connection closed" {:code :runner_disconnected}))}))
