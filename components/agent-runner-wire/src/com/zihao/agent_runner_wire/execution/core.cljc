(ns com.zihao.agent-runner-wire.execution.core
  "Portable admission contract. The process owner serializes handle! and owns
   workers; adapters commit accept! before start!, independently of sockets.")

(defn handle! [{:keys [lookup accept! deliver! start!]} {:keys [op key request]}]
  (when-not (and (vector? key) (seq key)
                 (every? #(or (string? %) (integer? %)) key))
    (throw (ex-info "Execution key must be a nonempty array of strings/integers"
                    {:code :invalid_execution_key})))
  (let [saved (lookup key)]
    (case op
      :execute
      (do
        (when-not (map? request)
          (throw (ex-info "Execution request must be a map" {:code :invalid_execution_request})))
        (if saved
          (do
            (when-not (= request (:request saved))
              (throw (ex-info "Execution key already belongs to a different request"
                              {:code :execution_key_conflict})))
            (:response saved))
          (do (accept! key request) (start! key request) {:state :running})))
      :poll (or (:response saved) {:state :missing})
      :ack (do
             (when (= :completed (get-in saved [:response :state])) (deliver! key))
             (or (:response (lookup key)) {:state :missing}))
      (throw (ex-info "Unknown execution operation" {:code :invalid_execution_operation :op op})))))
