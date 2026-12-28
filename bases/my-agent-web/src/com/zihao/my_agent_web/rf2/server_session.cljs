(ns com.zihao.my-agent-web.rf2.server-session
  (:require
   [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as workspace]
   [com.zihao.my-agent-web.rf2.ui.spaces.live :as spaces]
   [re-frame.core :as rf]))

(def session-changed-id ::session-changed)
(def session-id ::session)

(defn change-session [db session]
  (cond-> (assoc db :server-session session)
    (not= (get-in db [:server-session :user-id]) (:user-id session))
    (assoc-in workspace/workspace-path nil)))

(rf/reg-event
 session-changed-id
 (fn [{:keys [db]} [_ session]]
   {:db (-> db (change-session session) (assoc-in spaces/root nil))}))

(rf/reg-sub session-id (fn [db _] (:server-session db)))
