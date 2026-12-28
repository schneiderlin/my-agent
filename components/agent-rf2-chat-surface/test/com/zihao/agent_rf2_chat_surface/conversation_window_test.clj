(ns com.zihao.agent-rf2-chat-surface.conversation-window-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-rf2-chat-surface.interface.conversation-window :as plan]
            [com.zihao.agent-session-state.interface.chat :as chat]))

(deftest top-window-follows-or-releases-the-tail
  (let [window {:start 5 :top ["row"] :total 130 :request {:anchor :tail :limit 48}}
        axis {:rows [[0 5 -50 50 true] [5 6 0 100 false] [6 130 100 1240 true]]}]
    (is (= {:start 5 :limit 48} (plan/request window false [30 60] axis {})))
    (is (= {:anchor :tail :limit 96} (plan/request window true [30 60] axis {})))
    (is (= {:start 5 :limit 48 :children {}}
           (plan/request (assoc-in window [:request :children] {"g" {:start 0 :limit 8}})
                         false [30 60] axis {})))))

(deftest scrolling-groups-spend-only-the-remaining-budget
  (let [axis (fn [n] {:rows [[0 n 0 100 true]]})
        children (plan/child-ranges {} [0 100]
                                    [["off" {:rows [[0 100 150 100 true]]}]
                                     ["a" (axis 120)] ["b" (axis 93)]
                                     ["c" (axis 100)] ["d" (axis 10)]])
        request {:start 0 :limit 24 :children children}]
    (is (= {"a" {:start 0 :limit 96} "b" {:start 0 :limit 93} "c" {:start 0 :limit 3}}
           children))
    (is (= request (chat/window request)))))

(deftest group-landing-waits-for-the-call-not-another-member
  (let [opts {:anchor-row-id "call" :prefer-group? true :session-key [:session :agent/chat]}
        groups {"a" ["x"] "b" ["other" "call"]}
        landing (plan/landing-options opts groups)
        attempt #(plan/landing-attempt (assoc-in landing [:window :request :anchor] %) nil (:anchor-row-id landing))]
    (is (= "b" (:anchor-row-id landing)))
    (is (nil? (attempt "other")))
    (is (= :retryable (attempt "call")))
    (is (= opts (plan/landing-options opts {})))
    (is (= "call" (:anchor-row-id (plan/landing-options (dissoc opts :prefer-group?) groups))))))

(deftest landing-waits-for-the-right-window-and-stops-after-success
  (let [model {:session-key [:session :agent/chat] :window {:request {:anchor "target"}}}]
    (is (plan/contains-anchor? "target" ["other" "target"]))
    (is (not (plan/contains-anchor? nil [nil])))
    (is (nil? (plan/landing-attempt model nil "different")))
    (is (nil? (plan/landing-attempt model "target" "target")))
    (is (= :retryable (plan/landing-attempt model nil "target")))
    (is (= :final (plan/landing-attempt (assoc model :loading? false) nil "target")))
    (is (= :retryable (plan/landing-attempt {:loading? true} nil "other")))))
