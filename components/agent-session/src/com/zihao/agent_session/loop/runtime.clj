(ns com.zihao.agent-session.loop.runtime
  "One session runtime: the process that executes a session's Turns.

   `com.zihao.agent-session.loop` holds the layers a session is made of (a Round
   is one model call, a Turn is Rounds until an answer, the loop is Turns until
   stop) and the event write path. This namespace assembles them for one session
   id: it owns the live view, the durable control mirror, the display, the cell
   registry, the command receiver and the capability map callers hold.

   Everything here is per runtime and lives as long as the process does. The
   durable half - storage, recovery, ownership - belongs to `store` and
   `interface`."
  (:require [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.annotation :as annotation]
            [com.zihao.agent-session.compaction :as compaction]
            [com.zihao.agent-session.context-revision :as revision]
            [com.zihao.agent-session.loop :as loop]
            [com.zihao.agent-session.loop.cells :as cells]
            [com.zihao.agent-session.loop.display :as display]
            [com.zihao.agent-session.message :as message]
            [missionary.core :as m])
  (:import [missionary Cancelled]))

(def ^:private pending-limit 100)

(defn- request-task [input command]
  (m/sp
    (let [ack (m/dfv)]
      (m/? (input (assoc command :ack ack)))
      (let [[outcome value] (m/? ack)]
        (if (= :ok outcome) value (throw value))))))

;; ── the inbox ───────────────────────────────────────────────────────────────
;; One receiver owns the queue. It keeps accepting commands while the model or
;; tools run; the rdv itself has no buffer. Replies follow synchronous commits.
;;
;; Each op is one handler: (ctx, queue state, command) -> cold process yielding
;; the next queue state. The loop only admits, dispatches and recurs, so an op
;; can be read, changed or tested on its own.
;;
;; A continuing Turn checks for steer receipts. Only the next Turn takes the
;; messages, in Inbox order regardless of source or delivery policy.

(defn- hold-execution-handler
  "Durable scheduling hold or release, independent of a model-failure pause. The
   reply carries the state the hold is in now."
  [ctx state {:keys [op ack]}]
  (let [act (if (= :hold-execution op) (:hold! ctx) (:continue! ctx))]
    (m/sp
      (ack (try [:ok (act)]
                (catch Throwable error
                  (when (loop/infrastructure? error) (throw error))
                  [:error error])))
      state)))

(defn- input-handler
  "Queue one message, or ask for a graceful stop. Nothing starts here: whole
   batches transfer at admission, so two messages arriving during a batch become
   one Turn. A rejected command leaves the queue untouched."
  [ctx {:keys [pending stopping?] :as state} {:keys [op message ack consume-annotations?]}]
  (let [emit! (:emit! ctx)]
    (m/sp
      (let [outcome (try
                    (when (and (= :submit op) stopping?)
                      (throw (ex-info "Agent is stopping" {:code :session_stopping})))
                    (let [inbound (-> (if consume-annotations?
                                        (annotation/accept-input message ((:annotation-drafts ctx)))
                                        message)
                                      ;; The runtime is the edge every submitted
                                      ;; message passes; stamping here is what makes
                                      ;; "the caller never chooses its own sender"
                                      ;; true for hosts, HTTP and tools alike.
                                      message/human)
                          messages (if (= :stop op) pending (conj pending inbound))
                          stop? (or stopping? (= :stop op))]
                      (when (> (count messages) pending-limit)
                        (throw (ex-info "Pending input queue is full"
                                        {:code :pending_queue_full :limit pending-limit})))
                      (emit! (cond-> {:kind :input/queued :messages messages :stopping? stop?
                                      :accepted-input? (= :submit op)}
                               consume-annotations? (assoc :annotation-drafts [])
                               (= :submit op)
                               (assoc :inbox-message inbound)))
                      ;; Refresh a waiting Turn's snapshot at admission, outside
                      ;; the acceptance path. A failed read cannot undo this ACK.
                      (cond-> (assoc state :pending messages :stopping? stop?)
                        (= :submit op) (dissoc :inbox-batch)))
                    (catch Throwable error error))]
        (if (instance? Throwable outcome)
          (do (ack [:error outcome])
              (when (loop/infrastructure? outcome) (throw outcome))
              state)
          (do (ack [:ok :accepted]) outcome))))))

