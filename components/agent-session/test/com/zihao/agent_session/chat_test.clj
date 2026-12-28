(ns com.zihao.agent-session.chat-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-session.chat :as chat]))

(deftest reply-starts-survive-windowing-and-reset-on-each-answer
  (let [answered (fn [text id]
                   {:result {:text text :tool-calls [{:id id :name "ask_user_question"}]}
                    :tools {id {:status :completed :output {:kind "succeeded" :value {:free-text "yes"}}}}})
        index (#'chat/project "s" true nil
               {:kind :snapshot
                :turns {0 {:user-messages [{:text "teach"}]
                           :rounds {0 (answered "intro" "q1")
                                    1 {:thinking "thinking" :text " "}
                                    2 {:result {:text "feedback" :tool-calls [{:id "read" :name "read"}]}}
                                    3 (answered "example" "q2")
                                    4 {:text "explanation"}
                                    5 {:text "conclusion"}}}
                        1 {:user-messages [{:text "more"}] :rounds {0 {:text "next"}}}}})
        bodies (fn [window]
                 (into [] (comp (map #(get-in index [:rows % :data])) (filter :reply-start-id))
                       (:top (#'chat/select-window index window))))
        [intro feedback _ explanation conclusion next-reply :as rows] (bodies {:limit 24})]
    (is (= (mapv :id [intro feedback feedback explanation explanation next-reply])
           (mapv :reply-start-id rows)))
    (is (= [(:id explanation)] (mapv :reply-start-id (bodies {:anchor (:id conclusion) :limit 1})))
        "the last fragment still knows its first row outside the window")))

(deftest window-regroups-a-thread-call-when-its-receipt-arrives
  (doseq [tool ["send_message" "spawn_thread"]]
    (let [project (partial #'chat/project "session" false)
          pending (project nil {:kind :snapshot
                                :turns {0 {:rounds {0 {:result {:tool-calls [{:id "call" :name tool}]}}}}}})
          advance (fn [index node]
                    (project index {:kind :delta :turns {0 {:rounds {0 {:tools {"call" node}}}}}}))
          running (advance pending {:status :running})
          failed (advance running {:status :completed :output {:kind "failed" :message "unknown"}})
          succeeded (advance running {:status :completed :output {:kind "succeeded" :value {:ref {:thread "child"}}}})
          visible (fn [index]
                    (mapv #(get-in index [:rows % :data]) (:top (#'chat/select-window index {:limit 8}))))]
      (doseq [[index counter] [[pending :pending-count] [running :running-count] [failed :error-count]]]
        (let [rows (visible index)]
          (is (= [:tool-group] (mapv :type rows)))
          (is (= 1 (get-in rows [0 :summary counter])))))
      (is (= [tool] (mapv :tool (visible succeeded)))))))
