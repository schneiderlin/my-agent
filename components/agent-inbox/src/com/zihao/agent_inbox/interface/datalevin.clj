(ns com.zihao.agent-inbox.interface.datalevin
  (:require [datalevin.core :as d]))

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
      (when-not (and (if (= :space kind)
                       (let [generation (subscription-generation @tx thread)]
                         (and generation (= :enqueue delivery) (= generation (get-in message [:source :generation]))
                              (= uid (:user/id (:bot/owner (:thread/bot thread))))))
                       (and (:user/active? user) (= uid (:user/id user))
                            (or (and (= :trigger kind) (= :enqueue delivery) (trigger-admitted? @tx uid thread))
                                (and (not= :trigger kind) (= :personal (:thread/kind thread)))
                                (and (or (and (= :human kind) (= :steer delivery))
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
