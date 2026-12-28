(ns com.zihao.my-agent-web.rf2.ui.admin-thread-index.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.model :as model]))

(def activate-id ::activate)
(def loaded-id ::loaded)
(def failed-id ::failed)
(def ^:private load-fx-id ::load)

(defn- request-id [] (str (random-uuid)))

(rf/reg-fx
 load-fx-id
 (fn [_ {:keys [payload request-id]}]
   ;; Replies dispatch through the frame that mounted the page; a global dispatch
   ;; lands in another frame and the query never leaves its loading state.
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/post-json! "/api/admin/threads" payload)
         (.then #(dispatch [loaded-id request-id %]))
         (.catch #(dispatch [failed-id request-id (:http-status (chat-surface/error->data %))]))))))

(rf/reg-event
 activate-id
 (fn [{:keys [db]} [_ query]]
   (let [id (request-id)
         state (model/loading query id)]
     {:db (assoc-in db model/state-path state)
      :fx [[load-fx-id {:request-id id
                        :payload (model/request-payload (:filters state) (:cursor state))}]]})))

(rf/reg-event
 loaded-id
 (fn [{:keys [db]} [_ id response]]
   (let [state (get-in db model/state-path)]
     (if (model/request-current? state id)
       {:db (assoc-in db model/state-path (model/loaded state response))}
       {}))))

(rf/reg-event
 failed-id
 (fn [{:keys [db]} [_ id http-status]]
   (let [state (get-in db model/state-path)]
     (if (model/request-current? state id)
       {:db (assoc-in db model/state-path (model/failed state http-status))}
       {}))))
