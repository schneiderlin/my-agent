(ns my-agent-runner.reconnect-test
  (:require [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.reconnect :as reconnect]))

(deftest idle-timeout-is-a-retry-not-a-terminal-result
  (let [last-message 1234
        deadline (+ last-message reconnect/peer-timeout-ns)]
    (is (= {:outcome :continue}
           (reconnect/session-outcome false false (dec deadline) last-message)))
    ;; This is the same decision called by the production session loop. The
    ;; old branch returned log!'s true and accidentally ended all retries.
    (doseq [now [deadline (inc deadline)]]
      (let [outcome (reconnect/session-outcome false false now last-message)
            step (reconnect/transition reconnect/initial-state outcome)]
        (is (= {:outcome :retry :reason :peer-timeout :connected? true} outcome))
        (is (= :retry (:action step)))
        (is (= 1000 (:delay-ms step)))))))

(deftest stop-wins-over-disconnect-and-timeout
  (doseq [ended? [false true]]
    (is (= {:action :stopped}
           (reconnect/transition reconnect/initial-state
             (reconnect/session-outcome true ended? reconnect/peer-timeout-ns 0)))))
  (is (= (reconnect/retry :disconnected true)
         (reconnect/session-outcome false true 1 0))))

(deftest handshake-decisions-are-explicit
  (is (= {:outcome :connected}
         (reconnect/welcome-outcome {:kind "welcome" :protocol 2})))
  (is (= (reconnect/retry :welcome-timeout false)
         (reconnect/welcome-outcome nil)))
  (doseq [message [{:kind "welcome" :protocol 1} {:kind "pong"} {}]]
    (is (= {:outcome :rejected :code "runner_upgrade_required"}
           (reconnect/welcome-outcome message))))
  (is (= {:outcome :rejected :code "runner_revoked"}
         (reconnect/welcome-outcome {:kind "error" :code "runner_revoked"}))))

(deftest consecutive-failures-back-off-with-a-cap
  (let [steps (take 8 (iterate
                       #(reconnect/transition (:next-state %)
                          (reconnect/retry :connection-failed false))
                       (reconnect/transition reconnect/initial-state
                         (reconnect/retry :connection-failed false))))]
    (is (= [1000 2000 4000 8000 16000 30000 30000 30000]
           (mapv :delay-ms steps)))
    (is (= (vec (range 2 10)) (mapv #(get-in % [:next-state :attempt]) steps)))))

(deftest welcome-resets-backoff-even-when-the-session-then-fails
  (let [backed-off {:attempt 20 :delay-ms 30000}]
    (doseq [reason [:disconnected :peer-timeout :connection-failed]]
      (let [step (reconnect/transition backed-off (reconnect/retry reason true))]
        (is (= 1000 (:delay-ms step)))
        (is (= {:attempt 21 :delay-ms 2000} (:next-state step)))
        (is (= 2000 (:delay-ms
                      (reconnect/transition (:next-state step)
                        (reconnect/retry :connection-failed false)))))))))

(deftest protocol-rejections-stop-with-an-actionable-state
  (doseq [[code state] [["runner_upgrade_required" :upgrade-required]
                       ["runner_revoked" :authorization-required]
                       ["runner_replaced" :offline]
                       ["unknown_server_error" :offline]
                       [nil :offline]]]
    (is (= {:action :rejected :state state}
           (reconnect/transition reconnect/initial-state
             (reconnect/rejection-outcome code))))))

(deftest upgrade-http-auth-failures-stop-but-network-errors-retry
  (doseq [message ["Unexpected response: 401" "HTTP status 403 Forbidden"]]
    (is (= (reconnect/rejected :authorization-required)
           (reconnect/failure-outcome message false))))
  (doseq [message [nil "Connection reset" "HTTP status 500" "port 14013 unavailable"]
          connected? [false true]]
    (is (= (reconnect/retry :connection-failed connected?)
           (reconnect/failure-outcome message connected?)))))

(deftest only-valid-explicit-rejections-stop-retries
  (doseq [state [:authorization-required :upgrade-required :offline]]
    (is (= {:action :rejected :state state}
           (reconnect/transition reconnect/initial-state (reconnect/rejected state)))))
  (doseq [result [true nil false {} {:outcome :rejected} {:outcome :connected}]]
    (testing (pr-str result)
      (is (thrown? Exception (reconnect/transition reconnect/initial-state result))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.reconnect-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
