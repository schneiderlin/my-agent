(ns com.zihao.agent-session.annotation-test
  "Review annotations as a reply carries them.

   A reply spends the drafts pending when it was accepted, and the model reads
   the same rendered block whichever channel delivered them."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session.annotation :as annotation]))

(def ^:private note
  {:id "note-1" :turn-id 2 :round-id 0 :start 0 :end 6 :quote "Let's" :comment "why?"})

(deftest settling-a-reply-spends-only-the-notes-it-delivered
  (let [later (assoc note :id "note-2" :quote "check." :start 6 :end 12)]
    (testing "the named drafts leave the pending list"
      (is (= [later] (annotation/settle [note later] ["note-1"]))))
    (testing "a draft saved while the reply was in flight survives"
      (is (= [later] (annotation/settle [note later] ["note-1" "gone"]))))
    (testing "settling nothing is not a clear"
      (is (= [note later] (annotation/settle [note later] [])))
      (is (= [note later] (annotation/settle [note later] nil))))))

(deftest feedback-follows-the-text-the-other-channel-wrote
  (testing "the block names the passage by where the model read it"
    (is (str/includes? (annotation/feedback-text [note]) "Turn 2, round 0"))
    (is (str/includes? (annotation/feedback-text [note]) "Feedback: why?")))
  (testing "a carrier keeps its own text and appends the block"
    (let [text (annotation/with-feedback "{\"correct\":true}" [note])]
      (is (str/starts-with? text "{\"correct\":true}\n\nReview feedback"))
      (is (str/includes? text "Feedback: why?"))))
  (testing "a blank carrier gets no leading blank line"
    (is (str/starts-with? (annotation/with-feedback "" [note]) "Review feedback")))
  (testing "a reply that delivered nothing is unchanged"
    (is (= "{\"correct\":true}" (annotation/with-feedback "{\"correct\":true}" [])))
    (is (= "" (annotation/with-feedback nil nil)))))