(defn- changed-drafts
  "The draft list one annotation command leaves behind."
  [{:keys [annotation-drafts turn-node]} op draft]
  (if (= :settle-annotations op)
    (annotation/settle (annotation-drafts) (:ids draft))
    (annotation/change-drafts (annotation-drafts) turn-node op draft)))

(defn- annotation-handler
  [{:keys [emit!] :as ctx} state {:keys [op draft ack]}]
  (m/sp
    (let [outcome (try
                    (let [drafts (changed-drafts ctx op draft)]
                      (emit! {:kind :annotation/drafts-changed :annotation-drafts drafts})
                      [:ok {:saved true}])
                    (catch Throwable error [:error error]))]
      (ack outcome)
      (when (and (= :error (first outcome)) (loop/infrastructure? (second outcome)))
        (throw (second outcome)))
      state)))

(defn- take-handler
  "The waiting command's ack hands the next Turn its committed input journal."
  [{:keys [emit! inbox-for]} {:keys [pending stopping?] :as state} command]
  (m/sp
    (let [batch (when inbox-for (inbox-for))]
      (when (and (empty? batch) (empty? pending) (not stopping?))
        (emit! {:kind :loop/waiting}))
      (assoc state :inbox-batch batch :waiting command))))

(defn- mail-ready-handler
  [{:keys [inbox-for]} {:keys [stopping? waiting] :as state} {:keys [ack]}]
  (m/sp
    (ack [:ok nil])
    (cond-> state
      (and inbox-for waiting (not stopping?)) (assoc :inbox-batch (inbox-for)))))

(defn- pending-handler
  "The interrupt check a Turn performs after its Round and all of its tools."
  [{:keys [steer-pending?]} {:keys [pending stopping?] :as state} {:keys [ack]}]
  (m/sp
    ;; A durable receipt can precede its wakeup. The UI queue only tracks humans.
    (ack [:ok (and (not stopping?) (if steer-pending? (steer-pending?) (boolean (seq pending))))])
    state))

(defn- cancel-turn-handler
  "Durably cancel one Turn. A business error travels back to the caller as the
   reply; the durable cancellation record is what survives either way."
  [ctx state {:keys [turn ack]}]
  (let [cancel! (:cancel-turn! ctx)]
    (m/sp
      (ack (try [:ok (cancel! turn)]
                (catch Throwable error [:error error])))
      state)))

(defn- retry-round-handler
  "Targeted retry of one failed Round in the paused Turn. Infrastructure
   failures end the runtime instead of answering the caller."
  [ctx state {:keys [turn round ack]}]
  (let [retry! (:retry-round! ctx)]
    (m/sp
      (ack (try [:ok (retry! turn round)]
                (catch Throwable error
                  (when (loop/infrastructure? error) (throw error))
                  [:error error])))
      state)))

(def ^:private inbox-commands
  "Inbox protocol: op -> handler. :close is deliberately absent; a graceful
   execution closes its own inbox, so the loop ends there instead."
  {:hold-execution hold-execution-handler
   :resume-execution hold-execution-handler
   :submit input-handler
   :stop input-handler
   :save-annotation annotation-handler
   :delete-annotation annotation-handler
   ;; A reply that carried annotations spends them; the delivering host names the
   ;; ids after it has committed the reply, so this only moves this runtime's copy.
   :settle-annotations annotation-handler
   :take take-handler
   :mail-ready mail-ready-handler
   :pending? pending-handler
   :cancel-turn cancel-turn-handler
   :retry-round retry-round-handler})

(defn- admit!
  "Hand the queued batch to the waiting Turn. A held account leaves the queue and
   the waiting Turn exactly as they were; a graceful stop with nothing queued
   acknowledges that Turn's take with :stop instead of starting it."
  [ctx {:keys [pending inbox-batch stopping? waiting] :as state}]
  (let [start-pending! (:start-pending! ctx)
        ack! (:ack waiting)]
    (if (or (seq pending) (seq inbox-batch))
      (if (start-pending! waiting pending
                          (or inbox-batch (when-let [read! (:inbox-for ctx)] (read!))))
        {:pending [] :stopping? stopping? :waiting nil}
        state)
      (do (ack! [:ok :stop])
          {:pending [] :stopping? stopping? :waiting nil}))))

