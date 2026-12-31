(ns com.zihao.agent-session.interface.datalevin
  "Session persistence for the Datalevin host, including frozen SQLite imports."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [com.zihao.agent-db.interface :as db]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.compaction :as compaction]
            [com.zihao.agent-session.context-revision :as revision]
            [com.zihao.agent-session.datalevin-history :as history]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.agent-session.mail :as mail]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-session.tag :as tag]
            [com.zihao.agent-session.tool-result :as tool]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.util UUID]))

(defn- rows [db sql & args]
  (jdbc/execute! db (into [sql] args) {:builder-fn rs/as-unqualified-lower-maps}))

(defn- present [m] (into {} (remove (comp nil? val)) m))

(def ^:private summary-fields
  {:id :thread/id :title :thread/title :agent-id :thread/agent-id :model-id :thread/model-id
   :model-label :thread/model-label :workdir :thread/workdir :parent-session-id :thread/parent-id
   :fork-position :thread/fork-position :forked? :thread/forked? :archived? :thread/archived?
   :hidden? :thread/hidden? :created-at :thread/created-at :activity-at :thread/activity-at
   :status :thread/status :stopping? :thread/stopping? :execution-held? :thread/held?
   :waiting-for-answer? :thread/waiting-for-answer?})

(defn- provider [config]
  (let [runtime (:runtime config)]
    (cond
      (not (map? config)) :unknown
      (nil? runtime) :native
      :else (case (:kind runtime)
              (:builtin "builtin") :native
              (:dsh "dsh") :dsh
              (:agy "agy") :agy
              :unknown))))

