(ns com.zihao.my-agent-missionary.native-delivery
  (:require [com.zihao.agent-collaboration.interface :as collaboration]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session.interface.datalevin :as sessions]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.my-agent-missionary.spaces.conversation :as conversation]
            [datalevin.core :as d]))

(defn- check! [ok]
  (when-not ok (throw (ex-info "Delivery not authorized" {:code :delivery_not_authorized}))))

(defn- source! [db {:keys [from generation scope]}]
  (let [t (d/entity db [:thread/id from]) actor (:actor scope)]
    (check! (and (= :native (:thread/provider t)) (= :ready (:thread/creation t))
                 (not (:thread/archived? t)) (not (:thread/stopping? t))
                 (if actor
                   (and (= from (:session actor)) (:generation actor)
                        (= generation (:generation actor) (inbox/subscription-generation db t))
                        (= (:user-id scope) (:user/id (:bot/owner (:thread/bot t))))
                        (= (:bot actor) (:bot/id (:thread/bot t)))
                        (= (:space actor) (get-in t [:thread/metadata :config :collaboration :space])))
                   (and (= (:user-id scope) (:user/id (:thread/owner t))) (:user/active? (:thread/owner t))
                        (= generation (:writer-generation (:thread/control t)))
                        (not (:thread/ever-shared? t))
                        (or (not= :sandbox (:thread/kind t)) (inbox/sandbox-admitted? db t))))))
    t))

