(ns com.zihao.my-agent-web.rf2.ui.details.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.ui.details.model :as model]
   [com.zihao.my-agent-web.rf2.ui.details.paths :as paths]
   [com.zihao.my-agent-web.rf2.ui.thread-list.event :as threads]
   [re-frame.core :as rf]))

(def toggle-section-requested-id :details/toggle-section-requested)

(rf/reg-event toggle-section-requested-id
  (fn [{:keys [db]} [_ section-id]]
    {:db (model/toggle-section db section-id)}))

(rf/reg-event ::edit-model
  (fn [{:keys [db]} _]
    (when (model/model-editor db)
      {:db (-> db
               (assoc :models-loading? true :models-error nil)
               (assoc-in paths/editor-path {:thread-id (model/active-thread-id db)}))
       :fx [[threads/load-models-fx-id nil]]})))

(rf/reg-event ::select-model
  (fn [{:keys [db]} [_ model-id effort]]
    {:db (assoc-in db paths/editor-path {:thread-id (model/active-thread-id db)
                                        :model-id model-id :effort effort})}))

(rf/reg-event ::cancel-model
  (fn [{:keys [db]} _]
    {:db (assoc-in db paths/editor-path nil)}))

(rf/reg-event ::save-model
  (fn [{:keys [db]} _]
    (when-let [request (model/model-request db)]
      (let [token (random-uuid)]
        {:db (update-in db paths/editor-path assoc :pending? true :token token :failed? false)
         :fx [[:dispatch [chat/execute-id
                          {:intent {:source :details :action "details/save-model" :op "session/model"
                                    :thread-id (model/active-thread-id db) :request request}
                           :on-success [::model-response token]
                           :on-failure [::model-response token]}]]]}))))

(rf/reg-event ::model-response
  (fn [{:keys [db]} [_ token {:keys [result intent]}]]
    ;; The index receives a row patch. Chat metadata needs a new snapshot,
    ;; even for an effort-only update or after switching to another editor.
    (cond-> {}
      (:ok result)
      (assoc :fx [[:dispatch [connection/refresh-session-id (:thread-id intent)]]])
      (= token (:token (get-in db paths/editor-path)))
      (assoc :db (if (:ok result)
                   (assoc-in db paths/editor-path nil)
                   (update-in db paths/editor-path assoc :pending? false :failed? true))))))
