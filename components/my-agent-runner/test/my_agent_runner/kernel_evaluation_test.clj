(ns my-agent-runner.kernel-evaluation-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.kernel.evaluation :as evaluation]))

(deftest counts-forms-not-lines
  (doseq [[code expected] [["; comment\n" 0]
                           ["(+ 1\n 2)" 1]
                           ["(do 1 2)" 1]
                           ["1 ; comment\n #_ 2 3" 2]
                           ["nil false :value" 3]
                           ["#inst \"2026-01-01\" #uuid \"00000000-0000-0000-0000-000000000000\"" 2]]]
    (is (= expected (evaluation/top-level-form-count code))))
  (is (nil? (evaluation/result-note 1)))
  (is (nil? (evaluation/result-note nil)))
  (is (some? (evaluation/result-note 2))))

(def reader-effects (atom 0))

(deftest inspection-does-not-evaluate-code-or-user-readers
  (let [calls (atom 0)
        reader (fn [_] (swap! calls inc))]
    (binding [*data-readers* {'danger reader}
              *default-data-reader-fn* (fn [_ _] (swap! calls inc))]
      (is (nil? (evaluation/top-level-form-count "#danger 1")))
      (is (nil? (evaluation/top-level-form-count "#unknown 1"))))
    (is (zero? @calls)))
  (reset! reader-effects 0)
  (is (nil? (evaluation/top-level-form-count
              "#=(swap! my-agent-runner.kernel-evaluation-test/reader-effects inc)")))
  (is (zero? @reader-effects)))

(deftest unsupported-reader-context-is-advisory-only
  (doseq [code ["1 (" "::missing-alias/value"]]
    (is (nil? (evaluation/top-level-form-count code)))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.kernel-evaluation-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
