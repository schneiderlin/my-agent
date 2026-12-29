(ns com.zihao.agent-session.loop
  "Round = one LLM call; turn = calls through final answer; loop = many turns.

   Two layers live here. The task factories at the top compose those three
   units as cold Missionary processes; the event write path below them is the
   session's single writer, turning each durable event into a reader-visible
   delta, an execution-visible control and the wakeups the runtime parks on.
   The runtime that assembles one session from all of it is
   `com.zihao.agent-session.loop.runtime`."
  (:require [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.compaction :as compaction]
            [com.zihao.agent-session.context-revision :as revision]
            [com.zihao.agent-session.tool-result :as tool-result]
            [missionary.core :as m])
  (:import [missionary Cancelled]))

(defn failure-scope
  "A local failure stays at its caller (tool or round). An uncertain delivery
   ends this turn. Never continue across a failed commit or unsafe runtime."
  [error]
  (loop [e error scope :local isolated? false]
    (if-not e scope
      (let [data (ex-data e)]
        (cond
          ;; Only an adapter can vouch for its immediate cause. Still inspect
          ;; the rest of the chain for storage failures and VM errors.
          (and isolated? (or (instance? LinkageError e) (instance? AssertionError e)))
          (recur (ex-cause e) scope false)
          (or (instance? Error e) (instance? Cancelled e) (instance? java.sql.SQLException e)
              (:session/commit-failed data) (= :tool_result_conflict (:code data))) :session
          :else (recur (ex-cause e) (if (:session/infrastructure data) :turn scope)
                       (:session/isolated data)))))))

(defn infrastructure? [error]
  (not= :local (failure-scope error)))

(defn prepare-context-task
  "Ask the summarizer for a cumulative summary when the plan says one is due, and
   commit it before the business request goes out. Returns the journal to use for
   that request: unchanged, or the summary message followed by the retained
   Rounds."
  [{:keys [config summarize-task control emit! bound]} journal turn round force?]
  (m/sp
    (try
      (if-let [plan (compaction/plan config (:compaction @control) journal force? bound)]
        (let [_ (when-not summarize-task
                  (throw (ex-info "Model host has no summarize-task capability" {:code :compaction_unavailable})))
              started (System/currentTimeMillis)
              request {:purpose :compaction :config config :tools []
                       :instructions compaction/instructions
                       :previous (:previous plan) :history (:history plan)
                       :max-summary-tokens (:max-output-tokens config)}
              result (compaction/validate-result (m/? (summarize-task request)))
              record (merge (select-keys result [:summary :usage :request-id :request-ids :compaction-template-id])
                            {:sequence (inc (or (:sequence (:compaction @control)) 0))
                             :cut (:cut plan) :reason (:reason plan) :policy compaction/policy
                             :model (select-keys config [:provider-id :model-id :remote-model :effort
                                                         :provider :model])
                             :started-at started :committed-at (System/currentTimeMillis)
                             :input-token-bound (:input-token-bound plan)})
              prepared (into [(compaction/summary-message record)] (:retained plan))]
          ;; Commit is synchronous and under the runtime cancellation gate.
          (emit! {:kind :context/compacted :turn turn :round round :record record :journal prepared})
          prepared)
        journal)
      (catch Throwable error
        (when (or (instance? Cancelled error) (infrastructure? error)) (throw error))
        (throw (ex-info (str "Compaction failed before the business request: " (ex-message error))
                        (merge (ex-data error) {:stage :compaction :business-request-issued? false}) error))))))

(defn- round-failure-error
  "The round `:error` one failed round records.

   It carries the public classification the model boundary normalized
   (`:category`, `:status-code`, `:provider`, `:retryable?`), the loop's own
   `:code`/`:message`, and the trusted diagnostics under
   `state/failure-trusted-key` for durable storage and the Server's log line.
   `:stage` is the loop's scope (`:compaction` when the failure happened before
   the business request); the model's own stage stays in `:model/stage`."
  [error data]
  (let [model-error (:error data)
        stage (or (:stage data) (:stage model-error))
        trusted (:error/trusted data)]
    (cond-> (merge model-error
                   ;; Reader-safe facts a caller raised about the request itself.
                   ;; `:image/budget` is the deterministic image accounting the
                   ;; browser shows; nothing provider-internal travels here.
                   (select-keys data [:model/error :business-request-issued? :image/budget :compaction-template-id])
                   {:message (ex-message error) :code (:code data)})
      stage (assoc :stage stage)
      (and (:stage model-error) (not= stage (:stage model-error)))
      (assoc :model/stage (:stage model-error))
      trusted (assoc state/failure-trusted-key trusted))))

