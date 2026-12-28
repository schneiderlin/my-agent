(ns com.zihao.agent-rf2-chat-surface.session.sub
  (:require [com.zihao.agent-rf2-chat-surface.scope :as scope]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [re-frame.core :as rf]))

;; Index and title need metadata, never the active transcript or another
;; Thread's stream. Drop desktop geometry before sorting the index too.
(rf/reg-sub ::chat-db
  (fn [db [_ context]]
    (let [state (scope/state db context)]
      (if-not (session/enabled? state)
        state
        (let [key (session/read-key db (:active-thread-id state))]
          (-> state
              (update :ui dissoc :desktop :composer :conversation :annotation)
              (assoc :resources (assoc (select-keys (:resources db) [session/index-key session/runners-key])
                                       key {:data (select-keys (session/data db key) [:metadata])}))))))))

(rf/reg-sub ::presentation
  (fn [[_ context]] [[::chat-db context]])
  (fn [[state] _] (session/presentation-state state)))

(defn presentation-query [context]
  [::presentation (scope/context context)])
