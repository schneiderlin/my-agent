(ns com.zihao.agent-session.interface
  "Server-owned sessions. Loading starts recovery; observing never owns execution."
  (:require [missionary.core :as m]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session-index.interface :as index]
            [com.zihao.agent-session.annotation :as annotation]
            [com.zihao.agent-session.chat :as chat]
            [com.zihao.agent-session.context-revision :as revision]
            [com.zihao.agent-session.external :as external]
            [com.zihao.agent-session.loop.runtime :as loop-runtime]
            [com.zihao.agent-session.managed :as managed]
            [com.zihao.agent-session.runtime-pool :as pool]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-session.tag :as tag]
            [com.zihao.agent-session.tool-result :as tool-result]
            [com.zihao.agent-session.turn-event :as turn-event]))

(defn observe-chat [runtime metadata window]
  (chat/observe (:chat-index runtime) metadata window))

(defn user-message-index [runtime before]
  (chat/user-message-index (:chat-index runtime) before))

(defn context-editing
  "Optional native execution strategy. Raw history still belongs to the loop;
   only the dispatched model sees the editable projection."
  []
  {:context-tools revision/tools
   :server-tools revision/tools
   :model-journal revision/model-journal
   :prepare-context revision/prepare-context})

(defn- report-commit-error!
  [report! session-id event error]
  (when report!
    (try
      (report! (cond-> {:code :session_commit_failed
                        :session-id session-id
                        :event-kind (:kind event)}
                 (contains? event :turn) (assoc :turn (:turn event))
                 (contains? event :round) (assoc :round (:round event)))
               error)
      (catch Throwable report-error
        ;; Observability must never replace the persistence failure that owns
        ;; the session outcome, but retain it for any later stack report.
        (.addSuppressed ^Throwable error report-error)))))

(defn- reporting-persistence
  [persistence session-id report!]
  (if-not report!
    persistence
    (update persistence :commit!
            (fn [commit!]
              (fn [event patch]
                (try
                  (commit! event patch)
                  (catch Throwable error
                    (report-commit-error! report! session-id event error)
                    (throw error))))))))

(defn- bind-tools [db handoff id binding options]
  (let [allowed (:allowed-tool-names options)
        execution-key (fn [turn round call-id]
                        ;; A truncated display position can name a new execution Turn.
                        [id (if-let [generation (:writer-generation binding)]
                              (str generation ":" turn) turn) round call-id])
        rejected? #(and allowed (not (contains? allowed (:name %))))
        local-call (or (:local-call options) (constantly nil))
        dispatch (if handoff
                   (runner/tool-task handoff
                     (merge binding {:session-id id :execution-key execution-key}
                            (select-keys options [:unified-execution? :runner-plugin-tools :result->value :runner-binding-task]))
                     (:server-tools options))
                   (:tool-task options))]
    (cond-> (assoc options :tool-task
                   (fn [context call]
                     (if (rejected? call)
                       (m/sp (throw (ex-info "This tool is not enabled for the Agent." {:code :tool_not_allowed})))
                       (if-let [run (local-call call)]
                         (m/via m/blk (run))
                         (dispatch (cond-> context
                                     (:writer-generation binding) (assoc :writer-generation (:writer-generation binding)))
                                   call)))))
      handoff (assoc :tool-dispatched?
                     (fn [{:keys [turn round subscribed?]} call]
                       (if (or (rejected? call) (local-call call) (contains? (:server-tools options) (:name call)))
                         subscribed?
                         (boolean (runner/delivery-row db (execution-key turn round (:id call))))))))))

