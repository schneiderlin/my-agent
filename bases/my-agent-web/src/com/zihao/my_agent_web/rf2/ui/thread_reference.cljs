(ns com.zihao.my-agent-web.rf2.ui.thread-reference
  "A Thread named somewhere other than the Thread list: the sender chip on a
   message that came from another Thread, and the tool row that spawned one.

   Clicking one is navigation with a target: switch to that Thread, and — when
   the reference knows where in that Thread it came from — land on that row. The
   landing is one-shot state in app-db, consumed by the conversation that serves
   it, so no later render drags the reader back to an old position."
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-session-state.interface.thread-location :as location]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [re-frame.core :as rf]))

(def anchor-path
  "The one-shot landing a reference asked for: `{:thread-id id :row-id address}`
   while pending, absent otherwise."
  connection/anchor-path)

(def pending-anchor-id ::pending-anchor)
(def jump-to-message-id ::jump-to-message)
(def open-by-handle-id ::open-by-handle)
(def open-by-id ::open-by-id)
(def consume-anchor-id ::consume-anchor)

(rf/reg-event
 jump-to-message-id
 (fn [{:keys [db]} [_ id row-id]]
   (when (= id (:active-thread-id db))
     {:db (assoc-in db anchor-path (location/location id row-id))
      :fx (when (connection/windowed-chat? db)
            [[:dispatch [chat/session-window-id (chat/chat-key id) (chat/chat-window row-id)]]])})))

(defn- open-thread [db id anchor new-tab?]
  {:db (if anchor
         (assoc-in db anchor-path anchor)
         (update db :ui dissoc :pending-thread-anchor))
   :fx (cond-> [[:dispatch (cond-> [connection/select-id id] new-tab? (conj {:new-tab? true}))]]
         (and anchor (= id (:active-thread-id db)) (connection/windowed-chat? db))
         (conj [:dispatch [chat/session-window-id (chat/chat-key id) (chat/chat-window (:row-id anchor))]]))})

(rf/reg-event
 open-by-id
 (fn [{:keys [db]} [_ {:keys [thread-id row-id new-tab? prefer-group?]}]]
   (when (contains? (:sessions (session/data db session/index-key)) thread-id)
     (let [anchor (some-> (location/location thread-id row-id)
                          (cond-> prefer-group? (assoc :prefer-group? true)))]
       (open-thread db thread-id anchor new-tab?)))))

(rf/reg-event
 open-by-handle-id
 {:doc "Open the Thread a reference names, and remember the row to land on."}
 (fn [{:keys [db]} [_ {:keys [thread anchor-row-id new-tab?]}]]
   (when-let [id (session/thread-id-by-handle db thread)]
     (open-thread db id (location/location id anchor-row-id) new-tab?))))

(rf/reg-event
 consume-anchor-id
 {:doc "The reader landed on the anchored row; forget it."}
 (fn [{:keys [db]} _event]
   {:db (update db :ui dissoc :pending-thread-anchor)}))

(rf/reg-sub
 pending-anchor-id
 (fn [db _query]
   (get-in db anchor-path)))
