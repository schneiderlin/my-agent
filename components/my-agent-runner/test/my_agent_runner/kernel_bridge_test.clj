(ns my-agent-runner.kernel-bridge-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.kernel.bridge :as bridge]))

(deftest reply-is-bound-to-original-cell-and-request
  (let [pending (atom {})
        sent (promise)
        cell {:id "cell-a" :open? (atom true)}]
    (bridge/configure! {:pending pending :send! #(deliver sent %)})
    (let [worker (binding [bridge/*cell* cell]
                   (future (bridge/request! :web/search {:query "data"})))
          request @sent]
      (is (= "cell-a" (:id request)))
      (bridge/reply! {:id "cell-b" :request-id (:request-id request)
                      :result {:kind :ok :value :wrong}})
      (is (not (realized? (:reply (get @pending (:request-id request))))))
      (bridge/reply! {:id "cell-a" :request-id (:request-id request)
                      :result {:kind :ok :value {:matches []}}})
      (is (= {:matches []} @worker))
      (is (empty? @pending)))))

(deftest late-caller-does-not-borrow-new-cell
  (let [old-cell {:id "old" :open? (atom false)}
        calls (atom [])]
    (bridge/configure! {:pending (atom {}) :send! #(swap! calls conj %)})
    (binding [bridge/*cell* old-cell]
      (is (= :cell-closed
             (try (bridge/request! :files/edit {:path "ignored"})
                  (catch Exception e (:code (ex-data e)))))))
    (is (empty? @calls))))

(deftest accepted-host-error-has-stable-code-and-no-pending-leak
  (let [pending (atom {})
        transmit (fn [request]
                   (bridge/reply! {:id (:id request) :request-id (:request-id request)
                                   :result {:kind :error :code :unknown-process :message "Unknown process"}}))]
    (bridge/configure! {:pending pending :send! transmit})
    (binding [bridge/*cell* {:id "cell" :open? (atom true)}]
      (is (= :unknown-process
             (try (bridge/request! :process/status {:id "missing"})
                  (catch Exception e (:code (ex-data e)))))))
    (is (empty? @pending))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.kernel-bridge-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