(defn service
  "Opens the Server Thread service and proactively recovers unfinished work.

   Opening the service starts every Thread whose durable checkpoint is unfinished;
   observing a Thread never owns its execution.

   Parameters:
  - `db-or-path` — Server database path, or an already opened handle when the host
    also writes through it (a Server tool answered out of band). One handle means
    one SQLite datasource and one in-process writer gate.
  - `options-for` — function of `(session-id context)` returning the runtime options
    for one Thread, forwarded to `start!`. `context` carries the Thread's durable
    `:binding` keys (`:runner-id`, `:workdir`) plus `:handle` and, when the Thread
    was created with one, `:config`. The returned map supplies `:round-task` and
    `:tool-task` — or
    `:server-tools` when `:runners` is supplied; tool tasks take `[context call]` —
    and may add `:round-ctx`, `:summarize-task`, `:context-token-bound`,
    `:execution-allowed?`, `:result->value` and `:allowed-tool-names` (an optional
    set of names admitted before Server/Runner dispatch). An optional
    `:finish-tool-name` names a registered Server tool whose successful batch
    completes the Turn without another model request. `:resolve-thread-execution!`
    can replace the service resolver for this Thread, with the same metadata
    input and secret-free snapshot result, including for non-catalogue models.
  - `options` — service options map:
    - `:resolve-execution!` — resolves the current owned metadata to a secret-free
      config at Turn admission and explicit retry for catalogue-backed Threads.
    - `:validate-agent!` — rechecks the selected Agent under the creation writer lock.
    - `:on-create!` — host writes `[tx id metadata]` committed with a new row.
    - `:on-delete!` — host cleanup `[tx id]` committed with session deletion.
    - `:on-index-change!` — host callback `[user-id patch]` after summary writes commit.
    - `:admit-mail!` — host authority `[tx request]` checked at durable delivery.
    - `:delivery-by-source` — allowed source keywords mapped to `:steer` or
      `:enqueue`. Replaces the default `{:human :steer :agent :enqueue}`.
      Changes apply only to new receipts.
    - `:trigger-presets` — runtime triggers for existing Threads. Each supplies
      `:id`, `:thread-id`, `:user-id`, a registered host `:source` and `:start!`.
      Human and agent identities are reserved for their own send paths.
    - `:runners` — optional Runner catalogue; enables the delivery service so Runner
      tool calls are dispatched durably and their results collected.
    - `:delivery-options` — optional map forwarded to the delivery service
      (`:pause-task` replaces its poll clock).
    - `:idle-clock` — monotonic milliseconds for runtime expiry, independent of storage time.
    - `:clock` — optional zero-argument epoch-millis function for summary activity
      and durable Turn/Round timestamps; defaults to `System/currentTimeMillis`.
    - `:on-commit-error!` — optional `[safe-context error]` reporter called before an
      infrastructure failure ends a runtime. Its own failure is suppressed onto
      `error` and never masks the persistence failure.
    - `:on-turn-event-error!` — optional `[safe-context error]` observer for turn
      event publisher failures that happen after a successful commit.
    - `:on-committed!` — optional `[user-id {:session-id :kind :turn :round}]`
      observer for every committed durable event. It runs on the session's write
      path, under the session gate and before the loop continues, so it must only
      record what happened and hand real work to its own executor; a throwing
      observer is reported through `:on-turn-event-error!` and never fails the
      commit. Use `read-progress` and `:rename-if!` for the state it is allowed
      to act on.

  Returns: map of trusted host capabilities, none of which is an auth check or an
  HTTP route.
  - `:session-for!(id)` — managed capabilities for `id`, loaded on first use, or nil.
    Commands and subscriptions resolve by id. Cancel, result and external callbacks
    refer only to the original writer, even if it has been unloaded.
  - `:triggers` — host-only Inbox trigger registry. Use its `:register!` to
    start presets after creating a Thread. Shutdown stops all registrations.
  - `:loaded-session-for(id)` — the runtime already running for `id`, or nil; never
    loads, starts or resumes one. A durable write that a live reader must also see
    uses this to tell bringing a runtime along from starting one just to say so.
  - `:create!(id, metadata)` — seeds storage only; `metadata` requires `:user-id`,
    and a repeated creation must agree with the immutable selection already stored or
    it throws `:session_binding_conflict`.
  - `:metadata-for(user-id, id)` — owned fixed metadata plus summary row without
    loading a runtime.
  - `:metadata-for-any(id)` — the same read across owners, reporting the owner.
  - `:session-by-handle(user-id, handle)` — the Thread this account holds under
    `handle`, without loading a runtime.
  - `:list-threads!(user-id, request)` — the account's Threads as bounded rows
    (`com.zihao.agent-session-state.threads`), newest activity first. `:self`
    names the reading Thread, which is always visible and whose relation each row
    reports; `:include-archived` / `:include-forks` widen past the user's own
    list; `:max-rows` is clamped. A list never loads a runtime.
  - `:read-thread!(user-id, request)` — one Thread's history as a bounded,
    reader-facing payload (`com.zihao.agent-session-state.history`), resolved by
    `:thread` (a handle) or `:id`. Options `:since`, `:detail`
    (`summary` by default, `transcript`, `full`), `:max-turns`, `:max-chars`.
    `:turn` selects a Round index; `:turn` with `:round` selects one Round. Returns the
    projection headed by `:ref` (`{:thread <handle> :title <title>}`, the one
    Thread reference every reader draws), `:status`, and `:parent` as another
    reference. A read never loads, starts, resumes or steers the Thread it reads
    (`docs/decisions/thread-history-reading.md`). Unknown handle and another
    account's Thread are both `:unknown_thread`.
  - `:send-message!(request)` — `{:kind :human
    :session-id id :message canonical-message}` submits input the way a human does,
    while `{:kind :agent :user-id u :session-id id :from-thread t :text s}` stores
    durable mail and schedules a wakeup independently. Both receipts confirm
    storage only. Other registered host events take `:kind`, `:user-id`,
    `:session-id` and `:message`. No source accepts a sender from
    the caller: this edge stamps `:source` (`docs/decisions/thread-messaging.md`),
    and agent mail resolves the sender's handle from `:from-thread`. An unknown
    `:kind` throws `:invalid_message_source`, an unknown Thread
    `:session_not_found`.
  - `:hold-execution!(id)` / `:resume-execution!(id)` — cold tasks for a durable
    scheduling hold.
  - `:cancel-turn!(id, turn-id)` — task yielding
    `{:turn-id id :status terminal-status}`, or `:session_not_found` /
    `:turn_not_found`.
  - `:retry-round!(id, turn-id, round-id)` — cold targeted retry task.
  - `:fork!(user-id, source-id, {:turn-id t :round-id r :mode :branch|:regenerate
    :session-id optional})` — cold task returning the new id; `:regenerate` starts
    the new Thread only after the Fork commits.
  - `:index-signal-for(user-id)` — the per-user summary index flow; see
    `com.zihao.agent-session-index.interface/service`.
  - `:turn-events-for(user-id)` — online-only, best-effort turn event flow.
  - `:tags-for(user-id)`, `:create-tag!`, `:update-tag!`, `:delete-tag!(user-id,
    tag-id)` and `:set-thread-tags!(user-id, id, tag-ids)` — one account's Thread tag
    vocabulary and one Thread's membership. A tag write publishes the same
    `{id {:tags ids}}` index patch a commit does.
  - `:archive-tree!(user-id, id, expected-count)` — archive the branch atomically
    if the number of unarchived Threads still matches the menu.
  - `:rename!(user-id, id, title)`, `:archive!(user-id, id, archived?)` and
    `:delete!(user-id, id)` — summary writes. `:rename-if!(user-id, id,
    expected-title, title)` is the guarded form: it writes only while the Thread
    still holds `expected-title` and returns true when it wrote, so a late
    generated title cannot overwrite a user rename. `:archive!` throws unless the flag is a
    boolean; `:delete!` erases storage, shuts the runtime down and evicts it, and
    throws `:session_busy` while the Thread is still running or has pending input.
  - `:sweep!()` — synchronously run the same idle check as the hourly sweep.
  - `:recovery-errors` — atom of `{session-id error}` for Threads that failed to
    recover at startup; they are skipped, not retried.
  - `:delivery-failures` — the delivery service's fatal error atom, or nil when no
    `:runners` were supplied.
  - `:shutdown!()` — stops runtimes and delivery without a durable cancellation;
    terminal Threads' pending handoffs recover independently."
  ([db-or-path options-for] (service db-or-path options-for {}))
  ([db-or-path options-for {:keys [runners delivery-options clock idle-clock on-commit-error! resolve-execution! validate-agent!
                                   on-turn-event-error! on-committed! delivery-by-source trigger-presets on-create!]
                            :as options
                            :or {delivery-by-source store/default-delivery}}]
   (when-not (map? delivery-by-source)
     (throw (ex-info "Expected a source to delivery map" {:code :invalid_delivery_policy})))
   (doseq [kind (keys delivery-by-source)] (inbox/delivery-for delivery-by-source kind))
   (let [db (if (string? db-or-path) (store/open! db-or-path) db-or-path)
         blocking-executor (async/executor m/blk)
         index (index/service (fn [user-id] (m/via blocking-executor (store/summaries db user-id))))
         host-index (::store/index-changed! (meta db))
         turn-events (turn-event/service)
         storage-options (cond-> {:changed! (fn [uid patch]
                                              ((:changed! index) uid patch)
                                              (when-let [changed! (:on-index-change! options)]
                                                (changed! uid patch)))
                                  :on-create! on-create!
                                  :on-delete! (:on-delete! options)
                                  :validate-agent! validate-agent!
                                  :delivery-by-source delivery-by-source
                                  :turn-ended! (:publish! turn-events)
                                  :on-turn-event-error! on-turn-event-error!
                                  :on-committed! on-committed!}
                           clock (assoc :clock clock))
         handoff (when runners (runner/delivery-service db runners delivery-options))
         recovery-errors (atom {})
         open!
         (fn [id touch!]
             (when-let [persistence (store/session db id
                                      (assoc storage-options :on-committed!
                                        (fn [user event]
                                          (touch!)
                                          (when on-committed! (on-committed! user event)))))]
               (let [persistence (reporting-persistence persistence id on-commit-error!)
                     binding (:binding persistence)
                     config (:config persistence)
                     build (fn [config]
                             (bind-tools db handoff id (assoc binding :writer-generation (get-in persistence [:resume :writer-generation]))
                               (options-for id (cond-> (assoc binding :handle (:handle persistence))
                                                 config (assoc :config config)))))
                     options (build config)
                     ;; A host may own the execution snapshot for this specific Thread.
                     resolve-turn! (or (:resolve-thread-execution! options)
                                       (when (and (:model-id config) (get-in persistence [:resume :metadata :agent-id]))
                                         resolve-execution!))
                     runtime (if-let [dispatch (:external-dispatch! options)]
                               (external/start! persistence dispatch (:recover-external? options))
                               (loop-runtime/start!
                                 (cond-> (assoc options :persistence persistence)
                                   (and resolve-turn! (not (:read-only? config)))
                                   (assoc :build-execution build
                                          :resolve-execution!
                                          #(resolve-turn! (:metadata (store/metadata-for db (:user-id config) id)))))))
                     index> (chat/index-signal id (:config persistence) (:signal runtime))]
                 (assoc runtime :chat-index index>))))
         pool (managed/start! db open! (or idle-clock #(quot (System/nanoTime) 1000000)))
         session-for! #(managed/handle pool % false)
         loaded-session-for #(managed/handle pool % true)
         admit-mail! (fn [{:keys [session-id] :as request}]
                       ;; The receipt confirms storage. A delayed wakeup cannot undo it.
                       (let [stored (pool/update-id! pool session-id
                                      #(store/enqueue-mail! db delivery-by-source
                                         (assoc request :time (System/currentTimeMillis)) (:admit-mail! options)))]
                         ((m/sp
                            (when-let [runtime (m/? (m/via blocking-executor (session-for! session-id)))]
                              (m/? ((:mail-ready! runtime)))))
                          (fn [_])
                          #(swap! recovery-errors assoc session-id %))
                         stored))
         triggers (inbox/trigger-registry
                    (fn [{:keys [thread-id user-id source]}]
                      (when (#{:human :agent} source)
                        (throw (ex-info "Reserved trigger source" {:code :invalid_message_source})))
                      (inbox/delivery-for delivery-by-source source)
                      (store/metadata-for db user-id thread-id))
                    (fn [{:keys [thread-id user-id source]} message]
                      (admit-mail! {:session-id thread-id :user-id user-id :kind source :message message})))
         shutdown! (fn []
                     (when host-index (compare-and-set! host-index (:changed! index) nil))
                     ((:shutdown! triggers))
                     (try ((:shutdown! pool))
                          (finally (when handoff ((:shutdown! handoff))))))
         fork-session! (fn [user-id source-id {:keys [session-id mode] :as request}]
                         (let [id (or session-id (str (random-uuid)))]
                           (pool/create-id! pool id #(store/fork! db user-id source-id id request storage-options))
                           (when (= :regenerate mode)
                             ;; A committed Fork survives runtime startup failure.
                             (try (session-for! id)
                                  (catch Exception error (swap! recovery-errors assoc id error))))
                           id))]
     (when host-index (reset! host-index (:changed! index)))
     (doseq [id (store/recoverable-ids db)]
       (try (session-for! id)
            (catch Exception error (swap! recovery-errors assoc id error))))
     (try
       (doseq [preset trigger-presets] ((:register! triggers) preset))
       (catch Exception e (shutdown!) (throw e)))
     (cond-> {:create! (fn [id metadata]
                 (pool/create-id! pool id #(store/create! db id metadata storage-options))
                 id)
      :initialize-reserved! (fn [id metadata]
                              (pool/create-id! pool id
                                #(store/create! db id metadata (assoc storage-options :reserved? true))))
      :sweep! #(pool/sweep! pool)
      :session-for! session-for!
      :triggers triggers
      :loaded-session-for loaded-session-for
      :metadata-for (fn [user-id id] (store/metadata-for db user-id id))
      :session-by-handle (fn [user-id handle] (store/summary-for-handle db user-id handle))
      :list-threads!
      (fn [user-id {:keys [self include-archived include-forks max-rows include-ids?]}]
        (m/sp
          (state/thread-list (store/summaries db user-id)
                             {:self-id self
                              :include-ids? include-ids?
                              :include-archived? include-archived
                              :include-forks? include-forks
                              :max-rows max-rows})))
      :read-thread!
      (fn [user-id {:keys [thread id turn round locations?] :as request}]
        (m/sp
          (let [summary (if (some? id)
                          (:summary (store/metadata-for db user-id id))
                          (or (store/summary-for-handle db user-id thread)
                              (throw (ex-info "Unknown Thread"
                                              {:code :unknown_thread :thread thread}))))
                thread-id (:id summary)
                parent-id (:parent-session-id summary)
                parent (when parent-id (:summary (store/metadata-for db user-id parent-id)))]
            ;; Everything below reads durable rows. Nothing here asks the
            ;; registry for a runtime, which is what keeps a read harmless. The
            ;; page is headed by the same reference a list row and a chip draw:
            ;; names to pass back, never ids (`thread-reference/display`).
            (state/project-history (store/load-display db thread-id {:turn turn :round round})
              (assoc request
                :location-thread-id (when locations? thread-id)
                :encode tool-result/model-text
                :header (cond-> {:ref (state/thread-display (state/thread-reference summary))
                                 :status (some-> (:status summary) name)}
                          parent (assoc :parent (state/thread-display (state/thread-reference parent)))))))))
      ;; Administrator read: the only service capability that resolves another
      ;; owner's fixed metadata, and it reports that owner.
      :metadata-for-any (fn [id] (store/metadata-for-any db id))
      :hold-execution! (fn [id]
                         (m/sp
                           (let [runtime (session-for! id)]
                             (when-not runtime
                               (throw (ex-info "Unknown session" {:code :session_not_found :session-id id})))
                             (m/? ((:hold-execution! runtime))))))
      :resume-execution! (fn [id]
                           (m/sp
                             (let [runtime (session-for! id)]
                               (when-not runtime
                                 (throw (ex-info "Unknown session" {:code :session_not_found :session-id id})))
                               (m/? ((:resume-execution! runtime))))))
      :steer-turn! (fn [id turn text]
                     (m/sp
                       (let [runtime (session-for! id)]
                         (when-not runtime
                           (throw (ex-info "Unknown session" {:code :session_not_found :session-id id})))
                         (if-let [steer! (:steer-turn! runtime)]
                           (m/? (steer! turn text))
                           (throw (ex-info "Session does not support external Steer" {:code :steer_unsupported}))))))
      :cancel-turn! (fn [id turn]
                      (m/sp
                        (let [runtime (session-for! id)]
                          (when-not runtime
                            (throw (ex-info "Unknown session" {:code :session_not_found :session-id id})))
                          (m/? ((:cancel-turn! runtime) turn)))))
      :retry-round! (fn [id turn round]
                      (m/sp
                        (let [runtime (session-for! id)]
                          (when-not runtime
                            (throw (ex-info "Unknown session" {:code :session_not_found :session-id id})))
                          (m/? ((:retry-round! runtime) turn round)))))
      :fork! (fn [user-id source-id request] (m/sp (fork-session! user-id source-id request)))
      :change-annotation! (fn [id op draft]
                            (m/sp
                              (let [runtime (or (session-for! id)
                                                (throw (ex-info "Unknown session" {:code :session_not_found})))]
                                (m/? ((:change-annotation! runtime) op draft)))))
      :send-message!
      (fn [{:keys [kind session-id message] :as request}]
        (inbox/delivery-for delivery-by-source kind)
        (if (= :human kind)
          (m/sp
            (let [runtime (or (session-for! session-id)
                              (throw (ex-info "Unknown session"
                                              {:code :session_not_found :session-id session-id})))]
              (m/? (((if (:consume-annotations? request) :submit-user-input! :submit-message!) runtime)
                    (assoc message :time (System/currentTimeMillis))))))
          (m/sp (admit-mail! request))))
      :index-signal-for (:signal-for index)
      :turn-events-for (:flow-for turn-events)
      :tags-for (fn [user-id] (tag/catalog db user-id))
      :create-tag! (fn [user-id request] (tag/create! db user-id request storage-options))
      :update-tag! (fn [user-id tag-id request]
                     (tag/update! db user-id tag-id request storage-options))
      :delete-tag! (fn [user-id tag-id]
                     (tag/delete! db user-id tag-id storage-options))
      :set-thread-tags! (fn [user-id id tag-ids]
                          (tag/set-session-tags! db user-id id tag-ids storage-options))
      :select-model! #(store/select-model! db %1 %2 %3 storage-options)
      :rename! #(store/update-summary! db %1 %2 {:title %3} storage-options)
      :rename-external! (fn [uid id title revision]
                          (store/update-summary! db uid id {:title title} storage-options revision))
      :rename-if! #(store/replace-title-if! db %1 %2 %3 %4 storage-options)
      :archive-tree! #(store/archive-tree! db %1 %2 %3 storage-options)
      :archive! (fn [user-id id archived?]
                  (when-not (boolean? archived?)
                    (throw (ex-info "Archive flag must be boolean" {})))
                  (store/update-summary! db user-id id {:archived? archived?} storage-options))
      :delete! (fn [user-id id]
                 (pool/delete-id! pool id #(store/delete! db user-id id storage-options))
                 ((:remove-thread! triggers) id))
      :recovery-errors recovery-errors
      :delivery-failures (:failures handoff)
      :receive-upload! (when handoff (partial runner/receive-upload! handoff))
      :shutdown! shutdown!}
       (get-in db [:sessions :commands])
       (merge ((get-in db [:sessions :commands]) storage-options))
       (get-in db [:sessions :truncate!])
       ;; Retire the cached writer just as for deletion. A subsequent open
       ;; reads the replacement cursor and delivery generation together.
       (assoc :truncate! (fn [uid id first-removed]
                           (pool/delete-id! pool id
                             #((get-in db [:sessions :truncate!]) uid id first-removed storage-options))))))))
;; The runtime and one-database lifecycle a composition root owns directly: the
;; host opens the single Server database and hands the same handle to the session
;; service, the runner catalogue, media and preferences.

(defn start!
  "Starts one Thread runtime from explicit options, without the service around it.

  The runtime owns one Thread's execution: it folds the durable prefix into its
  display state, accepts input, runs turns and rounds, and publishes deltas.
  Observation never owns execution.

  Parameters:
  - `options` — runtime options map:
    - `:round-task` — required; function of `[journal emit]` (or of `[journal emit
      round-ctx]` when `:round-ctx` is supplied) returning a cold task that runs one
      model round against the journal and reports deltas through `emit`.
    - `:tool-task` — function of `[context call]` returning a cold task for one tool
      call; required whenever a round may produce tool calls.
    - `:persistence` — optional durable hooks of the Thread: `:initial-state`,
      `:resume`, a synchronous `:commit!`, `:inbox-for` (ordered pending rows),
      `:steer-pending?` (durable interruption check), `:load-display!` and `:load-turn!`.
      Without it the runtime keeps no durable state and lives in memory only.
    - `:config` — frozen model configuration, also used by `:summarize-task`.
    - `:round-ctx` — optional `[display-state]` function feeding a third round-task
      argument, so a recovered runtime can rebuild its context with no observer.
    - `:summarize-task` — optional `[request]` cold, tool-free summarizer task.
    - `:context-token-bound` — optional `[journal]` function supplying a conservative
      integer token bound when the text-only default is insufficient (required for
      images).
    - `:execution-allowed?` — optional synchronous account-active check; a false
      value records a durable hold, and reenabling alone never releases it.
    - `:tool-dispatched?` — optional `[context call]` predicate telling a subscribed
      local tool from one already handed to a Runner.
    - `:report-loop-failure!` — optional `[context error]` observer for Turn and runtime
      failures, with the original Throwable and current turn, round and tool ids.
    - `:report-round-failure!` — optional `[{:turn :round :error}]` observer called
      before a failed Round is committed. `:error` still carries the trusted
      diagnostics under `com.zihao.agent-session-state.interface/failure-trusted-key`,
      which is what a host logs; every reader-visible surface gets the same error
      through `public-error` instead.

  Returns: map with `:signal` (a flow of a full snapshot then sparse deltas),
  `:submit!`, `:submit-message!`, `:mail-ready!`, `:hold-execution!`,
  `:resume-execution!`, `:stop!`, `:cancel-turn!`, `:retry-round!`, `:cancel!`,
  `:shutdown!` and `:result`. Sending commands returns cold tasks; `:shutdown!`
  stops execution without a durable cancel."
  [options]
  (loop-runtime/start! options))

(defn open!
  "Opens the Server database, creating it and its schemas when absent.

  Parameters:
  - `path` — filesystem path of the SQLite database; parent directories are
    created, the connection runs with a 5s busy timeout and `synchronous=FULL`, and
    WAL mode is enabled (a connection setting, not part of the schema).

  Returns: an open datasource handle ready for `service` and the repository
  functions below. The Thread, agent-message and Thread-tag schemas are ensured in
  this one open."
  [path]
  (store/open! path))

(defn summaries
  "Reads one account's complete Thread summary map.

  Parameters:
  - `db` — open Server datasource.
  - `user-id` — owner id; must be a nonempty string, otherwise this throws
    `ex-info` with `:code :user_required`.

  Returns: `{session-id summary}` for every Thread the account owns, archived rows
  included, with `:tags` attached as tag ids. No checkpoint is read and no runtime
  is loaded, so this is a list read rather than an execution read."
  [db user-id]
  (store/summaries db user-id))

(defn recoverable-ids
  "Finds the Threads whose durable checkpoint says work is unfinished.

  Parameters:
  - `db` — open Server datasource.

  Returns: vector of session ids that are active, have pending input or Inbox mail, are stopping,
  or are still `:running` after a crash. Threads whose saved status is `:failed`,
  `:cancelled` or `:stopped` are excluded. `service` uses it to recover at startup."
  [db]
  (store/recoverable-ids db))

(defn with-annotation-feedback
  "One model-facing text with the learner's review annotations appended.

  The message channel uses the same rendering, so a host that delivers annotations
  on another carrier — the tool result a question's answer becomes — appends this
  instead of composing its own block, and the model reads one format either way.
  A nil or empty annotation list returns `text` unchanged."
  [text annotations]
  (annotation/with-feedback text annotations))

(defn load-session
  "Reads one Thread's full durable state from a single SQLite snapshot.

  Parameters:
  - `db` — open Server datasource.
  - `session-id` — Thread id.

  Returns: map with the durable control fields (`:turn`, `:round`, `:active?`,
  `:stopping?`, `:held?`, `:state`, …), Inbox-derived `:pending`, rebuilt `:journal`,
  `:compaction`, `:metadata`, `:binding`, `:config`, `:paused?`, per-turn `:state`
  with `:turns`/`:rounds`/`:tools`, and `:batch` for an active round that already
  has a committed result. Nil when the id does not exist; throws
  `:session/infrastructure` when the saved compaction sequence has no committed
  compaction."
  [db session-id]
  (store/load-session db session-id))

(defn read-progress
  "Reads one Thread's execution head, for a post-commit observer that must judge a
  policy without paying a history read.

  Parameters:
  - `db` — open Server datasource.
  - `session-id` — Thread id.

  Returns: `{:user-id :summary :control :turn-count :first-turn}`. `:control` is
  the cursor (`:turn` `:round` `:active?`), `:turn-count` how many Turns the
  Thread has, and `:first-turn` the earliest Turn reduced to
  `{:number :status :responses}` — its status and how many of its Rounds carry an
  accepted model result. Conversation text, tool output and the journal are not
  read. Nil when the Thread does not exist."
  [db session-id]
  (store/read-progress db session-id))

(defn commit!
  "Commits one runtime event together with the rows and summary it changes.

  Parameters:
  - `db` — open Server datasource.
  - `session-id` — Thread id.
  - `event` — runtime event map:
    - `:kind` — required; which transition to apply. Durable kinds are
      `:execution/held`, `:execution/resumed`, `:context/compacted`, `:input/queued`,
      `:loop/waiting`, `:turn/started`, `:round/started`, `:round/completed`,
      `:round/failed`, `:round/retried`, `:tool/completed`, `:turn/completed`,
      `:turn/interrupted`, `:turn/cancelled`, `:turn/failed`, `:loop/recovered`
      and `:loop/ended`; the transient kinds
      `:round/event`, `:tool/started` and `:context/prepared` do no IO at all, and
      any other kind throws.
    - `:turn`, `:round` — the turn and round id the transition applies to.
    - `:messages`, `:stopping?` — pending human inputs and stop flag on
      `:input/queued`. `:turn/started` consumes an ordered Inbox batch that
      can include agent mail between those inputs.
    - `:result` — committed model result of `:round/completed`, which also moves the
      summary usage when it carries `:usage`.
    - `:answer` — final answer text of `:turn/completed`.
    - `:id`, `:output` — tool call id and its committed output for `:tool/completed`.
    - `:turn-state` — the closed turn node of `:turn/cancelled` or `:turn/failed`.
    - `:next-turn` — first unused cursor after `:loop/recovered`.
    - `:record` — compaction record of `:context/compacted`.
    - `:status`, `:error` — terminal loop status and optional error for `:loop/ended`.
    - `:accepted-input?` — optional; marks input the loop actually admitted, which is
      what advances the summary `:activity-at`.
  - `options` — optional commit hooks map:
    - `:changed!` — `(user-id, {session-id delta})` index patch callback, called
      after the transaction commits and only when the summary changed.
    - `:turn-ended!` — turn-ended publisher, called after commit and only when the
      event ends a turn.
    - `:on-turn-event-error!` — `[safe-context error]` observer for publisher
      failures; best effort, never turned into a runtime failure.
    - `:clock` — optional epoch-millis function; defaults to
      `System/currentTimeMillis`.

  Returns: nil. An unknown or already deleted Thread throws
  `ex-info` with `:code :session_deleted`; a conflicting compaction cursor throws
  `:session/infrastructure`, and a Turn that does not consume the whole pending
  batch throws `:pending_batch_conflict`. Nothing is notified unless the write
  committed."
  ([db session-id event]
   (store/commit! db session-id event))
  ([db session-id event options]
   (store/commit! db session-id event options)))

;; Administrator reads. These are the only host capabilities that span owners;
;; every user-scoped function above keeps its ownership predicate.

(defn all-summaries
  "Reads every Thread summary row in the database, with its owner.

  Parameters:
  - `db` — open Server datasource.

  Returns: vector of summary maps, ordered by session id, each with `:user-id` and
  `:tags` resolved to `{:id :name :color}` — another account's tag ids mean nothing
  to the reader, so the vocabulary is expanded here. One SQLite snapshot; no
  runtime and no checkpoints are read."
  [db]
  (store/all-summaries db))

(def tag-colors
  "The palette a Thread tag may name, `[\"gray\" \"red\" \"orange\" \"green\" \"blue\"
  \"purple\"]`. The Server owns the list so every client renders the same keys."
  tag/colors)

(defn metadata-for-any
  "Reads one Thread's fixed creation metadata and current summary row across owners.

  Parameters:
  - `db` — open Server datasource.
  - `id` — Thread id, without an ownership predicate.

  Returns: `{:user-id owner :metadata metadata :summary summary}` where `:user-id`
  is the Thread's own owner, so a reader never borrows the administrator's identity.
  Throws `ex-info` with `:code :session_not_found` when the id does not exist."
  [db id]
  (store/metadata-for-any db id))
