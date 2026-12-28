(ns com.zihao.agent-rf2-chat-surface.sub
  (:require
   [com.zihao.agent-rf2-chat-surface.command-model :as command-model]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.model :as chat-model]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]))

(def app-db-id ::app-db)
(def shell-id ::shell)

(defn- shell-state
  [db]
  (cond
    (get-in db [:ui :error]) :error
    (get-in db [:ui :loading?]) :loading
    :else :ready))

(rf/reg-sub
 app-db-id
 (fn [db [_ context]]
   (scope/state db context)))

(rf/reg-sub
 shell-id
 (fn [db [_ context]]
   (let [db (scope/state db context)]
     (merge (chat-model/shell-thread db)
            {:state (shell-state db)
             :ws-status (session/connection-status db)
             :layout-mode (or (get-in db [:ui :layout-mode]) :desktop)
             :command-error (command-model/latest-error-status db)
             :workdirs (vec (or (:workdirs db) []))
             :thread-count (count (:threads db))}))))
