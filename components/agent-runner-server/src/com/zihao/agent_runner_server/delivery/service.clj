(ns com.zihao.agent-runner-server.delivery.service
  "Server-owned handoff, independent of business waits and socket attempts."
  (:require [missionary.core :as m]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-runner-server.delivery.store :as store]
            [com.zihao.agent-runner-server.delivery.upload :as upload]
            [com.zihao.agent-runner-server.registry :as registry]
            [com.zihao.agent-runner-wire.interface :as machine]))

;; Durable dispatch bookkeeping for the Server database. The Session runtime uses
;; `load!` to tell a subscribed local tool from one already handed to a Runner.
(def initialize! store/initialize!)
(def load! store/load!)
(def accept! store/accept!)
(def complete! store/complete!)

(defn machine-value
  "Host conversion boundary, applied AFTER durable raw receipt. Successful
   results retain text/diff/image/shell. A host may convert them to model/UI data."
  [result]
  (if (= "succeeded" (:kind result)) result
    (throw (ex-info (:message result)
                   {:code (keyword (or (:code result) "runner_tool_failed"))
                    :runner/tool-result true :result result}))))

(defn receive-upload!
  "Receive one raw result for an authenticated Runner, independent of WS lifetime."
  [service runner-id upload-id content-length body]
  (upload/receive! (:uploads service) runner-id upload-id content-length body))

