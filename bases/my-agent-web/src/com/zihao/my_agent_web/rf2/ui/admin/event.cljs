(ns com.zihao.my-agent-web.rf2.ui.admin.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.admin.model :as model]))

(def activate-id ::activate)
(def reload-id ::reload)
(def loaded-id ::loaded)
(def load-failed-id ::load-failed)
(def account-created-id ::account-created)
(def account-changed-id ::account-changed)
(def provider-changed-id ::provider-changed)

(def ^:private load-fx-id ::load)

(rf/reg-fx
 load-fx-id
 (fn [_ request-id]
   ;; The reply runs outside any scope, so it dispatches through the frame that
   ;; mounted the page. A global dispatch would update a different frame's
   ;; app-db and leave this page on its loading state.
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/api/admin/accounts")
         (.then #(dispatch [loaded-id request-id %]))
         (.catch #(dispatch [load-failed-id request-id (:http-status (chat-surface/error->data %))]))))))

(defn- load-effect
  [db]
  (let [request-id (random-uuid)]
    {:db (update-in db model/state-path model/loading request-id)
     :fx [[load-fx-id request-id]]}))

(defn- apply-mutation
  [db transition & args]
  (let [db (apply update-in db model/state-path transition args)]
    ;; A read started before the mutation was confirmed may contain older values.
    (if (get-in db (conj model/state-path :request-id))
      (load-effect db)
      {:db db})))

(rf/reg-event
 activate-id
 (fn [{:keys [db]} _]
   (load-effect db)))

(rf/reg-event
 reload-id
 (fn [{:keys [db]} _]
   (load-effect db)))

(rf/reg-event
 loaded-id
 (fn [{:keys [db]} [_ request-id accounts]]
   {:db (update-in db model/state-path model/loaded request-id accounts)}))

(rf/reg-event
 load-failed-id
 (fn [{:keys [db]} [_ request-id http-status]]
   {:db (update-in db model/state-path model/load-failed request-id http-status)}))

(rf/reg-event
 account-created-id
 (fn [{:keys [db]} [_ account]]
   (apply-mutation db model/add-account account)))

(rf/reg-event
 account-changed-id
 (fn [{:keys [db]} [_ patch]]
   (apply-mutation db model/patch-account patch)))

(rf/reg-event
 provider-changed-id
 (fn [{:keys [db]} [_ user-id status]]
   (apply-mutation db model/replace-provider-status user-id status)))
