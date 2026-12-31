(ns com.zihao.my-agent-missionary.spaces.datalevin
  (:require [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-memory.interface :as memory]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.my-agent-missionary.native-delivery :as delivery]
            [com.zihao.agent-model.interface :as model]
            [com.zihao.agent-model.interface.datalevin :as models]
            [com.zihao.agent-session.interface.datalevin :as sessions]
            [com.zihao.cell.interface :as cell]
            [com.zihao.my-agent-missionary.agent-definition.datalevin :as definitions]
            [com.zihao.my-agent-missionary.spaces.conversation :as conversation]
            [com.zihao.my-agent-missionary.spaces.datalevin-sandbox :as leases]
            [com.zihao.my-agent-missionary.spaces.execution :as execution]
            [com.zihao.my-agent-missionary.spaces.observation :as observation]
            [com.zihao.my-agent-missionary.spaces.store :as store :refer [require! new-id text!]]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.spaces.workspace :as workspace]
            [datalevin.core :as d]
            [missionary.core :as m]))

(defn- children [db attr eid]
  (map #(d/entity db (:e %)) (d/datoms db :ave attr eid)))

(defn- revoke [db room bot]
  (let [sub (d/entid db [:subscription/key [room bot]])]
    (cond-> (for [link (children db :link/bot bot) :when (= room (:db/id (:link/space link)))]
              [:db/retractEntity (:db/id link)])
      sub (conj [:db/retract sub :subscription/generation]))))

(defn- bot-record [b]
  (when b
    {:id (:bot/id b) :name (:bot/name b) :definition (:bot/definition-id b)
     :settings (cond-> (:bot/settings b) (some? (:bot/tool-ids b)) (assoc :tool-ids (:bot/tool-ids b)))}))

(defn- resolvers [tx]
  (let [directory (definitions/directory tx)]
    {:freeze-model! (partial model/resolve-config (models/catalogue tx))
     :resolve-definition! (:resolve! directory) :resolve-behavior! (:resolve-behavior! directory)}))

(defn- owned! [db uid id]
  (let [b (d/entity db [:bot/id id])]
    (require! (and (:user/active? (:bot/owner b)) (= uid (:user/id (:bot/owner b)))) :unknown_bot)
    (bot-record b)))

(declare resolve-with!)

(defn resolve-conversation! [conn sandbox metadata]
  (resolve-with! conn sandbox {:snapshot (fn [_ agent] agent)} nil metadata))

(defn resolve-with! [conn sandbox memories native metadata]
  (d/with-transaction [tx conn]
    (let [db @tx
          current (fn [{:keys [kind owner space bot runner workdir work-id]}]
                    (let [identity (when bot (owned! db owner bot))]
                      (case kind
                        :conversation
                        (let [sid (:session-id metadata) thread (when sid (d/entity db [:thread/id sid]))
                              generation (inbox/subscription-generation db thread)]
                          (require! (and generation (= bot (:bot/id (:thread/bot thread)))
                                         (= space (get-in thread [:thread/metadata :config :collaboration :space]))) :subscription_revoked)
                          {:identity identity :actor {:space space :bot bot :session sid :generation generation}})
                        :private (do (require! (and identity (nil? space)) :unknown_bot) {:identity identity})
                        :sandbox (do (require! sandbox :sandbox_unavailable)
                                     (leases/authorized! db owner work-id)
                                     {:identity identity})
                        :native (let [r (d/entity db [:runner/id runner])]
                                  (require! (and (= owner (:user/id (:runner/paired-user r)))
                                                 (= owner (:user/id (:runner/owner r)))
                                                 (some #{workdir} (:runner/directories r))) :invalid_directory)
                                  {:identity identity})
                        (store/reject! :unsupported_execution))))]
      (execution/resolve! (assoc (resolvers tx) :conversation-for current :memories memories :native native :default-agent-id "normal"
                                 :sandbox sandbox
                                 :personal-sandbox? (fn [uid id]
                                                      (let [box (leases/authorized! db uid id) t (:sandbox/thread box)
                                                            key [(str "private:" uid) (:sandbox/machine box)]]
                                                        (and (not (:thread/ever-shared? t))
                                                             (not (d/entid db [:link/thread (:db/id t)]))
                                                             (= (:sandbox/grant-id box) (:compute/generation (d/entity db [:compute/key key])))))))
                          (let [id (get-in metadata [:config :collaboration :work-id])
                                parent (:parent-session-id metadata)]
                            (cond-> metadata
                              (and id parent (= parent (:thread/id (:thread/private-parent (d/entity db [:thread/id id])))))
                              (assoc-in [:config :collaboration :reply?] true)))))))

(defn- post! [tx room kind uid body now]
  (let [db @tx rid (:db/id room) n (inc (or (:counter/last (d/entity db [:counter/key "posts"])) 0))
        wakes (children db :wake/space rid)
        counts (frequencies (for [w wakes :when (> (:wake/created-at w) (- now 60000))] (:bot/id (:wake/bot w))))
        subs (for [s (children db :subscription/space rid) :let [b (:subscription/bot s)]
                   :when (and (:subscription/generation s) (:user/active? (:bot/owner b)))]
               {:bot (:bot/id b) :identity (bot-record b) :owner (:user/id (:bot/owner b))
                :session (:subscription/session-id s) :generation (:subscription/generation s)})]
    (d/transact! tx (into [{:counter/key "posts" :counter/last n}
                           {:post/seq n :post/space rid :post/author-id uid :post/kind kind
                            :post/body (text! body 16384) :post/created-at now}]
                          (for [w wakes :when (<= (:wake/created-at w) (- now 60000))] [:db/retractEntity (:db/id w)])))
    (cell/invoke conversation/publish
       {:append! (constantly {:seq n}) :subscribers (constantly subs) :remaining #(- 12 (get counts % 0))
        :admit! (fn [_ {:keys [bot session owner generation]} seq-no]
                  (d/transact! tx [{:wake/space rid :wake/bot [:bot/id bot] :wake/created-at now}])
                  (inbox/enqueue! tx owner session (new-id) :space :enqueue
                                  {:text (str "[" (name kind) " " uid ", #" seq-no "] " body) :time now
                                   :source {:kind :space :generation generation}})
                  session)}
       {:space (:space/id room) :kind kind :author uid :body body :now now})))

(defn- save-avatar! [tx target image]
  (let [old (d/entid @tx [:avatar/target target])]
    (if image
      (d/transact! tx [(cond-> {:avatar/target target :avatar/version (new-id) :avatar/image image}
                         old (assoc :db/id old))])
      (when old (d/transact! tx [[:db/retractEntity old]])))))

(defn avatar [conn uid version]
  (let [db @conn user (d/entity db [:user/id uid]) owner (:db/id user)
        record (d/entity db [:avatar/version version]) target (:avatar/target record)
        member? #(and % (:membership/generation (d/entity db [:membership/key [(:db/id %) owner]])))]
    (when (and (:user/active? user) target
               (or (and (:space/id target) (member? target))
                   (and (:bot/id target)
                        (or (= owner (:db/id (:bot/owner target)))
                            (some #(and (:subscription/generation %) (member? (:subscription/space %)))
                                  (children db :subscription/bot (:db/id target)))))))
      (:avatar/image record))))

(defn- write! [conn clock uid {:keys [op space title bot thread member share-history? image settings body kind target]}]
  (d/with-transaction [tx conn]
    (let [db @tx user (d/entity db [:user/id uid]) owner (:db/id user)
          room (when space (d/entity db [:space/id space])) rid (:db/id room)
          admin? (= owner (:db/id (:space/creator room)))
          membership #(when (and rid %) (d/entity db [:membership/key [rid %]]))]
      (require! (:user/active? user) :account_disabled)
      (when-not (#{:create-space :save-bot :set-avatar} op) (require! (:membership/generation (membership owner)) :unknown_space))
      (case op
        :post (post! tx room :human uid body (clock))
        :set-avatar
        (let [entity (case kind
                       "bot" (d/entity db [:bot/id target])
                       "space" (d/entity db [:space/id target])
                       (store/reject! :invalid_request))]
          (if (= kind "bot")
            (require! (= owner (:db/id (:bot/owner entity))) :unknown_bot)
            (require! (= owner (:db/id (:space/creator entity))) :not_space_creator))
          (save-avatar! tx (:db/id entity) image)
          nil)
        :save-bot
        (let [prior (when bot (d/entity db [:bot/id bot])) id (or bot (new-id))
              _ (require! (or (nil? bot) (= owner (:db/id (:bot/owner prior)))) :unknown_bot)
              {:keys [name definition model-id] :as values} (store/bot-values (bot-record prior) id settings)
              cfg (dissoc values :name :definition) host (resolvers tx)]
          (work/resolve-agent! host uid {:id id :name name :settings cfg} definition)
          ((:freeze-model! host) uid model-id nil)
          (d/transact! tx [(cond-> {:bot/id id :bot/owner owner :bot/name name :bot/definition-id definition
                                    :bot/settings (dissoc cfg :tool-ids)}
                             (contains? cfg :tool-ids) (assoc :bot/tool-ids (:tool-ids cfg)))])
          (let [bid (d/entid @tx [:bot/id id])]
            (when image (save-avatar! tx bid image))
            (when (and prior (not= name (:bot/name prior)))
              (d/transact! tx (vec (for [t (children @tx :thread/bot bid)
                                         :when (and (= :private (:thread/kind t)) (= owner (:db/id (:thread/owner t))))]
                                     [:db/add (:db/id t) :thread/title name])))))
          {:id id})
        :create-space
        (let [id (new-id)]
          (d/transact! tx [{:db/id "room" :space/id id :space/name (text! title 100) :space/creator owner}
                           {:membership/space "room" :membership/user owner :membership/generation (new-id)}])
          (when image (save-avatar! tx (d/entid @tx [:space/id id]) image))
          id)
        (:add-member :remove-member)
        (let [target (d/entity db [:user/id member]) eid (:db/id target) prior (membership eid)]
          (require! (or admin? (and (= op :remove-member) (= uid member))) :not_space_creator)
          (if (= op :add-member)
            (do (require! (:user/active? target) :unknown_member)
                (when-not prior
                  (d/transact! tx [{:membership/space rid :membership/user eid :membership/generation (new-id)}])))
            (when prior
              (d/transact! tx (vec (concat [[:db/retractEntity (:db/id prior)]]
                                         (mapcat #(revoke db rid (:db/id %)) (children db :bot/owner eid))
                                         (for [grant (children db :compute/provider eid)
                                               :when (= space (:compute/scope-id grant))]
                                           [:db/retractEntity (:db/id grant)])))))))
        (:invite-bot :remove-bot)
        (let [b (d/entity db [:bot/id bot]) bid (:db/id b)]
          (require! (and bid (or (= owner (:db/id (:bot/owner b))) (and admin? (= op :remove-bot)))) :unknown_bot)
          (if (= op :remove-bot)
            (d/transact! tx (vec (revoke db rid bid)))
            (let [prior (d/entity db [:subscription/key [rid bid]])]
              (when-not (:subscription/generation prior)
                ;; Leave the retired writer, unresolved calls and receipts on their original session.
                (let [sid (new-id)]
                  (sessions/create-conversation! tx sid (work/metadata (resolvers tx) uid (bot-record b) :conversation space
                                                                     {:handle (:bot/name b)}) (clock))
                  (d/transact! tx [(cond-> {:subscription/space rid :subscription/bot bid
                                            :subscription/session-id sid :subscription/generation (new-id)}
                                     prior (assoc :db/id (:db/id prior)))]))))))
        (:attach :detach)
        (let [t (d/entity db [:thread/id thread]) tid (:db/id t) b (:thread/bot t)
              link (when tid (d/entity db [:link/thread tid]))]
          (require! (= owner (:db/id (:thread/owner t))) :unknown_thread)
          (if (= op :detach)
            (do (require! (= rid (:db/id (:link/space link))) :unknown_thread)
                (d/transact! tx [[:db/retractEntity (:db/id link)]]))
            (let [box (d/entity db [:sandbox/thread tid])]
              (require! (true? share-history?) :history_confirmation_required)
              (require! (and (= :sandbox (:thread/kind t)) (= owner (:db/id (:bot/owner b)))) :ineligible_thread)
              (require! (:subscription/generation (d/entity db [:subscription/key [rid (:db/id b)]])) :bot_not_in_space)
              (require! (and (= owner (:db/id (:sandbox/owner box))) (#{:ready :asleep} (:sandbox/state box))) :sandbox_required)
              (require! (nil? link) :already_linked)
              (d/transact! tx [[:db/add tid :thread/ever-shared? true] [:db/retract tid :thread/private-parent]
                               {:link/thread tid :link/space rid :link/bot (:db/id b) :link/generation (new-id)}]))))
        (require! false :invalid_request)))))

(defn- directory [db uid]
  (let [user (d/entity db [:user/id uid]) owner (:db/id user)
        avatar-id #(:avatar/version (d/entity db [:avatar/target (:db/id %)]))
        public-bot (fn [b] {:id (:bot/id b) :name (:bot/name b) :owner (:user/id (:bot/owner b)) :avatar (avatar-id b)})
        row (fn [t] {:id (:thread/id t) :title (:thread/title t) :handle (second (:thread/handle-key t))
                     :created-at (:thread/created-at t) :activity-at (:thread/activity-at t) :status (:thread/status t)})]
    (require! (:user/active? user) :account_disabled)
    {:user-id uid :sandboxes []
     :bots (mapv #(merge (bot-record %) (public-bot %)) (children db :bot/owner owner))
     :threads (->> (children db :thread/owner owner) (remove :thread/archived?) (sort-by :thread/created-at >)
                   (mapv #(cond-> (row %) (:thread/bot %) (assoc :bot (:bot/id (:thread/bot %)) :kind (name (:thread/kind %))))))
     :spaces (vec (for [member (children db :membership/user owner) :when (:membership/generation member)
                        :let [room (:membership/space member) rid (:db/id room)]]
                    {:id (:space/id room) :name (:space/name room) :creator (:user/id (:space/creator room))
                     :avatar (avatar-id room)
                     :members (mapv #(-> % :membership/user :user/id) (filter :membership/generation (children db :membership/space rid)))
                     :bots (mapv #(public-bot (:subscription/bot %)) (filter :subscription/generation (children db :subscription/space rid)))
                     :threads (vec (for [link (children db :link/space rid) :let [t (:link/thread link)] :when (:thread/id t)]
                                     (assoc (row t) :owner (:user/id (:thread/owner t))
                                            :generation (:link/generation link) :bot (:bot/id (:link/bot link)))))}))}))

(defn- membership! [db uid space]
  (let [user (d/entity db [:user/id uid]) rid (d/entid db [:space/id space])]
    (require! (:user/active? user) :account_disabled)
    (or (when rid (:membership/generation (d/entity db [:membership/key [rid (:db/id user)]])))
        (store/reject! :unknown_space))))

(defn- detail [conn uid {:keys [space thread generation bot after admitted]}]
  (d/with-transaction [tx conn]
    (let [db @tx room (when space (d/entid db [:space/id space]))
          t (when thread (d/entity db [:thread/id thread]))]
      (when space
        (let [member (membership! db uid space)]
          (when admitted (require! (= admitted member) :unknown_space))))
      (cond
        thread
        (do
          (require! (:thread/id t) :unknown_thread)
          (if space
            (let [link (d/entity db [:link/thread (:db/id t)])]
              (require! (and generation (= generation (:link/generation link)) (= room (:db/id (:link/space link)))) :unknown_thread))
            (require! (and bot (= bot (:bot/id (:thread/bot t))) (= :private (:thread/kind t))
                           (:user/active? (:thread/owner t)) (= uid (:user/id (:thread/owner t)))) :unknown_thread))
          (observation/snapshot {:sessions (sessions/storage tx nil)} thread))
        space
        (do (require! (nat-int? (or after 0)) :invalid_request)
            {:posts (->> (children db :post/space room) (filter #(> (:post/seq %) (or after 0)))
                         (sort-by :post/seq) (take 200)
                         (mapv #(hash-map :seq (:post/seq %) :author (:post/author-id %) :kind (name (:post/kind %))
                                          :body (:post/body %) :created (:post/created-at %))))})
        :else (store/reject! :invalid_request)))))

(defn workspace [conn revision {:keys [sessions sandbox] :as host}]
  (let [snapshot (fn [uid] (cond-> (directory @conn uid) sandbox (assoc :sandboxes ((:offers sandbox) @conn uid))))
        gate (Object.)
        native (merge (resolvers conn) {:native host :sessions sessions
                                        :active? #(:user/active? (d/entity @conn [:user/id %]))
                                        :owned-bot! #(owned! @conn %1 %2)})
        allocate! (fn [uid {:keys [machine bot-id actor task parent reserve!] :as opts}]
                    (require! sandbox :compute_unavailable)
                    (when actor (text! task 16384) (text! (:title opts) 256))
                    (let [bot (when bot-id (owned! @conn uid bot-id))
                          row (cond-> (work/metadata native uid bot :sandbox nil opts) parent (assoc :parent-session-id parent))]
                      (if reserve!
                        (do (require! (some #(= machine (:machine %)) ((:offers sandbox) @conn uid actor)) :compute_unavailable)
                            (let [reserved (reserve! (assoc row :machine machine))]
                              {:thread (:thread-id reserved) :handle (:handle reserved)}))
                        (let [id (new-id)]
                          (require! (nil? actor) :invalid_request)
                          ((:create! sessions) id (assoc-in row [:config :collaboration :work-id] id))
                          (try
                            ((:allocate! sandbox) {:owner uid :thread id :machine machine})
                            (catch Exception e
                              (when-not (d/entid @conn [:sandbox/thread (d/entid @conn [:thread/id id])])
                                ((:delete! sessions) uid id))
                              (throw e)))
                          {:thread id :handle (get-in ((:metadata-for sessions) uid id) [:summary :handle])}))))]
    {:workspace snapshot :detail (partial detail conn) :work-host (assoc native :create-work! allocate!)
     :validate-input! (fn [uid id metadata]
                        (when (= :sandbox (get-in metadata [:config :collaboration :kind]))
                          (require! sandbox :sandbox_unavailable)
                          (leases/authorized! @conn uid id)))
     :create-task (partial work/create-task (assoc native :create-work! allocate!))
     :private-task (fn [uid bot-id]
                     (m/via m/blk
                       (locking gate
                         (let [db @conn bot (owned! db uid bot-id)
                               prior (->> (children db :thread/bot (d/entid db [:bot/id bot-id]))
                                          (filter #(and (= :private (:thread/kind %)) (= uid (:user/id (:thread/owner %)))
                                                        (not (:thread/archived? %))))
                                          (sort-by :thread/created-at >) first)
                               id (or (:thread/id prior) (new-id))]
                           (when-not prior
                             ((:create! sessions) id (assoc (work/metadata native uid bot :private nil {:title (:name bot)}) :hidden? true)))
                           {:thread-id id :handle (get-in ((:metadata-for sessions) uid id) [:summary :handle])}))))
     :directory-flow (fn [uid]
                       (m/eduction (dedupe)
                         (m/ap (m/?> (m/watch revision))
                               (m/? (m/via m/blk (merge {:kind :snapshot} (snapshot uid) (workspace/options host uid)))))))
     :observe (fn [uid space thread generation]
                (let [opts {:space space :thread thread :generation generation :admitted (membership! @conn uid space)}]
                  (m/eduction (dedupe)
                    (m/ap (m/?> (m/watch revision))
                          (m/? (m/via m/blk (assoc (detail conn uid opts) :kind :snapshot)))))))
     :posts-flow (fn [uid space]
                   (let [opts {:space space :admitted (membership! @conn uid space)}]
                     (m/ap
                       (let [cursor (volatile! nil)]
                         (m/?> (m/watch revision))
                         (loop []
                           (let [after @cursor rows (:posts (m/? (m/via m/blk (detail conn uid (assoc opts :after after)))))]
                             (vreset! cursor (or (:seq (peek rows)) after 0))
                             (m/amb (if (or (nil? after) (seq rows))
                                      {:kind (if after :delta :snapshot) :posts rows} (m/amb))
                                    (if (= 200 (count rows)) (recur) (m/amb)))))))))}))

(defn service [conn clock session-ref boxes]
  (let [notify! (fn [receipt]
                  (when-let [svc @session-ref]
                    (doseq [sid (:wake receipt)] (conversation/wake! svc sid)))
                  (dissoc receipt :wake))]
    {:avatar (partial avatar conn)
     :command! (fn [uid {:keys [op space machine quota] :as request}]
                 (if (= :grant-compute op)
                   (do (require! boxes :compute_unavailable) ((:grant! boxes) uid space machine quota))
                   (let [result (write! conn clock uid request)]
                     (if (= :post op) (notify! result) result))))
     :publish! (fn [{:keys [session generation bot space]} body]
                 (notify!
                   (d/with-transaction [tx conn]
                     (let [db @tx thread (d/entity db [:thread/id session])]
                       (require! (and generation (= generation (inbox/subscription-generation db thread))
                                      (= bot (:bot/id (:thread/bot thread)))
                                      (= space (get-in thread [:thread/metadata :config :collaboration :space])))
                                 :subscription_revoked)
                       (post! tx (d/entity db [:space/id space]) :bot bot body (clock))))))}))

(defn execution-options [{:keys [conn spaces sandbox memories session-ref] :as host} id config]
  (let [operate (fn [_ thread operation args]
                  ((:operate! sandbox) (get-in config [:collaboration :owner]) thread operation args))
        allowed? (fn [thread {:keys [owner kind actor bot]}]
                   (let [db @conn t (d/entity db [:thread/id thread])]
                     (and (:user/active? (d/entity db [:user/id owner]))
                          (= kind (:thread/kind t)) (= bot (:bot/id (:thread/bot t)))
                          (if (= :conversation kind)
                            (and (:generation actor) (= (:generation actor) (inbox/subscription-generation db t)))
                            (and (= owner (:user/id (:thread/owner t)))
                                 (or (not= :sandbox kind) (inbox/sandbox-admitted? db t)))))))
        work-host (delay (:work-host (workspace conn nil (assoc (:native host) :sessions @session-ref))))
        summary (fn [t] {:handle (second (:thread/handle-key t)) :title (:thread/title t) :status (:thread/status t)})
        tasks (fn [thread {:keys [kind actor owner space bot] :as scope} _]
                (case kind
                  :conversation
                  (let [target! (fn [db handle]
                                  (require! (allowed? thread scope) :subscription_revoked)
                                  (let [t (directory/by-handle db owner handle)
                                        link (when t (d/entity db [:link/thread (:db/id t)]))]
                                    (require! (and (:link/generation link) (= bot (:bot/id (:link/bot link)))
                                                   (= space (:space/id (:link/space link)))) :unknown_thread)
                                    [(:thread/id t) (:link/generation link)]))]
                  {"space_post" (fn [_ {:keys [args]}]
                                  (m/via m/blk ((:publish! spaces) actor (text! (or (get args "text") (:text args)) 65536))))
                   "list_sandboxes" (fn [_ _] (m/via m/blk {:machines ((:offers sandbox) @conn owner actor)}))
                   "spawn_thread" (fn [context call]
                                    (m/via m/blk
                                      (require! (allowed? thread scope) :subscription_revoked)
                                      (let [args (execution/spawn-args config call)
                                            input (assoc-in (delivery/input owner thread context call (:task args)) [:scope :actor] actor)]
                                        {:status "creating" :ref (:handle ((:create-work! @work-host) owner
                                                       (assoc args :actor actor :bot-id bot :reserve! (partial delivery/spawn! conn input))))})))
                   "send_message" (fn [context {:keys [args] :as call}]
                                    (m/via m/blk
                                      (let [handle (or (get args "to") (:to args))
                                            t (directory/by-handle @conn owner handle)
                                            generation (if (= actor (:actor (:native/initialization t)))
                                                         (:link-generation (:native/initialization t))
                                                         (second (target! @conn handle)))
                                            input (delivery/input owner thread context call (or (get args "text") (:text args)))]
                                        (delivery/send! conn (update input :scope assoc :actor actor :link-generation generation) handle)
                                        {:status "queued" :ref handle})))
                   "read_thread" (fn [_ {:keys [args]}]
                                   (m/via m/blk
                                     (d/with-transaction [tx conn]
                                       (let [[to generation] (target! @tx (or (get args "thread") (:thread args)))]
                                         (dissoc (detail tx owner {:space space :thread to :generation generation}) :thread)))))
                   "space_history" (fn [_ _]
                                     (m/via m/blk
                                       (d/with-transaction [tx conn]
                                         (require! (allowed? thread scope) :subscription_revoked)
                                         {:messages (:posts (detail tx owner {:space space}))
                                          :work (vec (for [link (children @tx :link/space (d/entid @tx [:space/id space]))
                                                           :when (= bot (:bot/id (:link/bot link)))] (summary (:link/thread link))))})))})
                  :sandbox (when-not (:runner? sandbox)
                             (into {} (for [op (:tools sandbox)]
                                        [op (fn [_ call] (m/via m/blk (operate host thread op (:args call))))])))
                  (:private :native)
                  (execution/private-tasks
                    (assoc @work-host :session-ref session-ref :conn conn
                           :personal-offers #((:offers sandbox) @conn %)
                           :child? (fn [parent child] (= parent (:thread/id (:thread/private-parent (d/entity @conn [:thread/id child])))))
                           :private-work (fn [_ parent]
                                           (let [db @conn]
                                             (mapv summary (children db :thread/private-parent (d/entid db [:thread/id parent]))))))
                    thread scope config)))
        evaluate (fn [_ {:keys [owner bot] :as scope} code]
                   (require! (and (allowed? id scope) (not (false? (get-in (owned! @conn owner bot) [:settings :memory?]))))
                             :memory_disabled)
                   ((:evaluate memories) (memory/bot-uid bot) {} code))]
    (execution/options (assoc host :scope-tasks tasks :allowed? allowed? :operate! operate :evaluate-memory evaluate)
                       id config)))
