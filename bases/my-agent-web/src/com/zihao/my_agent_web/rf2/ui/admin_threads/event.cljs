(ns com.zihao.my-agent-web.rf2.ui.admin-threads.event
  "Administrator thread workspace loading.

   The rail is one page of that account's session summaries. The conversation is
   the live `:agent/session` resource with the account in the key, so rounds,
   tool calls, and later deltas arrive through the same surface an owner uses.
   Nothing here can write: session commands stay owner-scoped on the Server.

   Holding that resource is the product lifecycle's job, not this page's: every
   transition that changes which Thread is inspected ends by asking
   `connection/sync-id` to reconcile. The lifecycle also runs once the host
   config arrives, which is what lets a deep link work before authentication has
   finished."
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as model]))

(def activate-id ::activate)
(def list-loaded-id ::list-loaded)
(def failed-id ::failed)
(def deactivate-id ::deactivate)

(def ^:private list-fx-id ::list)

(defn- request-id [] (str (random-uuid)))

(rf/reg-fx
 list-fx-id
 (fn [_ {:keys [user-id request-id]}]
   ;; Replies dispatch through the frame that mounted the page, like the rest of
   ;; this app's promise-to-dispatch boundaries.
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/post-json! "/api/admin/threads" {:user-id user-id :archive "all"})
         (.then #(dispatch [list-loaded-id user-id request-id %]))
         (.catch #(dispatch [failed-id user-id request-id
                            (:http-status (chat-surface/error->data %))]))))))

(rf/reg-event
 activate-id
 (fn [{:keys [db]} [_ user-id thread-id return-to]]
   (let [state (get-in db model/state-path)]
     (if (and (= user-id (:session-user-id state)) (= :ready (:status state)) (seq (:threads state)))
       ;; Same account, already listed: reuse the rail and switch the Thread.
       {:db (assoc-in db model/state-path
                      (-> state
                          (assoc :return-to return-to)
                          (model/thread-selected (or thread-id (:active-thread-id state)))))
        :fx [[:dispatch [connection/sync-id]]]}
       (let [id (request-id)]
         {:db (assoc-in db model/state-path
                        (model/loading state user-id thread-id return-to id))
          :fx [[:dispatch [connection/sync-id]]
               [list-fx-id {:user-id user-id :request-id id}]]})))))

(rf/reg-event
 list-loaded-id
 (fn [{:keys [db]} [_ user-id id response]]
   (let [state (get-in db model/state-path)]
     (if (model/request-current? state user-id id)
       {:db (assoc-in db model/state-path
                      (model/list-loaded state response))
        :fx [[:dispatch [connection/sync-id]]]}
       {}))))

(rf/reg-event
 failed-id
 (fn [{:keys [db]} [_ user-id id http-status]]
   (let [state (get-in db model/state-path)]
     (if (model/request-current? state user-id id)
       {:db (assoc-in db model/state-path (model/failed state http-status))}
       {}))))

(rf/reg-event
 deactivate-id
 {:doc "Leaving the console drops the inspected account: full history is not retained. The reconciled Session resource is handed back by the lifecycle."}
 (fn [{:keys [db]} _]
   {:db (update db :ui dissoc :admin-thread-workspace)
    :fx [[:dispatch [connection/sync-id]]]}))
