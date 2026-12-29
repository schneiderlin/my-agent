(ns com.zihao.agent-session.message-test
  "The one boundary where a stored inbound message becomes what a model reads.

   Provenance (`docs/decisions/thread-messaging.md`): the send edge stamps
   `:source`, the receiver reads it as a first line, and the field itself never
   travels further."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session.message :as message]))

(defn- text [stored]
  (:text (message/journal-entry 0 stored)))

(deftest a-receiving-model-reads-who-sent-what
  (testing "agent mail names its sender on the first line"
    (is (= "[from parser-scan]\nread the parser"
           (text {:text "read the parser"
                  :source {:kind :agent :thread-id "child" :handle "parser-scan"}}))))
  (testing "a Thread with no handle is still named, by its id"
    (is (= "[from child]\nhi"
           (text {:text "hi" :source {:kind :agent :thread-id "child"}}))))
  (testing "a named host can reference a file without sending its storage metadata"
    (let [entry (message/journal-entry 1 {:source {:kind :external :label "Library"}
                                          :text "Preview" :attachments [{:id "clip" :mime "video/mp4"
                                                                          :path "private"}]})]
      (is (= "[from Library]\nPreview\nAttachments: clip (video/mp4)" (:text entry)))
      (is (not (contains? entry :attachments)))))
  (testing "the account's own input is never labelled"
    (is (= "hi" (text {:text "hi" :source {:kind :human}}))))
  (testing "a message stored before provenance existed reads as plain input"
    (is (= "hi" (text {:text "hi"})))))

(deftest storage-fields-do-not-reach-the-model
  (let [entry (message/journal-entry 3 {:text "look"
                                        :images [{:id "i"}]
                                        :annotations [{:turn-id 0 :round-id 1
                                                       :quote "q" :comment "why?"}]
                                        :source {:kind :agent :thread-id "child"
                                                 :handle "parser-scan"}})]
    (is (= :user (:role entry)))
    (is (= 3 (:session/turn (meta entry))))
    (is (= [{:id "i"}] (:images entry)) "media still reaches the model")
    (is (not (contains? entry :source))
        ":source is storage and browser data, not model data")
    (is (not (contains? entry :annotations)))
    (is (str/starts-with? (:text entry) "[from parser-scan]\nlook")
        "the envelope comes before the message")
    (is (str/includes? (:text entry) "Feedback: why?")
        "review annotations are appended after it")))

(deftest the-send-edge-stamps-the-account-as-the-sender
  (is (= {:text "hi" :source {:kind :human}} (message/human {:text "hi"}))
      "a caller cannot bring its own sender; the edge overrides it")
  (is (= {:text "hi" :source {:kind :human}}
         (message/human {:text "hi" :source {:kind :agent :thread-id "other"}}))))
