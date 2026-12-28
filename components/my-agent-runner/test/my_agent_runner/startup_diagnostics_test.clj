(ns my-agent-runner.startup-diagnostics-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.startup-diagnostics :as diagnostics]))

(deftest startup-failures-have-stable-support-codes
  (testing "an active singleton is distinct from lock access failure"
    (is (= "RUN-101"
           (:code (diagnostics/failure
                   :acquire-instance-lock
                   (ex-info "private path" {:code :locked :win32 33})
                   "0.1.0"))))
    (is (= "RUN-102"
           (:code (diagnostics/failure
                   :acquire-instance-lock
                   (ex-info "private path" {:code :lock-error :win32 5})
                   "0.1.0")))))
  (testing "credential, runtime data, storage, and unknown failures stay separable"
    (is (= ["RUN-201" "RUN-301" "RUN-302" "RUN-900"]
           (mapv (fn [[stage code]]
                   (:code (diagnostics/failure stage (ex-info "private" {:code code}) "0.1.0")))
                 [[:read-credentials :credentials]
                  [:prepare-runtime-data :runtime-data]
                  [:open-execution-ledger :execution-storage]
                  [:unknown :unexpected]])))))

(deftest copied-diagnosis-excludes-private-exception-data
  (let [error (ex-info "C:\\Users\\Customer\\secret"
                       {:code 5 :token "do-not-copy"})
        failure (diagnostics/failure :read-credentials error "0.1.0")
        report (diagnostics/report failure)
        writer (java.io.StringWriter.)
        log (do (binding [*err* writer] (diagnostics/log! failure error))
                (str writer))
        entry (json/read-str log :key-fn keyword)]
    (is (str/includes? report "Error code: RUN-201"))
    (is (str/includes? report (str "Reference: " (:diagnostic-id failure))))
    (is (not (str/includes? report "Customer")))
    (is (not (str/includes? report "do-not-copy")))
    (is (str/includes? log (:diagnostic-id failure)))
    (is (<= 1 (count (:stack entry)) 24))
    (is (= #{:class :method :file :line} (set (keys (first (:stack entry))))))
    (is (not (str/includes? log "Customer")))
    (is (not (str/includes? log "do-not-copy")))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.startup-diagnostics-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