(defn- inbox-task
  "The session's command receiver. Admission is re-checked before every read, so
   a queued batch starts the waiting Turn as soon as scheduling allows; otherwise
   the receiver blocks on the next command.

   `ctx` is the runtime's capabilities, the same map every op handler receives."
  [{:keys [input resume] :as ctx}]
  (let [allowed? (:scheduling-allowed! ctx)]
    (m/sp
      (loop [state {:pending (vec (:pending resume))
                    :stopping? (boolean (:stopping? resume))
                    :waiting nil}]
        (let [{:keys [waiting pending inbox-batch stopping?]} state
              queued? (or (seq pending) (seq inbox-batch))]
          (if (and waiting (or queued? stopping?)
                   (or (and stopping? (not queued?)) (allowed?)))
            (recur (admit! ctx state))
            (let [{:keys [op ack] :as command} (m/? input)]
              (cond
                (= :close op) (ack [:ok nil])
                :else (if-let [handler (get inbox-commands op)]
                        (recur (m/? (handler ctx state command)))
                        (throw (ex-info "Unknown inbox command" {:op op})))))))))))

(defn- cancellation-record [{:keys [batch]} dispatched? turn round]
  {:round-id round
   :unresolved-tools
   (into {}
     (keep (fn [call]
             (when-not (contains? (:outputs batch) (:id call))
               [(:id call) (if (dispatched? {:turn turn :round round} call)
                            :dispatched :not-dispatched)])))
     (get-in batch [:result :tool-calls]))})

(defn- cancellation-journal [{:keys [journal batch]} record turn]
  (if-let [result (:result batch)]
    (revision/append-round journal turn (:round-id record) result (:outputs batch)
                           (:unresolved-tools record) (::compaction/context-epoch batch))
    journal))

(defn- resolve-snapshot [resolve!]
  (try
    {:config (resolve!)}
    (catch clojure.lang.ExceptionInfo error
      (when (loop/infrastructure? error) (throw error))
      ;; A missing reference pauses at the model boundary, including after a crash.
      {:resolution-error (or (:code (ex-data error)) :invalid_execution_config)})))

