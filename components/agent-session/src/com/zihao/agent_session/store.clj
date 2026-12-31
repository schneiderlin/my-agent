(ns com.zihao.agent-session.store
  "Event-directed SQLite writes and startup reconstruction for session runtimes."
  (:require [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.compaction :as compaction]
            [com.zihao.agent-session.context-revision :as revision]
            [com.zihao.agent-thread-directory.interface.handle :as handle]
            [com.zihao.agent-session.mail :as mail]
            [com.zihao.agent-session.message :as message]
            [com.zihao.agent-session.tag :as tag]
            [com.zihao.agent-session.tool-result :as tool-result]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]
            [com.zihao.agent-sqlite.interface :as sqlite]))

(def ^:private sql-options {:builder-fn rs/as-unqualified-lower-maps})

(defn- now [{:keys [clock] :or {clock #(System/currentTimeMillis)}}] (clock))

(defn- notify! [{:keys [changed!]} user-id patch]
  (when (and changed! (seq patch)) (changed! user-id patch)))

(def ^:private terminal-turn-statuses
  #{:completed :failed :cancelled :interrupted})

(defn- latest-round [tx session-id turn-id]
  (some-> (jdbc/execute-one!
            tx
            ["SELECT round_edn FROM rounds WHERE session_id = ? AND turn_id = ? ORDER BY round_id DESC LIMIT 1"
             session-id turn-id]
            sql-options)
          :round_edn
          edn/read-string))

(defn- turn-ended-event [tx session-id before event]
  (let [turn-id (case (:kind event)
                  (:turn/completed :turn/interrupted :turn/cancelled :turn/failed) (:turn event)
                  :loop/ended (when (:active? before) (:turn before))
                  nil)]
    (when (some? turn-id)
      (let [turn (some-> (jdbc/execute-one!
                           tx
                           ["SELECT turn_edn FROM turns WHERE session_id = ? AND turn_id = ?"
                            session-id turn-id]
                           sql-options)
                         :turn_edn
                         edn/read-string)
            status (:status turn)
            round (latest-round tx session-id turn-id)
            summary (or (get-in round [:result :text]) (:text round))
            error (or (:error round) (:error turn))]
        (when (contains? terminal-turn-statuses status)
          (cond-> {:session-id session-id :turn-id turn-id :status status}
            (and (string? summary) (seq summary)) (assoc :summary summary)
            (seq (cond (map? error) (:message error)
                       (string? error) error))
            (assoc :error-message (if (map? error) (:message error) error))))))))

(defn- publish-turn-ended!
  [{:keys [turn-ended! on-turn-event-error!]} user-id event]
  (when (and turn-ended! event)
    (try
      (turn-ended! user-id event)
      (catch Throwable error
        (when on-turn-event-error!
          (try
            (on-turn-event-error! {:code :turn_event_publish_failed
                                   :session-id (:session-id event)
                                   :turn (:turn-id event)}
                                  error)
            (catch Throwable report-error
              (.addSuppressed ^Throwable error report-error))))))))

(defn- publish-committed!
  "Hands one committed durable event to the host's post-commit observers.

   `:on-committed!` runs on the session's write path, so it must only record what
   happened and hand work to its own executor: this call happens under the
   session gate, before the loop can continue. A failing observer is reported and
   never turns a successful commit into a runtime failure."
  [{:keys [on-committed! on-turn-event-error!]} user-id event]
  (when on-committed!
    (try
      (on-committed! user-id event)
      (catch Throwable error
        (when on-turn-event-error!
          (try
            (on-turn-event-error! {:code :committed_observer_failed
                                   :session-id (:session-id event)
                                   :kind (:kind event)}
                                  error)
            (catch Throwable report-error
              (.addSuppressed ^Throwable error report-error))))))))

(defn- migrate-pending! [db]
  (sqlite/with-write-transaction [tx db]
    (doseq [{:keys [id control_edn]} (jdbc/execute! tx
                                       ["SELECT id, control_edn FROM sessions WHERE instr(control_edn, ':pending') > 0"]
                                       sql-options)
            :let [control (edn/read-string control_edn)
                  pending (or (:pending control) (get-in control [:state :pending-inputs]) [])
                  ids (:pending-inbox-ids control)
                  clean (-> control (dissoc :pending :pending-inbox-ids) (update :state dissoc :pending-inputs))]
            :when (not= clean control)]
      (if (#{:stopped :cancelled} (get-in control [:state :status]))
        (inbox/discard-pending! tx id)
        (when (or (seq pending) (seq ids))
          (let [mirrors (filterv #(= :human (:kind %)) (inbox/pending-for tx id))
                n (- (count pending) (count ids))]
            (when-not (and (<= 0 n) (= (vec ids) (mapv :id mirrors))
                           (= (drop n pending) (map :message mirrors)))
              (throw (ex-info "Cannot reconcile pending Inbox receipts" {:session-id id})))
            (inbox/prepend-legacy! tx id (take n pending)))))
      (jdbc/execute! tx ["UPDATE sessions SET control_edn=? WHERE id=?" (pr-str clean) id]))))

(defn- bot-work-fields [metadata]
  (let [{:keys [bot kind]} (get-in metadata [:config :collaboration])]
    (when (and bot (#{:native :sandbox :server} kind))
      {:bot-id bot})))

(defn- unanswered? [tx id {:keys [turn round]} result]
  (boolean
    (some (fn [call]
            (and (= "ask_user_question" (:name call))
                 (not (jdbc/execute-one! tx
                        ["SELECT 1 FROM tool_results WHERE session_id=? AND turn_id=? AND round_id=? AND tool_id=?"
                         id turn round (:id call)]))))
          (:tool-calls result))))

(defn- waiting-for-answer? [tx id control status summary event]
  (boolean
    (when (and (:active? control) (= :running status) (not (:stopping? control)))
      (case (:kind event)
        :round/completed (unanswered? tx id control (:result event))
        (:round/started :turn/started :round/retried) false
        (:tool/completed nil)
        (when (or (nil? event) (:waiting-for-answer? summary))
          (unanswered? tx id control (:result (latest-round tx id (:turn control)))))
        (:waiting-for-answer? summary)))))

(defn- migrate-summary-fields! [db]
  ;; Backfill once, before recovery. A parked lesson may never emit another
  ;; event until answered; index snapshots must still read only summaries.
  (sqlite/with-write-transaction [tx db]
    (doseq [{:keys [id summary_edn]}
            (jdbc/execute! tx ["SELECT id, summary_edn FROM session_summaries"] sql-options)
            :let [summary (edn/read-string summary_edn)
                  legacy? (not (contains? summary :waiting-for-answer?))]
            :when legacy?]
      (let [{:keys [metadata_edn control_edn]}
            (jdbc/execute-one! tx ["SELECT metadata_edn, control_edn FROM sessions WHERE id=?" id] sql-options)
            waiting? (waiting-for-answer? tx id (edn/read-string control_edn) (:status summary) summary nil)
            updated (merge summary (bot-work-fields (edn/read-string metadata_edn))
                           {:waiting-for-answer? waiting?})]
        (jdbc/execute! tx ["UPDATE session_summaries SET summary_edn=? WHERE id=?" (pr-str updated) id])))))

(defn open! [path]
  (io/make-parents path)
  (let [db (vary-meta (jdbc/get-datasource {:dbtype "sqlite" :dbname path :busy_timeout 5000
                                            :synchronous "FULL"})
                      assoc ::index-changed! (atom nil))]
    (sqlite/with-write-lock db
      ;; WAL is a connection setting, not part of the schema.
      (jdbc/execute! db ["PRAGMA journal_mode=WAL"]))
    (sqlite/ensure-schema! db "sessions.sql")
    (inbox/ensure-schema! db)
    (migrate-pending! db)
    (migrate-summary-fields! db)
    ;; Thread tags are session-owned state in the same database.
    (sqlite/ensure-schema! db "session_tags.sql")
    db))

(def initial-control
  {:state {:status :waiting}
   :turn 0 :round 0 :active? false :stopping? false})

(defn round-view [{:keys [result] :as round} outputs unresolved turn-status]
  ;; `state/public-error` keeps a reloaded round identical to a streamed one: the
  ;; trusted diagnostics stay in `round_edn` and never reach a reader.
  (let [view (if result
               (merge round
                      (state/round-attrs-from-result result)
                      {:tools (state/round-tools result outputs unresolved turn-status)})
               (merge (state/round-shell) round))]
    (with-meta (cond-> (dissoc view ::revision/overflow)
                 (:error view) (update :error state/public-error))
      (select-keys round [::revision/overflow]))))

(defn- latest-compaction [db session-id sequence]
  (when sequence
    (some-> (jdbc/execute-one! db
              ["SELECT record_edn FROM session_compactions WHERE session_id = ? AND sequence = ?"
               session-id sequence] sql-options)
            :record_edn edn/read-string)))

(defn- history-rows [db table session-id cut {:keys [turn round]}]
  (jdbc/execute! db
    (cond
      (integer? turn)
      (let [single-round? (and (integer? round) (not= table "turns"))]
        (cond-> [(str "SELECT * FROM " table " WHERE session_id = ? AND turn_id = ?"
                      (when single-round? " AND round_id = ?")) session-id turn]
          single-round? (conj round)))

      cut
      (if (= table "turns")
        ["SELECT * FROM turns WHERE session_id = ? AND (turn_id > ? OR (turn_id = ? AND EXISTS (SELECT 1 FROM rounds r WHERE r.session_id = turns.session_id AND r.turn_id = turns.turn_id AND r.round_id > ?))) ORDER BY turn_id"
         session-id (:turn-id cut) (:turn-id cut) (:round-id cut)]
        [(str "SELECT * FROM " table " WHERE session_id = ? AND (turn_id > ? OR (turn_id = ? AND round_id > ?)) ORDER BY turn_id, round_id")
         session-id (:turn-id cut) (:turn-id cut) (:round-id cut)])
      :else
      [(str "SELECT * FROM " table " WHERE session_id = ? ORDER BY turn_id"
            (when-not (= table "turns") ", round_id")) session-id])
    sql-options))

(defn- read-history [db session-id cut selection]
  ;; Normalize historical tool envelopes once for display and journal replay.
  (let [outputs (reduce (fn [m {:keys [turn_id round_id tool_id output_edn]}]
                          (assoc-in m [turn_id round_id tool_id]
                                    (tool-result/normalize (edn/read-string output_edn))))
                        {} (history-rows db "tool_results" session-id cut selection))
        turns (into (sorted-map)
                    (map (fn [{:keys [turn_id turn_edn]}]
                           [turn_id (assoc (edn/read-string turn_edn) :rounds (sorted-map))]))
                    (history-rows db "turns" session-id cut selection))]
    {:outputs outputs
     :turns (reduce (fn [m {:keys [turn_id round_id round_edn]}]
                     (assoc-in m [turn_id :rounds round_id]
                               (round-view (edn/read-string round_edn) (get-in outputs [turn_id round_id])
                                           (when (= round_id (get-in m [turn_id :cancellation :round-id]))
                                             (get-in m [turn_id :cancellation :unresolved-tools]))
                                           (get-in m [turn_id :status]))))
                   turns (history-rows db "rounds" session-id cut selection))}))

(defn- history-state [control {:keys [turns outputs]} paused? pending]
  (let [last-usage (or (:last-usage control) (state/last-usage {:turns turns}))
        ;; Tool results are the only durable source. Follow the batch's call
        ;; order, including on a fork of a prefix or a replay after compaction.
        roadmap (last (for [[t turn] turns
                            [r round] (:rounds turn)
                            {:keys [id]} (get-in round [:result :tool-calls])
                            :let [output (get-in outputs [t r id])]
                            :when (contains? output :session/learning-roadmap)]
                        (:session/learning-roadmap output)))]
    (cond-> (assoc (:state control) :turns turns :pending-inputs pending)
      roadmap (assoc :learning-roadmap roadmap)
      paused? (assoc :status :paused)
      (contains? control :held?) (assoc :execution-held? (:held? control))
      (some? last-usage) (assoc :last-usage last-usage))))

(defn- round-input-epoch [round]
  ;; Older Round records used the unqualified key (or predate compaction).
  (get round ::compaction/context-epoch (:context-sequence round 0)))

(defn- read-metadata [text]
  (let [metadata (edn/read-string text)]
    ;; Retired Server work has no trusted Runner binding. Keep its journal intact.
    (cond-> metadata
      (= :server (get-in metadata [:config :collaboration :kind]))
      (assoc-in [:config :read-only?] true))))

(defn- restore [model? {:keys [metadata control pending latest history execution-snapshot]}]
    (let [{:keys [binding config]} metadata
          _ (when (and (:compaction-sequence control) (nil? latest))
              (throw (ex-info "Missing committed compaction" {:session/infrastructure true})))
          cut (when model? (:cut latest))
          {:keys [turns outputs]} history
          journal (reduce-kv
                   (fn [journal t node]
                     (reduce-kv
                      (fn [journal r {:keys [result] :as round}]
                          ;; The active batch belongs to resume, not its input journal.
                        (let [journal (if-let [record (::revision/overflow (meta round))]
                                        (conj journal (revision/overflow-entry t r record)) journal)]
                          (if (or (nil? result)
                                (and (:active? control) (= t (:turn control)) (= r (:round control))))
                          journal
                          (revision/append-round journal t r result (get-in outputs [t r])
                            (cond
                              (= r (get-in node [:cancellation :round-id]))
                              (get-in node [:cancellation :unresolved-tools])
                              ;; Old failed turns have no dispatch evidence. Real receipts win.
                              (= :failed (:status node))
                              (zipmap (map :id (:tool-calls result)) (repeat :unknown)))
                            (round-input-epoch round)))))
                      (if (= t (:turn-id cut)) journal
                        (into journal (map #(message/journal-entry t %)) (:user-messages node)))
                      (:rounds node)))
                   (if (and model? latest) [(compaction/summary-message latest)] []) turns)
          active-round (get-in turns [(:turn control) :rounds (:round control)])
          paused? (= :paused (get-in turns [(:turn control) :status]))]
      (cond-> (assoc control :journal journal :compaction latest
                     :metadata metadata :config config
                     :paused? paused?
                     :pending pending
                     :state (history-state control history paused? pending)
                     :batch (when (and (:active? control) (:result active-round))
                              {:result (:result active-round)
                               ::compaction/context-epoch (round-input-epoch active-round)
                               :outputs (or (get-in outputs [(:turn control) (:round control)]) {})}))
        (and model? (:active? control))
        (assoc :execution-snapshot execution-snapshot)
        binding (assoc :binding binding))))

(defn- load-session* [db id model?]
  (if-let [load! (get-in db [:sessions :load])]
    (when-let [data (load! id model? nil)] (restore model? data))
    (jdbc/with-transaction [tx db]
      (when-let [row (jdbc/execute-one! tx ["SELECT metadata_edn, control_edn FROM sessions WHERE id = ?" id] sql-options)]
        (let [control (edn/read-string (:control_edn row))
              latest (latest-compaction tx id (:compaction-sequence control))]
          (restore model?
                   {:metadata (read-metadata (:metadata_edn row)) :control control :latest latest
                    :pending (inbox/pending-by-source tx id :human)
                    :history (read-history tx id (when model? (:cut latest)) nil)
                    :execution-snapshot (when (and model? (:active? control))
                                          (some-> (jdbc/execute-one! tx
                                                    ["SELECT snapshot_edn FROM session_executions WHERE session_id=? AND turn_id=? ORDER BY execution_id DESC LIMIT 1"
                                                     id (:turn control)] sql-options)
                                                  :snapshot_edn edn/read-string))}))))))

(defn load-session [db session-id]
  ;; Read all four tables at one SQLite snapshot, even with concurrent commits.
  (load-session* db session-id false))

(defn load-context
  "Execution recovery reads only the latest cumulative summary and SQL suffix.
   The boundary Turn's metadata supplies cancellation facts; its user messages
   are already in the summary and are never replayed."
  [db session-id]
  (load-session* db session-id true))

(defn- load-control [db id]
  (some-> (jdbc/execute-one! db ["SELECT control_edn FROM sessions WHERE id = ?" id] sql-options)
          :control_edn edn/read-string))

(defn load-display
  "Restore display state without rebuilding the journal. A selection limits the
   storage read to one Turn or one Round and its owning Turn."
  ([db session-id] (load-display db session-id nil))
  ([db session-id selection]
   (if-let [load! (get-in db [:sessions :load])]
     (when-let [{:keys [control history pending]} (load! session-id false selection)]
       (history-state control history (= :paused (get-in history [:turns (:turn control) :status])) pending))
     (jdbc/with-transaction [tx db]
       (when-let [control (load-control tx session-id)]
         (let [history (read-history tx session-id nil selection)
               paused? (= :paused (get-in history [:turns (:turn control) :status]))]
           (history-state control history paused? (inbox/pending-by-source tx session-id :human))))))))

(defn- update-turn! [tx id turn f]
  (let [row (jdbc/execute-one! tx
                               ["SELECT turn_edn FROM turns WHERE session_id = ? AND turn_id = ?" id turn] sql-options)]
    (when row
      (let [before (edn/read-string (:turn_edn row)) after (f before)]
        (when-not (= before after)
          (jdbc/execute! tx
                         ["UPDATE turns SET turn_edn = ? WHERE session_id = ? AND turn_id = ?"
                          (pr-str after) id turn]))))))

(defn- update-round! [tx id turn round f]
  (let [row (jdbc/execute-one! tx
                               ["SELECT round_edn FROM rounds WHERE session_id = ? AND turn_id = ? AND round_id = ?"
                                id turn round] sql-options)]
    (when row
      (let [before (edn/read-string (:round_edn row)) after (f before)]
        (when-not (= before after)
          (jdbc/execute! tx
                         ["UPDATE rounds SET round_edn = ? WHERE session_id = ? AND turn_id = ? AND round_id = ?"
                          (pr-str after) id turn round]))))))

(defn- summary-record [db id]
  (when-let [row (jdbc/execute-one! db
                                    ["SELECT user_id, summary_edn FROM session_summaries WHERE id = ?" id]
                                    sql-options)]
    {:user-id (:user_id row) :summary (edn/read-string (:summary_edn row))}))

(defn read-progress
  "Bounded execution read for post-commit observers.

   Returns `{:user-id :summary :control :turn-count :first-turn}`, where
   `:control` is the cursor (`:turn`, `:round`, `:active?`) and `:first-turn` is
   the earliest Turn reduced to `{:number :status :responses}` — its status plus
   how many of its Rounds carry an accepted model result. Conversation text, tool
   output and the journal never cross this boundary, so an observer can judge a
   policy without paying a history read. Nil when the Thread does not exist."
  [db session-id]
  (if-let [progress (get-in db [:sessions :read-progress])]
    (progress session-id)
  (jdbc/with-transaction [tx db]
    (when-let [{:keys [user-id summary]} (summary-record tx session-id)]
      (let [control (or (load-control tx session-id) {})
            turn-count (:n (jdbc/execute-one! tx
                             ["SELECT COUNT(*) AS n FROM turns WHERE session_id = ?" session-id]
                             sql-options))
            first-turn (some-> (jdbc/execute-one! tx
                                    ["SELECT turn_id, turn_edn FROM turns WHERE session_id = ? ORDER BY turn_id LIMIT 1"
                                     session-id] sql-options)
                               (as-> row {:number (:turn_id row)
                                          :status (:status (edn/read-string (:turn_edn row)))}))
            responses (if first-turn
                        (count (filter #(contains? (edn/read-string %) :result)
                                       (map :round_edn
                                            (jdbc/execute! tx
                                              ["SELECT round_edn FROM rounds WHERE session_id = ? AND turn_id = ?"
                                               session-id (:number first-turn)] sql-options))))
                        0)]
        {:user-id user-id
         :summary summary
         :control (select-keys control [:turn :round :active?])
         :turn-count turn-count
         :first-turn (some-> first-turn (assoc :responses responses))})))))

(def default-delivery {:human :steer :agent :enqueue})

(defn enqueue-mail!
  "Admit host events or Thread mail. Only the latter can carry a Thread identity."
  ([db delivery-by-source request] (enqueue-mail! db delivery-by-source request nil))
  ([db delivery-by-source {:keys [user-id session-id kind from-thread text origin time message] :as request} admit!]
  (if-let [enqueue (get-in db [:sessions :enqueue-mail!])]
    (enqueue (inbox/delivery-for delivery-by-source kind) request admit!)
  (sqlite/with-write-transaction [tx db]
    (when admit! (admit! tx request))
    (let [recipient (summary-record tx session-id)]
      (when-not (and recipient (= user-id (:user-id recipient)))
        (throw (ex-info "Unknown recipient Thread"
                        {:code :session_not_found :session-id session-id})))
      (when (get-in recipient [:summary :stopping?])
        (throw (ex-info "Agent is stopping" {:code :session_stopping})))
      (when (#{:stopped :cancelled :failed} (get-in recipient [:summary :status]))
        (throw (ex-info "Agent has ended" {:code :session_ended})))
      (let [inbound (if (= :agent kind)
                      (mail/message {:user-id user-id :from-thread from-thread
                                     :from-handle (get-in (summary-record tx from-thread) [:summary :handle])
                                     :origin origin :to-thread session-id :text text})
                      (assoc (dissoc message :delivery :time) :source {:kind kind}))]
        (inbox/enqueue! tx session-id delivery-by-source kind
                        (cond-> inbound time (assoc :time time)))))))))

(defn status-for
  "How one Session's list row says it is doing, or nil when it does not exist.

   Reads the summary the list already surfaces, so it decodes a small bounded
   map, never the control blob, and never loads the runtime. Delivery does not
   use it: only the Thread's own loop knows when it can take another Turn."
  [db session-id]
  (when-let [summary (:summary (summary-record db session-id))]
    (:status summary)))

(defn metadata-for
  "Trusted host ownership lookup. One PK join, no runtime or execution history.
   Returns {:metadata fixed-creation-metadata :summary current-list-row} or the
   same :session_not_found error for absent and other users' sessions."
  [db user-id id]
  (if-let [lookup (get-in db [:sessions :metadata-for])]
    (lookup user-id id)
    (if-let [row (and (some? user-id)
                   (jdbc/execute-one! db
                     ["SELECT s.metadata_edn, i.summary_edn FROM sessions s JOIN session_summaries i ON s.id = i.id WHERE s.id = ? AND s.user_id = ? AND i.user_id = ?"
                      id user-id user-id] sql-options))]
    {:metadata (read-metadata (:metadata_edn row))
     :summary (edn/read-string (:summary_edn row))}
    (throw (ex-info "Unknown user session" {:code :session_not_found :session-id id})))))

(defn summaries
  "Complete per-user summary map. This query never reads checkpoints. Thread tags
   are read from their own tables and attached here, so a stored summary blob
   never keeps a membership copy that could drift."
  [db user-id]
  (when-not (and (string? user-id) (not (str/blank? user-id)))
    (throw (ex-info "A nonempty user id is required" {:code :user_required})))
  (if-let [read! (get-in db [:sessions :summaries])]
    (read! user-id)
    (let [tags (tag/session-tag-ids-by-user db user-id)]
    (into {}
          (map (fn [row]
                 (let [id (:id row)]
                   [id (assoc (edn/read-string (:summary_edn row))
                              :tags (get tags id []))])))
          (jdbc/execute! db
                         ["SELECT id, summary_edn FROM session_summaries WHERE user_id = ?" user-id]
                         sql-options)))))

(defn summary-for-handle
  "The summary of the Thread this account holds under `handle`, or nil.

   Handles live inside the summary blob, so this reads the account's rows the
   same way the index does. It is a naming lookup, not an execution read: no
   runtime is loaded."
  [db user-id handle]
  (when (and (string? handle) (not (str/blank? handle)))
    (some #(when (= handle (:handle %)) %)
          (vals (summaries db user-id)))))

(defn all-summaries
  "Administrator read: every summary row with its owner. One SQLite snapshot,
   no runtime and no checkpoints. Ownership predicates stay on `summaries` and
   `metadata-for`; this is the only query that spans owners. Tags are resolved
   to `{:id :name :color}` here because another account's vocabulary is not the
   reader's."
  [db]
  (jdbc/with-transaction [tx db]
    (let [tags (tag/session-tags tx)]
      (into []
            (map (fn [row]
                   (let [summary (edn/read-string (:summary_edn row))]
                     (assoc summary
                            :tags (get tags (:id summary) [])
                            :user-id (:user_id row)))))
            (jdbc/execute! tx
                           ["SELECT user_id, summary_edn FROM session_summaries ORDER BY id"]
                           sql-options)))))

(defn metadata-for-any
  "Administrator read: the same fixed metadata and current summary row as
   `metadata-for`, addressed by session id alone. The owner it returns is the
   session's own, so a reader never borrows the administrator's identity."
  [db id]
  (if-let [lookup (get-in db [:sessions :metadata-for-any])]
    (lookup id)
  (if-let [row (jdbc/execute-one! db
                 ["SELECT s.user_id, s.metadata_edn, i.summary_edn FROM sessions s JOIN session_summaries i ON s.id = i.id WHERE s.id = ?"
                  id] sql-options)]
    {:user-id (:user_id row)
     :metadata (read-metadata (:metadata_edn row))
     :summary (edn/read-string (:summary_edn row))}
    (throw (ex-info "Unknown session" {:code :session_not_found :session-id id})))))

(defn- owned! [db user-id id]
  (let [record (summary-record db id)]
    (when-not (and (some? user-id) (= user-id (:user-id record)))
      (throw (ex-info "Unknown user session" {:code :session_not_found :session-id id})))
    record))

(defn- taken-handles
  "Every handle this account already holds. Handles live inside the summary blob,
   so a collision is resolved here, in the same transaction as the insert, rather
   than trusting an earlier read by the caller."
  [db user-id]
  (into #{}
        (keep #(some-> (:summary_edn %) edn/read-string :handle))
        (jdbc/execute! db ["SELECT summary_edn FROM session_summaries WHERE user_id = ?" user-id]
                       sql-options)))

(defn- thread-edge
  "The parent edge a created Thread records, validated where it is written.

   A parent must exist, belong to the same account, and not be deleted. Nothing
   loads a runtime to answer that, and both creation paths (a new Thread and a
   fork) come through here, so neither can record half an edge or point at a
   Thread the account cannot address."
  [tx user-id {:keys [parent-session-id]}]
  (when parent-session-id
    (when-not (and (string? parent-session-id) (not (str/blank? parent-session-id)))
      (throw (ex-info "A parent must be a Thread id" {:code :invalid_parent_thread})))
    (when-not (= user-id (:user-id (summary-record tx parent-session-id)))
      (throw (ex-info "Unknown parent Thread"
                      {:code :parent_thread_not_found :parent-session-id parent-session-id})))
    (when (jdbc/execute-one! tx ["SELECT id FROM deleted_sessions WHERE id = ?" parent-session-id])
      (throw (ex-info "Parent Thread was deleted"
                      {:code :parent_thread_not_found :parent-session-id parent-session-id})))
    parent-session-id))

(defn create!
  "Creation requires explicit ownership. Repeated creation preserves metadata.
   Deleted ids cannot be reused.

   The summary stores the current selection so list readers need no catalogue join.
   Only select-model! can change the model after creation.

   `:handle` is the caller's *requested* base, derived from the title when
   absent; this writer allocates the unique handle the account will hold. No
   later summary update may change it."
  ([db id metadata] (create! db id metadata {}))
  ([db id {:keys [user-id] :as metadata} options]
   (when-not (and (string? user-id) (not (str/blank? user-id)))
     (throw (ex-info "Creation requires a user id" {:code :user_required})))
   (if-let [create (get-in db [:sessions :create!])]
     (do (when-let [created (create id metadata initial-control (now options) options)]
           (notify! options user-id {id created}))
         id)
   (sqlite/with-write-lock db
     (let [created
           (jdbc/with-transaction [tx db]
             (when (jdbc/execute-one! tx ["SELECT id FROM deleted_sessions WHERE id = ?" id])
               (throw (ex-info "Deleted session id cannot be reused" {:code :session_deleted})))
             (if-let [existing (summary-record tx id)]
               (do
                 (owned! tx user-id id)
                 (doseq [field [:runner-id :workdir :agent-id :model-id :parent-session-id]]
                   (when (and (contains? metadata field)
                              (not= (get metadata field) (get-in existing [:summary field])))
                     (throw (ex-info "Session creation metadata is immutable"
                                     {:code :session_binding_conflict :field field}))))
                 nil)
               (let [binding (not-empty (select-keys metadata [:runner-id :workdir]))
                     ;; One decision, then the two places that store it derive
                     ;; from this map, so a reader can never see an edge in the
                     ;; summary that the metadata does not have.
                     metadata (merge metadata {:parent-session-id
                                               (thread-edge tx user-id metadata)})
                     handle (handle/allocate (or (:handle metadata) (:title metadata))
                                             (taken-handles tx user-id))
                     timestamp (now options)
                     summary (merge {:id id :title nil :created-at timestamp :activity-at timestamp
                                     :status :waiting :waiting-for-answer? false
                                     :stopping? false :agent-id nil :model-id nil :model-label nil
                                     :runner-id nil :workdir nil :parent-session-id nil :archived? false :forked? false}
                                    (bot-work-fields metadata)
                                    (select-keys metadata [:title :hidden? :agent-id :model-id :model-label
                                                           :runner-id :workdir :parent-session-id])
                                    {:handle handle})]
                 (when-let [validate! (and (:agent-id metadata) (:validate-agent! options))]
                   (validate! user-id (:agent-id metadata)))
                 (jdbc/execute! tx
                                ["INSERT INTO sessions (id, user_id, metadata_edn, control_edn) VALUES (?, ?, ?, ?)"
                                 id user-id (pr-str (assoc (select-keys metadata
                                                                        [:agent-id :parent-session-id :config])
                                                          :binding binding :forked? false :handle handle))
                                 (pr-str initial-control)])
                 (jdbc/execute! tx
                                ["INSERT INTO session_summaries VALUES (?, ?, ?)" id user-id (pr-str summary)])
                 (when-let [created! (:on-create! options)] (created! tx id metadata))
                 ;; A fresh Thread carries no tags, and its row patch says so
                 ;; rather than leaving the reader to infer an absent field.
                 (assoc summary :tags []))))]
       (when created (notify! options user-id {id created}))
       id)))))

(defn update-summary!
  "Only list organization is mutable here. Execution fields belong to commit!."
  ([db user-id id patch options] (update-summary! db user-id id patch options nil))
  ([db user-id id patch options revision]
   (when-not (every? #{:title :archived?} (keys patch))
     (throw (ex-info "Unsupported summary fields" {:code :immutable_session_metadata})))
   (if-let [write! (get-in db [:sessions :update-summary!])]
     (when-let [delta (write! user-id id patch revision (now options) nil)]
       (notify! options user-id {id delta}))
   (sqlite/with-write-lock db
     (let [delta (jdbc/with-transaction [tx db]
                   (let [{:keys [summary]} (owned! tx user-id id)]
                     (when (or (nil? revision) (> revision (get summary :external-title-revision -1)))
                       (let [patch (cond-> patch (some? revision) (assoc :external-title-revision revision))
                             delta (into {} (remove (fn [[k v]] (= v (get summary k)))) patch)]
                         (when (seq delta)
                           (jdbc/execute! tx
                                          ["UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
                                           (pr-str (merge summary delta)) id]))
                         (not-empty (dissoc delta :external-title-revision))))))]
       (when delta (notify! options user-id {id delta}))
       nil)))))

(defn archive-tree! [db user-id id expected-count options]
  (sqlite/with-write-lock db
    (let [patch
          (jdbc/with-transaction [tx db]
            (let [rows (mapv #(edn/read-string (:summary_edn %))
                             (jdbc/execute! tx ["SELECT summary_edn FROM session_summaries WHERE user_id=?" user-id]
                                            sql-options))
                  root (get (state/archive-tree rows) id)]
              (when-not (and root (not (:archived? root)) (= expected-count (:total root)))
                (throw (ex-info "Thread tree changed" {:code :archive_tree_changed})))
              (into {}
                    (for [{:keys [id archived?]} (tree-seq (comp seq :children) :children root)
                          :when (not archived?)
                          :let [{:keys [metadata summary]} (metadata-for tx user-id id)]]
                      (do
                        (when (get-in metadata [:config :read-only?])
                          (throw (ex-info "Read-only session" {:code :session_read_only})))
                        (jdbc/execute! tx ["UPDATE session_summaries SET summary_edn=? WHERE id=? AND user_id=?"
                                           (pr-str (assoc summary :archived? true)) id user-id])
                        [id {:archived? true}])))))]
      (notify! options user-id patch))))

(defn select-model!
  "Replace the catalogue selection for future executions, not the active snapshot."
  [db user-id id {:keys [model-id name remote-model] :as model} options]
  (sqlite/with-write-lock db
    (let [selection {:model-id model-id :model-label (or (not-empty name) (not-empty remote-model) model-id)}
          delta (jdbc/with-transaction [tx db]
                  (let [{:keys [metadata summary]} (metadata-for tx user-id id)
                        ;; Optional fields absent from the new model must not be inherited.
                        config (merge (dissoc (:config metadata) :model-id :name :remote-model :provider-id
                                              :protocol :base-url :effort :context-window :max-output-tokens
                                              :supports-images :reasoning-replay :default-effort :effort-options
                                              :compaction-template-id)
                                      (select-keys model [:user-id :model-id :effort]))]
                    ;; An execution started before snapshots existed may still recover from metadata.
                    (when (:remote-model (:config metadata))
                      (let [{:keys [active? turn round]} (load-control tx id)]
                        (when active?
                          (jdbc/execute! tx
                            ["INSERT INTO session_executions (session_id, turn_id, round_id, started_at, snapshot_edn)
                              SELECT ?, ?, ?, ?, ? WHERE NOT EXISTS
                              (SELECT 1 FROM session_executions WHERE session_id=? AND turn_id=?)"
                             id turn (or round 0) (now options) (pr-str {:config (:config metadata)}) id turn]))))
                    (jdbc/execute! tx ["UPDATE sessions SET metadata_edn = ? WHERE id = ?"
                                       (pr-str (assoc metadata :config config)) id])
                    (when-not (= selection (select-keys summary [:model-id :model-label]))
                      (jdbc/execute! tx ["UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
                                         (pr-str (merge summary selection)) id])
                      selection)))]
      (when delta (notify! options user-id {id delta}))
      nil)))

(defn replace-title-if!
  "Write a generated title only while the Thread still holds `expected-title`.

   Returns true when it wrote. A mismatch is a normal outcome, not an error: a
   user rename or a first generation already owns the title, and a result that
   arrives late must not overwrite it. The compare travels with the write."
  [db user-id id expected-title title options]
  (when-not (and (string? title) (not (str/blank? title)))
    (throw (ex-info "A generated title must be a nonempty string" {:code :invalid_title})))
  (if-let [write! (get-in db [:sessions :update-summary!])]
    (let [delta (write! user-id id {:title title} nil (now options) [expected-title])]
      (when (seq delta) (notify! options user-id {id delta}))
      (some? delta))
  (sqlite/with-write-lock db
    (let [delta (jdbc/with-transaction [tx db]
                  (let [{:keys [summary]} (owned! tx user-id id)]
                    (when (= expected-title (:title summary))
                      (let [delta (into {} (remove (fn [[k v]] (= v (get summary k))) {:title title}))]
                        (when (seq delta)
                          (jdbc/execute! tx
                                         ["UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
                                          (pr-str (merge summary delta)) id]))
                        delta))))]
      (when (seq delta) (notify! options user-id {id delta}))
      (boolean (seq delta))))))

(defn idle? [db id]
  (if-let [idle (get-in db [:sessions :idle?])] (idle id)
  ;; Don't see a newly idle checkpoint before its post-commit activity notice
  ;; invalidates the outstanding pool probe. The writer publishes under this gate.
  (sqlite/with-write-lock db
    (jdbc/with-transaction [tx db]
      (let [{:keys [state active? held? stopping?]} (load-control tx id)]
        (and (contains? #{:waiting :stopped :cancelled :failed} (:status state))
             (not (or active? held? stopping?))
             (empty? (inbox/pending-for tx id))))))))

(defn recoverable-ids [db]
  (if-let [ids (get-in db [:sessions :recoverable-ids])] (ids)
  (let [inbox-ids (inbox/pending-session-ids db)]
    (into []
          (keep (fn [{:keys [id control_edn]}]
                  (let [checkpoint (edn/read-string control_edn)
                        status (get-in checkpoint [:state :status])]
                    (when (and (not (contains? #{:failed :cancelled :stopped} status))
                               (or (:active? checkpoint)
                                   (contains? inbox-ids id) (:stopping? checkpoint)
                                   ;; A crash after completion may leave status running.
                                   (= :running status)))
                      id))))
          (jdbc/execute! db ["SELECT id, control_edn FROM sessions"] sql-options)))))

(defn- record-tool-result!
  "Insert one durable tool result, or accept it as already recorded.

   The same outcome can legitimately reach storage twice: a host that answers a
   Server tool out of band commits the row itself, and the loop then publishes
   the identical result it already got back. The row is keyed by
   session/turn/round/tool id, so an existing equal row is a no-op instead of a
   primary-key failure. A different outcome for the same key is a real conflict:
   keeping either value silently would make recovery disagree with the runtime.

   Both sides are normalized first: the loop and an out-of-band host answer may
   pass a Server payload, while a row written before the envelope holds one."
  [tx session-id turn round id output]
  (let [output (tool-result/normalize output)]
    (if-let [row (jdbc/execute-one!
                   tx
                   ["SELECT output_edn FROM tool_results WHERE session_id = ? AND turn_id = ? AND round_id = ? AND tool_id = ?"
                    session-id turn round id]
                   sql-options)]
      (when-not (= output (tool-result/normalize (edn/read-string (:output_edn row))))
        (throw (ex-info "Tool result already recorded with a different outcome"
                        {:code :tool_result_conflict
                         :turn-id turn :round-id round :tool-id id})))
      (jdbc/execute! tx ["INSERT INTO tool_results VALUES (?, ?, ?, ?, ?)"
                         session-id turn round id (pr-str output)])))
  nil)

(defn- apply-event!
  [tx session-id control timestamp delivery-by-source
   {:keys [kind turn round result id output messages stopping? answer turn-state status error record
           inbox-message inbox-batch] :as event}]
  (case kind
    :context/prepared control
    :context/revised
    (do
      (when-not (and (:active? control) (= turn (:turn control)) (= round (:round control)))
        (throw (ex-info "Context revision cursor conflict" {:session/infrastructure true})))
      (update-round! tx session-id turn round #(assoc % ::revision/overflow record))
      control)
    :execution/held (-> control (assoc :held? true) (assoc-in [:state :execution-held?] true))
    :execution/resumed (-> control (assoc :held? false) (assoc-in [:state :execution-held?] false))

    :context/compacted
    (do
      (when-not (and (:active? control) (= turn (:turn control)) (= round (:round control))
                     (= (:sequence record) (inc (or (:compaction-sequence control) 0))))
        (throw (ex-info "Compaction cursor conflict" {:session/infrastructure true})))
      (jdbc/execute! tx ["INSERT INTO session_compactions VALUES (?, ?, ?, ?, ?)"
                         session-id (:sequence record) (get-in record [:cut :turn-id])
                         (get-in record [:cut :round-id]) (pr-str record)])
      (assoc control :compaction-sequence (:sequence record)))

    :annotation/drafts-changed
    (assoc-in control [:state :annotation-drafts] (:annotation-drafts event))

    :input/queued
    (do
      (when-not stopping?
        (if inbox-message
          (inbox/enqueue! tx session-id delivery-by-source :human inbox-message)
          ;; Direct commit callers supply the entire pending vector.
          (let [queued (inbox/pending-by-source tx session-id :human)]
            (when-not (= queued (take (count queued) messages))
              (throw (ex-info "Pending input is append-only" {:code :pending_batch_conflict})))
            (doseq [message (drop (count queued) messages)]
              (inbox/enqueue! tx session-id delivery-by-source :human message)))))
      (cond-> (-> control (assoc :stopping? (boolean stopping?))
                  (assoc-in [:state :stopping?] (boolean stopping?)))
        (contains? event :annotation-drafts)
        (assoc-in [:state :annotation-drafts] (:annotation-drafts event))))

    :loop/waiting (assoc-in control [:state :status] :waiting)

    :loop/recovered
    (do (when-not (and (= :failed (get-in control [:state :status])) (= turn (:turn control))
                       (not (:active? control)) (not (:recovery-required? control)))
          (throw (ex-info "Unsafe recovery cursor" {:code :session_recovery_required})))
        (-> control (assoc :turn (:next-turn event) :round 0) (dissoc :recovery-required?)
            (update :state #(-> % (dissoc :error) (assoc :status :waiting)))))

    :external/cursor
    (assoc control :external-sequence (:sequence event))

    :external/conversation
    (cond-> (assoc control :external-conversation-id (:conversation-id event))
      (:sequence event) (assoc :external-sequence (:sequence event)))

    :external/started
    (do
      (jdbc/execute! tx ["INSERT INTO turns VALUES (?, ?, ?)" session-id turn
                         (pr-str {:user-messages messages :status :running :started-at timestamp :external-items {}})])
      (-> control (assoc :turn turn :active? true :external-execution (:execution event)
                         :external-sequence 0)
          (assoc-in [:state :status] :running)))

    :external/item
    (do (update-turn! tx session-id turn #(assoc-in % [:external-items id] result))
        (cond-> control (:sequence event) (assoc :external-sequence (:sequence event))))

    :external/usage
    (do (update-turn! tx session-id turn #(assoc-in % [:external-usage id] result))
        (cond-> (assoc control :last-usage result)
          (:sequence event) (assoc :external-sequence (:sequence event))))

    :external/ended
    (do
      (update-turn! tx session-id turn #(assoc % :status status :ended-at timestamp))
      (-> control (assoc :turn (inc turn) :active? false)
          (dissoc :external-execution :external-sequence)
          (assoc-in [:state :status] :waiting)))

    :turn/started
    (let [pending (inbox/pending-for tx session-id)
          batch (or inbox-batch pending)]
      ;; Mail can arrive after admission. Only the selected prefix belongs to this Turn.
      (when-not (and (or (empty? pending) (seq batch))
                     (= batch (take (count batch) pending))
                     (= messages (mapv :message batch)))
        (throw (ex-info "Turn does not match pending Inbox order" {:code :pending_batch_conflict})))
      (jdbc/execute! tx ["INSERT INTO turns VALUES (?, ?, ?)" session-id turn
                         (pr-str {:user-messages messages :status :running :started-at timestamp})])
      (inbox/consume! tx session-id (map :id batch))
      (-> control (assoc :turn turn :round 0 :active? true)
          (assoc-in [:state :status] :running)))

    :round/started
    (do
      (jdbc/execute! tx ["INSERT INTO rounds VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING" session-id turn round
                         (pr-str {:status :running :started-at timestamp})])
      (assoc (dissoc control :regenerate?) :round round))

    :round/completed
    (do
      (update-round! tx session-id turn round #(-> % (assoc :status :completed :result result :ended-at timestamp
                                                           ::compaction/context-epoch
                                                           (get event ::compaction/context-epoch
                                                                (or (:compaction-sequence control) 0)))
                                                  (dissoc :error :retrying? :context-sequence)))
      (cond-> control
        (:usage result) (assoc :last-usage (:usage result))))

    :round/failed
    (do
      (update-round! tx session-id turn round #(-> % (assoc :status :failed :error error :ended-at timestamp)
                                                  (dissoc :result :retrying?)))
      (update-turn! tx session-id turn #(assoc % :status :paused))
      control)

    :round/retried
    (do
      (update-round! tx session-id turn round #(-> % (assoc :status :running :retrying? true)
                                                  (dissoc :error :result :ended-at)))
      (update-turn! tx session-id turn #(assoc % :status :running))
      control)

    :tool/completed
    (do
      (record-tool-result! tx session-id turn round id output)
      ;; A result may deliver the learner's pending review annotations, which are
      ;; then spent. Clearing them here — in the transaction that records the
      ;; result — is what makes delivery exactly once even when the answer was
      ;; committed by a host with no running runtime.
      (cond-> control
        (contains? event :annotation-drafts)
        (assoc-in [:state :annotation-drafts] (:annotation-drafts event))))

    (:turn/completed :turn/interrupted :turn/cancelled :turn/failed)
    (do
      (update-turn! tx session-id turn
                    #(merge % {:ended-at timestamp}
                            (case kind
                              :turn/completed {:status :completed :answer answer}
                              :turn/interrupted {:status :interrupted}
                              (:turn/cancelled :turn/failed) (select-keys turn-state [:status :cancellation]))))
      (when turn-state
        (update-round! tx session-id turn (:round control)
                       #(cond-> % (= :running (:status %)) (assoc :status (:status turn-state) :ended-at timestamp))))
      (cond-> (assoc control :turn (inc turn) :round 0 :active? false)
        turn-state (assoc-in [:state :status] :waiting)))

    :loop/ended
    (do
      ;; Only the active cursor can have unfinished descendants. Completed model
      ;; results retain their status; missing tool states derive from the closed
      ;; turn on load, never from manufactured tool_results rows.
      (when (:active? control)
        (update-turn! tx session-id (:turn control)
                      #(cond-> % (contains? #{:running :paused} (:status %)) (assoc :status status :ended-at timestamp)))
        (update-round! tx session-id (:turn control) (:round control)
                       #(cond-> %
                          (= :running (:status %)) (merge (cond-> {:status status :ended-at timestamp}
                                                           error (assoc :error error))))))
      (when-not (= status :failed) (inbox/discard-pending! tx session-id))
      (-> control (assoc :stopping? false :active? false :recovery-required? (:recovery-required? event))
          (assoc :state (cond-> (assoc (select-keys (:state control) [:annotation-drafts])
                                       :status status :stopping? false)
                          error (assoc :error (state/public-error error))))))

    (throw (ex-info "Unknown durable session event" {:kind kind}))))

(defn commit!
  "Commit one runtime event, its targeted rows and summary in one transaction.
   No history scan or reconstruction occurs here. Transient events do no I/O."
  ;; Out-of-band answers commit before waking the loop. Its later idempotent
  ;; tool commit will have no summary delta left to publish.
  ([db session-id event] (commit! db session-id event {:changed! (some-> db meta ::index-changed! deref)}))
  ([db session-id {:keys [kind accepted-input? inbox-batch] :as event} options]
   (when-not (contains? #{:round/event :tool/started :context/prepared} kind)
   (if-let [write! (get-in db [:sessions :commit!])]
     (let [[uid delta ended] (write! session-id event (now options) options)]
       (publish-turn-ended! options uid ended)
       (publish-committed! options uid (assoc (select-keys event [:kind :turn :round]) :session-id session-id))
       (when (seq delta) (notify! options uid {session-id delta})))
   ;; This gate orders successful commits AND their notifications against
   ;; deletion and input acceptance. No late writer can recreate a deleted row.
     (sqlite/with-write-lock db
       (let [timestamp (now options)
             [user-id delta turn-event]
             (jdbc/with-transaction [tx db]
               (let [before (load-control tx session-id)
                     {:keys [user-id summary]} (summary-record tx session-id)]
                 (when-not before
                   (throw (ex-info "Unknown agent session"
                                   {:code :session_deleted :session-id session-id})))
                 (let [control (apply-event! tx session-id before timestamp
                                             (:delivery-by-source options default-delivery) event)
                       active-turn (when (:active? control)
                                     (jdbc/execute-one! tx
                                       ["SELECT turn_edn FROM turns WHERE session_id = ? AND turn_id = ?"
                                        session-id (:turn control)] sql-options))
                       paused? (= :paused (some-> active-turn :turn_edn edn/read-string :status))
                       status (if paused? :paused (get-in control [:state :status]))
                       fields (cond-> {:status status
                                       :waiting-for-answer? (waiting-for-answer? tx session-id control status summary event)
                                       :stopping? (boolean (:stopping? control))}
                                (contains? control :held?) (assoc :execution-held? (:held? control))
                                (or (and (= :input/queued kind) accepted-input?)
                                    (and (= :turn/started kind) (some #(not= :human (:kind %)) inbox-batch))
                                    (contains? #{:round/completed :tool/completed :turn/cancelled :turn/failed} kind)
                                    (and (contains? #{:stopped :cancelled :failed}
                                                    (get-in control [:state :status]))
                                         (not= (get-in before [:state :status])
                                               (get-in control [:state :status]))))
                                (assoc :activity-at timestamp))
                       delta (into {} (remove (fn [[k v]] (= v (get summary k)))) fields)]
                   (when-let [snapshot (:execution-snapshot event)]
                     (jdbc/execute! tx
                       ["INSERT INTO session_executions (session_id, turn_id, round_id, started_at, snapshot_edn) VALUES (?, ?, ?, ?, ?)"
                        session-id (:turn event) (or (:round event) 0) timestamp (pr-str snapshot)]))
                   (when-not (= before control)
                     (jdbc/execute! tx
                                    ["UPDATE sessions SET control_edn = ? WHERE id = ?"
                                     (pr-str control) session-id]))
                   (when (and summary (seq delta))
                     (jdbc/execute! tx
                                    ["UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
                                     (pr-str (merge summary delta)) session-id]))
                   [user-id (when summary delta)
                    (turn-ended-event tx session-id before event)])))]
         ;; Both observers run only after SQLite committed. Turn events are
         ;; explicitly best effort and can never turn a successful commit into
         ;; a runtime failure.
         (publish-turn-ended! options user-id turn-event)
         (publish-committed! options user-id {:session-id session-id :kind kind
                                              :turn (:turn event) :round (:round event)})
         (when (seq delta) (notify! options user-id {session-id delta}))))))))

(defn delete!
  "Atomically judge durable status/pending inputs and erase checkpoint+summary.
   Delivery rows deliberately survive. Caller then shuts down/evicts runtime."
  [db user-id id options]
  (if-let [erase! (get-in db [:sessions :delete!])]
    (do (erase! user-id id options) (notify! options user-id {id nil}))
  (sqlite/with-write-lock db
    (jdbc/with-transaction [tx db]
      (owned! tx user-id id)
      (let [saved (load-control tx id)
            status (get-in saved [:state :status])]
        (when-not (and (contains? #{:waiting :stopped :cancelled :failed} status)
                       (empty? (inbox/pending-for tx id)))
          (throw (ex-info "Cancel execution and drain pending input before deletion"
                          {:code :session_busy :session-id id})))
        (when-let [delete! (:on-delete! options)] (delete! tx id))
        (inbox/delete-session! tx id)
        (jdbc/execute! tx ["DELETE FROM session_summaries WHERE id = ?" id])
        (doseq [table ["tool_results" "rounds" "turns" "session_compactions" "session_executions" "session_tags"]]
          (jdbc/execute! tx [(str "DELETE FROM " table " WHERE session_id = ?") id]))
        (jdbc/execute! tx ["DELETE FROM sessions WHERE id = ?" id])
        (jdbc/execute! tx ["INSERT INTO deleted_sessions VALUES (?)" id])))
    (notify! options user-id {id nil})
    nil)))

(defn session
  "Load persistence hooks for ONE server-owned runtime. Do not attach two writers
   to the same id. Transient deltas/tool-starts are not written. All saves block
   until the SQLite transaction commits; only then does in-memory state advance.
   Return nil if the session id does not exist."
  ([db session-id] (session db session-id {}))
  ([db session-id options]
   (when-let [saved (load-context db session-id)]
     (let [pending (get-in db [:sessions :pending])
           opts (assoc options :writer-generation (:writer-generation saved))]
     {:initial-state (:state saved)
      :inbox-for #(if pending (pending session-id) (inbox/pending-for db session-id))
      :steer-pending? #(if pending (boolean (some (comp #{:steer} :delivery) (pending session-id)))
                           (inbox/steer-pending? db session-id))
      :load-display! #(load-display db session-id)
      :load-turn! (fn [turn]
                    (if pending (get-in (load-display db session-id {:turn turn}) [:turns turn])
                    (when-let [node (some-> (jdbc/execute-one! db
                                             ["SELECT turn_edn FROM turns WHERE session_id = ? AND turn_id = ?"
                                              session-id turn] sql-options) :turn_edn edn/read-string)]
                      (assoc node :rounds
                             (into {} (map (fn [row] [(:round_id row) {}]))
                               (jdbc/execute! db
                                 ["SELECT round_id FROM rounds WHERE session_id = ? AND turn_id = ?"
                                  session-id turn] sql-options))))))
      :binding (:binding saved)
      :handle (:handle (:metadata saved))
      :config (:config saved)
      :resume (dissoc saved :state)
      :commit! (fn [event _patch] (commit! db session-id event opts))}))))

(defn fork!
  "Copy a durable history prefix at one snapshot. Never loads or mutates the
   source runtime. Regenerate's active cursor is its durable execution intent."
  [db user-id source-id new-id {:keys [turn-id round-id mode]} options]
  (when-not (contains? #{:regenerate :branch} mode)
    (throw (ex-info "Unknown fork mode" {:code :invalid_fork_mode})))
  (when-not (and (string? new-id) (not (str/blank? new-id)))
    (throw (ex-info "Fork requires a new session id" {:code :invalid_session_id})))
  (if-let [fork (get-in db [:sessions :fork!])]
    (let [position {:turn-id turn-id :round-id round-id :mode mode}]
      (notify! options user-id (fork user-id source-id new-id position initial-control (now options)))
      new-id)
  (sqlite/with-write-lock db
    (let [patch
          (jdbc/with-transaction [tx db]
            (let [{source-summary :summary} (owned! tx user-id source-id)
                  metadata (-> (jdbc/execute-one! tx
                                 ["SELECT metadata_edn FROM sessions WHERE id = ?" source-id] sql-options)
                               :metadata_edn read-metadata)
                  turn (some-> (jdbc/execute-one! tx
                                 ["SELECT turn_edn FROM turns WHERE session_id = ? AND turn_id = ?"
                                  source-id turn-id] sql-options) :turn_edn edn/read-string)
                  round (some-> (jdbc/execute-one! tx
                                  ["SELECT round_edn FROM rounds WHERE session_id = ? AND turn_id = ? AND round_id = ?"
                                   source-id turn-id round-id] sql-options) :round_edn edn/read-string)]
              (when-not turn (throw (ex-info "Unknown turn" {:code :turn_not_found :turn-id turn-id})))
              (when-not round (throw (ex-info "Unknown round" {:code :round_not_found :round-id round-id})))
              (when (summary-record tx new-id)
                (throw (ex-info "Session id already exists" {:code :session_exists})))
              (when (jdbc/execute-one! tx ["SELECT id FROM deleted_sessions WHERE id = ?" new-id])
                (throw (ex-info "Deleted session id cannot be reused" {:code :session_deleted})))
              (when (= :branch mode)
                (when-not (:result round)
                  (throw (ex-info "Branch requires a committed model result" {:code :fork_incomplete_round})))
                (let [actual (into #{} (map :tool_id)
                               (jdbc/execute! tx
                                 ["SELECT tool_id FROM tool_results WHERE session_id = ? AND turn_id = ? AND round_id = ?"
                                  source-id turn-id round-id] sql-options))
                      unresolved (when (and (= :cancelled (:status turn))
                                            (= round-id (get-in turn [:cancellation :round-id])))
                                   (get-in turn [:cancellation :unresolved-tools]))]
                  (when-not (every? #(or (contains? actual (:id %))
                                        (contains? unresolved (:id %)))
                                    (get-in round [:result :tool-calls]))
                    (throw (ex-info "Branch requires resolved tools or cancellation facts"
                                    {:code :fork_incomplete_tools})))))
              (let [regenerate? (= :regenerate mode)
                    inherited (jdbc/execute-one! tx
                                [(str "SELECT * FROM session_compactions WHERE session_id = ? AND (cut_turn_id < ? OR (cut_turn_id = ? AND cut_round_id "
                                      (if regenerate? "<" "<=") " ?)) ORDER BY sequence DESC LIMIT 1")
                                 source-id turn-id turn-id round-id] sql-options)
                    later? (jdbc/execute-one! tx
                             ["SELECT 1 FROM rounds WHERE session_id = ? AND turn_id = ? AND round_id > ? LIMIT 1"
                              source-id turn-id round-id])
                    complete-turn? (and (not later?)
                                        (contains? #{:completed :interrupted :cancelled :failed} (:status turn)))
                    timestamp (now options)
                    copied-turn (cond
                                  regenerate? {:user-messages (:user-messages turn) :status :running :started-at timestamp}
                                  complete-turn? turn
                                  :else (merge (select-keys turn [:user-messages :started-at])
                                               (select-keys round [:ended-at]) {:status :interrupted}))
                    position {:turn-id turn-id :round-id round-id :mode mode}
                    child-handle (handle/allocate (or (:handle source-summary) (:title source-summary))
                                                  (taken-handles tx user-id))
                    edge (thread-edge tx user-id {:parent-session-id source-id})
                    child-metadata (assoc metadata :parent-session-id edge
                                                   :fork-position position :forked? false
                                                   :handle child-handle)
                    control (cond-> (if regenerate?
                              (-> initial-control
                                  (assoc :turn turn-id :round round-id :active? true :regenerate? true)
                                  (assoc-in [:state :status] :running))
                              (assoc initial-control :turn (inc turn-id)))
                              inherited (assoc :compaction-sequence (:sequence inherited)))
                    summary (merge (select-keys source-summary [:title :agent-id :model-id :model-label
                                                                :runner-id :workdir :bot-id :hidden?])
                                   {:id new-id :parent-session-id edge :fork-position position
                                    :created-at timestamp :activity-at timestamp
                                    :waiting-for-answer? false
                                    :status (if regenerate? :running :waiting) :stopping? false
                                    :archived? false :forked? false :handle child-handle})
                    prefix (str " WHERE session_id = ? AND (turn_id < ? OR (turn_id = ? AND round_id "
                                (if regenerate? "<" "<=") " ?))")]
                (jdbc/execute! tx ["INSERT INTO sessions VALUES (?, ?, ?, ?)"
                                   new-id user-id (pr-str child-metadata) (pr-str control)])
                (when inherited
                  (jdbc/execute! tx ["INSERT INTO session_compactions VALUES (?, ?, ?, ?, ?)"
                                     new-id (:sequence inherited) (:cut_turn_id inherited)
                                     (:cut_round_id inherited) (:record_edn inherited)]))
                (jdbc/execute! tx ["INSERT INTO turns SELECT ?, turn_id, turn_edn FROM turns WHERE session_id = ? AND turn_id < ?"
                                   new-id source-id turn-id])
                (jdbc/execute! tx ["INSERT INTO turns VALUES (?, ?, ?)" new-id turn-id (pr-str copied-turn)])
                (jdbc/execute! tx [(str "INSERT INTO rounds SELECT ?, turn_id, round_id, round_edn FROM rounds" prefix)
                                   new-id source-id turn-id turn-id round-id])
                (jdbc/execute! tx [(str "INSERT INTO tool_results SELECT ?, turn_id, round_id, tool_id, output_edn FROM tool_results" prefix)
                                   new-id source-id turn-id turn-id round-id])
                (when regenerate?
                  (jdbc/execute! tx ["INSERT INTO rounds VALUES (?, ?, ?, ?)"
                                     new-id turn-id round-id (pr-str {:status :running :started-at timestamp})]))
                (jdbc/execute! tx ["INSERT INTO session_summaries VALUES (?, ?, ?)" new-id user-id (pr-str summary)])
                ;; A fork continues the same work, so it inherits the parent's
                ;; tags: the assignment rows are copied, the vocabulary is shared.
                (jdbc/execute! tx ["INSERT INTO session_tags SELECT ?, tag_id FROM session_tags WHERE session_id = ?"
                                   new-id source-id])
                (jdbc/execute! tx ["UPDATE sessions SET metadata_edn = ? WHERE id = ?"
                                   (pr-str (assoc metadata :forked? true)) source-id])
                (jdbc/execute! tx ["UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
                                   (pr-str (assoc source-summary :forked? true)) source-id])
                {source-id {:forked? true}
                 new-id (assoc summary :tags (tag/session-tag-ids tx new-id))})))]
      (notify! options user-id patch)
      new-id))))