(defn service
  "Own one delivery service per Server database. :execute-task [key request]
   starts only when executed, waits offline before dispatch intent, and returns
   the complete durably stored machine result. Cancelling its observation NEVER cancels an issued
   intent. :shutdown! stops polling without changing durable state. Startup
   resumes pending dispatches and ACKs, even for cancelled sessions.
   pause-task is an injectable cold clock task; production polls once a second.
   :failures exposes fatal storage/protocol errors, not retryable network loss."
  ([db runners] (service db runners {}))
  ([db runners {:keys [pause-task upload-timeout-task] :or {pause-task #(m/sleep 1000)}}]
   (store/initialize! db)
   (let [pause #(async/task (pause-task))
         uploads (upload/scheduler db runners upload-timeout-task)
         ;; One slot owns both the shared result and its worker's cancel handle.
         ;; nil closes admission atomically with draining the slots at shutdown.
         entries (atom {}) failures (atom {})]
     (letfn [(running! [slots]
               (when-not slots (throw (ex-info "Delivery service stopped" {:code :delivery_shutdown}))))
             (start! [key result]
               (let [owned? (fn [slots] (identical? result (:result (get slots key))))
                     process
                     (m/sp
                       (loop [op :execute upload-attempts 0]
                         (running! @entries)
                         (let [{:keys [request phase] saved :result} (store/load! db key)]
                           (when saved (result [:ok saved]))
                           (when-not (= :done phase)
                             (if-let [{:keys [request-task credential-id]} (registry/lookup runners (:runner-id request))]
                               (let [operation (if saved :ack op)
                                     _ (when-let [check! (get-in db [:delivery :authorize!])]
                                         (check! key request credential-id operation))
                                     attempt (m/? (m/attempt
                                                    (request-task
                                                      (cond-> {:op operation :key key}
                                                        (= :execute operation)
                                                        (assoc :request request)))))
                                     reply (try (attempt)
                                                (catch Exception _ {:state :disconnected}))]
                                 (case (:state reply)
                                   :result-available
                                   (do
                                     (when saved
                                       (throw (ex-info "Availability after receipt" {:code :runner_protocol :operation operation})))
                                     (m/? (upload/transfer uploads (:runner-id request) key (:size reply) request-task))
                                     (if-let [received (:result (store/load! db key))]
                                       (result [:ok received])
                                       ;; Only failed transfers add delay to the normal poll interval.
                                       (let [ticks (bit-shift-left 1 (min 4 upload-attempts))]
                                         (dotimes [_ (dec ticks)] (m/? (pause))))))
                                   :completed
                                   (do
                                     (when saved
                                       (throw (ex-info "Invalid Runner result" {:code :runner_protocol :operation operation})))
                                     (machine/validate! (:result reply))
                                     (store/complete! db key (:result reply))
                                     (result [:ok (:result reply)]))
                                   :delivered
                                   (if saved
                                     (store/acknowledged! db key)
                                     (let [unknown (machine/failure :execution_interrupted
                                                     "Runner no longer has the result. Verify actual state before repeating this tool call.")]
                                       (store/settle-without-ack! db key unknown)
                                       (result [:ok unknown])))
                                   :rejected (let [code (get-in reply [:error :code])]
                                               (if (and (= :execute operation) (not= "execution_key_conflict" code))
                                                 (let [failure (machine/failure :runner_rejected
                                                                 "The Runner rejected this tool call. It may not support this tool.")]
                                                   (store/settle-without-ack! db key failure)
                                                   (result [:ok failure]))
                                                 (throw (ex-info "Runner rejected the delivery request"
                                                          (cond-> {:code :runner_protocol :operation operation}
                                                            (and (string? code) (re-matches #"[a-zA-Z0-9_-]{1,80}" code))
                                                            (assoc :runner-code code))))))
                                   (:running :missing :disconnected) nil
                                   (throw (ex-info "Invalid Runner reply" {:code :runner_protocol :operation operation})))
                                 (m/? (pause))
                                 ;; Once availability proved execution, never dispatch again on a transfer retry.
                                 (recur (if (and (zero? upload-attempts) (= :missing (:state reply))) :execute :poll)
                                        (if (= :result-available (:state reply)) (inc upload-attempts) upload-attempts)))
                               (do (m/? (pause)) (recur op upload-attempts)))))))
                     cancel (process (fn [_]
                                       ;; Only worker exit, not result publication, ends ACK ownership.
                                       (swap! entries #(if (owned? %) (dissoc % key) %)))
                              (fn [error]
                                (when @entries
                                  (swap! failures assoc key error)
                                  (binding [*out* *err*]
                                    (prn (merge {:level :error :event :runner-delivery-failed
                                                 :execution-key key :exception-class (.getName (class error))}
                                                (select-keys (ex-data error) [:code :operation :runner-code])))))
                                (result [:error error])))]
                 ;; The process can finish synchronously, even before returning
                 ;; cancel. Never recreate a retired slot or touch its successor.
                 (when-not (swap! entries #(if (owned? %) (assoc-in % [key :cancel] cancel) %))
                   (cancel))))
             (acquire! [key]
               (let [candidate (m/dfv)
                     slots (swap! entries (fn [slots]
                                            (running! slots)
                                            (if (contains? slots key) slots
                                              (assoc slots key {:result candidate}))))
                     result (:result (get slots key))]
                 (when (identical? candidate result) (start! key result))
                 result))
             (execute-task [key request & [admit!]]
               (m/sp
                 ;; An offline, not-yet-issued call still belongs to the business
                 ;; wait. Cancellation here must not dispatch it on reconnection.
                 (loop []
                   (running! @entries)
                   (when-not (or (store/load! db key)
                                 (registry/lookup runners (:runner-id request)))
                     (m/? (pause))
                     (recur)))
                 (if admit!
                   (admit! #(store/accept! db key request))
                   (store/accept! db key request))
                 (let [wait (acquire! key)
                       [outcome value] (m/? (async/task wait))]
                   (if (= :ok outcome) value (throw value)))))]
       (doseq [key (store/unfinished db)] (acquire! key))
       {:execute-task execute-task :failures failures :uploads uploads
        :shutdown! #(let [[slots _] (reset-vals! entries nil)]
                      (upload/shutdown! uploads)
                      (doseq [cancel (keep :cancel (vals slots))] (cancel)))}))))

(defn tool-task
  "Adapt the session's [context call] task contract. Stable identity is scoped
   by session, turn, round and tool id. Named Server tools stay local and get
   the same [context call] contract, so a host tool can address the durable
   turn/round it answers for.
   Optional binding :result->value [execution-key raw-result] projects media
   only after the complete raw result has been durably received."
  [delivery binding server-tools]
  (fn [{:keys [turn round] :as context} call]
    (if-let [local-task (get server-tools (:name call))]
      (local-task context call)
      (m/sp
        (let [key (if-let [key-for (:execution-key binding)]
                    (key-for turn round (:id call))
                    [(:session-id binding) turn round (:id call)])
              ;; A leased workspace has no permanent native Runner/workdir binding.
              target (if-let [resolve-task (:runner-binding-task binding)]
                       (m/? (resolve-task call))
                       (select-keys binding [:runner-id :workdir]))
              plugin-id (get (:runner-plugin-tools binding) (:name call))
              admit! (:runner/admit! (meta context))
              check! (:admit! target)
              attempt (m/? (m/attempt
                            ((:execute-task delivery)
                             key (cond-> (assoc (select-keys target [:runner-id :workdir :sandbox])
                                                :session-id (:session-id binding) :call call)
                                   plugin-id (assoc :runner_plugin_id plugin-id)
                                   (and (:unified-execution? binding) (= "bash" (:name call)))
                                   (assoc :unified_execution true))
                             (if (and check! admit!)
                               (fn [issue!] (admit! #(check! issue!)))
                               (or check! admit!)))))]
          (let [raw (try (attempt)
                         (catch missionary.Cancelled e (throw e))
                         (catch Exception e
                           (throw (ex-info "Runner delivery failed" {:session/infrastructure true} e))))]
            ;; The receipt is durable. A rejected representation can be reported
            ;; to the model; a failure to store it must still abort this turn.
            (if-let [project! (:result->value binding)]
              (try (project! key raw)
                   (catch missionary.Cancelled e (throw e))
                   (catch Exception e
                     (if (:runner/tool-result (ex-data e)) (throw e)
                       (throw (ex-info "Runner result projection failed" {:session/infrastructure true} e)))))
              (machine-value raw))))))))
