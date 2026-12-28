(ns com.zihao.my-agent-web.rf2.ui.mobile.event
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.route-event :as-alias routes]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.ui.spaces.source :as spaces]
   [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as workspace]
   [com.zihao.my-agent-web.rf2.ui.mobile.model :as model]))

(def set-layout-mode-id ::set-layout-mode)
(def open-thread-requested-id ::open-thread-requested)
(def back-to-threads-id ::back-to-threads)
(def open-details-id ::open-details)
(def close-details-id ::close-details)

(rf/reg-event
 set-layout-mode-id
 (fn [{:keys [db]} [_ layout-mode]]
   {:db (workspace/initialize (model/set-layout-mode db layout-mode))
    :fx [[:dispatch [connection/sync-id]]]}))

(rf/reg-event
 open-thread-requested-id
 (fn [_ [_ thread-id]]
   {:fx [[:dispatch [connection/select-id thread-id]]]}))

(rf/reg-event
 back-to-threads-id
 (fn [{:keys [db]} _event]
   {:db (model/back-to-thread-list db)
    :fx [[:dispatch (if (spaces/route-query db) [::routes/navigate "/"] [connection/sync-id])]]}))

(rf/reg-event
 open-details-id
 (fn [{:keys [db]} _event]
   {:db (model/open-details db)}))

(rf/reg-event
 close-details-id
 (fn [{:keys [db]} _event]
   {:db (model/close-details db)}))