(defn require-drained! [db names]
  (doseq [tool names dt (d/datoms db :ave :call/name tool)
          :let [call (d/entity db (:e dt)) turn (:round/turn (:call/round call))]
          :when (and (#{:running :paused} (:turn/status turn))
                     (not (d/entid db [:result/call (:e dt)])))]
    (throw (ex-info "Drain outstanding collaboration calls before upgrading"
                    {:code :outstanding_tool :tool tool :thread (:thread/id (:turn/thread turn))}))))

(def directory-migration
  {:transform (fn [db]
                (for [dt (d/datoms db :ave :thread/id)
                      :let [t (d/entity db (:e dt))]
                      :when (not (:thread/provider t))]
                  {:db/id (:e dt) :thread/creation :ready
                   :thread/provider (if (:thread/control t)
                                      (provider (:config (:thread/metadata t))) :unknown)}))})

(defn- thread-record [{:keys [id user_id metadata_edn summary_edn control_edn]}]
  (let [metadata (edn/read-string metadata_edn)
        {:keys [runner-id handle] :as summary} (edn/read-string summary_edn)
        kind (get-in metadata [:config :collaboration :kind] :personal)]
    (when-not (and (= id (:id summary)) (= user_id (get-in metadata [:config :user-id] user_id)))
      (throw (ex-info "Thread identity conflict" {})))
    (present (merge (into {} (for [[k attr] summary-fields] [attr (get summary k)]))
                    {:thread/owner (when-not (= :conversation kind) [:user/id user_id]) :thread/metadata metadata
                     :thread/control (edn/read-string control_edn) :thread/kind kind
                     :thread/provider (provider (:config metadata)) :thread/creation :ready
                     :thread/runner (when runner-id [:runner/id runner-id])
                     :thread/handle-key (when handle [user_id handle])}))))

(defn- summary [db eid]
  (let [row (d/pull db (into [:thread/handle-key {:thread/runner [:runner/id]} {:thread/bot [:bot/id]}
                              {:thread/tags [:tag/id :tag/name]}] (vals summary-fields)) eid)]
    (cond-> (into {:tags (mapv :tag/id (sort-by (juxt (comp str/lower-case :tag/name) :tag/name) (:thread/tags row)))}
                  (for [[k attr] summary-fields :when (contains? row attr)] [k (get row attr)]))
      (:thread/runner row) (assoc :runner-id (get-in row [:thread/runner :runner/id]))
      (:thread/handle-key row) (assoc :handle (second (:thread/handle-key row)))
      (:thread/bot row) (assoc :bot-id (get-in row [:thread/bot :bot/id])))))

(defn summaries [snapshot uid]
  (when-let [threads (directory/owned snapshot uid)]
    (into {} (for [t threads :when (history/initialized? t)
                   :let [s (summary snapshot (:db/id t))]] [(:id s) s]))))

(defn- legacy-id [thread turn address]
  ;; Only for converting a frozen snapshot. New insertions always get fresh IDs.
  (str (UUID/nameUUIDFromBytes (.getBytes (pr-str [thread turn address]) "UTF-8"))))

(defn messages [snapshot uid thread-id]
  (let [thread (d/entity snapshot [:thread/id thread-id])
        owner (:thread/owner thread)]
    (when (and (:user/active? owner) (= uid (:user/id owner)))
      (->> (d/datoms snapshot :ave :message/thread (:db/id thread))
           (map #(d/pull snapshot [:message/id :message/role :message/position :message/content
                                   :message/origin :message/copied-from :message/created-at :message/attachments :message/files
                                   :message/annotations :message/source-kind :message/source-details :message/external-id
                                   {:message/turn [:turn/number]} {:message/round [:round/number :round/status]}] (:e %)))
           (remove #(#{:thinking :tool} (:message/role %)))
           (sort-by (juxt #(get-in % [:message/turn :turn/number]) :message/position))
           vec))))

(defn- copy-lineage! [conn threads]
  (let [by-id (into {} (map (fn [{:keys [id user_id summary_edn]}]
                              [id (assoc (edn/read-string summary_edn) :owner user_id)]) threads))
        copies (for [[id {:keys [owner fork-position parent-session-id]}] by-id
                     :when (and fork-position (= owner (:owner (by-id parent-session-id))))
                     :let [{:keys [turn-id round-id mode]} fork-position
                           address (fn [m] [(get-in m [:message/turn :turn/number]) (:message/position m)])
                           parent (into {} (map (juxt address identity)) (messages @conn owner parent-session-id))]
                     m (messages @conn owner id)
                     :let [[t :as pos] (address m) r (get-in m [:message/round :round/number])
                           original (parent pos)]
                     :when (and original (not (:message/external-id m))
                                (or (< t turn-id) (and (= t turn-id) (or (nil? r) (< r round-id)
                                                                         (and (= :branch mode) (= r round-id)))))
                                (= (dissoc m :message/id :message/origin)
                                   (dissoc original :message/id :message/origin)))]
                 [(:message/id m) (:message/id original)])
        parents (into {} copies)]
    (d/transact! conn (mapv (fn [[id parent]]
                              {:db/id [:message/id id] :message/copied-from parent
                               :message/origin (loop [p parent seen #{id}]
                                                 (when (seen p) (throw (ex-info "Cyclic copy lineage" {})))
                                                 (if-let [next-id (parents p)] (recur next-id (conj seen p)) p))}) parents))))

(defn- message [thread turn position id {:keys [text time source annotations images attachments role external-id round details]}]
  (present {:message/id id :message/origin id :message/thread [:thread/id thread]
            :message/turn turn :message/position position :message/round round
            :message/role (or role :user) :message/source-kind (or (:kind source) :unknown)
            :message/source-thread-id (:thread-id source) :message/source-details (or details source)
            :message/external-id external-id :message/created-at time
            :message/attachments images :message/files attachments :message/annotations annotations
            (if (#{:thinking :tool} role) :message/internal-content :message/content) text}))

(defn- round-records [turn r round outputs]
  (let [{:keys [result started-at ended-at error status]} round
        calls (:tool-calls result)
        rid (or (:db/id round) (str turn "/r/" r))
        model-state (dissoc round :db/id :status :started-at :ended-at :error)]
    (when-not (every? (set (map :id calls)) (keys outputs))
      (throw (ex-info "Tool output without matching call" {})))
    (cons (present {:db/id rid :round/turn turn :round/number r :round/status status
                    :round/started-at started-at :round/ended-at ended-at :round/error error
                    :round/model-state (cond-> model-state result (update :result dissoc :text :tool-calls))})
          (mapcat (fn [ordinal {:keys [id name] :as call}]
                    (let [cid (str rid "/c/" ordinal)]
                      (cond-> [{:db/id cid :call/round rid :call/id id :call/name name
                                :call/ordinal ordinal :call/request (dissoc call :id :name)}]
                        (contains? outputs id) (conj {:result/call cid :result/output (get outputs id)}))))
                  (range) calls))))

(defn- turn-records [thread t turn rounds outputs]
  (let [{:keys [status started-at ended-at cancellation user-messages external-items]} turn
        tid (str "t/" t)
        answers (for [[r {:keys [result ended-at]}] rounds :when (not (str/blank? (:text result)))]
                  [[:round r] {:role :assistant :round (str tid "/r/" r) :text (:text result)
                               :source {:kind :model} :time ended-at}])
        external (for [[id item] (sort-by (comp :ordinal val) external-items) :when (:final? item)]
                   [[:external id] {:role (or (:role item) :assistant) :text (:text item) :time (:time item)
                                    :external-id id :source {:kind :external} :details (dissoc item :text)}])
        inputs (map-indexed (fn [i input] [[:input i] (select-keys input [:text :time :source :images :attachments :annotations])]) user-messages)]
    (when (and (some? (:answer turn)) (not= (:answer turn) (get-in (last rounds) [1 :result :text])))
      (throw (ex-info "Turn answer differs from final Round" {})))
    (concat [(present {:db/id tid :turn/thread [:thread/id thread] :turn/number t :turn/status status
                       :turn/started-at started-at :turn/ended-at ended-at :turn/cancellation cancellation
                       :turn/execution-state (not-empty (cond-> (dissoc turn :user-messages :status :started-at
                                                                      :ended-at :cancellation :external-items)
                                                         (some? (:answer turn)) (dissoc :answer)))})]
            (mapcat (fn [[r row]] (round-records tid r row (get outputs [t r]))) rounds)
            (map-indexed (fn [pos [address input]] (message thread tid pos (legacy-id thread t address) input))
                         (concat inputs answers external)))))

(defn- import-history! [conn source id]
  (let [turns (rows source "SELECT turn_id,turn_edn FROM turns WHERE session_id=? ORDER BY turn_id" id)
        rounds (group-by :turn_id (rows source "SELECT * FROM rounds WHERE session_id=? ORDER BY turn_id,round_id" id))
        outputs (reduce (fn [m {:keys [turn_id round_id tool_id output_edn]}]
                          (assoc-in m [[turn_id round_id] tool_id] (edn/read-string output_edn)))
                        {} (rows source "SELECT * FROM tool_results WHERE session_id=?" id))
        history (mapcat (fn [{:keys [turn_id turn_edn]}]
                          (turn-records id turn_id (edn/read-string turn_edn)
                                        (mapv (fn [r] [(:round_id r) (edn/read-string (:round_edn r))])
                                              (get rounds turn_id)) outputs)) turns)
        executions (for [{:keys [execution_id turn_id round_id started_at snapshot_edn]}
                         (rows source "SELECT * FROM session_executions WHERE session_id=?" id)]
                     {:execution/id execution_id :execution/turn (str "t/" turn_id) :execution/round-number round_id
                      :execution/started-at started_at :execution/snapshot (edn/read-string snapshot_edn)})
        cuts (for [{:keys [sequence cut_turn_id cut_round_id record_edn]}
                   (rows source "SELECT * FROM session_compactions WHERE session_id=?" id)]
               {:compaction/thread [:thread/id id] :compaction/sequence sequence :compaction/cut-turn cut_turn_id
                :compaction/cut-round cut_round_id :compaction/record (edn/read-string record_edn)})]
    (d/transact! conn (vec (concat history executions cuts)))))

(def ^:private history-tables
  ;; Executions can precede the first Round; their required parent is the Turn.
  [["sessions" :thread/id nil]
   ["deleted_sessions" :tombstone/thread-id nil]
   ["session_summaries" :thread/id "sessions p ON p.id=c.id AND p.user_id=c.user_id"]
   ["turns" :turn/number "sessions p ON p.id=c.session_id"]
   ["rounds" :round/number "turns p USING(session_id,turn_id)"]
   ["tool_results" :result/call "rounds p USING(session_id,turn_id,round_id)"]
   ["session_executions" :execution/id "turns p USING(session_id,turn_id)"]
   ["session_compactions" :compaction/sequence "sessions p ON p.id=c.session_id"]])

(defn import-threads! [conn source]
  (doseq [[table _ parent] history-tables :when parent]
    (when (seq (rows source (str "SELECT 1 FROM " table " c LEFT JOIN " parent " WHERE p.rowid IS NULL LIMIT 1")))
      (throw (ex-info "Orphaned session history" {:table table}))))
  (let [threads (rows source "SELECT s.*, i.summary_edn FROM sessions s LEFT JOIN session_summaries i
                              ON s.id=i.id AND s.user_id=i.user_id ORDER BY s.id")
        deleted (rows source "SELECT id FROM deleted_sessions")
        high (:n (first (rows source "SELECT coalesce(max(execution_id),0) n FROM session_executions")))]
    (d/transact! conn (into [{:counter/key "execution" :counter/last high}]
                            (concat (map thread-record threads) (map #(hash-map :tombstone/thread-id (:id %)) deleted))))
    (doseq [{:keys [id]} threads] (import-history! conn source id))
    (copy-lineage! conn threads)
    (let [counts (into {} (for [[table attr] history-tables
                                :let [expected (:n (first (rows source (str "SELECT count(*) n FROM " table))))
                                      actual (count (d/datoms @conn :ave attr))]]
                            (do (when-not (= expected actual)
                                  (throw (ex-info "Session history count mismatch" {:table table :expected expected :actual actual})))
                                [table actual])))]
      {:threads (count threads) :deleted (count deleted) :counts counts})))

(defn import-tags! [conn source]
  (let [tags (rows source "SELECT * FROM account_tags")
        links (rows source "SELECT st.*,t.user_id AS owner,s.user_id AS recipient FROM session_tags st
                            LEFT JOIN account_tags t ON t.id=st.tag_id LEFT JOIN sessions s ON s.id=st.session_id")]
    (when-not (every? #(and (:owner %) (= (:owner %) (:recipient %))) links)
      (throw (ex-info "Foreign or missing tag" {})))
    (d/transact! conn (mapv (fn [{:keys [id user_id name color created_at]}]
                              {:tag/id id :tag/owner [:user/id user_id] :tag/name name
                               :tag/color color :tag/created-at created_at}) tags))
    (d/transact! conn (mapv (fn [{:keys [session_id tag_id]}]
                              [:db/add [:thread/id session_id] :thread/tags [:tag/id tag_id]]) links))
    {:tags (count tags) :links (count links)}))

(defn- summary-values [thread ks]
  (into {} (for [k ks] [k (get thread (summary-fields k))])))

(defn- summary-delta [before fields]
  (into {} (remove (fn [[k v]] (= v (get before k)))) fields))

(defn- check! [ok code]
  (when-not ok (throw (ex-info (name code) {:code code}))))

(defn- create! [conn id {:keys [user-id runner-id config] :as metadata} control now options]
  (d/with-transaction [tx conn]
    (let [db @tx owner (d/entity db [:user/id user-id])
          existing (d/entity db [:thread/id id])]
      (check! (and (:user/active? owner) (= user-id (:user-id config user-id))) :session_not_found)
      (check! (not (d/entid db [:tombstone/thread-id id])) :session_deleted)
      (when (:reserved? options)
        (check! (and (= :native (:thread/provider existing))
                     (= user-id (:user/id (:thread/owner existing)))
                     (= (:parent-session-id metadata) (:thread/parent-id existing))
                     (= :native (provider (or config {})))
                     (#{:creating :ready} (:thread/creation existing))) :session_binding_conflict))
      (if (and existing (not (and (:reserved? options) (= :creating (:thread/creation existing)))))
        (let [saved (get (summaries db user-id) id)]
          (check! saved :session_not_found)
          (doseq [k [:runner-id :workdir :agent-id :model-id :parent-session-id] :when (contains? metadata k)]
            (check! (= (get saved k) (get metadata k)) :session_binding_conflict)))
        (let [handle (or (second (:thread/handle-key existing))
                         (directory/allocate db user-id (or (:handle metadata) (:title metadata))))
              now (or (:thread/created-at existing) now)
              bot-id (get-in config [:collaboration :bot])
              fixed (assoc (select-keys metadata [:config :agent-id :parent-session-id])
                           :binding (not-empty (select-keys metadata [:runner-id :workdir])) :forked? false :handle handle)
              summary (merge (select-keys metadata [:title :runner-id :workdir :agent-id :model-id :model-label :hidden? :parent-session-id])
                             {:id id :handle handle :created-at now :activity-at now :status :waiting :tags []
                              :archived? false :forked? false :stopping? false :waiting-for-answer? false})]
          (when runner-id
            (check! (= user-id (:user/id (:runner/paired-user (d/entity db [:runner/id runner-id])))) :runner_not_paired))
          (when bot-id
            (check! (= user-id (:user/id (:bot/owner (d/entity db [:bot/id bot-id])))) :bot_not_found))
          (when-let [parent (:parent-session-id metadata)]
            (let [p (d/entity db [:thread/id parent])]
              (check! (= user-id (:user/id (:thread/owner p))) :session_not_found)
              (when bot-id
                (check! (and (#{:native :private} (:thread/kind p)) (not (:thread/ever-shared? p))
                             (= bot-id (:bot/id (:thread/bot p)))) :unknown_thread)
                (when (= :native (:thread/kind p))
                  (check! (nil? (:thread/private-parent (:thread/private-parent p))) :delegation_depth_limit)
                  (check! (< (count (remove #(= (:e %) (:db/id existing))
                                            (d/datoms db :ave :thread/private-parent (:db/id p)))) 4) :delegation_child_limit)))))
          (when-let [validate! (and (:agent-id metadata) (:validate-agent! options))] (validate! user-id (:agent-id metadata)))
          (d/transact! tx [(merge (into {} (for [[k attr] summary-fields :when (some? (get summary k))] [attr (get summary k)]))
                                  (cond-> {:thread/owner (:db/id owner) :thread/handle-key [user-id handle]
                                           :thread/kind (get-in config [:collaboration :kind] :personal)
                                           :thread/provider (provider (or config {})) :thread/creation :ready
                                           :thread/metadata fixed :thread/control control}
                                    existing (assoc :db/id (:db/id existing))
                                    bot-id (assoc :thread/bot [:bot/id bot-id])
                                    (and bot-id (:parent-session-id metadata)) (assoc :thread/private-parent [:thread/id (:parent-session-id metadata)])
                                    runner-id (assoc :thread/runner [:runner/id runner-id])))])
          (when-let [created! (:on-create! options)] (created! tx id metadata))
          summary)))))

(defn create-conversation! [tx id {:keys [user-id config] :as metadata} now]
  ;; A Space conversation belongs to the subscription, not the billing account.
  (let [{:keys [owner bot kind]} (:collaboration config)
        b (d/entity @tx [:bot/id bot])]
    (check! (and (= :conversation kind) (= user-id (str "space:" owner))
                 (= owner (:user/id (:bot/owner b))) (:user/active? (:bot/owner b))
                 (not (d/entid @tx [:thread/id id])) (not (d/entid @tx [:tombstone/thread-id id]))) :session_binding_conflict)
    (d/transact! tx [{:thread/id id :thread/kind :conversation :thread/bot (:db/id b)
                      :thread/provider :native :thread/creation :ready
                      :thread/hidden? true :thread/control store/initial-control :thread/status :waiting
                      :thread/created-at now :thread/activity-at now
                      :thread/metadata (select-keys metadata [:config :agent-id])}])))

(defn- unanswered [db rid]
  (some #(when (and (= "ask_user_question" (:call/name %)) (not (d/entid db [:result/call (:db/id %)]))) true)
        (history/children db :call/round rid)))

(defn- apply-event! [tx thread c now {:keys [kind turn round result id output record] :as event}]
  (let [db @tx sid (:thread/id thread) uid (history/execution-user db thread) eid (:db/id thread)
        t (d/entity db [:turn/key [eid (:turn c)]]) tid (:db/id t)
        r (when tid (d/entity db [:round/key [tid (:round c)]])) rid (:db/id r)]
    (when (some? turn) (check! (= turn (:turn c)) :stale_turn))
    (when (and (some? round) (not= kind :round/started))
      (check! (and (:active? c) rid (= round (:round c))) :stale_round))
    (when (and (= "external" (namespace kind)) (not= :external/started kind))
      (check! (and (:active? c) (= :running (:turn/status t))) :stale_turn)
      (when-let [n (:sequence event)]
        (check! (= n (inc (:external-sequence c 0))) :stale_external_event)))
    (case kind
      :external/started
      (do (check! (and (not t) (not (:active? c)) (not (:thread/archived? thread))) :stale_turn)
          (d/transact! tx (into [{:db/id "external" :turn/thread eid :turn/number turn
                                  :turn/status :running :turn/started-at now}]
                                (map-indexed (fn [pos input]
                                               (message sid "external" pos (str (random-uuid))
                                                        (assoc (select-keys input [:text :images :attachments :annotations :time])
                                                               :source {:kind :human :user-id uid}))) (:messages event))))
          (-> c (assoc :active? true :external-execution (:execution event) :external-sequence 0)
              (assoc-in [:state :status] :running)))
      :external/cursor c
      :external/conversation (assoc c :external-conversation-id (:conversation-id event))
      :external/item
      (let [ms (history/children db :message/turn tid)]
        (check! (and (:final? result) (not-any? #(= id (:message/external-id %)) ms)) :stale_external_event)
        (d/transact! tx [(message sid tid (count ms) (str (random-uuid))
                                  {:role (:role result :assistant) :text (:text result) :time (:time result now)
                                   :source {:kind :external} :details (dissoc result :text) :external-id id})]) c)
      :external/usage
      (do (d/transact! tx [{:db/id tid :turn/execution-state (assoc-in (:turn/execution-state t) [:external-usage id] result)}])
          (assoc c :last-usage result))
      :external/ended
      (do (d/transact! tx [{:db/id tid :turn/status (:status event) :turn/ended-at now}])
          (-> c (assoc :active? false :turn (inc turn)) (dissoc :external-execution :external-sequence)
              (assoc-in [:state :status] :waiting)))
      :input/queued
      (do (when-not (:stopping? event)
            (let [queued (mapv :message (filter #(= :human (:kind %)) (inbox/pending db sid)))
                  messages (:messages event)]
              (when-not (:inbox-message event)
                (check! (= queued (take (count queued) messages)) :pending_batch_conflict))
              (doseq [msg (if-let [msg (:inbox-message event)] [msg] (drop (count queued) messages))]
                (inbox/admit-human! tx uid sid (str (random-uuid)) msg))))
          (-> c (assoc :stopping? (boolean (:stopping? event)))
              (assoc-in [:state :stopping?] (boolean (:stopping? event)))))
      :turn/started
      (let [batch (or (:inbox-batch event) (inbox/pending db sid))]
        (check! (and (not t) (= (:messages event) (mapv :message batch))) :pending_batch_conflict)
        (when-not (and (= uid (history/admitted-user db thread)) (integer? (:turn c))
                       (not (:active? c)) (not (:stopping? c)) (not (:thread/held? thread)))
          (throw (ex-info "Thread not admitted" {})))
        (inbox/consume-prefix! tx sid batch)
        (d/transact! tx (into [{:db/id "turn" :turn/thread eid :turn/number (:turn c)
                                :turn/status :running :turn/started-at now}]
                              (map-indexed (fn [i item]
                                             (message sid "turn" i (str (random-uuid))
                                                      (select-keys (:message item) [:text :time :source :images :attachments :annotations])))
                                           batch)))
        (-> c (assoc :active? true :round 0) (assoc-in [:state :status] :running)))
      :round/started
      (do (check! (and (:active? c) (= :running (:turn/status t))
                       (or (and (= (:round c) round) (or (nil? rid) (= :running (:round/status r))))
                           (and (= (inc (:round c)) round) (= :completed (:round/status r))
                                (every? #(d/entid db [:result/call (:db/id %)]) (history/children db :call/round rid)))))
                  :stale_round)
          (when-not (d/entid db [:round/key [tid round]])
            (d/transact! tx [{:round/turn tid :round/number round :round/status :running :round/started-at now}]))
          (assoc (dissoc c :regenerate?) :round round))
      :round/completed
      (let [_ (check! (= :running (:round/status r)) :stale_round)
            data (round-records tid round (assoc (:round/model-state r) :db/id rid :status :completed :ended-at now
                                                :started-at (:round/started-at r) :result result
                                                ::compaction/context-epoch (or (::compaction/context-epoch event)
                                                                               (:compaction-sequence c) 0)) {})]
        (d/transact! tx (cond-> (vec data)
                          (not (str/blank? (:text result)))
                          (conj (message sid tid (count (d/datoms db :ave :message/turn tid)) (str (random-uuid))
                                         {:role :assistant :source {:kind :model} :text (:text result) :time now :round rid}))))
        (cond-> c (:usage result) (assoc :last-usage (:usage result))))
      :tool/completed
      (let [call (d/entid db [:call/key [rid id]])
            _ (check! (and call (= :completed (:round/status r))) :stale_call)
            saved (d/entity db [:result/call call]) value (tool/normalize output)]
        (if saved (check! (= value (tool/normalize (:result/output saved))) :tool_result_conflict)
            (d/transact! tx [{:result/call call :result/output value}])) c)
      :round/failed
      (do (check! (= :running (:round/status r)) :stale_round)
          (d/transact! tx [{:db/id rid :round/status :failed :round/ended-at now :round/error (:error event)}
                           {:db/id tid :turn/status :paused}]) c)
      :round/retried
      (do (check! (= :failed (:round/status r)) :stale_round)
          (d/transact! tx [[:db/retract rid :round/error] [:db/retract rid :round/ended-at]
                           {:db/id rid :round/status :running} {:db/id tid :turn/status :running}]) c)
      :context/revised
      (do (d/transact! tx [{:db/id rid :round/model-state (assoc (:round/model-state r) ::revision/overflow record)}]) c)
      :context/compacted
      (do (check! (= (:sequence record) (inc (or (:compaction-sequence c) 0))) :stale_compaction)
          (d/transact! tx [{:compaction/thread eid :compaction/sequence (:sequence record)
                            :compaction/cut-turn (get-in record [:cut :turn-id])
                            :compaction/cut-round (get-in record [:cut :round-id]) :compaction/record record}])
          (assoc c :compaction-sequence (:sequence record)))
      (:turn/completed :turn/interrupted :turn/cancelled :turn/failed)
      (let [status (keyword (name kind))]
        (check! (and (:active? c) tid) :stale_turn)
        (when-not (#{:cancelled :failed} status)
          (check! (and (= :completed (:round/status r))
                       (every? #(d/entid db [:result/call (:db/id %)]) (history/children db :call/round rid))) :incomplete_round))
        (d/transact! tx (cond-> [(present {:db/id tid :turn/status status :turn/ended-at now
                                          :turn/cancellation (get-in event [:turn-state :cancellation])})]
                          (and (= status :completed) (nil? (:answer event)))
                          (conj [:db/add tid :turn/execution-state (assoc (:turn/execution-state t) :answer nil)])
                          (= :running (:round/status r)) (conj {:db/id rid :round/status status :round/ended-at now})))
        (cond-> (assoc c :active? false :turn (inc turn) :round 0)
          (#{:cancelled :failed} status) (assoc-in [:state :status] :waiting)))
      (:execution/held :execution/resumed)
      (let [held (= :execution/held kind)] (-> c (assoc :held? held) (assoc-in [:state :execution-held?] held)))
      :annotation/drafts-changed c
      :loop/waiting (assoc-in c [:state :status] :waiting)
      :loop/recovered
      (do (check! (and (= :failed (get-in c [:state :status])) (or (nil? tid) (= :failed (:turn/status t)))
                       (not (:active? c)) (not (:recovery-required? c))) :session_recovery_required)
          (-> c (assoc :turn (:next-turn event) :round 0) (dissoc :recovery-required?)
              (update :state #(-> % (dissoc :error) (assoc :status :waiting)))))
      :loop/ended
      (do (when (:active? c)
            (d/transact! tx (cond-> [{:db/id tid :turn/status (:status event) :turn/ended-at now}]
                              (= :running (:round/status r)) (conj {:db/id rid :round/status (:status event) :round/ended-at now}))))
          (when-not (= :failed (:status event))
            (when-let [batch (seq (inbox/pending db sid))] (inbox/consume-prefix! tx sid batch)))
          (assoc c :active? false :stopping? false :recovery-required? (:recovery-required? event)
                 :state (assoc (select-keys (:state c) [:annotation-drafts])
                                                                :status (:status event) :stopping? false)))
      (throw (ex-info "Unsupported durable event" {:kind kind})))))

(defn- commit! [conn sid {:keys [kind turn round execution-snapshot] :as event} now opts]
  (d/with-transaction [tx conn]
    (let [thread (d/entity @tx [:thread/id sid]) eid (:db/id thread) actor (history/execution-user @tx thread)
          before (cond-> (:thread/control thread)
                   (= :conversation (:thread/kind thread))
                   (assoc :writer-generation (inbox/subscription-generation @tx thread)))
          _ (check! (and eid (not (d/entid @tx [:tombstone/thread-id sid]))) :session_deleted)
          _ (check! actor :session_not_found)
          _ (check! (= (:writer-generation before) (:writer-generation opts)) :stale_writer)
          ;; Entity attributes are lazy. Capture the index baseline before any event writes.
          old-summary (summary-values thread [:status :waiting-for-answer? :stopping? :execution-held? :activity-at])
          c (cond-> (apply-event! tx thread before now event)
              (and (= "external" (namespace kind)) (:sequence event)) (assoc :external-sequence (:sequence event))
              ;; A compiler Class tag on [] does not round-trip byte-for-byte.
              ;; Datalevin then fails to retract the previous control value.
              (contains? event :annotation-drafts)
              (assoc-in [:state :annotation-drafts] (some-> (:annotation-drafts event) (with-meta nil))))
          t (when (or turn (:active? before)) (d/entity @tx [:turn/key [eid (or turn (:turn before))]]))
          status (if (= :paused (:turn/status t)) :paused (get-in c [:state :status]))
          waiting? (and (:active? c) (not (:stopping? c)) (= :running status)
                        (if (#{:round/completed :tool/completed} kind)
                          (unanswered @tx (d/entid @tx [:round/key [(:db/id t) round]]))
                          (:waiting-for-answer? old-summary)))
          fields (cond-> {:status status :waiting-for-answer? (boolean waiting?) :stopping? (boolean (:stopping? c))}
                   (contains? c :held?) (assoc :execution-held? (:held? c))
                   (#{:input/queued :turn/started :round/completed :tool/completed :turn/cancelled :turn/failed
                      :external/started :external/item :external/ended} kind) (assoc :activity-at now))
          delta (summary-delta old-summary fields)]
      (when execution-snapshot
        (let [n (inc (or (:counter/last (d/entity @tx [:counter/key "execution"])) 0))]
          (d/transact! tx [{:counter/key "execution" :counter/last n}
                           {:execution/id n :execution/turn (:db/id t) :execution/round-number (or round 0)
                            :execution/started-at now :execution/snapshot execution-snapshot}])))
      (d/transact! tx [(into {:db/id eid :thread/control c} (for [[k v] delta] [(summary-fields k) v]))])
      [actor (when-not (= :conversation (:thread/kind thread)) delta) (when (#{:turn/completed :turn/interrupted :turn/cancelled :turn/failed} kind)
                                (present {:session-id sid :turn-id turn :status (:turn/status t) :summary (:answer event)}))])))

(defn- erase-history! [conn uid sid first-removed options]
  (d/with-transaction [tx conn]
    (let [db @tx thread (d/entity db [:thread/id sid]) eid (:db/id thread)
          control (:thread/control thread) deleting? (nil? first-removed)]
      (check! (and (:user/active? (:thread/owner thread)) (= uid (:user/id (:thread/owner thread)))) :session_not_found)
      (check! (and (not (or (:active? control) (:held? control) (:stopping? control)))
                   (#{:waiting :stopped :failed :cancelled} (get-in control [:state :status]))
                   (empty? (inbox/pending db sid))) :session_busy)
      (when-not deleting?
        (check! (and (= :personal (:thread/kind thread)) (not (:external-conversation-id control))
                     (nat-int? first-removed) (d/entid db [:turn/key [eid first-removed]])) :invalid_truncation))
      (when-let [on-delete! (and deleting? (:on-delete! options))] (on-delete! tx sid))
      (when deleting? (check! (not (d/entid @tx [:sandbox/thread eid])) :sandbox_release_required))
      (let [children (fn [attr ids] (mapcat #(map :e (d/datoms db :ave attr %)) ids))
            turns (for [t (history/children db :turn/thread eid)
                        :when (or deleting? (>= (:turn/number t) first-removed))] (:db/id t))
            rounds (children :round/turn turns) calls (children :call/round rounds)
            ;; Retraction detaches evidence refs, never the independent message-id or copy origin.
            removed (concat (children :result/call calls) calls (children :message/turn turns)
                            (children :execution/turn turns) rounds turns
                            (children :compaction/thread [eid])
                            (when deleting?
                              (concat (mapcat #(children % [eid]) [:inbox/thread :link/thread :trigger/thread])
                                      [eid])))]
        (db/retract-targets! tx removed)
        (d/transact! tx [(if deleting?
                           {:tombstone/thread-id sid}
                           {:db/id eid :thread/status :waiting :thread/waiting-for-answer? false
                            :thread/control {:state {:status :waiting} :active? false :stopping? false
                                             :turn first-removed :round 0 :writer-generation (str (random-uuid))}})]))))
  nil)

(defn- fork! [conn uid source-id id {:keys [turn-id round-id mode] :as position} initial now]
  (d/with-transaction [tx conn]
    (let [db @tx source (d/entity db [:thread/id source-id]) eid (:db/id source)
          _ (check! (and (= uid (:user/id (:thread/owner source))) (:user/active? (:thread/owner source))
                         (= :personal (:thread/kind source))) :session_not_found)
          _ (check! (not (d/entid db [:thread/id id])) :session_exists)
          _ (check! (and (nat-int? turn-id) (nat-int? round-id)) :invalid_fork_position)
          turn (d/entity db [:turn/key [eid turn-id]]) _ (check! turn :turn_not_found)
          round (d/entity db [:round/key [(:db/id turn) round-id]]) _ (check! round :round_not_found)
          regen? (= mode :regenerate)
          include? (fn [t r] (or (< t turn-id) (and (= t turn-id) ((if regen? < <=) r round-id))))
          inherited (last (sort-by :compaction/sequence
                            (filter #(include? (:compaction/cut-turn %) (:compaction/cut-round %))
                                    (history/children db :compaction/thread eid))))
          control (cond-> (assoc initial :turn (if regen? turn-id (inc turn-id)))
                    regen? (assoc :round round-id :regenerate? true :active? true :state {:status :running})
                    inherited (assoc :compaction-sequence (:compaction/sequence inherited)))
          metadata (:thread/metadata source)
          attrs (fn [e] (dissoc (d/pull db '[*] (:db/id e)) :db/id))
          temp-id (fn [e] (str "copy/" (:db/id e)))]
      (when-not regen?
        (check! (:result (:round/model-state round)) :fork_incomplete_round)
        (doseq [call (history/children db :call/round (:db/id round))]
          (check! (or (d/entid db [:result/call (:db/id call)])
                      (and (= :cancelled (:turn/status turn)) (= round-id (:round-id (:turn/cancellation turn)))
                           (contains? (:unresolved-tools (:turn/cancellation turn)) (:call/id call)))) :fork_incomplete_tools)))
      (create! tx id (merge (select-keys (summary db eid) [:title :agent-id :model-id :model-label :runner-id :workdir :hidden?])
                            {:user-id uid :config (:config metadata) :handle (:handle metadata) :parent-session-id source-id})
               control now {})
      (let [child (d/entity @tx [:thread/id id]) cid (:db/id child)]
        (d/transact! tx (into [{:db/id eid :thread/forked? true :thread/metadata (assoc metadata :forked? true)}
                               {:db/id cid :thread/fork-position position :thread/status (get-in control [:state :status])
                                :thread/metadata (assoc (:thread/metadata child) :fork-position position)}]
                              (concat (for [tag (:thread/tags source)] [:db/add cid :thread/tags (:db/id tag)])
                                      (when inherited [(-> (attrs inherited) (dissoc :compaction/key) (assoc :compaction/thread cid))]))))
        (doseq [t (history/children db :turn/thread eid) :let [n (:turn/number t)] :when (<= n turn-id)]
          (let [tid (temp-id t) rounds (history/children db :round/turn (:db/id t))
                base {:db/id tid :turn/thread cid :turn/number n}
                node (cond
                       (and (= n turn-id) regen?) (assoc base :turn/status :running :turn/started-at now)
                       (and (= n turn-id) (or (some #(> (:round/number %) round-id) rounds)
                                               (#{:running :paused} (:turn/status t))))
                       (present (assoc base :turn/status :interrupted :turn/started-at (:turn/started-at t)
                                            :turn/ended-at (:round/ended-at round)))
                       :else (merge (dissoc (attrs t) :turn/key) base))]
            (d/transact! tx
              (vec (concat [node]
                     (for [r rounds :when (include? n (:round/number r))]
                       (-> (attrs r) (dissoc :round/key) (assoc :db/id (temp-id r) :round/turn tid)))
                     (when (and regen? (= n turn-id))
                       [{:round/turn tid :round/number round-id :round/status :running :round/started-at now}])
                     (for [r rounds :when (include? n (:round/number r))
                           call (history/children db :call/round (:db/id r))
                           :let [result (d/entity db [:result/call (:db/id call)])]
                           row (cond-> [(-> (attrs call) (dissoc :call/key) (assoc :db/id (temp-id call) :call/round (temp-id r)))]
                                 result (conj {:result/call (temp-id call) :result/output (:result/output result)}))] row)
                     (for [m (history/children db :message/turn (:db/id t)) :let [r (:message/round m)]
                           :when (or (nil? r) (include? n (:round/number r)))]
                       (cond-> (-> (attrs m) (dissoc :message/key) (assoc :message/id (str (random-uuid))
                                   :message/copied-from (:message/id m) :message/thread cid :message/turn tid))
                         r (assoc :message/round (temp-id r)))))))))
        {source-id {:forked? true} id (summary @tx cid)}))))

(defn prepare-mail! [tx {:keys [user-id session-id kind from-thread text origin time message] :as request}]
    (let [recipient (d/entity @tx [:thread/id session-id])
          sender (when (= :agent kind) (d/entity @tx [:thread/id from-thread]))]
      (check! (= user-id (:user/id (:thread/owner recipient))) :session_not_found)
      (check! (and (:user/active? (:thread/owner recipient)) (not (:thread/archived? recipient))) :session_not_found)
      (check! (not (:thread/stopping? recipient)) :session_stopping)
      (check! (not (#{:stopped :cancelled :failed} (:thread/status recipient))) :session_ended)
      (when (= :agent kind)
        (let [{:keys [actor link-generation]} request]
          (check!
            (if actor
              (let [link (d/entity @tx [:link/thread (:db/id recipient)])]
                (and (= from-thread (:session actor)) (:generation actor)
                     (= (:generation actor) (inbox/subscription-generation @tx sender))
                     (= user-id (:user/id (:bot/owner (:thread/bot sender))))
                     (= (:bot actor) (:bot/id (:thread/bot sender)) (:bot/id (:link/bot link)))
                     (= (:space actor) (:space/id (:link/space link)) (get-in sender [:thread/metadata :config :collaboration :space]))
                     link-generation (= link-generation (:link/generation link))))
              (and (= user-id (:user/id (:thread/owner sender))) (not (:thread/ever-shared? sender))
                   (not (:thread/ever-shared? recipient))
                   (or (and (= :personal (:thread/kind sender)) (= :personal (:thread/kind recipient)))
                       (and (:thread/bot sender) (= (:db/id (:thread/bot sender)) (:db/id (:thread/bot recipient)))
                            (or (= (:db/id sender) (:db/id (:thread/private-parent recipient)))
                                (= (:db/id recipient) (:db/id (:thread/private-parent sender))))))))
            :mail_invalid_sender)))
      (let [payload (if sender
                      (mail/message {:user-id user-id :from-thread from-thread :from-handle (second (:thread/handle-key sender))
                                     :origin origin :to-thread session-id :text text
                                     :images (:images request) :attachments (:attachments request)})
                      (assoc (dissoc message :delivery :time) :source {:kind kind}))
            value (cond-> payload time (assoc :time time))]
        value)))

(defn- enqueue-mail! [conn delivery {:keys [user-id session-id kind] :as request} admit!]
  (check! (not= :agent kind) :agent_requires_outbox)
  (d/with-transaction [tx conn]
    (when admit! (admit! tx request))
    (let [value (prepare-mail! tx request)]
      {:id (inbox/enqueue! tx user-id session-id (str (random-uuid)) kind delivery value) :message value})))

(defn- update-summary! [conn archive! uid sid patch revision now expected]
  (d/with-transaction [tx conn]
    (let [t (d/entity @tx [:thread/id sid]) eid (:db/id t) fixed (:thread/metadata t)]
      (check! (and (:user/active? (:thread/owner t)) (= uid (:user/id (:thread/owner t)))) :session_not_found)
      (when (and (or (nil? expected) (= expected [(:thread/title t)]))
                 (or (nil? revision) (> revision (:external-title-revision fixed -1))))
        (let [delta (summary-delta (summary-values t (keys patch)) patch)]
          (d/transact! tx (cond-> (mapv (fn [[k v]] (if (nil? v) [:db/retract eid (summary-fields k)]
                                                       [:db/add eid (summary-fields k) v])) delta)
                            revision (conj [:db/add eid :thread/metadata (assoc fixed :external-title-revision revision)])))
          (when (contains? delta :archived?) (archive! tx now eid))
          (not-empty delta))))))

(defn session-db [conn storage]
  (let [changed (atom nil)]
    (with-meta
      {:sessions storage
       :answer-transaction!
       (fn [generation f]
         (let [patch (volatile! nil)
               result (d/with-transaction [tx conn]
                        (f {:sessions {:load (partial history/load-history tx)
                                       :commit! (fn [sid event now opts]
                                                  (let [[uid delta] (commit! tx sid event now (assoc opts :writer-generation generation))]
                                                    (when (seq delta) (vreset! patch [uid {sid delta}]))
                                                    nil))}}))]
           (when-let [notify! @changed] (when @patch (apply notify! @patch)))
           result))}
      {::store/index-changed! changed})))

(defn- catalog [db uid]
  (let [user (d/entity db [:user/id uid])]
    (check! (:user/active? user) :account_disabled)
    (vec (sort-by tag/tag-order (for [t (history/children db :tag/owner (:db/id user))]
                                  {:id (:tag/id t) :name (:tag/name t) :color (:tag/color t)})))))

(defn- commands [conn archive! {:keys [changed! clock] :or {clock #(System/currentTimeMillis)}}]
  (letfn [(change! [uid f]
            (let [[value patch] (d/with-transaction [tx conn] (f tx))]
              (when (seq patch) (changed! uid patch)) value))
          (save! [uid id request]
            (change! uid
              (fn [tx]
                (let [rows (catalog @tx uid) prior (when id (some #(when (= id (:id %)) %) rows))
                      _ (when id (check! prior :tag_not_found))
                      label (tag/normalize-name! (get request :name (:name prior)))
                      color (tag/normalize-color! (if prior (get request :color (:color prior))
                                                   (or (:color request) (nth tag/colors (mod (count rows) (count tag/colors))))))
                      key (or id (str (random-uuid)))
                      affected (when id (history/children @tx :thread/tags (d/entid @tx [:tag/id id])))]
                  (check! (not-any? #(and (= label (:name %)) (not= id (:id %))) rows) :tag_exists)
                  (check! (or prior (< (count rows) tag/max-tags-per-account)) :tag_limit_reached)
                  (d/transact! tx [(cond-> {:tag/id key :tag/name label :tag/color color :tag/owner [:user/id uid]}
                                     (not prior) (assoc :tag/created-at (clock)))])
                  [{:id key :name label :color color} (tag-patch @tx affected)]))))
          (tag-patch [db threads]
            (into {} (for [t threads] [(:thread/id t) (select-keys (summary db (:db/id t)) [:tags])])))
          (owned [db uid sid]
            (let [t (d/entity db [:thread/id sid])]
              (check! (and (:user/active? (:thread/owner t)) (= uid (:user/id (:thread/owner t)))) :session_not_found)
              (check! (not (get-in t [:thread/metadata :config :read-only?])) :session_read_only)
              t))]
    {:tags-for #(catalog @conn %)
     :create-tag! #(save! %1 nil %2) :update-tag! save!
     :delete-tag!
     (fn [uid id]
       (change! uid
         (fn [tx]
           (let [t (d/entity @tx [:tag/id id])]
             (check! (and (:user/active? (:tag/owner t)) (= uid (:user/id (:tag/owner t)))) :tag_not_found)
             (let [affected (vec (history/children @tx :thread/tags (:db/id t)))]
               (d/transact! tx [[:db/retractEntity (:db/id t)]])
               [{:deleted true :thread-ids (vec (sort (map :thread/id affected)))} (tag-patch @tx affected)])))))
     :set-thread-tags!
     (fn [uid sid ids]
       (tag/validate-ids! ids)
       (change! uid
         (fn [tx]
           (let [t (owned @tx uid sid) eid (:db/id t) selected (set ids)
                 tags (filterv #(selected (:id %)) (catalog @tx uid))]
             (check! (= (count ids) (count tags)) :tag_not_found)
             (d/transact! tx (into [[:db/retract eid :thread/tags]] (map #(vector :db/add eid :thread/tags [:tag/id %]) ids)))
             [{:tag-ids (mapv :id tags)} (tag-patch @tx [t])]))))
     :archive-tree!
     (fn [uid sid expected]
       (change! uid
         (fn [tx]
           (let [root (get (state/archive-tree (vals (summaries @tx uid))) sid)]
             (check! (and root (not (:archived? root)) (= expected (:total root))) :archive_tree_changed)
             [nil (into {} (for [{:keys [id archived?]} (tree-seq (comp seq :children) :children root) :when (not archived?)]
                             (do (owned @tx uid id)
                                 [id (update-summary! tx archive! uid id {:archived? true} nil (clock) nil)])))]))))
     :select-model!
     (fn [uid sid {:keys [model-id name remote-model] :as model}]
       (change! uid
         (fn [tx]
           (let [t (owned @tx uid sid) config (get-in t [:thread/metadata :config])
                 {:keys [active? turn round]} (:thread/control t)
                 tid (when active? (d/entid @tx [:turn/key [(:db/id t) turn]]))
                 next-config (merge (dissoc config :model-id :name :remote-model :provider-id :protocol :base-url :effort
                                            :context-window :max-output-tokens :supports-images :reasoning-replay
                                            :default-effort :effort-options :compaction-template-id)
                                    (select-keys model [:user-id :model-id :effort]))
                 selection {:model-id model-id :model-label (or (not-empty name) (not-empty remote-model) model-id)}]
             (when (and tid (:remote-model config) (empty? (d/datoms @tx :ave :execution/turn tid)))
               (let [n (inc (or (:counter/last (d/entity @tx [:counter/key "execution"])) 0))]
                 (d/transact! tx [{:counter/key "execution" :counter/last n}
                                  {:execution/id n :execution/turn tid :execution/round-number (or round 0)
                                   :execution/started-at (clock) :execution/snapshot {:config config}}])))
             (d/transact! tx [[:db/add (:db/id t) :thread/metadata (assoc (:thread/metadata t) :config next-config)]])
             (let [delta (update-summary! tx archive! uid sid selection nil (clock) nil)]
               [nil (when delta {sid delta})])))))}))

(defn storage [conn archive!]
  {:commands (partial commands conn archive!)
   :read-progress (fn [id]
                    (let [db @conn t (d/entity db [:thread/id id])]
                      (when t
                        (let [turns (history/children db :turn/thread (:db/id t))
                              turn (when (seq turns) (apply min-key :turn/number turns))]
                          {:user-id (history/execution-user db t) :summary (summary db (:db/id t))
                           :control (select-keys (:thread/control t) [:turn :round :active?]) :turn-count (count turns)
                           :first-turn (when turn
                                         {:number (:turn/number turn) :status (:turn/status turn)
                                          :responses (count (filter #(contains? (:round/model-state %) :result)
                                                                    (history/children db :round/turn (:db/id turn))))})}))))
   :fork! (partial fork! conn)
   :update-summary! (partial update-summary! conn archive!)
   :enqueue-mail! (partial enqueue-mail! conn)
   :delete! #(erase-history! conn %1 %2 nil %3)
   :truncate! (fn [uid sid n options]
                (check! (nat-int? n) :invalid_truncation)
                (erase-history! conn uid sid n options)
                ((:changed! options) uid {sid {:status :waiting :waiting-for-answer? false}}))
   :create! (partial create! conn) :commit! (partial commit! conn) :load (partial history/load-history conn)
   :pending #(inbox/pending @conn %) :summaries #(summaries @conn %)
   :admin-summaries (fn []
                      (let [db @conn]
                        (vec (for [row (d/datoms db :ave :thread/id)
                                   :let [t (d/entity db (:e row)) uid (:user/id (:thread/owner t))]
                                   :when (and uid (history/initialized? t))]
                               (assoc (summary db (:e row)) :user-id uid
                                      :tags (mapv (fn [tag] {:id (:tag/id tag) :name (:tag/name tag) :color (:tag/color tag)})
                                                  (:thread/tags t)))))))
   :metadata-for-any (fn [id]
                       (let [db @conn t (d/entity db [:thread/id id]) uid (:user/id (:thread/owner t))]
                         (check! (and uid (history/initialized? t)) :session_not_found)
                         {:user-id uid :metadata (:thread/metadata t) :summary (summary db (:db/id t))}))
   :metadata-for (fn [uid id]
                   (let [db @conn t (d/entity db [:thread/id id])]
                     (check! (and uid (history/initialized? t) (= uid (history/execution-user db t))) :session_not_found)
                     {:metadata (cond-> (:thread/metadata t)
                                  (:writer-generation (:thread/control t))
                                  (assoc :writer-generation (:writer-generation (:thread/control t)))
                                  (= :conversation (:thread/kind t)) (assoc :session-id id))
                      :summary (summary db (:db/id t))}))
   :idle? (fn [id]
            (let [db @conn c (:thread/control (d/entity db [:thread/id id]))]
              (and (#{:waiting :stopped :cancelled :failed} (get-in c [:state :status]))
                   (not (or (:active? c) (:held? c) (:stopping? c))) (empty? (inbox/pending db id)))))
   :recoverable-ids (fn []
                      (let [db @conn]
                        (vec (for [dt (d/datoms db :ave :thread/id)
                                   :let [t (d/entity db (:e dt)) c (:thread/control t) status (get-in c [:state :status])]
                                   :when (and (history/initialized? t) (history/admitted-user db t)
                                              (not (#{:failed :stopped :cancelled} status))
                                              (or (:active? c) (:stopping? c) (= :running status)
                                                  (seq (inbox/pending db (:v dt)))))] (:v dt)))))})
