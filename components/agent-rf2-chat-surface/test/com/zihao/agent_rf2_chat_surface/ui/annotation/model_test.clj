(ns com.zihao.agent-rf2-chat-surface.ui.annotation.model-test
  "Which notes are pending and which a reply already delivered.

   A reply travels on a message or on the tool result a question's answer
   becomes, so one projection has to read both without writing either twice."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-rf2-chat-surface.ui.annotation.model :as model]))

(def ^:private draft
  {:id "n-1" :turn-id 0 :round-id 0 :start 0 :end 6 :quote "Let's" :comment "why?"})

(def ^:private answer-note
  {:id "n-2" :turn-id 0 :round-id 1 :start 6 :end 12 :quote "check." :comment "unclear"})

(def ^:private result-note
  {:id "n-3" :turn-id 0 :round-id 0 :start 0 :end 6 :quote "Let's" :comment "on the answer"})

(def ^:private session
  {:annotation-drafts [draft]
   :pending-inputs []
   :turns {0 {:user-messages [{:text "go" :annotations [answer-note]}]
              :rounds {0 {:tools {"t1" {:output {:kind "succeeded"
                                                 :annotations [result-note]}}}}}}}})

(deftest a-draft-is-pending-and-a-delivered-note-is-sent
  (let [notes (model/notes-by-reply session)]
    (testing "a round keeps its pending draft and the notes a reply delivered"
      (is (= [draft (assoc result-note :sent? true)] (get notes [0 0]))))
    (testing "a note a message carried is sent"
      (is (= [(assoc answer-note :sent? true)] (get notes [0 1]))))))

(deftest a-session-with-no-notes-indexes-nothing
  (is (= {} (model/notes-by-reply {:turns {} :pending-inputs [] :annotation-drafts []})))
  (is (= {} (model/notes-by-reply {}))))
