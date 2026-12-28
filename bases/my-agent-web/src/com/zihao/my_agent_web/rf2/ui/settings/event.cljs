(ns com.zihao.my-agent-web.rf2.ui.settings.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as model]))

(def update-preference-id ::update-preference)
(def update-succeeded-id ::update-succeeded)
(def update-failed-id ::update-failed)
(def load-id ::load)
(def loaded-id ::loaded)
(def load-failed-id ::load-failed)
(def load-fx-id ::load-preferences)
(def save-fx-id ::save-preferences)

(def knowledge-path (conj model/ui-path :knowledge))
(def load-knowledge-id ::load-knowledge)

(rf/reg-fx
 ::read-knowledge
 (fn [_ request-id]
   (let [dispatch (:dispatch (rf/capture-frame))]
     (-> (js/Promise.all #js [(chat-surface/get-json! "/api/models")
                              (chat-surface/get-json! "/api/graph/models")])
         (.then #(dispatch [::knowledge-loaded request-id
                            {:models (aget % 0) :slots (aget % 1)}]))
         (.catch #(dispatch [::knowledge-loaded request-id {:error true}]))))))

(rf/reg-event
 load-knowledge-id
 (fn [{:keys [db]} _]
   (when (and (= :authenticated (get-in db [:server-session :status]))
              (= route/knowledge-settings-section-id (:settings-section-id (route/route db)))
              (model/section-available? db route/knowledge-settings-section-id))
     (let [request-id (str (random-uuid))]
       {:db (assoc-in db knowledge-path {:request-id request-id})
        :fx [[::read-knowledge request-id]]}))))

(rf/reg-event
 ::knowledge-loaded
 (fn [{:keys [db]} [_ request-id result]]
   (when (= request-id (get-in db (conj knowledge-path :request-id)))
     {:db (update-in db knowledge-path merge result)})))

(rf/reg-fx
 load-fx-id
 (fn [_ _]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/api/preferences")
         (.then #(dispatch [loaded-id %]))
         (.catch #(dispatch [load-failed-id (chat-surface/error->data %)]))))))

(rf/reg-fx
 save-fx-id
 (fn [_ {:keys [request on-success on-failure]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/request! request)
         (.then (fn [result]
                  (if (:error result)
                    (dispatch (conj on-failure (:error result)))
                    (dispatch (conj on-success result)))))
         (.catch #(dispatch (conj on-failure (chat-surface/error->data %))))))))

(rf/reg-event
 load-id
 (fn [{:keys [db]} _]
   {:db (-> db
            (assoc-in (conj model/ui-path :loading?) true)
            (assoc-in (conj model/ui-path :error) nil))
    :fx [[load-fx-id nil]]}))

(rf/reg-event
 loaded-id
 (fn [{:keys [db]} [_ preferences]]
   {:db (-> db
            (assoc :account-preferences (model/preferences preferences))
            (assoc-in (conj model/ui-path :loading?) false))}))

(rf/reg-event
 load-failed-id
 (fn [{:keys [db]} [_ error]]
   {:db (-> db
            (assoc-in (conj model/ui-path :loading?) false)
            (assoc-in (conj model/ui-path :error) error))}))

(rf/reg-event
 update-preference-id
 {:doc "One edited account preference: optimistic, then saved, then rolled back on failure."}
 (fn [{:keys [db]} [_ key value]]
   (if-let [patch (model/preference-patch key value)]
     {:db (model/begin-update db {key value})
      :fx [[save-fx-id
            {:request (model/preference-request db patch)
             :on-success [update-succeeded-id]
             :on-failure [update-failed-id (:account-preferences db)]}]]}
     {:db db})))

(rf/reg-event
 update-succeeded-id
 (fn [{:keys [db]} _event]
   {:db (model/complete-update db)}))

(rf/reg-event
 update-failed-id
 (fn [{:keys [db]} [_ previous-value error]]
   {:db (model/fail-update db previous-value error)}))
