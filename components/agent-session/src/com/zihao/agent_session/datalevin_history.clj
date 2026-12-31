(ns com.zihao.agent-session.datalevin-history
  (:require [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-session.tool-result :as tool]
            [datalevin.core :as d]))

(defn children [db attr parent]
  (when parent (map #(d/entity db (:e %)) (d/datoms db :ave attr parent))))

(defn- input [m]
  (into {} (remove (comp nil? val))
        {:text (:message/content m) :images (:message/attachments m) :time (:message/created-at m)
         :attachments (:message/files m) :source (:message/source-details m) :annotations (:message/annotations m)}))

(defn- read-round [db r answers turn]
  (let [n (:round/number r)
        calls (sort-by :call/ordinal (children db :call/round (:db/id r)))
        outputs (into {} (for [call calls
                               :let [result (d/entity db [:result/call (:db/id call)])] :when result]
                           [(:call/id call) (tool/normalize (:result/output result))]))
        state (:round/model-state r)
        record (cond-> (assoc state :status (:round/status r))
                 (:round/started-at r) (assoc :started-at (:round/started-at r))
                 (:round/ended-at r) (assoc :ended-at (:round/ended-at r))
                 (:round/error r) (assoc :error (:round/error r))
                 (:result state) (update :result assoc :text (get answers (:db/id r) "")
                                         :tool-calls (mapv #(assoc (:call/request %) :id (:call/id %) :name (:call/name %)) calls)))
        cancelled (:turn/cancellation turn)]
    [n (store/round-view record outputs (when (= n (:round-id cancelled)) (:unresolved-tools cancelled))
                         (:turn/status turn)) outputs]))

(defn- read-turn [db t cut selection]
  (let [number (:turn/number t)
        boundary? (= number (:turn-id cut))
        rounds (filter #(and (or (not boundary?) (> (:round/number %) (:round-id cut)))
                             (or (nil? (:round selection)) (= (:round selection) (:round/number %))))
                       (children db :round/turn (:db/id t)))]
    (when (or (not boundary?) (seq rounds))
      (let [ms (sort-by :message/position (children db :message/turn (:db/id t)))
            answers (into {} (for [m ms :when (:message/round m)]
                               [(:db/id (:message/round m)) (:message/content m)]))
            rs (mapv #(read-round db % answers t) rounds)
            views (into (sorted-map) (map (fn [[n view]] [n view])) rs)
            external (into {} (for [m ms :when (:message/external-id m)]
                                [(:message/external-id m) (assoc (:message/source-details m) :text
                                                                (or (:message/content m) (:message/internal-content m)))]))
            node (cond-> (assoc (:turn/execution-state t) :status (:turn/status t) :rounds views
                                :user-messages (mapv input (filter #(and (= :user (:message/role %))
                                                                        (not (:message/external-id %))) ms)))
                   (:turn/started-at t) (assoc :started-at (:turn/started-at t))
                   (seq external) (assoc :external-items external)
                   (:turn/ended-at t) (assoc :ended-at (:turn/ended-at t))
                   (:turn/cancellation t) (assoc :cancellation (:turn/cancellation t))
                   (and (= :completed (:turn/status t)) (seq views) (not (contains? (:turn/execution-state t) :answer)))
                   (assoc :answer (get-in (val (last views)) [:result :text])))]
        [number node (into {} (for [[r _ outputs] rs :when (seq outputs)] [r outputs]))]))))

(defn execution-user [db thread]
  (if (= :conversation (:thread/kind thread))
    (let [generation (inbox/subscription-generation db thread) control (:thread/control thread)]
      (when (and generation (or (not (:active? control)) (= generation (:writer-generation control))))
        (str "space:" (:user/id (:bot/owner (:thread/bot thread))))))
    (when (:user/active? (:thread/owner thread)) (:user/id (:thread/owner thread)))))

(defn admitted-user [db thread]
  (when (or (not= :sandbox (:thread/kind thread)) (inbox/sandbox-admitted? db thread))
    (execution-user db thread)))

(defn initialized? [thread]
  (and (= :ready (:thread/creation thread))
       (#{:native :dsh :agy} (:thread/provider thread))
       (:thread/metadata thread) (:thread/control thread)))

(defn load-history [conn id model? selection]
  (d/with-transaction [tx conn]
    (let [db @tx thread (d/entity db [:thread/id id]) eid (:db/id thread)]
      (when (and (initialized? thread) (or (not model?) (admitted-user db thread)))
        (let [control (cond-> (:thread/control thread)
                        (= :conversation (:thread/kind thread))
                        (assoc :writer-generation (inbox/subscription-generation db thread)))
              latest (when-let [n (:compaction-sequence control)]
                       (:compaction/record (d/entity db [:compaction/key [eid n]])))
              cut (when model? (:cut latest))
              turns (if-let [t (:turn selection)]
                      (keep identity [(d/entity db [:turn/key [eid t]])])
                      (children db :turn/thread eid))
              data (keep #(when (or (not cut) (>= (:turn/number %) (:turn-id cut)))
                            (read-turn db % cut selection)) turns)
              active (when (:active? control) (d/entid db [:turn/key [eid (:turn control)]]))]
          {:control control :metadata (:thread/metadata thread) :latest latest
           :execution-snapshot (when (and active model?)
                                 (:execution/snapshot (last (sort-by :execution/id (children db :execution/turn active)))))
           :pending (mapv :message (filter #(= :human (:kind %)) (inbox/pending db id)))
           :history {:turns (into (sorted-map) (for [[n node] data] [n node]))
                     :outputs (into {} (for [[n _ out] data :when (seq out)] [n out]))}})))))
