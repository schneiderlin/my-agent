(ns com.zihao.agent-rf2-chat-surface.model-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-rf2-chat-surface.interface.thread :as thread]
            [com.zihao.agent-rf2-chat-surface.model :as model]))

(deftest clearing-title-preserves-timestamps-and-other-threads
  (let [old {:id "a" :title "Old" :updated-at 42}
        other {:id "b" :title "Other"}
        cleared (assoc old :title "")
        result (model/apply-thread-title {:active-thread-id :a
                                          :active-thread old
                                          :threads [other old]
                                          :thread-details-by-id {"a" old}}
                                         "a" "")]
    (is (= [other cleared] (:threads result)))
    (is (= cleared (:active-thread result)))
    (is (= cleared (get-in result [:thread-details-by-id "a"])))))

(deftest active-thread-tools-follow-the-provider-surface
  (let [state {:active-thread-id "a"
               :thread-details-by-id {"a" {:effective-tools [{:name "read"}]
                                           :provider-visible-tools [{:name "eval"}]}}}]
    (is (= [{:name "read"}] (:tools (thread/resolved-active-thread state))))
    (is (= [{:name "eval"}]
           (:tools (thread/resolved-active-thread
                    (assoc-in state [:thread-details-by-id "a" :provider-visible-backend]
                              :codex-app-server)))))))

(deftest shell-resolves-mixed-snapshots-during-submit
  (let [state {:active-thread-id :a
               :threads [{:id "a" :title "Indexed" :workdir-path "stale"}]
               :thread-details-by-id {"a" {:title nil :metadata {:workdir-id "w"}}}
               :workdirs [{:id "w" :path "current"}]
               :running-thread-ids #{"b"}
               :ui {:submitting? true}}
        shell (thread/shell-thread state)]
    (is (= "a" (:active-thread-id shell)))
    (is (= "Indexed" (:active-thread-title shell)))
    (is (= "current" (get-in shell [:active-thread :workdir-path])))
    (is (:running? shell))
    (is (false? (:running? (thread/shell-thread (dissoc state :ui)))))))

(deftest scoped-items-take-precedence-even-when-empty
  (let [state {:active-thread-id :a :conversation-items-by-thread-id {"a" [1] "b" [2]}}]
    (is (= [1] (thread/active-conversation-items state)))
    (is (= [2] (thread/active-conversation-items state "b")))
    (is (= [3] (thread/active-conversation-items (assoc state :active-items [3]) "b")))
    (is (= [] (thread/active-conversation-items (assoc state :active-items [3] :items []))))))
