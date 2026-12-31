(ns com.zihao.agent-inbox.interface.datalevin
  (:require [clojure.edn :as edn]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn import-receipts! [conn source]
  (let [rows (jdbc/execute! source ["SELECT i.*, s.id AS live, d.id AS deleted FROM agent_inbox i
                                      LEFT JOIN sessions s ON s.id=i.session_id
                                      LEFT JOIN deleted_sessions d ON d.id=i.session_id ORDER BY i.position"]
                            {:builder-fn rs/as-unqualified-lower-maps})
        {live true isolated false} (group-by (comp some? :live) rows)
        through (max 0 (or (:position (last rows)) 0))]
    (when-not (every? #(and (:deleted %) (= 1 (:consumed %))) isolated)
      (throw (ex-info "Unresolved Inbox recipient" {})))
    ;; Consumed orphans stay in the frozen source; their positions still count.
    (d/transact! conn (conj (mapv (fn [{:keys [position id session_id kind delivery message_edn consumed]}]
                                    {:inbox/id id :inbox/position position :inbox/thread [:thread/id session_id]
                                     :inbox/kind (keyword kind) :inbox/delivery (keyword delivery)
                                     :inbox/payload (edn/read-string message_edn)
                                     :inbox/consumed? (case consumed 0 false 1 true)}) live)
                            {:counter/key "inbox" :counter/last through}))
    {:receipts (count live) :isolated (count isolated) :through through
     :unconsumed (count (filter #(zero? (:consumed %)) live))}))

(defn subscription-generation [db thread]
  (when (= :conversation (:thread/kind thread))
    (let [sub (d/entity db [:subscription/session-id (:thread/id thread)])
          b (:subscription/bot sub) user (:bot/owner b) room (:subscription/space sub)
          cfg (get-in thread [:thread/metadata :config :collaboration])]
      (when (and (:user/active? user) (:thread/hidden? thread)
                 (= (:db/id b) (:db/id (:thread/bot thread)))
                 (= [(:user/id user) (:bot/id b) (:space/id room)] ((juxt :owner :bot :space) cfg))
                 (:membership/generation (d/entity db [:membership/key [(:db/id room) (:db/id user)]])))
        (:subscription/generation sub)))))

(defn current-grant? [db box]
  (let [owner (:sandbox/owner box) machine (:sandbox/machine box)
        grant (when-let [generation (:sandbox/grant-id box)]
                (some (fn [dt] (let [g (d/entity db (:e dt))]
                                 (when (= machine (:compute/machine g)) g)))
                      (d/datoms db :ave :compute/generation generation)))
        provider (:compute/provider grant) scope (:compute/scope-id grant)
        room (when scope (d/entid db [:space/id scope]))]
    (and (:user/active? owner) (:user/active? provider)
         (or (and (= scope (str "private:" (:user/id owner))) (= (:db/id owner) (:db/id provider)))
             (and room (:membership/generation (d/entity db [:membership/key [room (:db/id provider)]]))
                  (:sandbox/member-generation box)
                  (= (:sandbox/member-generation box)
                     (:membership/generation (d/entity db [:membership/key [room (:db/id owner)]])))))
         (= (:db/id owner) (:db/id (:thread/owner (:sandbox/thread box))))
         (= (:user/id provider) (:sandbox/provider box)))))

(defn sandbox-admitted? [db thread]
  (let [box (d/entity db [:sandbox/thread (:db/id thread)])]
    (and (#{:ready :asleep} (:sandbox/state box)) (current-grant? db box))))

(defn trigger-admitted? [db uid t]
  (let [bot (:thread/bot t) config (:config (:thread/metadata t))
        runner (:thread/runner t) kind (:thread/kind t)]
    (and (:user/active? (:thread/owner t)) (= uid (:user/id (:thread/owner t)))
         (not (get-in config [:collaboration :space]))
         (= (:bot/id bot) (get-in config [:collaboration :bot]))
         (if bot (= uid (:user/id (:bot/owner bot))) (= :personal kind))
         (not (:thread/ever-shared? t)) (not (d/entid db [:link/thread (:db/id t)]))
         (not (d/entid db [:subscription/session-id (:thread/id t)]))
         (case kind
           :personal true
           :private (:thread/hidden? t)
           :native (= uid (:user/id (:runner/paired-user runner)) (:user/id (:runner/owner runner)))
           :sandbox (let [box (d/entity db [:sandbox/thread (:db/id t)])]
                      (and (sandbox-admitted? db t)
                           (= (:sandbox/grant-id box)
                              (:compute/generation (d/entity db [:compute/key [(str "private:" uid) (:sandbox/machine box)]])))))
           false))))

(defn enqueue! [conn uid thread-id receipt-id kind delivery message]
  (d/with-transaction [tx conn]
    (let [thread (d/entity @tx [:thread/id thread-id])
          user (:thread/owner thread)
          receipt (d/entity @tx [:inbox/id receipt-id])]
      (when-not (and (= :ready (:thread/creation thread)) (:thread/control thread)
                     (or (= :native (:thread/provider thread))
                         (and (= :human kind) (#{:dsh :agy} (:thread/provider thread))))
                     (if (= :space kind)
                       (let [generation (subscription-generation @tx thread)]
                         (and generation (= :enqueue delivery) (= generation (get-in message [:source :generation]))
                              (= uid (:user/id (:bot/owner (:thread/bot thread))))))
                       (and (:user/active? user) (= uid (:user/id user))
                            (or (and (= :trigger kind) (= :enqueue delivery) (trigger-admitted? @tx uid thread))
                                (and (not= :trigger kind) (= :personal (:thread/kind thread)))
                                (and (or (and (= :human kind) (= :steer delivery))
                                         (and (= :delivery-failed kind) (= :enqueue delivery) (:thread/bot thread))
                                         (and (= :agent kind) (= :enqueue delivery) (:thread/bot thread)
                                              (get-in message [:source :thread-id])))
                                     (case (:thread/kind thread)
                                       :private (and (:thread/hidden? thread) (= uid (:user/id (:bot/owner (:thread/bot thread)))))
                                       :native (= uid (:user/id (:runner/paired-user (:thread/runner thread))))
                                       :sandbox (sandbox-admitted? @tx thread)
                                       false)))))
                     (not (:thread/archived? thread)) (not (d/entid @tx [:tombstone/thread-id thread-id])))
        (throw (ex-info "Input not admitted" {})))
      (if receipt
        (when-not (and (= thread-id (:thread/id (:inbox/thread receipt)))
                       (= kind (:inbox/kind receipt)) (= delivery (:inbox/delivery receipt)) (= message (:inbox/payload receipt)))
          (throw (ex-info "Receipt conflict" {})))
        (let [counter (d/entity @tx [:counter/key "inbox"])
              position (inc (or (:counter/last counter) 0))]
          (d/transact! tx [{:counter/key "inbox" :counter/last position}
                           {:inbox/id receipt-id :inbox/thread (:db/id thread) :inbox/position position
                            :inbox/kind kind :inbox/delivery delivery :inbox/consumed? false
                            :inbox/payload message}])))
      receipt-id)))

(defn admit-human! [conn uid thread-id receipt-id input]
  (enqueue! conn uid thread-id receipt-id :human :steer
            (assoc (select-keys input [:text :images :attachments :time :annotations]) :source {:kind :human :user-id uid})))

(defn pending [snapshot thread-id]
  (when-let [thread (d/entity snapshot [:thread/id thread-id])]
    (let [generation (subscription-generation snapshot thread)
          ;; Imported receipts keep their original consumed flag, but never enter the live queue.
          through (get-in (d/entity snapshot [:store/key :main]) [:store/import-manifest :inbox :through] 0)]
    (->> (d/datoms snapshot :ave :inbox/thread (:db/id thread))
         (map #(d/pull snapshot [:inbox/id :inbox/position :inbox/consumed? :inbox/kind
                                 :inbox/delivery :inbox/payload] (:e %)))
         (filter #(and (false? (:inbox/consumed? %)) (> (:inbox/position %) through)))
         ;; Keep revoked receipts for audit, outside the current subscription's queue.
         (filter #(or (not= :conversation (:thread/kind thread))
                      (and generation (= :space (:inbox/kind %))
                           (= generation (get-in % [:inbox/payload :source :generation])))))
         (sort-by :inbox/position)
         (mapv (fn [m] {:id (:inbox/id m) :kind (:inbox/kind m)
                        :delivery (:inbox/delivery m) :message (:inbox/payload m)}))))))

(defn consume-prefix! [tx thread-id batch]
  (when-not (and (seq batch) (= batch (take (count batch) (pending @tx thread-id))))
    (throw (ex-info "Inbox prefix changed" {:code :pending_batch_conflict})))
  (d/transact! tx (mapv (fn [{:keys [id]}] [:db/add [:inbox/id id] :inbox/consumed? true]) batch)))

(defn- trigger-entity [{:keys [id owner thread target creator kind status] :as record} due]
  (cond-> {:trigger/id id :trigger/thread [:thread/id thread] :trigger/owner [:user/id owner]
           :trigger/creator-kind (:type creator) :trigger/kind (keyword kind)
           :trigger/state status :trigger/record record}
    (:agent creator) (assoc :trigger/creator-agent-id (:agent creator))
    (:bot creator) (assoc :trigger/creator-bot-id (:bot creator))
    target (assoc :trigger/target target)
    due (assoc :trigger/due-at due)))

(defn save-trigger! [tx {:keys [id owner thread status next-at] :as record} request message]
  (let [old (d/entity @tx [:trigger/id id]) due (when (= status :running) next-at)]
    (when-not (and (= owner (:user/id (:thread/owner (d/entity @tx [:thread/id thread]))))
                   (if request (nil? old) (= [owner thread] ((juxt :owner :thread) (:trigger/record old)))))
      (throw (ex-info "Trigger ownership conflict" {:code :trigger_conflict})))
    (d/transact! tx (cond-> [(trigger-entity record due)]
                      (and (nil? due) (:trigger/due-at old)) (conj [:db/retract (:db/id old) :trigger/due-at])
                      request (conj {:trigger-receipt/thread-id thread :trigger-receipt/request request
                                     :trigger-receipt/trigger-id id})))
    (when message (enqueue! tx owner thread (str (random-uuid)) :trigger :enqueue message))))

(defn delete-trigger! [tx id]
  (d/transact! tx [[:db/retractEntity [:trigger/id id]]]))

(defn import-triggers! [conn source]
  (let [opts {:builder-fn rs/as-unqualified-lower-maps}
        triggers (jdbc/execute! source ["SELECT * FROM inbox_triggers"] opts)
        receipts (jdbc/execute! source ["SELECT * FROM inbox_trigger_receipts"] opts)]
    (d/transact!
     conn (vec (concat
                (for [{:keys [id owner thread target due record_edn]} triggers
                      :let [record (edn/read-string record_edn)
                            user (:thread/owner (d/entity @conn [:thread/id thread]))
                            _ (when-not (= [id owner thread target owner] ((juxt :id :owner :thread :target (constantly (:user/id user))) record))
                                (throw (ex-info "Trigger ownership conflict" {})))]]
                  (trigger-entity record due))
                (for [{:keys [thread request id]} receipts]
                  {:trigger-receipt/thread-id thread :trigger-receipt/request request :trigger-receipt/trigger-id id}))))
    {:triggers (count triggers) :receipts (count receipts)}))
