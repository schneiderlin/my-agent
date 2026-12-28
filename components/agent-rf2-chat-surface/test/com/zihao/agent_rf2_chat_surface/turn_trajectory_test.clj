(ns com.zihao.agent-rf2-chat-surface.turn-trajectory-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.turn-trajectory :as trajectory]))

(deftest load-descriptor-is-keyed-by-thread-and-turn
  (is (= {:op "chat/turn-trajectory"
          :input {:thread-id "thread-1"
                  :turn-id "turn-2"}}
         (trajectory/load-descriptor "thread-1" "turn-2"))))

(deftest expansion-toggle-is-local-to-a-turn
  (let [expanded (trajectory/toggle nil "thread-1" "turn-2")]
    (is (trajectory/expanded? expanded "thread-1" "turn-2"))
    (is (false? (trajectory/expanded? expanded "thread-1" "turn-other")))
    (is (false? (trajectory/expanded?
                 (trajectory/toggle expanded "thread-1" "turn-2")
                 "thread-1"
                 "turn-2")))))

(deftest render-model-exposes-items-only-for-the-matching-turn
  (let [response {:thread-id "thread-1"
                  :turn-id "turn-2"
                  :items [{:type :tool :step-id "call-1"}]}
        render-model (trajectory/render-model
                      true
                      {:status :success :data response}
                      "thread-1"
                      "turn-2"
                      1)]
    (is (= {:thread-id "thread-1"
            :turn-id "turn-2"
            :item-count 1
            :expanded? true
            :status :success
            :error nil
            :items [{:type :tool :step-id "call-1"}]}
           render-model))
    (testing "a response for another turn is not rendered"
      (is (empty? (:items (trajectory/render-model
                           true
                           {:status :success
                            :data (assoc response :turn-id "turn-other")}
                           "thread-1"
                           "turn-2"
                           1)))))
    (testing "no resource state yields an idle model without items"
      (is (= {:thread-id "thread-1"
              :turn-id "turn-2"
              :item-count 1
              :expanded? false
              :status :idle
              :error nil
              :items []}
             (trajectory/render-model false nil "thread-1" "turn-2" 1))))))
