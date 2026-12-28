(ns com.zihao.my-agent-missionary.spaces.datalevin-sandbox
  "Explicit offline provider. A lease belongs to an existing work Thread, never a directory."
  (:require [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.cell.interface :as cell]
            [com.zihao.my-agent-missionary.spaces.sandbox :as sandbox]
            [com.zihao.my-agent-missionary.spaces.store :refer [new-id require! text!]]
            [datalevin.core :as d]))

(defn- grant! [conn provider uid space machine quota]
  (text! machine 256)
  (require! (nat-int? quota) :invalid_quota)
  (when (pos? quota) (require! ((:available? provider) uid machine) :sandbox_unavailable))
  (d/with-transaction [tx conn]
    (let [db @tx user (d/entity db [:user/id uid]) room (when space (d/entid db [:space/id space]))
          scope (or space (str "private:" uid)) old (d/entity db [:compute/key [scope machine]])]
      (require! (:user/active? user) :account_disabled)
      (when space
        (require! (and room (:membership/generation (d/entity db [:membership/key [room (:db/id user)]]))) :unknown_space))
      (require! (or (nil? old) (= uid (:user/id (:compute/provider old)))) :compute_unavailable)
      (if (zero? quota)
        (when old (d/transact! tx [[:db/retractEntity (:db/id old)]]))
        (d/transact! tx [(cond-> {:compute/scope-id scope :compute/machine machine :compute/quota quota
                                  :compute/provider (:db/id user) :compute/generation (or (:compute/generation old) (new-id))}
                           old (assoc :db/id (:db/id old)))]))
      {:ok true})))

(defn- lease [box]
  {:thread (:thread/id (:sandbox/thread box)) :owner (:user/id (:sandbox/owner box))
   :provider (:sandbox/provider box) :machine (:sandbox/machine box) :grant_id (:sandbox/grant-id box)})

(defn- current! [db box]
  (require! (inbox/current-grant? db box) :compute_revoked))