(defn- execution-tasks
  [{:keys [round-task round-ctx model-journal prepare-context config summarize-task context-token-bound]
    :as options} control emit! dispatch-task full-state]
  (let [prepare (or prepare-context (when (or config summarize-task) #(partial loop/prepare-context-task %)))
        task (when prepare
               (prepare {:config config :control control :emit! emit!
                         :bound (compaction/token-counter context-token-bound)
                         :summarize-task (when summarize-task
                                           (fn [request] (dispatch-task (:turn request) #(summarize-task request))))}))]
    (assoc options
           :prepare-task (when task
                           (fn [journal turn round force?]
                             (dispatch-task turn #(task journal turn round force?))))
           :round-task (fn [journal emit]
                         (dispatch-task (:session/turn (meta journal))
                           (fn []
                             (let [journal (if model-journal (with-meta (model-journal journal) (meta journal)) journal)]
                               (if round-ctx
                                 (round-task journal emit (round-ctx (full-state)))
                                 (round-task journal emit)))))))))

(defn start!
  "Start one agent loop. :signal sends a full snapshot on each observer's first
   transfer, then sparse deltas combined by turn/round/tool identity. Text appends
   within its round. Use com.zihao.agent-session-state.state/ingest-session to reconstruct state at the observer.
   Observation never owns execution.
   :submit! and :stop! RETURN tasks: execute them to rendezvous with the loop.
   Up to 100 messages queue while a batch runs; overflow fails immediately.
   :result observes this execution; cancelling that observation does not stop it.
   :cancel-turn! [turn-id] returns a task that durably cancels only that turn,
   returning {:turn-id id :status terminal-status}; pending input immediately
   starts the next turn.
   :cancel! cancels the loop and its current round/tool. No transport or UI here.
   :submit-message! accepts a canonical map and retains images/structured fields.
   :change-annotation! [op draft] is the one annotation command: `:save-annotation`
   and `:delete-annotation` edit pending drafts, and `:settle-annotations {:ids}`
   drops drafts another record already delivered.
   :hold-execution!/:resume-execution! return tasks for a durable scheduling hold,
   independent of model-failure pause. :execution-allowed? is a synchronous
   account-active check; reenable alone never releases a recorded hold.
   :summarize-task [request] is cold, tool-free and uses frozen :config. Success
   returns :summary string and the Complete stop reason, optional usage/request ids.
   :context-token-bound [journal] supplies a conservative integer token bound
   when the text-only default is insufficient (required for images).
   Optional :round-ctx [display-state] is called when a round is admitted and
   returns whatever round-task needs to build that request. It receives the
   complete display state, durable prefix included, so a recovered runtime can
   rebuild its context without any observer having subscribed.
   Optional :persistence supplies :initial-state/:resume and synchronous
   :commit! hook. :shutdown! stops execution without a durable cancel.
   Its :inbox-for reads the ordered pending batch when a Turn can start.
   Optional :report-round-failure! [{:turn :round :error}] observes a failed
   Round before it is committed, with the trusted diagnostics still attached, so
   a host can log what a reader will never see.
   Optional :report-loop-failure! [context error] receives the original Throwable
   when execution fails, excluding cancellation and replay of a failed session."
  [{:keys [config persistence execution-allowed? resolve-execution! build-execution
           report-round-failure! report-loop-failure!] :as options}]
  (let [{:keys [initial-state resume commit! load-display! load-turn! inbox-for]} persistence
        config (or (:config persistence) config)
        input (m/rdv)
        completed (m/dfv)
        shutting-down? (atom false)
        gate (Object.)
        view (atom (or initial-state {:status :waiting :pending-inputs [] :turns {}}))
        ;; The durable control store/apply-event! keeps in `control_edn`, as the
        ;; execution reads it. Recovery seeds every field from `:resume`, so a
        ;; stale mirror is never the difference between two histories.
        control (atom {:journal (or (:journal resume) [])
                       :turn (:turn resume)
                       :round (:round resume)
                       :batch (:batch resume)
                       :compaction (:compaction resume)
                       :held? (boolean (:held? resume))})
        resume-cell (atom (m/dfv))
        ended? (atom false)
        ;; What observers read: durable prefix, live view, published deltas. The
        ;; runtime only marks the end (0-arity publish!) and hands out the flow.
        {:keys [signal publish! full-state]} (display/runtime
                                              {:gate gate :view view :ended? ended?
                                               :cut (:compaction resume)
                                               :load-display! load-display!})
        turn-node (fn [turn]
                    (or (get-in @view [:turns turn]) (when load-turn! (load-turn! turn))))
        ;; Turn and Round handles: cancellation, retry, dispatch evidence. None
        ;; of it is durable, all of it is reachable only through the gate.
        {:keys [withdrawn? withdraw! leave-cell
                retry-cell forget-retry! dispatched? dispatched! retire-turn!]}
        (cells/registry gate)
        emit! (loop/emitter {:gate gate :commit! commit! :view view :control control
                             :store publish! :withdrawn? withdrawn?
                             :shutting-down? shutting-down? :ended? ended?
                             :resume-cell resume-cell :retire-turn! retire-turn!})
        account-active? (fn []
                          (try (or (nil? execution-allowed?) (true? (execution-allowed?)))
                               (catch Throwable error
                                 (throw (ex-info "Account execution authority failed"
                                                 {:session/infrastructure true} error)))))
        hold! (fn []
                (locking gate
                  (when-not (:held? @control) (emit! {:kind :execution/held}))
                  {:execution-held? true}))
        scheduling-allowed! (fn []
                              (locking gate
                                (when-not (account-active?) (hold!))
                                (not (:held? @control))))
        continue! (fn []
                    (locking gate
                      (when-not (account-active?)
                        (hold!)
                        (throw (ex-info "Account is disabled" {:code :account_disabled})))
                      (when (:held? @control) (emit! {:kind :execution/resumed}))
                      {:execution-held? false}))
        ;; Starting a task and accepting a hold share this lock. Factories are
        ;; invoked only after admission, never while waiting behind a hold.
        dispatch-task (fn dispatch-task [turn factory]
                        (fn [success failure]
                          (locking gate
                            (cond
                              (withdrawn? turn) (do (failure (Cancelled. "Turn cancelled")) (fn []))
                              (scheduling-allowed!) ((factory) success failure)
                              :else ((m/sp (m/? @resume-cell) (m/? (dispatch-task turn factory))) success failure)))))
        tasks-for (fn [{resolved :config error :resolution-error}]
                    (if error
                      {:prepare-task (fn [& _] (m/sp (throw (ex-info (name error) {:code error}))))}
                      (execution-tasks (if resolved (assoc (build-execution resolved) :config resolved)
                                           (assoc options :config config))
                                       control emit! dispatch-task full-state)))
        active (atom (tasks-for (when build-execution (:execution-snapshot resume))))
        begin! (fn [event]
                 (if resolve-execution!
                   (let [snapshot (resolve-snapshot resolve-execution!)
                         tasks (tasks-for snapshot)]
                     (emit! (assoc event :execution-snapshot snapshot))
                     (reset! active tasks))
                   (emit! event)))
        start-pending! (fn [waiting pending inbox-batch]
                         (locking gate
                           (when (scheduling-allowed!)
                             (let [messages (if inbox-batch (mapv :message inbox-batch) pending)
                                   journal (into (:journal waiting)
                                             (map #(message/journal-entry (:turn waiting) %)) messages)]
                               (begin! {:kind :turn/started :turn (:turn waiting)
                                        :messages messages :inbox-batch inbox-batch :journal journal})
                               ((:ack waiting) [:ok journal])
                               true))))
        cancel-turn! (fn [turn]
                       (let [[leave outcome status]
                             (locking gate
                               (let [node (turn-node turn)]
                                 (when-not node
                                   (throw (ex-info "Unknown turn" {:code :turn_not_found :turn-id turn})))
                                 (if-not (contains? #{:running :paused} (:status node))
                                   [nil nil (:status node)]
                                   (let [leave (leave-cell turn)]
                                     ;; Fence off late results before reading dispatch evidence.
                                     ;; Independent delivery ownership is untouched.
                                     (withdraw! turn)
                                     (try
                                       (let [round (or (:round @control) 0)
                                             record (cancellation-record @control
                                                       (fn [context call]
                                                         (let [subscribed? (dispatched? (:turn context)
                                                                                        (:round context)
                                                                                        (:id call))]
                                                           (if-let [tool-dispatched? (:tool-dispatched? @active)]
                                                             (tool-dispatched? (assoc context :subscribed? subscribed?) call)
                                                             subscribed?)))
                                                       turn round)
                                             journal (cancellation-journal @control record turn)
                                             closed {:status :cancelled :cancellation record :rounds
                                                     (update-vals (:rounds node)
                                                       (fn [r]
                                                         {:status (if (= :running (:status r)) :cancelled (:status r))
                                                          :tools (into {}
                                                                   (keep (fn [[id t]]
                                                                           (when (= :running (:status t))
                                                                             [id {:status :cancelled}])))
                                                                   (:tools r))}))}]
                                         (emit! {:kind :turn/cancelled :turn turn :journal journal :turn-state closed})
                                         [leave (constantly {:journal journal :status :cancelled}) :cancelled])
                                       (catch Throwable error
                                         [leave #(throw error) error]))))))]
                         ;; Winning the race cancels its child synchronously. Do not
                         ;; hold the session gate while the child may be waiting for it.
                         (when leave
                           (leave outcome)
                           (when (= :cancelled status) (retire-turn! turn)))
                         (if (instance? Throwable status)
                           (throw status)
                           {:turn-id turn :status status})))
        retry-round! (fn [turn round]
                       (locking gate
                         (let [node (turn-node turn)
                               r (or (get-in node [:rounds round])
                                     (when load-turn! (get-in (load-turn! turn) [:rounds round]))) ]
                           (when-not node
                             (throw (ex-info "Unknown turn" {:code :turn_not_found :turn-id turn})))
                           (when-not r
                             (throw (ex-info "Unknown round" {:code :round_not_found :round-id round})))
                           (cond
                             (and (= :running (:status node)) (= :running (:status r))
                                  (:retrying? r))
                             {:turn-id turn :round-id round :status :running}

                             (and (= :paused (:status node)) (= :failed (:status r))
                                  (= round (:round @control)))
                             (let [cell (retry-cell turn round)]
                               (begin! {:kind :round/retried :turn turn :round round})
                               (cell true)
                               {:turn-id turn :round-id round :status :running})

                             :else (throw (ex-info "Round cannot be retried"
                                                  {:code :retry_conflict :turn-id turn :round-id round}))))))
        ;; An offline Runner can reconnect after subscription. Serialize its
        ;; durable intent with withdrawal, before cancellation reads evidence.
        admit! (fn [turn issue!]
                 (locking gate
                   (when (withdrawn? turn) (throw (Cancelled. "Turn cancelled")))
                   (issue!)))
        guarded-tool (fn [context call]
                       (dispatch-task (:turn context)
                         (fn []
                           (fn [success failure]
                             (locking gate
                               (let [turn (:turn context)]
                                 (if (or (withdrawn? turn)
                                         (= :cancelled (get-in @view [:turns turn :status])))
                                   (do (failure (Cancelled. "Turn cancelled")) (fn []))
                                   (do
                                     (dispatched! turn (:round context) (:id call))
                                     (((:tool-task @active) (vary-meta context assoc :runner/admit! (partial admit! turn)) call)
                                      success failure)))))))))
        execution (case (:status initial-state)
                    :stopped (m/sp {:journal (:journal resume)})
                    :cancelled (m/sp (throw (Cancelled. "Agent was cancelled")))
                    :failed (m/sp (throw (ex-info (get-in initial-state [:error :message]) {})))
                    (loop/agent-loop-task
                      {:emit! (fn [event]
                                (if (and (:regenerate? resume) (nil? (:execution-snapshot resume))
                                         (= :round/started (:kind event)) (= (:turn resume) (:turn event))
                                         (= (:round resume) (:round event)))
                                  (begin! event)
                                  (emit! event)))
                       :round-task (fn [journal emit] ((:round-task @active) journal emit))
                       :tool-task guarded-tool
                       :finish-tool? (fn [{:keys [name]}]
                                       (let [{:keys [finish-tool-name server-tools]} @active]
                                         (and finish-tool-name (= finish-tool-name name)
                                              (contains? server-tools name))))
                       :context-tools (:context-tools options)
                       :report-round-failure! report-round-failure!
                       :pending-task (request-task input {:op :pending?})
                       :next-turn-task (fn [journal turn]
                                         (request-task input {:op :take :journal journal :turn turn}))
                       :prepare-task (when (or resolve-execution! (:prepare-task @active))
                                       (fn [journal turn round force?]
                                         ((:prepare-task @active) journal turn round force?)))
                       :retry-task (fn [turn round]
                                     (m/sp
                                       (m/? (retry-cell turn round))
                                       (forget-retry! turn round)))
                       :run-turn-task (fn [turn task]
                                        (let [guarded
                                              (fn [success failure]
                                                (locking gate
                                                  (let [notified? (atom false)
                                                        notify (fn [f value]
                                                                 (when (compare-and-set! notified? false true) (f value)))
                                                        callback (fn [f]
                                                                   (fn [value]
                                                                     (locking gate
                                                                       (when-not (withdrawn? turn)
                                                                         (notify f value)))))
                                                        cancel (if (withdrawn? turn)
                                                                 (fn [])
                                                                 (task (callback success) (callback failure)))]
                                                    (fn []
                                                      (cancel)
                                                      ;; The business race must retire even if a tool
                                                      ;; delays acknowledging observation cancellation.
                                                      (notify failure (Cancelled. "Turn wait cancelled"))))))]
                                          (m/sp
                                            (let [cancelled (leave-cell turn)]
                                              ((m/? (m/race cancelled (m/attempt guarded))))))))}
                      resume))
        ;; Execution and input reception share the session's lifetime. A failure
        ;; cancels both branches; graceful execution closes the receiver itself.
        process (m/join (fn [_ result] result)
                  (inbox-task {:input input :resume resume :inbox-for inbox-for :emit! emit!
                               :steer-pending? (:steer-pending? persistence)
                               :annotation-drafts #(get @view :annotation-drafts [])
                               :turn-node (fn [turn] (get-in (full-state) [:turns turn]))
                               :hold! hold! :continue! continue!
                               :cancel-turn! cancel-turn! :retry-round! retry-round!
                               :scheduling-allowed! scheduling-allowed!
                               :start-pending! start-pending!})
                  (m/sp (let [result (m/? execution)]
                          (m/? (request-task input {:op :close}))
                          result)))
        cancel (process
                (fn [result]
                  (try
                    (emit! {:kind :loop/ended :status :stopped})
                    (completed [:ok result])
                    (catch Throwable error (completed [:error error]))
                    (finally (publish!))))
                (fn [error]
                  (let [status-delta {:status (if (instance? Cancelled error) :cancelled :failed)
                                      :error {:message (or (not-empty (ex-message error))
                                                           (.getName (class error)))}}]
                    (when (and report-loop-failure! (= :failed (:status status-delta))
                               (not= :failed (:status initial-state)))
                      (try
                        (report-loop-failure! (select-keys @control [:turn :round :tool :tool-id]) error)
                        (catch Throwable logging-error
                          (.addSuppressed ^Throwable error logging-error))))
                    (try
                      (if @shutting-down?
                        (do (swap! view state/combine-session status-delta) (publish! status-delta))
                        (emit! (assoc status-delta :kind :loop/ended)))
                      (completed [:error error])
                      (catch Throwable storage-error (completed [:error storage-error]))
                      (finally (publish!))))))
        send-task (fn [command]
                    (m/sp
                      ;; race selects a SUCCESS. Carry failures as a thunk so a
                      ;; rejected input wins immediately instead of awaiting exit.
                      (let [result (m/? (m/race (m/attempt (request-task input command))
                                         (m/sp
                                           (m/? completed)
                                           #(throw (ex-info "Agent loop has ended" {})))))]
                        (result))))]
    {:signal signal
     :submit! (fn [text] (send-task {:op :submit :message {:text text}}))
     :submit-message! (fn [message] (send-task {:op :submit :message message}))
     :submit-user-input! (fn [message] (send-task {:op :submit :message message :consume-annotations? true}))
     :change-annotation! (fn [op draft] (send-task {:op op :draft draft}))
     :mail-ready! (fn [] (send-task {:op :mail-ready}))
     :hold-execution! (fn [] (send-task {:op :hold-execution}))
     :resume-execution! (fn [] (send-task {:op :resume-execution}))
     :stop! (fn [] (send-task {:op :stop}))
     :cancel-turn! (fn [turn]
                     (m/sp
                       (if (contains? #{:running :paused} (get-in @view [:turns turn :status]))
                         (m/? (send-task {:op :cancel-turn :turn turn}))
                         (cancel-turn! turn))))
     :retry-round! (fn [turn round]
                     (m/sp
                       (if (contains? #{:running :paused} (get-in @view [:turns turn :status]))
                         (m/? (send-task {:op :retry-round :turn turn :round round}))
                         (retry-round! turn round))))
     :cancel! cancel
     :shutdown! #(do (reset! shutting-down? true) (cancel))
     :result (m/sp (let [[outcome result] (m/? completed)]
                     (if (= :ok outcome) result (throw result))))}))

(comment
  (def rounds (atom []))
  (def tool-output (m/dfv))
  (def session
    (start!
     {:round-task
      (fn [journal emit!]
        (m/sp
         (let [result (m/dfv)]
           (swap! rounds conj {:journal journal :emit! emit! :finish! result})
           (m/? result))))
      :tool-task (fn [_context _call] (m/sp (m/? tool-output)))}))

  ;; (:signal session) 是 flow；(flow notify terminate) 返回订阅进程。
  ;; 两个回调均无参数：notify 表示可 @读取，terminate 表示流已结束。
  ;; 与 (task success failure) 不同，值由 @进程 返回，错误也在 @时抛出。
  ;; 两个观察者有各自的待读更新。每次 :a-ready 后才允许读取 a。
  (def a ((:signal session) #(println :a-ready) #(println :a-ended)))
  (def b ((:signal session) #(println :b-ready) #(println :b-ended)))
  (def local-state (atom (state/ingest-session nil @a))) ; 首次 snapshot，turns 为空
  @b                                            ; 同样是空 snapshot
  (defn read-a! []
    (let [update @a]
      (swap! local-state state/ingest-session update)
      update))
  (defn emit-round! [event]
    (let [emit (:emit! (peek @rounds))] (emit event)))
  (defn finish-round! [result]
    (let [finish (:finish! (peek @rounds))] (finish result)))

  ;; 发送的是 task：执行后被 loop 接收，启动 turn 0 / round 0。
  (def send-first ((:submit! session) "读一下 a.clj"))
  (def cancel-send-first! (send-first prn prn))
  (read-a!)                     ; delta：新 turn、新 round，内容仍空

  (emit-round! {:kind :reasoning-delta :thinking "检查输入"})
  (read-a!)                     ; 只带 round 0 的 thinking delta
  (emit-round! {:kind :text-delta :text "你"})
  (read-a!)                     ; :text "你"
  (emit-round! {:kind :text-delta :text "好"})
  (read-a!)                     ; :text "好"，不是 "你好"
  @b                            ; b 一直没读，收到合并的 thinking + "你好"
  @local-state                  ; a 本地重建出的完整状态

  ;; 流式 tool call 只是展示；最终 round result 才驱动工具执行。
  (def tool-call {:id "call-1" :name "read_file" :args {"path" "a.clj"}})
  (emit-round! {:kind :tool-use-done :tool-call tool-call})
  (read-a!)
  (finish-round! {:model "manual" :text "你好" :stop-reason "ToolUse"
                  :content [{"text" "你好"}
                            {"id" "call-1" "name" "read_file" "args" {"path" "a.clj"}}]
                  :tool-calls [tool-call]})
  (read-a!)                     ; round 0 completed，tool call-1 running

  (tool-output "文件里是 (+ 1 2)") ; 完成工具，自动开始同一 turn 的 round 1
  (read-a!)                     ; tool completed + 新的空 round 1
  (:journal (peek @rounds))      ; user → assistant（含 tool call）→ tool result
  (emit-round! {:kind :text-delta :text "计算结果是 3。"})
  (read-a!)                     ; 只追加到 round 1，不会混进 round 0
  (finish-round! {:model "manual" :text "计算结果是 3。" :stop-reason "Complete"
                  :content [{"text" "计算结果是 3。"}] :tool-calls []})
  (read-a!)                     ; turn 0 completed，loop 回到 :waiting

  ;; loop 还活着；第二条 user message 开启 turn 1 / round 0。
  (def send-second ((:submit! session) "再解释一下"))
  (def cancel-send-second! (send-second prn prn))
  (read-a!)
  (def late ((:signal session) #(println :late-ready) #(println :late-ended)))
  @late                         ; snapshot：完整 turn 0 + turn 1 的空 round 0
  (emit-round! {:kind :reasoning-delta :thinking "组织解释"})
  @late                         ; delta：只有 turn 1 / round 0 的新增 thinking
  (read-a!)

  ;; 在 round 运行时改主意：先接收，当前模型和全部工具仍执行到底。
  (def tool-output (m/dfv))       ; 给这次工具执行一个新的手动完成开关
  (def send-third ((:submit! session) "改为检查测试文件"))
  (def cancel-send-third! (send-third prn prn))
  (read-a!)                     ; :pending-inputs [{:text "改为检查测试文件"}]
  (finish-round! {:model "manual" :text "" :stop-reason "ToolUse"
                  :content [{"id" "call-1" "name" "read_file" "args" {"path" "a.clj"}}]
                  :tool-calls [tool-call]})
  (read-a!)                     ; turn 1 的工具仍 running；turn 2 尚未创建
  (tool-output "这次读取也已完成")
  (read-a!)                     ; 工具 completed，turn 1 interrupted，turn 2 / round 0 开始
  (:journal (peek @rounds))      ; 保留前一轮 assistant + tool result，末尾才是新 user
  ;; 若旧 round 直接给最终正文且无工具，则旧 turn 标为 completed，再开新 turn。

  ;; 取消整个 loop，当前 round 也取消；最后的状态仍然可读。
  (def cancel-loop! (:cancel! session))
  (cancel-loop!)
  (read-a!)                     ; :cancelled，本地仍保留全部已生成内容
  (def stop-result! ((:result session) prn #(println :result-error (ex-message %))))
  (a)
  (b)
  (late)
  :rcf)
