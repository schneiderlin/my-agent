(ns com.zihao.my-agent-missionary.graph-extraction
  "One extraction run per source: the loop, the locks, the ledger and the transports.

   graph-extract.workflow handles one batch. The host owns:

   - the batch loop: call the graph again until `:remaining?` is false or it
     refuses, and share the cancellation flag with the Auditor;
   - per-source serialization: one run per source. A second start answers `busy`
     rather than queueing, because a queue would make one learner's Thread pile up
     batches behind another batch of the same Thread;
   - the concurrency permit, the run registry, the ledger and the transports.

   **Concurrency, relaxed rather than ideal.** The decision requires three
   extractors at once and audit plus merge *globally* serialized. The host limits attempts to three
   process-wide: at most three batches are in flight, each run's own audit and
   merge are serial with itself, and cross-run audit overlap is bounded by three
   instead of one. Graph writes stay serialized by the store's gate, which is why
   this service owns **one** store handle for every run rather than one per run:
   the gate is per instance and protects each batch from concurrent appends.

   **Cancellation is cooperative.** Check before each batch and between Auditor
   tool rounds. A final verdict can still merge; an unfinished audit leaves the
   batch uncovered. Already merged batches stay covered. The run ends `:cancelled` with
   `:retryable true`, and a retry starts a new run that `select-batch` resumes at
   the next uncovered batch. A model call in flight is never interrupted.

   **The ledger is written once, at the terminal transition.** A live row in the
   ledger would be a second live registry that cannot be corrected if the process
   dies: it would read `:running` forever while this process's atom is the
   authority on what is live. History is therefore terminal-only, and a run that
   never reached a terminal state leaves no row rather than a stale one.

   **Retry is a new run.** It gets a new id and starts at the next uncovered
   batch, which `select-batch` decides; it is not a resume of the old row, and it
   cannot replay finished batches.

   IO is injected (`:sources`, `:settings`, `:transport`, `:graph-tools`, the
   store, the clock and the id makers), so a test drives the whole loop with
   fakes and an executor that runs work when the test says so. A transport failing
   is infrastructure: it escapes the graph, ends the run `:failed` and is retried
   only by a new run."
  (:require [clojure.string :as str]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-session-state.interface :as session-state]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [com.zihao.my-agent-missionary.graph-extract.workflow :as workflow]
            [com.zihao.my-agent-missionary.graph-extract.read-source :as read-source]
            [com.zihao.my-agent-missionary.graph-extract.select-batch :as select-batch]
            [missionary.core :as m])
  (:import [java.util.concurrent Executors ExecutorService Semaphore ThreadFactory]))

(def default-permits
  "How many batch attempts may be in flight in one process: the decision's three
   extractors, applied to the whole attempt because one attempt is one graph run."
  3)

(defn- fail!
  ([status code message] (throw (ex-info message {:status status :code code})))
  ([status code] (fail! status code (name code))))

;; ── the entity ──────────────────────────────────────────────────────────────

(defn- entity
  "One run's live row. A terminal row is this value with `:ended-at` filled and
   `:phase`/`:batch` cleared, so a reader never sees a different shape."
  [run-id source now]
  {:id run-id
   :source source
   :status :running
   :phase :queued
   :batch nil
   :started-at now
   :ended-at nil
   :stages {}
   :code nil
   :error nil
   :retryable false})

