(ns com.zihao.my-agent-web.rf2.ui.thread-attention.event
  "Host events that maintain the Thread read position.

   The read position is browser presentation state
   (`docs/decisions/my-agent-feedback-notifications.md`): it never becomes a
   Server record, so it is persisted per account in this browser instead of
   being written through the session API."
  (:require
   [com.zihao.my-agent-web.rf2.ui.thread-attention.model :as model]
   [com.zihao.my-agent-web.rf2.ui.thread-attention.paths :as paths]
   [re-frame.core :as rf]))

(def load-id ::load)
(def sync-id ::sync)
(def set-hidden-id ::set-hidden)
(def persist-fx-id ::persist)

(defn- account-id
  [db]
  (get-in db [:server-session :user-id]))

(defn- read-stored
  [user-id]
  (try
    (when-let [raw (and user-id (.getItem js/localStorage (paths/storage-key user-id)))]
      (js->clj (js/JSON.parse raw)))
    (catch :default _ nil)))

(rf/reg-fx
 persist-fx-id
 {:doc "Internal: persist one account's Thread read position in this browser."}
 (fn [_ {:keys [user-id seen-at]}]
   (when user-id
     (try
       (.setItem js/localStorage (paths/storage-key user-id)
                 (js/JSON.stringify (clj->js (or seen-at {}))))
       (catch :default _)))))

(defn- sync-and-persist
  "Fold the read position and persist it only when the fold changed something, so
   a visibility change that reads nothing does not write storage."
  [db]
  (let [before (get-in db paths/attention-path)
        next-db (model/sync-state db)
        after (get-in next-db paths/attention-path)]
    (cond-> {:db next-db}
      (not= before after)
      (assoc :fx [[persist-fx-id {:user-id (account-id next-db)
                                  :seen-at (:seen-at after)}]]))))

(rf/reg-event
 load-id
 {:doc "Shell start: restore this browser's read position for the signed-in account. The fold that turns it into markers runs when the index arrives, because that is the first moment there is anything to take a sight of."}
 (fn [{:keys [db]} _]
   (sync-and-persist (model/restore db (read-stored (account-id db))))))

(rf/reg-event
 sync-id
 {:doc "Re-fold the read position from the current index rows, active Thread, and page visibility. Runs on every index change, so a Thread is stamped the moment it appears instead of at the reader's next click."}
 (fn [{:keys [db]} _]
   (sync-and-persist db)))

(rf/reg-event
 set-hidden-id
 {:doc "Page visibility changed. A hidden page reads nothing, and a visible one resumes: the fold after the change is what advances the open Thread over whatever arrived while it was hidden."}
 (fn [{:keys [db]} [_ hidden?]]
   (sync-and-persist (assoc-in db paths/hidden-path (boolean hidden?)))))
