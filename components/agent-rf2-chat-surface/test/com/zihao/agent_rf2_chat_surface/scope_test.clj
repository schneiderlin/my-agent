(ns com.zihao.agent-rf2-chat-surface.scope-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-rf2-chat-surface.command-model :as command]
            [com.zihao.agent-rf2-chat-surface.scope :as scope]))

(def nested-state {:threads [{:id "nested"}]})

(deftest root-and-nested-state-are-compatible-and-isolated
  (is (= {:value 1} (scope/state {:value 1} [])))
  (let [db {:threads [{:id "root"}] :agent-overlay {}}
        db (scope/assoc-state db [:agent-overlay] nested-state)
        db (command/mark-pending db [:agent-overlay] {:action "composer/submit" :op "session/submit"} 10)]
    (is (= [{:id "root"}] (:threads db)))
    (is (= [{:id "nested"}] (get-in db [:agent-overlay :threads])))
    (is (nil? (get-in db [:ui :command-status])))
    (is (= :pending (get-in db [:agent-overlay :ui :command-status "composer/submit" :state])))))
