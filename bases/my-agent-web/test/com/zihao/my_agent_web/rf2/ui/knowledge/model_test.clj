(ns com.zihao.my-agent-web.rf2.ui.knowledge.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.knowledge.model :as model]))

(deftest extraction-requires-both-account-model-slots
  (testing "loading, failed, and incomplete configuration cannot start extraction"
    (doseq [input [{:thread-id "thread-1" :slots-status :loading}
                   {:thread-id "thread-1" :slots-status :error}
                   {:thread-id "thread-1" :slots-status :ready
                    :slots {:extractor "deepseek" :auditor nil}}]]
      (is (true? (:disabled? (model/extract-control-model input))))))

  (testing "a configured account and concrete Thread enables extraction"
    (is (= {:state :ready :configured? true :disabled? false}
           (model/extract-control-model
            {:thread-id "thread-1"
             :slots-status :ready
             :slots {:extractor "deepseek" :auditor "kimi"}}))))

  (testing "pending extraction remains disabled"
    (is (= :pending
           (:state (model/extract-control-model
                    {:thread-id "thread-1"
                     :slots-status :ready
                     :slots {:extractor "deepseek" :auditor "kimi"}
                     :pending? true}))))))
