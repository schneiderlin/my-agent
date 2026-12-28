(ns com.zihao.agent-session.mail-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-session.mail :as mail]))

(deftest unusable-mail-is-refused-before-it-becomes-context
  (let [send (fn [to text] (mail/message {:user-id "u" :from-thread "a" :from-handle "alpha"
                                          :to-thread to :text text}))
        code (fn [to text]
               (try (send to text) nil
                    (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))]
    (is (= :mail_invalid_body (code "receiver" "   ")))
    (is (= :mail_self_send (code "a" "hi")))
    (is (= :mail_invalid_recipient (code "" "hi")))
    (is (= :mail_message_too_long
           (code "receiver" (apply str (repeat (inc mail/max-message-codepoints) "x")))))
    (let [text (apply str (repeat mail/max-message-codepoints "\ud83d\ude00"))]
      (is (= {:text text :source {:kind :agent :thread-id "a" :handle "alpha"}}
             (send "receiver" text))
          "the text stays as written; the sender lives in :source"))))

(deftest a-sender-can-say-where-in-its-own-conversation-it-wrote
  (is (= {:kind :agent :thread-id "a" :handle "alpha"
          :origin {:turn 1 :round 0 :tool-call-id "call-1"}}
         (:source (mail/message {:user-id "u" :from-thread "a" :from-handle "alpha"
                                 :origin {:turn 1 :round 0 :tool-call-id "call-1"}
                                 :to-thread "b" :text "hi"})))
      "a reader can open the sender's Thread at the call that sent this"))

(deftest a-thread-without-a-handle-still-names-a-sender
  (is (= {:text "hi" :source {:kind :agent :thread-id "a"}}
         (mail/message {:user-id "u" :from-thread "a" :to-thread "b" :text "hi"}))
      "a Thread created before handles existed is stored under its id"))