(defn authorized! [db uid id]
  (let [thread (d/entity db [:thread/id id]) box (d/entity db [:sandbox/thread (:db/id thread)])]
    (require! (and (= uid (:user/id (:sandbox/owner box))) (#{:ready :asleep} (:sandbox/state box))) :sandbox_unavailable)
    (current! db box)
    box))

(defn delivery-allowed? [db thread runner {:keys [sandbox workdir]}]
  (let [box (d/entity db [:sandbox/thread (:db/id thread)]) provider (:sandbox/provider box)]
    (and (= "windows-native" sandbox) (nil? workdir) (= :ready (:sandbox/state box))
         (= (:sandbox/machine box) (str sandbox ":" (:runner/id runner)))
         (= provider (:user/id (:runner/paired-user runner)) (:user/id (:runner/owner runner)))
         (inbox/current-grant? db box))))

(defn- used [db uid machine]
  (count (filter #(= uid (:sandbox/provider (d/entity db (:e %)))) (d/datoms db :ave :sandbox/machine machine))))

(defn- actor! [db owner {:keys [session generation space bot]}]
  (let [thread (d/entity db [:thread/id session]) identity (:thread/bot thread)]
    (require! (and generation (= generation (inbox/subscription-generation db thread))
                   (= space (get-in thread [:thread/metadata :config :collaboration :space]))
                   (= bot (:bot/id identity)) (= owner (:user/id (:bot/owner identity)))) :subscription_revoked)))

(defn- reserve! [conn clock {:keys [owner thread actor machine]}]
  (d/with-transaction [tx conn]
    (let [db @tx t (d/entity db [:thread/id thread]) tid (:db/id t) user (:thread/owner t)
          scope (if actor (:space actor) (str "private:" owner))
          grant (d/entity db [:compute/key [scope machine]]) provider (:compute/provider grant)]
      (require! (and (:user/active? user) (= owner (:user/id user)) (= :sandbox (:thread/kind t))
                     (not (:thread/runner t)) (not (:thread/ever-shared? t))
                     (not (d/entid db [:sandbox/thread tid])) (not (d/entid db [:link/thread tid]))
                     (empty? (d/datoms db :ave :turn/thread tid))) :ineligible_thread)
      (when actor
        (actor! db owner actor)
        (require! (= (:bot actor) (:bot/id (:thread/bot t))) :unknown_bot))
      (require! (and (:user/active? provider) (:compute/generation grant) (< (used db (:user/id provider) machine) (:compute/quota grant))
                     (or actor (= owner (:user/id provider)))) :compute_unavailable)
      (d/transact! tx [(cond-> {:sandbox/thread tid :sandbox/owner (:db/id user) :sandbox/machine machine
                                :sandbox/provider (:user/id provider) :sandbox/grant-id (:compute/generation grant)
                                :sandbox/state :allocating :sandbox/touched-at (clock)}
                         actor (assoc :sandbox/member-generation
                                      (:membership/generation (d/entity db [:membership/key [(d/entid db [:space/id scope]) (:db/id user)]]))))])
      (lease (d/entity @tx [:sandbox/thread tid])))))

(defn service [conn clock provider]
  (let [gates (vec (repeatedly 64 #(Object.)))
        with-lease (fn [thread f] (let [gate (nth gates (mod (hash thread) (count gates)))] (locking gate (f))))
        lookup (fn [db id] (when-let [tid (d/entid db [:thread/id id])] (d/entity db [:sandbox/thread tid])))
        sleep! (fn [box]
                 ((:sleep! provider) (lease box))
                 (d/transact! conn [[:db/add (:db/id box) :sandbox/state :asleep]]))
        release! (fn [{:keys [thread] :as reservation}]
                   (with-lease thread
                     #(when-let [box (lookup @conn thread)]
                       (require! (= reservation (lease box)) :sandbox_unavailable)
                       (d/transact! conn [[:db/add (:db/id box) :sandbox/state :releasing]])
                       ((:destroy! provider) reservation)
                       (d/transact! conn [[:db/retractEntity (:db/id box)]]))))]
    {:grant! (partial grant! conn provider) :runner? (:runner? provider)
     :tools (:tools provider)
     :offers (fn [db uid & [actor]]
               (when actor (actor! db uid actor))
               (vec (for [dt (d/datoms db :ave :compute/scope-id (or (:space actor) (str "private:" uid)))
                          :let [grant (d/entity db (:e dt)) machine (:compute/machine grant) user (:compute/provider grant)
                                pid (:user/id user) remaining (- (:compute/quota grant) (used db pid machine))]
                          :when (and (:user/active? user) (pos? remaining)
                                     (if actor (d/entid db [:membership/key [(d/entid db [:space/id (:space actor)]) (:db/id user)]]) (= uid pid)))
                          :let [info ((:available? provider) pid machine)] :when info]
                      (merge {:machine machine :remaining remaining}
                             (when (map? info) (select-keys info [:name :type :isolated]))))))
     :before-delete! (fn [uid id idle?]
                       (with-lease id
                         #(when-let [row (d/with-transaction [tx conn]
                                           (when-let [box (lookup @tx id)]
                                             (require! (and (:user/active? (:sandbox/owner box)) (= uid (:owner (lease box)))) :unknown_thread)
                                             (require! (and (#{:ready :asleep :releasing} (:sandbox/state box)) (idle? id)) :session_busy)
                                             (d/transact! tx [[:db/add (:db/id box) :sandbox/state :releasing]])
                                             (lease box)))]
                            (release! row))))
     :allocate! (fn [{:keys [actor thread owner] :as request}]
                  (with-lease thread
                    #(cell/invoke sandbox/allocate
                      {:reserve! (partial reserve! conn clock)
                       :provision! (fn [row]
                                     (require! ((:available? provider) (:provider row) (:machine row)) :sandbox_unavailable)
                                     ((:create! provider) row))
                       :release! release!
                       :commit! (fn [reservation _]
                                  (d/with-transaction [tx conn]
                                    (let [db @tx box (lookup db thread) t (:sandbox/thread box) tid (:db/id t)]
                                      (require! (and (= reservation (lease box)) (= :allocating (:sandbox/state box))) :sandbox_unavailable)
                                      (current! db box)
                                      (when actor
                                        (actor! db owner actor)
                                        (require! (empty? (d/datoms db :ave :turn/thread tid)) :ineligible_thread)
                                        (d/transact! tx [[:db/add tid :thread/ever-shared? true] [:db/retract tid :thread/private-parent]
                                                         {:link/thread tid :link/space [:space/id (:space actor)]
                                                          :link/bot (:db/id (:thread/bot t)) :link/generation (new-id)}]))
                                      (d/transact! tx [[:db/add (:db/id box) :sandbox/state :ready]])
                                      (when (and actor (:task request))
                                        (inbox/enqueue! tx owner thread (new-id) :agent :enqueue
                                          {:text (:task request) :time (clock)
                                           :source (state/thread-source (state/thread-reference {:id (:session actor)
                                                                                                  :handle (:bot/name (:thread/bot t))}))}))
                                      {:thread thread})))} request)))
     :operate! (fn [uid thread operation args]
                 (with-lease thread
                   #(let [box (lookup @conn thread) row (lease box) eid (:db/id box)]
                     (require! (and (:user/active? (:sandbox/owner box)) (= uid (:owner row))
                                    (#{:ready :asleep} (:sandbox/state box))) :sandbox_unavailable)
                     (case operation
                       :release (release! row)
                       :sleep (when (= :ready (:sandbox/state box)) (sleep! box))
                       (do (current! @conn box)
                           (when (= :asleep (:sandbox/state box))
                             ((:resume! provider) row)
                             (d/transact! conn [[:db/add eid :sandbox/state :ready]]))
                           (d/with-transaction [tx conn]
                             (current! @tx (lookup @tx thread))
                             (d/transact! tx [[:db/add eid :sandbox/touched-at (clock)]]))
                           ((:execute! provider) row operation args))))))
     :sleep-idle! (fn []
                    (let [before (- (clock) (:idle-ms provider 1200000))]
                      (doseq [dt (vec (d/datoms @conn :ave :sandbox/state :ready))
                              :let [thread (:thread/id (:sandbox/thread (d/entity @conn (:e dt))))] :when thread]
                        (with-lease thread
                          #(let [box (lookup @conn thread)]
                             (when (and (= :ready (:sandbox/state box)) (<= (:sandbox/touched-at box) before))
                               (sleep! box)))))))
     :recover! (fn []
                 (doseq [state [:allocating :releasing] dt (vec (d/datoms @conn :ave :sandbox/state state))
                         :let [thread (:thread/id (:sandbox/thread (d/entity @conn (:e dt))))] :when thread]
                   (with-lease thread
                     #(let [box (lookup @conn thread)]
                       (when (= state (:sandbox/state box)) (release! (lease box)))))))}))
