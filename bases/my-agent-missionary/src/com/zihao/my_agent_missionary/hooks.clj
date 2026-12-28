(ns com.zihao.my-agent-missionary.hooks
  "Post-commit hooks: one durable Thread event in, one product action out.

   A hook is a map:

   - `:id` — keyword, used for logging and as the in-flight latch identity.
   - `:kinds` — set of committed event kinds it reads (`:round/completed`,
     `:turn/completed`, …).
   - `:judge` — `(fn [context])` returning an action map or nil. Pure: it decides,
     it never writes.
   - `:run` — `(fn [context action])`. Side effects allowed; it runs on the hook
     executor, never on the session's write path.

   The host owns `context-for`, which is where a hook's facts come from — one
   bounded read per run, not per event. The runner owns the part that must stay
   off the session write path: which events reach which hook, one run per
   (hook, Thread) at a time, the executor, the deadline, and error sheltering.

   A hook failing is product noise, never a runtime failure: `:run` reports what
   it cannot do itself, and the runner reports whatever it throws."
  (:import [java.util.concurrent Executors ExecutorService ScheduledExecutorService
            ThreadFactory TimeUnit Future]))

(def ^:private default-timeout-ms
  "How long one run may hold a Thread's latch before the runner stops waiting for
   it. The call itself is not interruptible, so this frees the latch for a later
   event instead of pretending the run was cancelled."
  120000)

(def ^:private default-pool-size 2)

(defn- thread-factory [prefix]
  ;; Workers are created lazily and may otherwise inherit a foreign loader
  ;; from whichever thread submits the first task.
  (let [loader (clojure.lang.RT/baseLoader)]
    (reify ThreadFactory
      (newThread [_ runnable]
        (doto (Thread. ^Runnable runnable prefix)
          (.setDaemon true)
          (.setContextClassLoader loader))))))

(defn- acquire!
  "Takes the latch for `key`, returning its token, or nil when a run holds it.

   The token is why a deadline can free a latch safely: a run that was given up
   on can finish later without freeing the latch of the run that replaced it."
  [inflight key user-id event]
  (loop []
    (let [current @inflight entry (get current key)
          next-entry (if entry (assoc entry :pending [user-id event]) {:token (Object.)})]
      (if (compare-and-set! inflight current (assoc current key next-entry))
        (when-not entry (:token next-entry))
        (recur)))))

(defn- recheck! [inflight key token]
  ;; A commit racing a negative judgement must either be seen here or acquire
  ;; the empty slot itself. Keep only the latest event; facts are read afresh.
  (loop []
    (let [current @inflight {:keys [pending] :as entry} (get current key)]
      (when (identical? token (:token entry))
        (if (compare-and-set! inflight current (if pending (assoc current key {:token token}) (dissoc current key)))
          pending
          (recur))))))

(defn- release!
  "Frees the latch for `key` only while `token` still holds it. True when this
   call freed it, so a stale run and its deadline stay quiet."
  [inflight key token]
  (loop []
    (let [current @inflight]
      (cond
        (not (identical? token (:token (get current key)))) false
        (compare-and-set! inflight current (dissoc current key)) true
        :else (recur)))))

