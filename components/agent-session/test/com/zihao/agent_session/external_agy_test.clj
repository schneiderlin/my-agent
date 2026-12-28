(ns com.zihao.agent-session.external-agy-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-session.external :as external]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [missionary.core :as m]))

(defn- run-task! [task]
  (let [p (promise)]
    (task #(deliver p [:ok %]) #(deliver p [:err %]))
    (let [[k v] @p]
      (if (= :ok k) v (throw v)))))

(deftest external-persists-conversation-id-and-projects-thinking
  (let [dir (io/file (System/getProperty "java.io.tmpdir") (str "ext-agy-test-" (random-uuid)))
        db-path (str (io/file dir "server.sqlite"))
        db (store/open! db-path)]
    (try
      (store/create! db "s1" {:user-id "u1" :runner-id "r1" :workdir "/work"
                              :config {:runtime {:kind :agy :model "gemini-4-neon" :thought-level "high"}}})
      (let [dispatched (atom [])
            dispatch! (fn [op params]
                        (m/sp
                          (swap! dispatched conj [op params])
                          (case op
                            :agent-start-recoverable {:state :ok}
                            :agent-execution-poll
                            (if (zero? (:after params))
                              {:execution_state "finished"
                               :events [{:sequence 1 :item {:kind "session.bound" :conversation_id "agy-cid-99"}}
                                        {:sequence 2 :item {:kind "item.final" :item_id "thought-1"
                                                            :role "thinking" :text "step by step"}}
                                        {:sequence 3 :item {:kind "item.final" :item_id "msg-2"
                                                            :text "final answer"}}
                                        {:sequence 4 :item {:kind "execution.ended" :status "completed"}}]}
                              {:execution_state "finished" :events []}))))
            rt1 (external/start! (store/session db "s1") dispatch! true)]
        (try
          (run-task! ((:submit-user-input! rt1) {:text "turn 1" :time 1}))
          (loop [n 80]
            (let [loaded (store/load-session db "s1")]
              (when (and (pos? n) (not= :completed (get-in loaded [:state :turns 0 :status])))
                (Thread/sleep 25)
                (recur (dec n)))))
          (finally ((:shutdown! rt1))))
        ;; Verify durable state after shutdown
        (let [loaded (store/load-session db "s1")
              items (chat/turn-items "s1" 0 (get-in loaded [:state :turns 0]))]
          (is (= "agy-cid-99" (:external-conversation-id loaded)))
          (is (= :thinking (:type (second items))))
          (is (= "step by step" (:thinking (second items))))
          (is (= :assistant (:type (nth items 2))))
          (is (= "final answer" (:content (nth items 2)))))
        ;; Fresh runtime simulates restart and passes external_conversation_id on turn 2
        (let [turn2-dispatched (atom nil)
              rt2 (external/start! (store/session db "s1")
                                   (fn [op params]
                                     (m/sp
                                       (when (= :agent-start-recoverable op)
                                         (reset! turn2-dispatched params))
                                       (if (= :agent-execution-poll op)
                                         {:execution_state "finished"
                                          :events (if (zero? (:after params))
                                                    [{:sequence 1 :item {:kind "execution.ended" :status "completed"}}]
                                                    [])}
                                         {:state :ok})))
                                   true)]
          (try
            (run-task! ((:submit-user-input! rt2) {:text "turn 2" :time 2}))
            (is (= "agy-cid-99" (:external_conversation_id @turn2-dispatched)))
            (finally ((:shutdown! rt2))))))
      (finally
        (doseq [f (reverse (file-seq dir))] (.delete f))))))
