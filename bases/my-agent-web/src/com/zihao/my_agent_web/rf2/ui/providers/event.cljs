(ns com.zihao.my-agent-web.rf2.ui.providers.event
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.native-host.diagnostics :as diagnostics]
   [com.zihao.my-agent-web.rf2.ui.providers.custom-model :as custom]
   [com.zihao.my-agent-web.rf2.ui.providers.http :as http]
   [com.zihao.my-agent-web.rf2.ui.providers.model :as model]))

(def activate-id ::activate)
(def loaded-id ::loaded)
(def load-failed-id ::load-failed)
(def select-provider-id ::select-provider)
(def add-provider-id ::add-provider)
(def edit-provider-id ::edit-provider)
(def save-provider-id ::save-provider)
(def provider-saved-id ::provider-saved)
(def provider-save-failed-id ::provider-save-failed)
(def cancel-provider-id ::cancel-provider)
(def edit-model-id ::edit-model)
(def assoc-model-draft-id ::assoc-model-draft)
(def save-model-id ::save-model)
(def model-saved-id ::model-saved)
(def model-save-failed-id ::model-save-failed)
(def cancel-model-id ::cancel-model)
(def delete-provider-id ::delete-provider)
(def provider-deleted-id ::provider-deleted)
(def delete-model-id ::delete-model)
(def model-deleted-id ::model-deleted)
(def delete-failed-id ::delete-failed)
(def edit-provider-key-id ::edit-provider-key)
(def save-provider-key-id ::save-provider-key)
(def provider-key-saved-id ::provider-key-saved)
(def provider-key-save-failed-id ::provider-key-save-failed)
(def cancel-provider-key-id ::cancel-provider-key)

(def ^:private load-fx-id ::load)
(def ^:private post-fx-id ::post)
(def ^:private report-fx-id ::report)
(def ^:private clear-secret-fx-id ::clear-secret)
(def ^:private custom-provider-secret-id ::custom-provider-api-key)
(defonce ^:private secrets* (atom {}))

(defn cache-provider-secret!
  [value]
  (if (str/blank? value)
    (swap! secrets* dissoc custom-provider-secret-id)
    (swap! secrets* assoc custom-provider-secret-id value)))

(defn- builtin-secret-id
  [provider-id]
  [::builtin-api-key provider-id])

(defn cache-builtin-secret!
  [provider-id value]
  (let [secret-id (builtin-secret-id provider-id)]
    (if (str/blank? value)
      (swap! secrets* dissoc secret-id)
      (swap! secrets* assoc secret-id value))))

(defn- clear-secret!
  [secret-id]
  (swap! secrets* dissoc secret-id))

(defn- update-state
  [db f & args]
  (model/assoc-state db (apply f (model/state db) args)))

(rf/reg-fx
 clear-secret-fx-id
 (fn [_ secret-id]
   (clear-secret! secret-id)))

(rf/reg-fx
 report-fx-id
 (fn [_ [event-name payload]]
   (diagnostics/report! event-name payload)))

