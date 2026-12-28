(ns com.zihao.agent-session-state.tool-result-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.interface :as state]))

(defn- envelope
  [value]
  (and (map? value) (contains? #{"succeeded" "failed" "cancelled"} (:kind value))))

(deftest envelopes-are-recognized-by-kind-not-by-payload-shape
  (is (true? (envelope (state/tool-result-succeeded "out"))))
  (is (true? (envelope (state/tool-result-failed "boom"))))
  (is (true? (envelope (state/tool-result-cancelled))))
  (testing "a Server payload map is not an envelope"
    (is (false? (envelope {:accepted true}))))
  (testing "an unknown kind is not an envelope"
    (is (false? (envelope {:kind "partial"})))))

(deftest success-follows-the-envelope-and-stays-tolerant-of-legacy-values
  (is (nil? (state/tool-result-success? nil)))
  (is (true? (state/tool-result-success? (state/tool-result-succeeded "out"))))
  (is (true? (state/tool-result-success? (state/tool-result-valued {:accepted true}))))
  (is (false? (state/tool-result-success? (state/tool-result-failed "boom"))))
  (is (false? (state/tool-result-success? (state/tool-result-cancelled))))
  (testing "pre-envelope rows keep their meaning"
    (is (true? (state/tool-result-success? {:accepted true})))
    (is (true? (state/tool-result-success? "plain output")))
    (is (false? (state/tool-result-success? (str state/tool-result-failure-prefix "boom"))))
    (is (false? (state/tool-result-success?
                  (str state/tool-result-interrupted-prefix "unknown"))))))

(deftest model-text-is-the-one-projection-a-model-reads
  (testing "a successful result is exactly its stored output"
    (is (= "out" (state/tool-result-model-text (state/tool-result-succeeded "out")))))
  (testing "a failure keeps the documented wording, including the machine reason"
    (is (= "Tool failed: boom" (state/tool-result-model-text (state/tool-result-failed "boom"))))
    (is (= "Tool outcome unknown (execution_interrupted): lost"
           (state/tool-result-model-text (state/tool-result-failed "lost" :execution_interrupted)))))
  (testing "cancellation text and legacy strings pass through"
    (is (= "Cancelled before tool execution."
           (state/tool-result-model-text (state/tool-result-cancelled))))
    (is (= "Turn cancelled; the tool was not executed."
           (state/tool-result-model-text "Turn cancelled; the tool was not executed."))))
  (testing "a result without output contributes nothing"
    (is (= "" (state/tool-result-model-text nil)))))

(deftest legacy-failure-text-is-parsed-without-guessing
  (is (= "no such file"
         (state/tool-result-failure-message (str state/tool-result-failure-prefix "no such file"))))
  (is (= "gone"
         (state/tool-result-failure-message
           (str state/tool-result-interrupted-prefix "gone"))))
  (testing "ordinary text is not a failure"
    (is (nil? (state/tool-result-failure-message "all good")))
    (is (nil? (state/tool-result-failure-message {:accepted true})))))
