(ns my-agent-runner.rlm-test
  (:require [agent.rlm :as rlm]
            [clojure.data.json :as json]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.inbound :as inbound]
            [my-agent-runner.kernel.bridge :as bridge]
            [my-agent-runner.kernels :as kernels]))

(defn- in-cell [transmit! f]
  (let [previous @bridge/config]
    (try
      (bridge/configure! {:pending (atom {}) :send! transmit!})
      (binding [bridge/*cell* {:id "cell" :open? (atom true)}] (f))
      (finally (bridge/configure! previous)))))

(deftest public-operations-return-admission-or-snapshot-data
  (let [sent (atom [])
        value {:agent_id "child" :name "research" :message_id "task-message"
               :status "accepted" :operation_id "operation"}
        args {:agent_id "target" :message "result" :cursor "page" :limit 3}
        calls [[rlm/spawn! "spawn" {:name "research" :task "inspect" :context "explicit"
                                    :model "chosen-model"}]
               [rlm/send! "send" args]
               [rlm/peers "peers" args]
               [rlm/list "list" args]
               [rlm/status "status" args]
               [rlm/history "history" args]
               [rlm/receipt "receipt" {:message_id "message"}]
               [rlm/stop! "stop" args]
               [rlm/close! "close" args]
               [rlm/continue! "continue" args]
               [rlm/retry! "retry" args]]]
    (in-cell
      (fn [request]
        (swap! sent conj request)
        (bridge/reply! {:id (:id request) :request-id (:request-id request)
                       :result {:kind :ok :value value}}))
      (fn []
        (doseq [[call operation args] calls]
          (is (= value (call args)))
          (is (= {:kind :rlm/request :args {:operation operation :args args}}
                 (:request (last @sent)))))
        (is (= value (rlm/peers)))
        (is (= {} (get-in (last @sent) [:request :args :args])))
        (is (= value (rlm/list)))
        (is (= {} (get-in (last @sent) [:request :args :args])))
        (rlm/send! args)
        (rlm/send! args)
        ;; Two explicit sends are distinct, even with the same message body.
        (is (= (count @sent) (count (set (map :request-id @sent)))))))))

(deftest generic-envelope-preserves-host-identity-and-does-not-claim-caller
  (let [server-request! #'kernels/server-request!
        sent (atom [])
        receipt {:message_id "saved" :status "accepted" :operation_id "operation"}
        rt {:gate (Object.) :state (atom {}) :transport (atom nil)}
        connection {:send-kernel!
                    (fn [message]
                      (swap! sent conj message)
                      (kernels/host-reply! rt @(:transport rt)
                        (assoc (:kernel_host message) :result {:kind "ok" :value receipt})))}
        request {:kind :rlm/request
                 :args {:operation "send" :args {:agent_id "recipient" :message "report"}}}]
    (reset! (:transport rt) connection)
    (dotimes [_ 2]
      (is (= receipt
             (server-request! rt {:generation "generation"}
               {:id "cell" :seq 12 :thread-id "actor"} "existing-host-id" request))))
    ;; Re-delivering one accepted host request uses its original identity. The
    ;; Server, not the request body, derives the actor from the owned eval.
    (is (= (first @sent) (second @sent)))
    (is (= {:kind "kernel_host_request"
            :kernel_host {:sequence "12" :generation "generation" :cell_id "cell"
                          :request_id "existing-host-id"
                          :request {:kind "rlm" :operation "send"
                                    :args {:agent_id "recipient" :message "report"}}}}
           (first @sent)))
    (is (empty? (:pending @(:state rt))))))

(deftest rlm-server-rejection-and-unknown-delivery-are-not-retried
  (doseq [outcome [:rejected :send-failed :timeout]]
    (let [server-request! #'kernels/server-request!
          sent (atom [])
          rt {:gate (Object.) :state (atom {}) :config {:host-timeout-ms 1 :runner-id "runner"} :transport (atom nil)}
          connection {:send-kernel!
                      (fn [message]
                        (swap! sent conj message)
                        (case outcome
                          :send-failed (throw (ex-info "Unknown admission" {:code "transport-unknown"}))
                          :rejected (kernels/host-reply! rt @(:transport rt)
                                      (assoc (:kernel_host message)
                                             :result {:kind "error" :code "permission-denied" :message "Rejected"}))
                          nil))}]
      (reset! (:transport rt) connection)
      (let [failure (try
                      (server-request! rt {:generation "generation"} {:id "cell" :seq 12}
                        "stable-id" {:kind :rlm/request :args {:operation "spawn" :args {:task "work"}}})
                      (catch Exception error (ex-data error)))]
        (is (= (case outcome :rejected "permission-denied" :send-failed "transport-unknown" :timeout "host-timeout")
               (:code failure)))
        (is (= ["runner" "12" "generation" "cell" "stable-id"]
               (json/read-str (:operation_id failure)))))
      (is (= 1 (count @sent)))
      (is (= "stable-id" (get-in (first @sent) [:kernel_host :request_id])))
      (is (empty? (:pending @(:state rt)))))))

(deftest destroy-confirmation-is-idempotent-and-never-creates-a-kernel
  (let [sent (atom [])
        connection {:send-kernel! #(swap! sent conj %)}
        rt {:gate (Object.) :state (atom {:threads {}}) :transport (atom connection)}
        destroy {:control_id "close" :thread_id "thread" :generation "gone" :action "destroy"}]
    (dotimes [_ 2] (kernels/control! rt destroy))
    (is (= 2 (count @sent)))
    (is (= (first @sent) (second @sent)))
    (is (= {:kind "kernel_control_ack"
            :kernel_control_ack (assoc destroy :status "absent")}
           (first @sent)))
    (is (empty? (:threads @(:state rt))))
    (is (contains? (:deleted @(:state rt)) "thread"))
    ;; A late control for an older generation does not delete or stop a new one.
    (reset! (:state rt) {:threads {"thread" {:generation "new"}}})
    (kernels/control! rt (assoc destroy :control_id "stale"))
    (is (= "absent" (get-in (last @sent) [:kernel_control_ack :status])))
    (is (not (contains? (:deleted @(:state rt)) "thread")))))

(deftest destroy-confirmation-retries-delivery-without-starting-work
  (let [entry {:generation "g" :lost (atom true) :process (atom nil)}
        rt {:gate (Object.) :state (atom {:threads {"thread" entry}}) :transport (atom nil)}
        destroy {:control_id "close" :thread_id "thread" :generation "g" :action "destroy"}
        sent (atom [])
        old-connection {:send-kernel! (fn [_] (throw (ex-info "disconnected" {})))}
        new-connection {:send-kernel! #(swap! sent conj %)}]
    (reset! (:transport rt) new-connection)
    (kernels/control! rt old-connection destroy)
    (is (empty? @sent))
    (kernels/control! rt new-connection destroy)
    (is (= "destroyed" (get-in (first @sent) [:kernel_control_ack :status])))
    (is (= "close" (get-in (first @sent) [:kernel_control_ack :control_id])))
    (is (nil? @(:process entry)))))

(deftest replaced-connection-cannot-deliver-a-close-control
  (let [sent (atom [])
        send! #(swap! sent conj %)
        connection {:send-kernel! send!}
        transport (atom connection)
        state (atom {:threads {}})
        kernel-rt {:gate (Object.) :state state :transport transport}
        rt {:transport transport :kernels kernel-rt}
        control {:kind "kernel_control" :control_id "close" :thread_id "thread"
                 :generation "g" :action "destroy"}]
    (inbound/dispatch! rt (fn [_]) control)
    (is (nil? (:deleted @state)))
    (is (empty? @sent))
    (inbound/dispatch! rt send! control)
    (is (contains? (:deleted @state) "thread"))
    (is (= "absent" (get-in (first @sent) [:kernel_control_ack :status])))))

(deftest unknown-operation-reference-survives-the-catchable-kernel-boundary
  (let [operation-id "[\"runner\",\"12\",\"generation\",\"cell\",\"request\"]"]
    (in-cell
      (fn [request]
        (bridge/reply! {:id (:id request) :request-id (:request-id request)
                       :result {:kind :error :code "host-timeout" :message "Outcome unknown"
                                :operation_id operation-id}}))
      (fn []
        (is (= {:code "host-timeout" :operation_id operation-id}
               (try (rlm/spawn! {:name "worker" :task "work"})
                    (catch Exception error (ex-data error)))))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.rlm-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