(rf/reg-fx
 load-fx-id
 (fn [_ missionary?]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (http/load! missionary?)
         (.then #(dispatch [loaded-id %]))
         (.catch #(dispatch [load-failed-id (:http-status (chat-surface/error->data %))]))))))

(rf/reg-fx
 post-fx-id
 (fn [_ {:keys [missionary? path payload secret-id secret-field on-success on-failure report-provider]}]
   (let [{:keys [dispatch]} (rf/capture-frame)
         secret (get @secrets* secret-id)
         payload (cond-> payload
                   (and secret-field secret) (assoc secret-field secret))]
     (when report-provider
       (diagnostics/report! "provider-key-save-started" {:provider report-provider}))
     (-> (http/save! missionary? path payload)
         (.then (fn [result]
                  (when (and secret-id (not= secret-id custom-provider-secret-id))
                    (clear-secret! secret-id))
                  (when report-provider
                    (diagnostics/report! "provider-key-save-response"
                                         {:provider report-provider :outcome "success"}))
                  (dispatch (conj on-success result))))
         (.catch (fn [error]
                   (when report-provider
                     (diagnostics/report! "provider-key-save-failed"
                                          {:provider report-provider
                                           :outcome "failed"
                                           :error-name (or (.-name error) "Unknown")}))
                   (dispatch (conj on-failure (:http-status (chat-surface/error->data error))))))))))

(rf/reg-event
 activate-id
 (fn [{:keys [db]} _]
   (let [missionary? (= :missionary (chat-surface/host-kind db))]
     {:db (cond-> (update-state db model/loading)
            missionary? (assoc-in (conj model/state-path :model-status :missionary?) true))
      :fx [[load-fx-id missionary?]]})))

(rf/reg-event
 loaded-id
 (fn [{:keys [db]} [_ model-status]]
   (cond-> {:db (update-state db model/loaded model-status)}
     (get-in model-status [:chatgpt :pending])
     (assoc :fx [[:dispatch [::subscription {:op "status"}]]]))))

(rf/reg-fx
 ::subscription-request
 (fn [_ [ticket command]]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (if (= "status" (:op command))
           (-> (chat-surface/get-json! "/api/providers") (.then #(get % :chatgpt)))
           (chat-surface/post-json! "/api/providers/chatgpt" command))
         (.then #(dispatch [::subscription-result ticket %]))
         (.catch #(dispatch [::subscription-result ticket nil]))))))

(rf/reg-event
 ::subscription
 (fn [{:keys [db]} [_ command]]
   (when (get-in db (conj model/state-path :model-status :chatgpt))
     (let [ticket (random-uuid)]
       {:db (update-state db assoc :subscription-ticket ticket :subscription-op (:op command))
        :fx [[::subscription-request [ticket command]]]}))))

(rf/reg-event
 ::poll-subscription
 (fn [{:keys [db]} [_ ticket]]
   (when (= ticket (:subscription-ticket (model/state db)))
     {:fx [[::subscription-request [ticket {:op "status"}]]]})))

(rf/reg-event
 ::subscription-result
 (fn [{:keys [db]} [_ ticket result]]
   (let [{:keys [subscription-ticket model-status] :as state} (model/state db)
         prior (:chatgpt model-status)]
     (when (and prior (= ticket subscription-ticket))
       (let [result (or result (assoc prior :pending false :error "network"))
             before (set (map :id (:accounts prior)))
             added (some #(when-not (before (:id %)) (:id %)) (:accounts result))
             state (cond-> (assoc-in state [:model-status :chatgpt] result)
                     added (model/select-provider (str "chatgpt-plan:" added))
                     (not (:pending result)) (dissoc :subscription-ticket :subscription-op))]
         {:db (cond-> (model/assoc-state db state)
                (not (:pending result)) (assoc :plan-accounts (mapv #(select-keys % [:id :label :email]) (:accounts result)))
                (not (:pending result))
                (update :models #(into (filterv (fn [m] (not= "chatgpt-plan" (some-> m :provider-source name))) %)
                                       (mapcat :models (:accounts result)))))
          :fx (when (:pending result)
                [[:dispatch-later {:ms 900 :event [::poll-subscription ticket]}]])})))))

(rf/reg-event
 load-failed-id
 (fn [{:keys [db]} _]
   {:db (update-state db model/load-failed)}))

(rf/reg-event
 select-provider-id
 (fn [{:keys [db]} [_ provider-id]]
   {:db (update-state db model/select-provider provider-id)}))

(rf/reg-event
 add-provider-id
 (fn [{:keys [db]} _]
   {:db (update-state db model/add-custom-provider
                      (str "custom-draft-" (random-uuid)))
    :fx [[clear-secret-fx-id custom-provider-secret-id]]}))

(rf/reg-event
 edit-provider-id
 (fn [{:keys [db]} [_ provider]]
   {:db (update-state db model/edit-provider provider)
    :fx [[clear-secret-fx-id custom-provider-secret-id]]}))

(rf/reg-event
 save-provider-id
 (fn [{:keys [db]} [_ draft]]
   (let [providers-state (model/state db)
         {:keys [provider-id pending?]} (:provider-editor providers-state)]
     (if (and provider-id (not pending?) (custom/provider-valid? draft))
       (let [save-id (random-uuid)]
         {:db (model/assoc-state db (model/provider-save-started providers-state save-id))
          :fx [[post-fx-id {:missionary? (= :missionary (chat-surface/host-kind db))
                            :path "/api/models/custom-provider"
                            :payload (custom/provider-payload draft)
                            :secret-id custom-provider-secret-id
                            :secret-field :api-key
                            :on-success [provider-saved-id provider-id save-id]
                            :on-failure [provider-save-failed-id save-id]}]]})
       {}))))

(rf/reg-event
 provider-saved-id
 (fn [{:keys [db]} [_ provider-id save-id saved]]
   (cond-> {:db (update-state db model/provider-saved provider-id save-id saved)}
     (model/owns-provider-save? (model/state db) save-id)
     (assoc :fx [[clear-secret-fx-id custom-provider-secret-id]]))))

(rf/reg-event
 provider-save-failed-id
 (fn [{:keys [db]} [_ save-id _http-status]]
   {:db (update-state db model/provider-save-failed save-id)}))

(rf/reg-event
 cancel-provider-id
 (fn [{:keys [db]} _]
   {:db (update-state db model/cancel-provider-edit)
    :fx [[clear-secret-fx-id custom-provider-secret-id]]}))

(rf/reg-event
 edit-model-id
 (fn [{:keys [db]} [_ provider model-value]]
   {:db (update-state db model/edit-model provider model-value)}))

(rf/reg-event
 assoc-model-draft-id
 (fn [{:keys [db]} [_ field value]]
   {:db (update-state db model/assoc-model-draft field value)}))

(rf/reg-event
 save-model-id
 (fn [{:keys [db]} [_ input]]
   (let [providers-state (model/state db)
         draft (model/model-save-draft providers-state input)
         missionary? (= :missionary (chat-surface/host-kind db))]
     (if (and draft ((if missionary? custom/missionary-model-valid? custom/model-valid?) draft)
              (not (get-in providers-state [:model-editor :pending?])))
       {:db (model/assoc-state db (model/model-save-started providers-state))
        :fx [[post-fx-id {:missionary? missionary?
                          :path "/api/models/custom-model"
                          ;; The model payload carries its id, which also
                          ;; decides the request verb for an existing model.
                          :payload ((if missionary?
                                      custom/missionary-model-payload
                                      custom/model-payload)
                                    draft)
                          :on-success [model-saved-id]
                          :on-failure [model-save-failed-id]}]]}
       {}))))

(rf/reg-event
 model-saved-id
 (fn [{:keys [db]} [_ saved]]
   {:db (update-state db model/model-saved saved)}))

(rf/reg-event
 model-save-failed-id
 (fn [{:keys [db]} _]
   {:db (update-state db model/model-save-failed)}))

(rf/reg-event
 cancel-model-id
 (fn [{:keys [db]} _]
   {:db (update-state db model/cancel-model-edit)}))

(rf/reg-event
 delete-provider-id
 (fn [{:keys [db]} [_ provider-id]]
   (let [providers-state (model/state db)]
     (if (= provider-id (:confirm-provider providers-state))
       {:db (model/assoc-state db (model/delete-started providers-state))
        :fx [[post-fx-id {:missionary? (= :missionary (chat-surface/host-kind db))
                          :path "/api/models/custom-provider/delete"
                          :payload {:provider-id provider-id}
                          :on-success [provider-deleted-id provider-id]
                          :on-failure [delete-failed-id]}]]}
       {:db (model/assoc-state db
                              (model/confirm-provider-delete providers-state provider-id))}))))

(rf/reg-event
 provider-deleted-id
 (fn [{:keys [db]} [_ provider-id _result]]
   {:db (update-state db model/provider-deleted provider-id)}))

(rf/reg-event
 delete-model-id
 (fn [{:keys [db]} [_ provider-id model-id]]
   (let [providers-state (model/state db)]
     (if (= model-id (:confirm-model providers-state))
       {:db (model/assoc-state db (model/delete-started providers-state))
        :fx [[post-fx-id {:missionary? (= :missionary (chat-surface/host-kind db))
                          :path "/api/models/custom-model/delete"
                          :payload {:provider-id provider-id :model-id model-id}
                          :on-success [model-deleted-id provider-id model-id]
                          :on-failure [delete-failed-id]}]]}
       {:db (model/assoc-state db
                              (model/confirm-model-delete providers-state model-id))}))))

(rf/reg-event
 model-deleted-id
 (fn [{:keys [db]} [_ provider-id model-id _result]]
   {:db (update-state db model/model-deleted provider-id model-id)}))

(rf/reg-event
 delete-failed-id
 (fn [{:keys [db]} _]
   {:db (update-state db model/delete-failed)}))

(rf/reg-event
 edit-provider-key-id
 (fn [{:keys [db]} [_ provider-id]]
   {:db (update-state db model/edit-provider-key provider-id)
    :fx [[clear-secret-fx-id (builtin-secret-id provider-id)]]}))

(rf/reg-event
 save-provider-key-id
 (fn [{:keys [db]} [_ provider-id remove?]]
   (let [providers-state (model/state db)
         editor (get-in providers-state [:key-editors provider-id])
         missionary? (= :missionary (chat-surface/host-kind db))
         status (some #(when (= provider-id (:provider %)) %)
                      (get-in providers-state [:model-status :providers]))]
     (if (not (:pending? editor))
       {:db (model/assoc-state db
                              (model/provider-key-save-started providers-state provider-id))
        :fx [[post-fx-id {:missionary? missionary?
                          :path "/api/models/api-key"
                          :payload (cond-> {:provider provider-id}
                                     missionary? (assoc :catalog-id (:catalog-id status))
                                     remove? (assoc :api-key nil))
                          :secret-id (builtin-secret-id provider-id)
                          :secret-field (when-not remove? :api-key)
                          :report-provider provider-id
                          :on-success [provider-key-saved-id provider-id]
                          :on-failure [provider-key-save-failed-id provider-id]}]]}
       {}))))

(rf/reg-event
 provider-key-saved-id
 (fn [{:keys [db]} [_ provider-id status]]
   {:db (update-state db model/provider-key-saved provider-id status)
    :fx [[report-fx-id
          ["provider-key-save-applied"
           {:provider provider-id :outcome "success"}]]]}))

(rf/reg-event
 provider-key-save-failed-id
 (fn [{:keys [db]} [_ provider-id _http-status]]
   {:db (update-state db model/provider-key-save-failed provider-id)}))

(rf/reg-event
 cancel-provider-key-id
 (fn [{:keys [db]} [_ provider-id]]
   {:db (update-state db model/cancel-provider-key provider-id)
    :fx [[clear-secret-fx-id (builtin-secret-id provider-id)]]}))
