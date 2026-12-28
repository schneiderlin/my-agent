(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.model :as model]))

(def activate-id ::activate)
(def reload-id ::reload)
(def refresh-id ::refresh)
(def loaded-id ::loaded)
(def load-failed-id ::load-failed)

(def ^:private load-fx-id ::load)

(rf/reg-fx
 load-fx-id
 (fn [_ request-id]
   ;; Replies run outside any scope: carry the frame captured here.
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/api/graph")
         (.then #(dispatch [loaded-id request-id %]))
         (.catch #(dispatch
                   [load-failed-id request-id
                    {:message (:message (chat-surface/error->data %))}]))))))

;; Keep the sequence across account changes so a previous user's late reply
;; cannot match a new request after the graph and activity are cleared.
(defn- next-ticket [db] (inc (get db ::sequence 0)))

(defn- load-effect [{:keys [db]} _]
  (let [id (next-ticket db)]
    {:db (-> db (assoc ::sequence id)
             (update-in model/state-path
                        #(assoc (if (= :ready (:status %)) % (model/loading %))
                                :request-id id :observed-revision nil)))
     :fx [[load-fx-id id]]}))

(rf/reg-event activate-id load-effect)
(rf/reg-event reload-id load-effect)
(rf/reg-event refresh-id load-effect)

(rf/reg-event
 loaded-id
 (fn [{:keys [db]} [_ id snapshot]]
   (let [graph (get-in db model/state-path)]
     (when (= id (:request-id graph))
       (let [loaded (model/loaded graph snapshot)]
         (cond-> {:db (assoc-in db model/state-path loaded)}
           (and (contains? (:owners (get-in db model/sync-path)) :graph)
                (model/should-refresh-snapshot? loaded (:observed-revision graph)))
           (assoc :fx [[:dispatch [refresh-id]]])))))))

(rf/reg-event
 load-failed-id
 (fn [{:keys [db]} [_ id error]]
   (when (= id (:request-id (get-in db model/state-path)))
     {:db (update-in db model/state-path model/load-failed error)})))

;; A visible graph and any Threads following a submitted run share one poll.
;; The ticket invalidates delayed ticks and replies after release or a command.
(defn- request-status [db]
  (let [ticket (next-ticket db)]
    {:db (-> db (assoc ::sequence ticket) (assoc-in (conj model/sync-path :ticket) ticket))
     :fx [[::read-status ticket]]}))

(rf/reg-fx ::read-status
  (fn [_ ticket]
    (let [{:keys [dispatch]} (rf/capture-frame)]
      (-> (chat-surface/get-json! "/api/graph/status")
          (.then #(dispatch [::received ticket % nil]))
          (.catch #(dispatch [::received ticket nil (:message (chat-surface/error->data %))]))))))

(rf/reg-event ::observe
  (fn [{:keys [db]} [_ owner visible?]]
    (let [sync (get-in db model/sync-path)
          owners ((if visible? conj disj) (or (:owners sync) #{}) owner)
          db (assoc-in db (conj model/sync-path :owners) owners)]
      (cond-> (cond
                (empty? owners) {:db (update-in db model/sync-path dissoc :ticket)}
                visible? (request-status db)
                :else {:db db})
        (and visible? (= owner :graph) (not= :mobile (get-in db [:ui :layout-mode])))
        (update :fx (fnil conj []) [:dispatch [refresh-id]])))))

(rf/reg-event ::poll
  (fn [{:keys [db]} [_ ticket]]
    (when (= ticket (:ticket (get-in db model/sync-path)))
      (request-status db))))

(rf/reg-event ::received
  (fn [{:keys [db]} [_ ticket {rows :extractions revision :graph-revision} error]]
    (let [{:keys [owners] :as sync} (get-in db model/sync-path)
          graph (get-in db model/state-path)
          visible? (contains? owners :graph)
          delay-ms (model/poll-delay owners (or rows (:extractions (get-in db model/activity-path))))]
      (when (= ticket (:ticket sync))
        {:db (cond-> (assoc-in db (conj model/activity-path :error)
                               (when-not rows (or error "Invalid extraction status")))
               (not delay-ms) (update-in model/sync-path dissoc :ticket)
               rows (assoc-in (conj model/activity-path :extractions) rows)
               (and visible? revision (:request-id graph))
               (assoc-in (conj model/state-path :observed-revision) revision))
         :fx (cond-> []
               delay-ms (conj [:dispatch-later {:ms delay-ms :event [::poll ticket]}])
               (and visible? (model/should-refresh-snapshot? graph revision))
               (conj [:dispatch [refresh-id]]))}))))

(rf/reg-event ::submitted
  (fn [{:keys [db]} [_ run]]
    (let [owners (:owners (get-in db model/sync-path))]
      (when (or (contains? owners :graph) (contains? owners (get-in run [:source :id])))
        (request-status
         (update-in db (conj model/activity-path :extractions)
                    #(into [run] (remove (fn [row] (= (:id run) (:id row)))) %)))))))

(rf/reg-event ::command
  (fn [{:keys [db]} [_ action id]]
    (let [ticket (next-ticket db)]
      {:db (-> db (assoc ::sequence ticket)
               (assoc-in (conj model/sync-path :command) ticket)
               (assoc-in (conj model/activity-path :command-error) nil))
       :fx [[::send [ticket action id]]]})))

(rf/reg-fx ::send
  (fn [_ [ticket action id]]
    (let [{:keys [dispatch]} (rf/capture-frame)]
      (-> (case action
            :cancel (chat-surface/post-json! "/api/graph/abort" {"source-id" id})
            :retry (chat-surface/post-json! "/api/graph/retry" {"history-id" id}))
          (.then #(dispatch [::command-result ticket nil]))
          (.catch #(dispatch [::command-result ticket (:message (chat-surface/error->data %))]))))))

(rf/reg-event ::command-result
  (fn [{:keys [db]} [_ ticket error]]
    (let [sync (get-in db model/sync-path)]
      (when (= ticket (:command sync))
        (let [db (-> db (update-in model/sync-path dissoc :command)
                     (assoc-in (conj model/activity-path :command-error) error))]
          (if (seq (:owners sync)) (request-status db) {:db db}))))))
