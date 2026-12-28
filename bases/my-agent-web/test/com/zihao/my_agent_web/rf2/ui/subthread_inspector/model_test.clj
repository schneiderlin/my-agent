(ns com.zihao.my-agent-web.rf2.ui.subthread-inspector.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.model :as model]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.paths :as paths]))

(deftest inspector-open-and-close-do-not-change-active-thread
  (let [db {:session {:active-thread-id "parent"}}
        opened (model/open db {:thread-id "child" :tool "codebase_search"})]
    (is (= "parent" (get-in opened [:session :active-thread-id])))
    (is (= "child" (get-in opened (conj paths/root-path :thread-id))))
    (is (nil? (get-in (model/close opened) paths/root-path)))))

(deftest history-resource-is-keyed-by-inspected-thread
  (is (= {:resource model/history-resource
          :params {:thread-id "child"}}
         (model/resource-query "child"))))

(deftest delayed-history-does-not-overwrite-newer-live-items
  (let [history [{:step-id "user" :content "task"}
                 {:step-id "tool" :status :running}
                 {:step-id "assistant" :streaming? true :content "old"}]
        live [{:step-id "tool" :status :completed :result "done"}
              {:step-id "assistant" :streaming? false :content "final"}
              {:step-id "new-tool" :status :running}]
        merged (model/merge-history-items history live)]
    (testing "snapshot order is retained while same-id live values win"
      (is (= ["user" "tool" "assistant" "new-tool"]
             (mapv :step-id merged)))
      (is (= :completed (:status (second merged))))
      (is (= "final" (:content (nth merged 2)))))))

(deftest render-model-combines-native-resource-with-live-items
  (let [inspection {:thread-id "child" :tool "task"}
        resource-state {:status :loaded
                        :data {:thread-id "child"
                               :items [{:step-id "user" :content "task"}
                                       {:step-id "tool" :status :running}]}}
        live-items [{:step-id "tool" :status :completed}
                    {:step-id "assistant" :content "done"}]
        rendered (model/render-model inspection resource-state live-items)]
    (is (= :success (:status rendered)))
    (is (= ["user" "tool" "assistant"] (mapv :step-id (:items rendered))))
    (is (= :completed (:status (second (:items rendered)))))))