(defn- apply-report
  "Cells see only remaining work. Count batches across merges, turns within
   the current phase, and billable steps across the entire run."
  [row {:keys [phase batch stage model steps tool-requests]}]
  (let [position (or (:batch row) batch)
        next-batch? (and (= :merging (:phase row)) (= :extracting phase))]
    (cond-> (assoc row :phase phase
                   :batch (if next-batch?
                            (let [index (inc (:index position))]
                              {:index index :of (max (:of position) index)})
                            position)
                   :stage-turns (if steps (inc (:stage-turns row)) 0)
                   :tool-requests (if steps (+ (:tool-requests row) (or tool-requests 0)) 0))
      stage (update-in [:stages stage] #(or % {:model nil :steps []}))
      model (assoc-in [:stages stage :model] model)
      steps (update-in [:stages stage :steps] into steps))))

(defn- outcome
  "How a refusal ends a run. A refusal is a product answer, so it becomes a
   terminal status rather than an exception: `:already_covered` and
   `:nothing_to_extract` mean the source is done, and the two model refusals are
   the only ones a retry can plausibly fix."
  [{:keys [code message]}]
  (cond
    (contains? #{:already_covered :nothing_to_extract} code)
    {:status :completed :code code :retryable false}

    (contains? #{:extractor_failed :audit_failed} code)
    {:status :failed :code code :error message :retryable true}

    :else {:status :failed :code code :error message :retryable false}))

(defn- history-row
  "One terminal row as the ledger stores it: the graph family keeps the ids and
   timestamps, the ledger keeps the run's outcome and cost."
  [row]
  {:id (:id row)
   :source-id (get-in row [:source :id])
   :kind (name (get-in row [:source :kind]))
   :label (get-in row [:source :label])
   :status (name (:status row))
   :started-at (:started-at row)
   :duration-ms (max 0 (- (:ended-at row) (:started-at row)))
   :stages (:stages row)
   :error (:error row)
   :code (some-> (:code row) name)
   :retryable (:retryable row)})

(defn- history-entity
  "One ledger row as the shared `extraction` value. A finished run has no phase
   and no batch, so a client reads one shape whichever side of the registry it
   came from."
  [row]
  {:id (:id row)
   :source {:kind (keyword (:kind row))
            :id (:source-id row)
            :label (:label row)}
   :status (keyword (:status row))
   :phase nil
   :batch nil
   :started-at (:started-at row)
   :ended-at (+ (:started-at row) (or (:duration-ms row) 0))
   :stages (or (:stages row) {})
   :code (some-> (:code row) keyword)
   :error (:error row)
   :retryable (boolean (:retryable row))})

;; ── one run ─────────────────────────────────────────────────────────────────

(defn- report!
  "The `:extractions` reporter a run hands its cells: one live row, validated
   where it is written. A report that would serve an invalid row is refused and
   reported, never allowed to replace the last good one."
  [{:keys [runs on-error!]} run-id report]
  (let [current (get-in @runs [run-id :extraction])]
    (when current
      (let [next-row (apply-report current report)]
        (if (graph/valid? graph/extraction-schema next-row)
          (swap! runs assoc-in [run-id :extraction] next-row)
          (when on-error!
            (on-error! {:code :invalid_extraction_report :run-id run-id :report report} nil)))))))

(defn- release-source!
  [sources-locks source-id run-id]
  (swap! sources-locks (fn [held] (if (= run-id (get held source-id))
                                    (dissoc held source-id)
                                    held))))

(defn- finish!
  "End one run: validate, write the ledger row once, drop the live row, free the
   source."
  [{:keys [runs sources-locks settings clock on-error!]} uid run-id ending]
  (when-let [entry (get @runs run-id)]
    (let [row (:extraction entry)
          source-id (get-in row [:source :id])
          terminal (assoc row
                          :status (:status ending)
                          :phase nil
                          :batch nil
                          :ended-at (clock)
                          :code (:code ending)
                          :error (:error ending)
                          :retryable (boolean (:retryable ending)))]
      (if-not (graph/valid? graph/extraction-schema terminal)
        (when on-error!
          (on-error! {:code :invalid_extraction_row :run-id run-id :row terminal} nil))
        (try
          ((:append-history! settings) uid (history-row terminal))
          (catch Throwable error
            ;; The run is over either way; losing its row must not leave the
            ;; source locked or a live row serving forever.
            (when on-error!
              (on-error! {:code :graph_history_write_failed :run-id run-id} error)))))
      (swap! runs dissoc run-id)
      (release-source! sources-locks source-id run-id))))

(defn- call-graph!
  "The host already runs this batch on its dedicated executor. Keep the blocking
   leaves on that worker under one permit, including audit and checkpoint."
  [{:keys [semaphore]} resources data]
  (.acquire ^Semaphore semaphore)
  (try
    (m/? (cell-workflow/step workflow/cell resources data))
    (finally (.release ^Semaphore semaphore))))

(defn- failure [row error data]
  (if data
    (let [{:keys [kind retryable? facts]}
          (session-state/classify-failure (merge (select-keys data [:code :model/error]) (:error data)))
          detail (session-state/failure-detail-line facts)]
      {:status :failed :code :model_call_failed :retryable retryable?
       :error (str (if (= :auditing (:phase row)) "Auditor" "Extractor")
                   " · Batch " (get-in row [:batch :index]) " · Turn " (inc (:stage-turns row))
                   ": " (case kind
                          :timeout "Model request timed out"
                          :rate-limit "Model rate limit reached"
                          :auth "Check model credentials"
                          :config "Check model settings"
                          :context-overflow "Model context window exceeded"
                          :request "Model rejected the request"
                          :provider "Model provider failed"
                          "Could not reach the model")
                   (when detail (str " · " detail)))})
    {:status :failed :error (ex-message error) :retryable false}))

(defn- drive!
  "The loop: one attempt on one batch at a time until the source is covered, the
   graph refuses, the run is cancelled or something escapes."
  [{:keys [sources graph-resource extractor auditor graph-tools graph-tools-for clock line-id] :as deps}
   uid source run-id cancelled?]
  (let [resources {:sources sources
                   :graph graph-resource
                   :extractor extractor
                   :auditor auditor
                   :cancelled? cancelled?
                   :extractions (fn [id report]
                                  (when (= id run-id)
                                    (report! deps run-id report)))
                   :clock clock
                   :new-id line-id}
        stopped {:status :cancelled
                 :code :cancelled
                 :error "Stopped; batches already merged are kept."
                 :retryable true}]
    (try
      (loop []
        (if @cancelled?
          (finish! deps uid run-id stopped)
          (let [tools (if graph-tools-for (graph-tools-for uid) graph-tools)
                result (call-graph! deps (assoc resources :graph-tools tools)
                                    {:run-id run-id
                                     :user-id uid
                                     :source source})]
            (cond
              ;; Cancellation wins whether the audit stopped or the batch merged.
              @cancelled? (finish! deps uid run-id stopped)
              (:refusal result) (finish! deps uid run-id (outcome (:refusal result)))
              (:remaining? result) (recur)
              :else (finish! deps uid run-id {:status :completed :retryable false})))))
      (catch Throwable error
        (let [row (get-in @(:runs deps) [run-id :extraction])
              data (some #(when (= :model_call_failed (:code (ex-data %))) (ex-data %))
                         (take-while some? (iterate ex-cause error)))]
          (finish! deps uid run-id (if @cancelled? stopped (failure row error data)))
          (when-let [log! (:on-error! deps)]
            (log! {:code :graph_extraction_failed :run-id run-id :phase (:phase row)
                   :batch (:batch row) :error/trusted (session-state/trusted-error data)} error)))))))

(defn- claim!
  "Take the one slot for `source-id`, or nil when another run holds it. Atomic, so
   two clicks cannot both start a run on one source."
  [sources-locks source-id run-id]
  (loop []
    (let [held @sources-locks]
      (if (contains? held source-id)
        nil
        (if (compare-and-set! sources-locks held (assoc held source-id run-id))
          run-id
          (recur))))))

(defn- live-run
  "The live row of this account's run on one source, when there is one."
  [{:keys [runs sources-locks]} uid source-id]
  (when-let [run-id (get @sources-locks source-id)]
    (let [entry (get @runs run-id)]
      (when (and entry (= uid (:user-id entry)))
        (:extraction entry)))))

;; ── one source's coverage and next batch ────────────────────────────────────

(defn- preflight
  "Coverage and the next batch of one source, from the same pure computation the
   graph's `select-batch` cell runs, plus the source descriptor a run freezes.

   A Thread this account cannot read answers 404: extracting it is not a decision
   the graph gets to make."
  [{:keys [sources graph-resource]} uid source-id]
  (let [store (:store graph-resource)
        state (sources uid source-id)]
    (when-not state
      (fail! 404 :session_not_found "That Thread is not available for extraction"))
    (assoc (select-batch/plan source-id
                              (read-source/slots (:items state))
                              ((:coverage graph-resource) store uid))
           :source {:kind :chat :id source-id :label (:title state)})))

(defn- coverage-of
  "One source's `coverage` value: the Thread page's read, computed for one source
   because answering it for all of them would read every Thread's transcript."
  [deps uid source-id]
  (:coverage (preflight deps uid source-id)))

(defn- start-source!
  "Resolve the slots, refuse an already-covered source, claim it, register the run
   and hand the loop to the executor."
  [{:keys [settings runs sources-locks transport
           clock new-id execute!] :as deps}
   uid source]
  (let [{:keys [extractor auditor]} ((:require-slots! settings) uid)
        source-id (:id source)]
    (if-let [live (live-run deps uid source-id)]
      {:status "busy" :extraction live}
      (let [plan (preflight deps uid source-id)]
        (if (:refusal plan)
          {:status "nothing-to-extract" :coverage (:coverage plan)}
          (let [run-id (str source-id ":" (new-id))
                cancelled? (atom false)]
            (if-not (claim! sources-locks source-id run-id)
              {:status "busy" :extraction (live-run deps uid source-id)}
              (try
                (let [row (entity run-id (:source plan) (clock))
                      run-deps (assoc deps
                                      :extractor ((:extractor transport) uid extractor)
                                      :auditor ((:auditor transport) uid auditor))]
                  (swap! runs assoc run-id {:user-id uid
                                            :extraction row
                                            :cancelled? cancelled?})
                  (execute! #(drive! run-deps uid (:source plan) run-id cancelled?))
                  {:status "started" :extraction row})
                (catch Throwable error
                  (release-source! sources-locks source-id run-id)
                  (throw error))))))))))

;; ── commands and reads ──────────────────────────────────────────────────────

(defn- extract!
  [deps uid {:keys [thread-id]}]
  (when-not (and (string? thread-id) (not (str/blank? thread-id)))
    (fail! 400 :invalid_request "thread-id is required"))
  (start-source! deps uid {:kind :chat :id thread-id :label nil}))

(defn- abort!
  [deps uid {:keys [source-id]}]
  (when-not (and (string? source-id) (not (str/blank? source-id)))
    (fail! 400 :invalid_request "source-id is required"))
  (let [run-id (get @(:sources-locks deps) source-id)
        entry (when run-id (get @(:runs deps) run-id))]
    (when-not (and entry (= uid (:user-id entry)))
      (fail! 404 :graph_run_not_found "No extraction is running for that source"))
    (reset! (:cancelled? entry) true)
    {:cancelled true :extraction (:extraction entry)}))

(defn- retry!
  "Start a new run for the source a finished run names. Not a resume: the new run
   is its own row, and the next uncovered batch is whatever `select-batch` says."
  [deps uid {:keys [history-id]}]
  (when-not (and (string? history-id) (not (str/blank? history-id)))
    (fail! 400 :invalid_request "history-id is required"))
  (let [row (some #(when (= history-id (:id %)) %) ((:history (:settings deps)) uid))]
    (when-not row
      (fail! 404 :graph_run_not_found "No finished run with that id"))
    (when-not (:retryable row)
      (fail! 409 :not_retryable "That run cannot be retried"))
    (let [result (start-source! deps uid {:kind (keyword (or (:kind row) "chat"))
                                          :id (:source-id row)
                                          :label (:label row)})]
      (if (= "busy" (:status result))
        (fail! 409 :busy "That source is already being extracted")
        result))))

(defn- status
  "Every run of one account, live first and then the terminal history, in one
   shape and newest first on both sides."
  [{:keys [runs settings graph-resource]} uid]
  (let [live (->> (vals @runs)
                  (filter #(= uid (:user-id %)))
                  (map :extraction)
                  (sort-by :started-at #(compare %2 %1))
                  vec)
        history (mapv history-entity ((:history settings) uid))]
    {:extractions (into live history)
     :graph_revision ((:revision graph-resource) (:store graph-resource) uid)}))

;; ── the service ─────────────────────────────────────────────────────────────

(defn- thread-defaults
  []
  (let [loader (clojure.lang.RT/baseLoader)]
    (reify ThreadFactory
      (newThread [_ runnable]
        (doto (Thread. ^Runnable runnable "graph-extraction")
          (.setDaemon true)
          (.setContextClassLoader loader))))))

(defn service
  "Extraction runs over this account's Threads.

   Parameters:
   - `:sources` — `(fn [user-id source-id] -> {:title :items})`: the Thread's
     transcript rows as the `read-source` cell documents them, nil when the Thread
     does not exist or is not this account's.
   - `:settings` — the `graph-settings` service: model slots and run history.
   - `:transport` — `{:extractor (fn [user-id model-id] -> turn-fn) :auditor
     (fn [user-id model-id] -> turn-fn)}`. A turn fn is what `extract.clj` and
     `audit.clj` document; resolving a slot to a transport is this function's
     caller's job, so no model id enters the graph.
   - `:store` — the same handle used for snapshots and graph tools.
   - `:graph-tools-for` — optional `(fn [user-id])` returning the Auditor's
     read-only tools for that account. Without it `:graph-tools` is used as it is.
   - `:clock` — `(fn [] epoch-millis)`.
   - `:new-id` — `(fn [] string)` making a run id unique within one source.
   - `:line-id` — `(fn [prefix] -> fresh graph line id)` for the merge cell.
   - `:execute!` — `(fn [^Runnable])`. Tests pass a queue so a run happens when
     the test says so; the default owns a daemon pool that `:shutdown!` stops.
   - `:permits` — how many batch attempts may be in flight; defaults to three.
   - `:on-error!` — `(fn [record error])` for a report the surface cannot serve
     and for a ledger write that failed. The run has already ended by then.

   Returns: `{:extract! :abort! :retry! :status :coverage :preflight :live-for
   :shutdown!}`, all account-scoped by their `user-id` argument."
  [{:keys [sources settings transport store clock new-id line-id execute!
           graph-tools graph-tools-for graph-resource permits on-error!]
    :or {permits default-permits}}]
  (when-not (and (ifn? sources) store (ifn? settings)
                 (ifn? (get-in transport [:extractor]))
                 (ifn? (get-in transport [:auditor])))
    (throw (ex-info "An extraction service needs sources, settings, a transport and a store"
                    {:code :invalid_graph_extraction})))
  (let [pool (when-not execute!
               (Executors/newCachedThreadPool (thread-defaults)))
        clock (or clock #(System/currentTimeMillis))
        deps {:sources sources
              :settings settings
              :transport transport
              :graph-tools graph-tools
              :graph-tools-for graph-tools-for
              :graph-resource (merge {:store store
                               :revision graph/revision
                               :coverage graph/coverage
                               :coverage-of graph/coverage-of
                               :coverage-batch graph/coverage-batch
                               :coverage-entries graph/coverage-entries
                               :merge-findings! graph/merge-findings!} graph-resource)
              :runs (atom {})
              :sources-locks (atom {})
              :semaphore (Semaphore. (long permits))
              :clock clock
              :new-id (or new-id #(str (clock) "-" (subs (str (random-uuid)) 0 8)))
              :line-id (or line-id #(str % (subs (str (random-uuid)) 0 12)))
              :execute! (or execute! (fn [^Runnable work] (.execute ^ExecutorService pool work)))
              :on-error! on-error!}]
    {:busy? #(boolean (seq @(:runs deps)))
     :extract! (fn [uid request] (extract! deps uid request))
     :abort! (fn [uid request] (abort! deps uid request))
     :retry! (fn [uid request] (retry! deps uid request))
     :status (fn [uid] (status deps uid))
     :coverage (fn [uid source-id] (coverage-of deps uid source-id))
     :preflight (fn [uid source-id] (preflight deps uid source-id))
     :live-for (fn [uid source-id] (live-run deps uid source-id))
     :shutdown! (fn []
                  ;; A run's work is not interrupted: its flag makes it stop at
                  ;; the next batch boundary, which is all this landing promises.
                  (doseq [entry (vals @(:runs deps))]
                    (when-let [flag (:cancelled? entry)] (reset! flag true)))
                  (when pool (.shutdownNow ^ExecutorService pool))
                  (reset! (:sources-locks deps) {}))}))