(defn- model-result-task
  "One model attempt for one Round, and only that: the result commit belongs to
   `round-batch-task`. A paused Round parks here until an explicit retry, and a
   Round that overflows the context is retried once with a forced compaction."
  [{:keys [emit! round-task retry-task prepare-task report-round-failure!]} journal round paused?]
  (m/sp
    (when paused? (m/? (retry-task round)))
    (let [current (atom journal)]
      (loop [forced? false force? false]
        ;; The attempt covers only the model request, never the result commit.
        (let [attempt (m/? (m/attempt
                            (m/sp
                              (let [journal (if prepare-task (m/? (prepare-task @current round force?)) @current)
                                    _ (reset! current journal)
                                    _ (emit! {:kind :context/prepared :round round :journal journal})
                                    input-epoch (compaction/journal-epoch journal)
                                    result (m/? (round-task (vary-meta journal assoc :session/round round)
                                                  #(emit! {:kind :round/event :round round :event %})))]
                                (when-not (and (contains? #{"Complete" "ToolUse"} (:stop-reason result))
                                               (or (= "Complete" (:stop-reason result)) (seq (:tool-calls result))))
                                  (throw (ex-info "Round did not complete normally" {})))
                                {:result result :journal journal ::compaction/context-epoch input-epoch}))))
              outcome (try [:ok (attempt)]
                           (catch Throwable error
                             (when (or (instance? Cancelled error) (infrastructure? error)) (throw error))
                             [:error error]))]
          (if (= :ok (first outcome))
            (second outcome)
            (let [error (second outcome) data (ex-data error)]
              (if (and prepare-task (not forced?) (= :context-overflow (:model/error data))
                       (not= :compaction (:stage data)))
                (recur true true)
                (let [round-error (round-failure-error error data)]
                  ;; Observers run before the commit: a failure must be diagnosable
                  ;; even when committing it fails too.
                  (when report-round-failure!
                    (report-round-failure! {:round round :error round-error}))
                  (emit! {:kind :round/failed :round round :error round-error})
                  (m/? (retry-task round))
                  (recur false false))))))))))

(defn- tool-result-task [task]
  (m/sp
    (let [attempt (m/? (m/attempt task))]
      (try (tool-result/normalize (attempt))
           (catch Throwable error
             (when (or (instance? Cancelled error) (infrastructure? error)) (throw error))
             (tool-result/failure error))))))

(defn- round-batch-task
  "One Round: the committed model result, its assistant message, then every tool
   call in order. `batch` is the durable batch a crash left behind, so committed
   outputs are not asked for twice; `paused?` is a model failure awaiting a retry."
  [{:keys [emit! tool-task context-tools] :as ctx} journal
   {:keys [turn round batch paused?]}]
  (m/sp
    (when-not (or (:result batch) paused?)
      (emit! {:kind :round/started :round round :journal journal}))
    (let [{:keys [result journal] input-epoch ::compaction/context-epoch}
          (if (:result batch) (assoc batch :journal journal)
            (m/? (model-result-task ctx journal round paused?)))
          calls (:tool-calls result)
          journal (conj journal (compaction/assistant-message turn round result (count journal) input-epoch))]
      (when-not (contains? #{"Complete" "ToolUse"} (:stop-reason result))
        (throw (ex-info "Round did not complete normally" {:result result})))
      ;; emit! commits complete results before publication or downstream work.
      (when-not (:result batch)
        (emit! {:kind :round/completed :round round :result result
                ::compaction/context-epoch input-epoch}))
      (if (seq calls)
        (loop [journal journal calls (seq calls) finish? false success? true]
           (if-let [call (first calls)]
             (let [output (if (contains? (:outputs batch) (:id call))
                            (get-in batch [:outputs (:id call)])
                            (do
                              (emit! {:kind :tool/started :round round :call call})
                              (let [context (cond-> {:turn turn :round round}
                                              (contains? context-tools (:name call)) (assoc :journal journal))
                                    output (m/? (tool-result-task (tool-task context call)))]
                                (emit! {:kind :tool/completed :round round
                                         :id (:id call) :output output})
                                output)))]
               (recur (conj journal (revision/tool-entry (state/tool-result-model-message call output) output))
                      (next calls)
                      (or finish? (when-let [finish-tool? (:finish-tool? ctx)] (finish-tool? call)))
                      (and success? (state/tool-result-success? output))))
             ;; A failed sibling needs a model round even if the finish call succeeded.
             {:journal journal :final? (and finish? success?)}))
        (if (= "Complete" (:stop-reason result))
          {:journal journal :answer (:text result) :final? true}
          (throw (ex-info "ToolUse round has no tool calls" {:result result})))))))

(defn- turn-task
  "Cold task. One Turn is Rounds until a final answer or pending input.
   Tools execute serially. Pending input is checked only after the current Round
   and ALL its tools finish; only then may it interrupt this Turn.
   :stop waits for the whole Turn, including a model-failure pause. The runtime
   supplies resume :retry-task for explicit retries; infrastructure errors stop
   execution and cancellation kills the business wait.

   `ctx` is the runtime's callbacks (see `agent-loop-task`); `resume` carries the
   durable position: :turn, :round, :batch and :paused?."
  ([ctx journal] (turn-task ctx journal {}))
  ([{:keys [emit! retry-task prepare-task pending-task] :as ctx} journal
    {:keys [turn round batch paused?]}]
   ;; Retry, compaction and publication are Turn-scoped: the runtime hands over
   ;; factories, and the Turn binds itself once here rather than in every Round.
   ;; Every event a Round emits carries its Turn, which is what lets one delta
   ;; fold into the reader's state.
   (let [turn (or turn 0)
         ctx (cond-> (assoc ctx
                       :emit! #(emit! (assoc % :turn turn))
                       :round-task (fn [journal emit] ((:round-task ctx) (vary-meta journal assoc :session/turn turn) emit))
                       :retry-task #(retry-task turn %))
               (:report-round-failure! ctx)
               (assoc :report-round-failure!
                      #((:report-round-failure! ctx) (assoc % :turn turn)))
               prepare-task (assoc :prepare-task #(prepare-task %1 turn %2 %3)))]
     (m/sp
       (loop [journal journal round (or round 0) batch batch paused? paused?]
         (let [result (m/? (round-batch-task ctx journal
                                             {:turn turn :round round
                                              :batch batch :paused? paused?}))]
           (cond
             (:final? result) (assoc result :status :completed)
             (m/? pending-task) (assoc result :status :interrupted)
             :else (recur (:journal result) (inc round) nil false))))))))

(defn agent-loop-task
  "Cold task. `next-turn-task` atomically commits the entire queued input batch
   into the next Turn's journal; `run-turn-task` wraps each Turn so the runtime
   can observe and cancel it. Cancellation interrupts the active child.

   `ctx` is the whole callback set one runtime provides, shared down the layers:
   :emit!, :round-task, :tool-task, :prepare-task, :retry-task, :pending-task,
   :next-turn-task and :run-turn-task."
  [{:keys [next-turn-task run-turn-task emit!] :as ctx} resume]
  (m/sp
    (loop [journal (or (:journal resume) []) turn (or (:turn resume) 0)
           active (when (:active? resume) resume)]
      (let [next-journal (if active journal (m/? (next-turn-task journal turn)))]
        (if (= :stop next-journal)
          {:journal journal}
          (let [task (turn-task ctx next-journal (assoc active :turn turn))
                result (m/? (if run-turn-task (run-turn-task turn task) task))]
            (when-not (#{:cancelled :failed} (:status result))
              (emit! {:kind (if (= :interrupted (:status result))
                             :turn/interrupted :turn/completed)
                      :turn turn :answer (:answer result) :journal (:journal result)}))
            (recur (:journal result) (inc turn) nil)))))))

(def ^:private compaction-events
  "Events the compaction owner commits but publishes to nobody. They are also the
   only events whose work may be dropped instead of finished: see
   `compaction-cancelled?`."
  #{:context/prepared :context/compacted :context/revised})

(defn- event->delta
  "One durable event, one publishable delta.

   This is the only place where an event kind becomes state. `com.zihao.agent-session-state.state`
   owns how deltas fold; this table only says which fields an event touches, so
   reading it top to bottom is reading the state machine. Transient events
   (see `compaction-events`) publish nothing."
  [{:keys [kind turn round event result call id output messages stopping? answer] :as value}]
  (let [turn-path [:turns turn]
        round-path (conj turn-path :rounds round)]
    (if (contains? compaction-events kind)
      {}
      (case kind
        :execution/held {:execution-held? true}
        :execution/resumed {:execution-held? false}
        :loop/waiting {:status :waiting}
        :annotation/drafts-changed (select-keys value [:annotation-drafts])
        :input/queued (assoc (select-keys value [:annotation-drafts])
                             :pending-inputs messages :stopping? stopping?)
        :turn/started {:status :running :pending-inputs []
                       :turns {turn {:user-messages messages :status :running :rounds {}}}}
        :round/started (assoc-in {} round-path (state/round-shell))
        :round/event (cond-> (assoc-in {} round-path
                                       (if (= :tool-use-done (:kind event))
                                         {:tool-calls {(get-in event [:tool-call :id]) (:tool-call event)}}
                                         (dissoc event :kind)))
                       (:usage event) (assoc :last-usage (:usage event)))
        :round/completed (cond-> (assoc-in {} round-path
                                            {:status :completed :result result :retrying? false})
                           (:usage result) (assoc :last-usage (:usage result)))
        :round/failed (assoc-in {:status :paused :turns {turn {:status :paused}}}
                               round-path {:status :failed
                                           :error (state/public-error (:error value))
                                           :retrying? false})
        :round/retried (assoc-in {:status :running :turns {turn {:status :running}}}
                                round-path (merge (state/round-shell)
                                                  {:reset? true :retrying? true
                                                   :error nil :result nil}))
        :tool/started (assoc-in {} (into round-path [:tools (:id call)])
                               {:status :running :call call})
        :tool/completed (cond-> (assoc-in {} (into round-path [:tools id])
                                         {:status :completed :output output})
                          ;; The same field `apply-event!` clears: a result that
                          ;; delivers annotations spends them, and a live reader
                          ;; must not keep showing them as pending.
                          (contains? value :annotation-drafts)
                          (assoc :annotation-drafts (:annotation-drafts value))
                          (contains? output :session/learning-roadmap)
                          (assoc :learning-roadmap (:session/learning-roadmap output)))
        :turn/completed (assoc-in {} turn-path {:status :completed :answer answer})
        :turn/interrupted (assoc-in {} turn-path {:status :interrupted})
        (:turn/cancelled :turn/failed) (assoc-in {:status :waiting} turn-path (:turn-state value))
        :loop/recovered {:status :waiting :error nil}
        :loop/ended (cond-> (assoc (select-keys value [:status]) :stopping? false)
                      (not= :failed (:status value)) (assoc :pending-inputs [])
                      (:error value) (assoc :error (state/public-error (:error value))))))))

(defn- compaction-cancelled?
  "Compaction is the one kind of work that must not outlive its owner: a shutdown,
   an ended loop, or a turn that is being (or already was) cancelled drops the
   transaction instead of committing it. Every other event either lands whole or
   is dropped by `cancelled-turn-event?`."
  [kind shutting-down? ended? turn-cancelling? turn-cancelled?]
  (and (contains? compaction-events kind)
       (or shutting-down? ended? turn-cancelling? turn-cancelled?)))

(defn- cancelled-turn-event?
  "A cancelled turn publishes nothing further. The terminal :turn/cancelled
   event itself is the exception: it is what records the cancellation."
  [event turn-cancelling? turn-cancelled?]
  (and (contains? event :turn)
       (not= :turn/cancelled (:kind event))
       (or turn-cancelling? turn-cancelled?)))

(defn- control-after
  "The runtime control this event leaves behind.

   `store/apply-event!` keeps the durable control in `control_edn`; this is its
   in-memory mirror, narrowed to what a running loop reads: the journal and its
   round, a completed-but-unrun batch, the latest compaction record and the
   scheduling hold. `event->delta` says what a reader sees, this says where the
   execution is.

   Pure, so the order inside `publish-event!` is not load-bearing for
   correctness: a crash between the commit and this fold costs a stale mirror,
   which recovery rebuilds from `:resume`, not a lost event."
  [control {:keys [kind] :as event}]
  (case kind
    (:turn/started :round/started)
    (assoc control :journal (:journal event) :turn (:turn event) :round (:round event) :batch nil)
    (:context/prepared :context/revised) (assoc control :journal (:journal event))
    :context/compacted (assoc control :journal (:journal event) :compaction (:record event))
    :execution/held (assoc control :held? true)
    :execution/resumed (assoc control :held? false)
    :round/completed (assoc control :batch {:result (:result event) :outputs {}
                                           ::compaction/context-epoch (::compaction/context-epoch event)})
    :tool/started (assoc control :tool (get-in event [:call :name]) :tool-id (get-in event [:call :id]))
    :tool/completed (-> control
                        (dissoc :tool :tool-id)
                        (assoc-in [:batch :outputs (:id event)] (:output event)))
    (:turn/cancelled :turn/failed) (dissoc control :tool :tool-id)
    control))

(defn- wake-after!
  "The events that release something parked on them.

   This is not state: a scheduling hold parks `dispatch-task` on `resume-cell`,
   and a finished turn drops the cancellation and retry handles that nobody can
   use any more. Reading it beside `control-after` shows which events do both."
  [{:keys [resume-cell retire-turn!]} event]
  (case (:kind event)
    :execution/resumed (let [waiting @resume-cell]
                         (reset! resume-cell (m/dfv))
                         (waiting true))
    (:turn/completed :turn/interrupted :turn/failed) (retire-turn! (:turn event))
    nil))

(defn- publish-event!
  "One event in: one durable commit, one fold into the live view, one sheltered
   step of runtime bookkeeping (control, then wakeups), one published delta — in
   that order.

   The gate makes this the session's single writer, so the cancellation checks,
   the commit, the fold and the publication cannot interleave with each other or
   with the admission and hold paths in `start!`."
  [{:keys [gate commit! view control withdrawn? shutting-down? ended? store wake!]} event]
  (locking gate
    (let [turn (:turn event)
          turn-cancelled? (and (not= :loop/recovered (:kind event))
                               (#{:cancelled :failed} (get-in @view [:turns turn :status])))
          turn-cancelling? (withdrawn? turn)]
      (when (compaction-cancelled? (:kind event) @shutting-down? @ended?
                                   turn-cancelling? turn-cancelled?)
        (throw (Cancelled. "Compaction owner cancelled")))
      (when-not (cancelled-turn-event? event turn-cancelling? turn-cancelled?)
        (let [delta (event->delta event)]
          (when commit!
            (try (commit! event delta)
                 (catch Throwable error
                   (throw (ex-info "Session commit failed"
                                   {:session/infrastructure true :session/commit-failed true} error)))))
          (swap! view state/combine-session delta)
          (swap! control control-after event)
          (wake! event)
          (store delta))))))

(defn emitter
  "The session's single writer, for one runtime.

   `ctx` is everything the write path reads (:gate, :commit!, :view, :control,
   :store, :withdrawn?, :shutting-down?, :ended?) plus the :resume-cell and
   :retire-turn! its wakeups release. The returned function takes one event and
   returns nothing usable: committing is the point, publishing is the side
   effect."
  [{:keys [resume-cell retire-turn!] :as ctx}]
  (partial publish-event!
           (assoc ctx :wake! (partial wake-after! {:resume-cell resume-cell
                                                   :retire-turn! retire-turn!}))))