(defn- payload! [tx {:keys [from to message scope time] :as request}]
  (source! @tx request)
  (let [t (d/entity @tx [:thread/id to])]
    (check! (and (= :native (:thread/provider t)) (#{:creating :ready} (:thread/creation t))
                 (or (not= :sandbox (:thread/kind t)) (= :creating (:thread/creation t))
                     (inbox/sandbox-admitted? @tx t))))
    (if (and (:actor scope) (= :creating (:thread/creation t)))
      (let [initial (:native/initialization t) text (:text message)]
        (check! (and (= (:actor scope) (:actor initial)) (= (:link-generation scope) (:link-generation initial))
                     (string? text) (not (clojure.string/blank? text)) (<= (count text) 16384)))
        true)
      (sessions/prepare-mail! tx (merge scope message {:kind :agent :from-thread from :session-id to :time time})))))

(defn input [uid from {:keys [turn round writer-generation]} call text]
  (check! (and (nat-int? turn) (nat-int? round) (string? (:id call)) (seq (:id call))))
  {:from from :scope {:user-id uid} :generation writer-generation
   :call [writer-generation turn round (:id call)]
   :message {:text text :origin {:turn turn :round round :tool-call-id (:id call)}}})

(defn- receipt [conn {:keys [to request-id]}]
  (let [t (d/entity @conn [:thread/id to])]
    {:thread-id to :handle (second (:thread/handle-key t)) :title (:thread/title t) :request-id request-id}))

(defn send! [conn input handle]
  (let [target (directory/by-handle @conn (get-in input [:scope :user-id]) handle)]
    (when-not target (throw (ex-info "Unknown Thread" {:code :unknown_thread})))
    (let [initial (:native/initialization target)
          input (if (and (get-in input [:scope :actor]) (= :creating (:thread/creation target)))
                  (assoc-in input [:scope :link-generation] (:link-generation initial)) input)]
      (receipt conn (collaboration/send! {:conn conn :authorize! payload!} (assoc input :to (:thread/id target)))))))

(defn spawn! [conn input {:keys [user-id title handle parent-session-id config] :as row}]
  (let [{:keys [kind bot]} (:collaboration config)
        actor (get-in input [:scope :actor])
        input (cond-> input
                (:machine row) (assoc :create {:sandbox? true})
                actor (assoc-in [:scope :link-generation] (str (random-uuid))))
        authorize! (fn [tx {:keys [to] :as request}]
                     (let [sender (source! @tx request)
                           t (d/entity @tx [:thread/id to])]
                       (check! (= user-id (get-in request [:scope :user-id])))
                       (when bot
                         (check! (= bot (:bot/id (:thread/bot sender))))
                         (when (= :native (:thread/kind sender))
                           (check! (and (nil? (:thread/private-parent (:thread/private-parent sender)))
                                        (< (count (d/datoms @tx :ave :thread/private-parent (:db/id sender))) 4))))
                         (d/transact! tx (cond-> [[:db/add (:db/id t) :thread/bot [:bot/id bot]]]
                                           parent-session-id (conj [:db/add (:db/id t) :thread/private-parent (:db/id sender)]))))
                       (if actor
                         (check! (and (= :sandbox kind) (seq (get-in request [:message :text]))))
                         (payload! tx request))
                       (d/transact! tx [[:db/add (:db/id t) :native/initialization
                                         (cond-> row
                                           kind (assoc-in [:config :collaboration :work-id] to)
                                           actor (assoc :actor actor :link-generation (get-in request [:scope :link-generation]))) ]])
                       true))]
    (receipt conn (collaboration/spawn! {:conn conn :authorize! authorize!}
                    (assoc input :identity {:owner user-id :title title :handle handle :parent parent-session-id
                                            :kind kind :provider :native})))))

(defn- initialize! [{:keys [conn sessions catalogue resolve-agent! freeze-model! sandbox]} {:keys [to scope] :as request}]
  (let [target (d/entity @conn [:thread/id to])
        {:keys [runner-id workdir agent-id model-id user-id machine] :as row} (:native/initialization target)]
    (source! @conn request)
    (check! row)
    (when runner-id
      ((:validate-directory! ((:for-user catalogue) user-id)) runner-id workdir))
    (when (and agent-id (not= agent-id (str "bot:" (get-in row [:config :collaboration :bot]))))
      (resolve-agent! user-id agent-id))
    (when model-id (freeze-model! user-id model-id (get-in row [:config :effort])))
    (when-not (:thread/control target)
      ((:initialize-reserved! sessions) to row))
    (when (and machine (not (d/entid @conn [:sandbox/thread (:db/id target)])))
      ((:allocate! sandbox) {:owner user-id :thread to :machine machine :actor (:actor scope)
                             :link-generation (:link-generation scope)}))))

(defn deliver! [{:keys [conn wake!] :as host} {:keys [op to scope request-id] :as request}]
  (let [at (volatile! (if (= op :spawn) :create :message))]
    (try
      (when-not (d/entid @conn [:inbox/id request-id])
        (when (= op :spawn) (initialize! host request))
        (vreset! at :message)
        (d/with-transaction [tx conn]
          (inbox/enqueue! tx (:user-id scope) to request-id :agent :enqueue (payload! tx request))))
      (wake! to)
      {:status :accepted}
      (catch Exception e
        (if (d/entid @conn [:inbox/id request-id])
          {:status :accepted}
          (let [reason (:code (ex-data e))]
            {:status :rejected :at @at :reason (or reason :delivery_failed)
             :retryable? (= :runner_offline reason)}))))))

(defn notify! [conn wake! {:keys [recipient receipt-id time request-id] :as notice}]
  (when (d/with-transaction [tx conn]
          (let [t (d/entity @tx [:thread/id recipient])
                conversation? (= :conversation (:thread/kind t))
                generation (when conversation? (inbox/subscription-generation @tx t))
                original (:outbox/request (d/entity @tx [:outbox/id request-id]))
                uid (or (:user/id (:thread/owner t)) (:user/id (:bot/owner (:thread/bot t))))
                kind (if generation :space :delivery-failed)]
            ;; Never give an old subscription's report to a replacement subscription.
            (when (or (not conversation?) (and generation (= generation (:generation original))))
              (inbox/enqueue! tx uid recipient receipt-id kind :enqueue
                              {:time time :source (cond-> {:kind kind :label "系统"} generation (assoc :generation generation))
                               :text (str "Delivery report: " (pr-str (select-keys notice [:status :request-id :at :reason :terminated])))}))))
    (wake! recipient)))

(defn worker [{:keys [conn sessions] :as host} report!]
  (let [wake! (partial conversation/wake! sessions)]
    {:conn conn :report! report!
     :deliver! (partial deliver! (assoc host :wake! wake!))
     :replayable? #(and (= :native (:provider %))
                        (or (not (get-in % [:create :sandbox?]))
                            (d/entid @conn [:inbox/id (:request-id %)])))
     :notify-sender! (partial notify! conn wake!)
     :on-settle! (fn [tx request state result]
                   (collaboration/on-settle! tx request state result)
                   (when (and (= :spawn (:op request)) (#{:accepted :rejected} state))
                     (when-let [eid (d/entid @tx [:thread/id (:to request)])]
                       (d/transact! tx (cond-> [[:db/retract eid :native/initialization]]
                                         (and (= :rejected state) (not= :message (:at result)))
                                         (conj [:db/retract eid :thread/private-parent]))))))}))