(defn service
  "Returns `{:emit! [user-id event] :shutdown! ()}`.

  Parameters:
  - `:hooks` — required; vector of hook maps (see the namespace docstring).
  - `:context-for` — required; `(fn [user-id event])` returning the facts a hook's
    `:judge` reads, or nil to skip this event. It runs on the executor.
  - `:on-error!` — optional; `(fn [context error])` for judge/context/run failures.
  - `:execute!` / `:schedule!` — optional executors, `(fn [^Runnable])` and
    `(fn [^Runnable delay-ms])`. Tests pass an inline `execute!` to keep runs on
    the calling thread; the default owns a small daemon pool and one scheduler.
  - `:timeout-ms` — optional; how long a run may hold its latch.

  `:emit!` is what the session service takes as `:on-committed!`: it runs under
  the session gate, so it only filters events, takes latches and hands work to
  the executor."
  [{:keys [hooks context-for on-error! execute! schedule! timeout-ms]
    :or {timeout-ms default-timeout-ms}}]
  (when-not (and (sequential? hooks)
                 (every? #(and (map? %) (keyword? (:id %)) (set? (:kinds %))
                               (ifn? (:judge %)) (ifn? (:run %)))
                         hooks)
                 (ifn? context-for))
    (throw (ex-info "A hook needs an :id, a :kinds set, a :judge and a :run"
                    {:code :invalid_hooks})))
  (let [pool (when-not execute!
               (Executors/newFixedThreadPool default-pool-size (thread-factory "thread-hook")))
        scheduler (when-not schedule!
                    (Executors/newSingleThreadScheduledExecutor (thread-factory "thread-hook-deadline")))
        execute! (or execute! #(.execute ^ExecutorService pool ^Runnable %))
        schedule! (or schedule! #(.schedule ^ScheduledExecutorService scheduler ^Runnable %1
                                            (long %2) TimeUnit/MILLISECONDS))
        inflight (atom {})
        report-error! (fn [record error]
                        (when on-error! (on-error! record error)))
        run! (fn [hook user-id event token]
               (let [key [(:id hook) (:session-id event)]
                     deadline (schedule! (fn []
                                           (when (release! inflight key token)
                                             (report-error! {:code :hook_deadline_exceeded
                                                       :hook (:id hook)
                                                       :session-id (:session-id event)
                                                       :timeout-ms timeout-ms}
                                                      nil)))
                                         timeout-ms)]
                 (try
                   (loop [uid user-id committed event]
                     (let [context (context-for uid committed)]
                       (if-let [action (when context ((:judge hook) context))]
                         ((:run hook) context action)
                         (when-let [[next-uid next-event] (recheck! inflight key token)]
                           (recur next-uid next-event)))))
                   (catch Throwable error
                     (report-error! {:code :hook_failed
                               :hook (:id hook)
                               :session-id (:session-id event)
                               :kind (:kind event)}
                              error))
                   (finally
                     (when (instance? Future deadline) (.cancel ^Future deadline false))
                     (release! inflight key token)))))]
    {:emit!
     (fn [user-id event]
       (doseq [hook hooks
               :when (contains? (:kinds hook) (:kind event))]
         (let [key [(:id hook) (:session-id event)]]
           (when-let [token (acquire! inflight key user-id event)]
             (try
               (execute! #(run! hook user-id event token))
               (catch Throwable error
                 ;; A refused submission must not lease the latch forever.
                 (release! inflight key token)
                 (report-error! {:code :hook_not_scheduled :hook (:id hook)
                                 :session-id (:session-id event)}
                          error)))))))
     :shutdown!
     (fn []
       (when pool (.shutdownNow ^ExecutorService pool))
       (when scheduler (.shutdownNow ^ScheduledExecutorService scheduler))
       (reset! inflight {}))}))

;; ---------------------------------------------------------------------------
;; Reporting helpers a hook's `:run` uses for outcomes that are not failures of
;; the machinery: one structured EDN line, the same shape `report-round-failure!`
;; prints, so an operator reads one log format.

(defn- describe-error [error]
  (let [cause (ex-cause error)]
    (cond-> {:exception (.getName (class error)) :message (ex-message error)}
      (some? (:code (ex-data error))) (assoc :code (:code (ex-data error)))
      cause (assoc :cause
                   (cond-> {:exception (.getName (class cause)) :message (ex-message cause)}
                     (some? (:code (ex-data cause))) (assoc :code (:code (ex-data cause))))))))

(defn report!
  "Writes one structured hook record to stderr. A record may carry its own
   `:level`; a hook that cannot run at all is `:info`, a hook that failed is a
   warning. `:stack? true` adds the throwable's stack below the record, for a
   failure nobody has explained yet."
  [record error]
  (let [writer ^java.io.PrintWriter *err*
        {:keys [stack?]} record
        line (pr-str (cond-> (merge {:level :warn} (dissoc record :stack?)
                                    {:at (System/currentTimeMillis)})
                       error (merge (describe-error error))))]
    (locking writer
      (.println writer line)
      (when (and stack? error) (.printStackTrace ^Throwable error writer))
      (.flush writer))))
