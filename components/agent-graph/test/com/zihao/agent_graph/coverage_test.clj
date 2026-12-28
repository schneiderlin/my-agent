(ns com.zihao.agent-graph.coverage-test
  "Incremental extraction over synthetic assistant messages."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.coverage :as coverage]))

(deftest revisions-track-visible-text-and-message-identity
  (let [a (coverage/message-slot "a" [{:text " rain "} {:summary "private"} {:text "wind"}])
        b (coverage/slot "b" ["rain" "wind"])
        edited (coverage/slot "a" ["rain" "sun"])]
    (is (= ["TEACHER [a] rain" "TEACHER [a] wind"] (:lines a)))
    (is (= [b edited] (:uncovered (coverage/coverage [a b edited] [{:fp (:fp a)}]))))
    (testing "a pre-upgrade record still covers exactly the original message"
      (let [legacy {:fp "ca9cdf2abdbee88259bdc4666e0cf0f4b9c384164e871b0708f796aaf23c9f6e"}]
        (is (= [b edited] (:uncovered (coverage/coverage [a b edited] [legacy]))))))))

(deftest a-think-preamble-is-not-something-the-learner-was-taught
  (is (= ["TEACHER [m] Answer"]
         (:lines (coverage/message-slot "m" [{:text "<think>secret</think>\nAnswer"}]))))
  (is (nil? (coverage/message-slot "m" [{:text "   "} {:summary "reasoning"}]))
      "a message with no prose has no coverage slot"))

(deftest batching-is-greedy-oldest-first-and-never-splits-a-message
  (let [slot (fn [id] (coverage/slot id ["abcdefgh"]))     ; 5 tokens each
        [a b c] (map slot ["a" "b" "c"])]
    (testing "two slots fit a 12-token budget, the third starts a new batch"
      (is (= [["a" "b"] ["c"]]
             (mapv #(mapv :message-id %) (coverage/batch [a b c] 12)))))
    (testing "a batch closes exactly at the budget"
      (is (= [["a" "b"] ["c"]]
             (mapv #(mapv :message-id %) (coverage/batch [a b c] 10)))))
    (testing "a message larger than the budget still gets its own batch"
      (let [big (coverage/slot "big" [(apply str (repeat 100 "x"))])]
        (is (= [["a"] ["big"] ["b"]]
               (mapv #(mapv :message-id %) (coverage/batch [a big b] 12))))))
    (testing "no slots, no batches"
      (is (= [] (coverage/batch [] 12))))))

(deftest coverage-splits-what-is-already-recorded
  (let [covered-slot (coverage/slot "m1" ["one"])
        fresh-slot (coverage/slot "m2" ["two"])
        result (coverage/coverage [covered-slot fresh-slot]
                                  [{:fp (:fp covered-slot) :tokens (:tokens covered-slot)}])]
    (is (= [fresh-slot] (:uncovered result)))
    (is (= 1 (:covered-count result)))
    (is (= 1 (:uncovered-count result)))
    (is (= (:tokens covered-slot) (:covered-tokens result)))
    (is (= (:tokens fresh-slot) (:uncovered-tokens result)))))

(deftest recorded-entries-are-one-line-per-message
  (is (= [{:chat-id "thread" :fp "fp1" :tokens 3 :folded-at "now"}]
         (coverage/entries "thread" [{:fp "fp1" :tokens 3}] "now"))))
