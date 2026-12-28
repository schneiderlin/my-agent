(ns com.zihao.agent-rf2-chat-surface.session.row-test
  "One grammar, two sides: the projection builds a row's id, and a Thread
   reference asks for the id a sender's origin names. These tests fail if either
   side starts composing its own."
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.session.row :as row]))

(def ^:private turn
  "One Turn with every kind of row the projection paints: the input, the answer,
   and the tool call that mailed another Thread."
  {:status :completed
   :user-messages [{:text "read the parser"}]
   :rounds {0 {:status :completed
               :result {:ok? true
                        :text "Sent."
                        :tool-calls [{:id "call-9" :name "send_message"
                                      :args {"to" "parent" "text" "read the parser"}}]}
               :tools {"call-9" {:status :completed}}}}})

(defn- ids-by-type
  [items]
  (group-by :type items))

(deftest every-row-the-projection-paints-is-built-by-this-grammar
  (let [items (session/turn-items "child" 2 turn nil)
        by-type (ids-by-type items)]
    (testing "the input that opened the Turn"
      (is (= [(row/user "child" 2 0)] (mapv :id (:user by-type)))))
    (testing "the answer, and the tool call inside it"
      (is (= [(row/assistant "child" 2 0)] (mapv :id (:assistant by-type))))
      (is (= [(row/tool (row/assistant "child" 2 0) "call-9")]
             (mapv :id (:tool by-type))))))
  (testing "an input the Thread has not answered yet"
    (is (= [(row/pending "child" 0)]
           (mapv :id (session/pending-items "child" [{:text "next"}] nil))))))

(deftest a-senders-origin-names-the-row-that-sent-the-message
  (testing "the origin resolves to the id the projection painted that row under"
    (let [tool-row (->> (session/turn-items "child" 2 turn nil)
                        (filter #(= :tool (:type %)))
                        first)]
      (is (= (:id tool-row)
             (row/from-source
              {:kind :agent :thread-id "child"
               :origin {:turn 2 :round 0 :tool-call-id "call-9"}})))
      (is (= "child/2/0/assistant/tool/call-9" (:id tool-row)))))
  (testing "a source that names no row resolves to nothing to land on"
    (is (nil? (row/from-source
               {:kind :agent :thread-id "child" :handle "parser-scan"})))
    (is (nil? (row/from-source
               {:kind :agent :thread-id "child" :origin {:turn 2 :round 0}})))
    (is (nil? (row/from-source {:kind :human})))
    (is (nil? (row/from-source nil)))))
