(ns com.zihao.agent-net.conditions
  "Latency for one link, applied to its two independent directions.

   The directions are separate queues, so each keeps its own FIFO release
   counter: TCP preserves order, therefore a delayed write may never overtake an
   earlier one and a delayed delivery may never reorder inbound frames. Jitter
   changes how late one message is, never the order.

   A zero or absent latency returns the input untouched, so a host opts in and
   the production path stays direct. `schedule!`, `now-fn` and `random` are
   injectable so tests advance a manual clock instead of sleeping.

   Conditions wrap the write itself, not its completion callback: a real slow
   link has not put the frame on the wire yet, and the protocol's own gate must
   stay closed for that whole time."
  (:import [java.util.concurrent ScheduledThreadPoolExecutor ThreadFactory TimeUnit]
           [java.util.concurrent.atomic AtomicLong]))

(defn- scheduler!
  "Daemon pool. Thunks hand work to the owning subsystem and must not block
   here, because one pool serves every link in the process."
  []
  (let [count (AtomicLong.)
        pool (ScheduledThreadPoolExecutor.
               2
               (reify ThreadFactory
                 (newThread [_ runnable]
                   (doto (Thread. ^Runnable runnable
                                  (str "net-conditions-" (.incrementAndGet count)))
                     (.setDaemon true)))))]
    (.setRemoveOnCancelPolicy pool true)
    (fn [delay-ms thunk]
      (.schedule pool ^Runnable thunk (long delay-ms) TimeUnit/MILLISECONDS))))

(defonce ^:private default-schedule! (scheduler!))

(defn- delay-fn
  [{:keys [latency-ms jitter-ms]} random]
  (let [latency (long (or latency-ms 0))
        jitter (long (or jitter-ms 0))]
    (fn [] (+ latency (if (pos? jitter) (long (* jitter (random))) 0)))))

(defn- release-fn
  "Monotonic release times. Returns how long from now this message must wait."
  [delay now-fn]
  (let [released (atom 0)]
    (fn []
      (let [at (swap! released (fn [previous] (max previous (+ (now-fn) (delay)))))]
        (max 0 (- at (now-fn)))))))

(defn conditions
  "One link's conditions.

     {:profile   the source profile, for logging
      :wrap-send (fn [send!] send!)   ; outbound: delays the write itself
      :deliver!  (fn [run!] run!)}    ; inbound: delays the handoff

   Each direction gets its own FIFO, so changing one never reorders the other."
  ([profile] (conditions profile {}))
  ([{:keys [latency-ms] :as profile}
    {:keys [schedule! now-fn random]
     :or {schedule! default-schedule!
          now-fn #(System/currentTimeMillis)
          random rand}}]
   (let [delayed? (pos? (long (or latency-ms 0)))
         delay (delay-fn profile random)
         outbound (release-fn delay now-fn)
         inbound (release-fn delay now-fn)]
     {:profile profile
      :active? delayed?
      :wrap-send
      (if delayed?
        (fn [send!]
          (fn [text ok fail]
            (schedule! (outbound)
                       #(try (send! text ok fail)
                             (catch Throwable error (fail error))))))
        identity)
      :deliver!
      (if delayed?
        (fn [run!] (schedule! (inbound) run!))
        (fn [run!] (run!)))})))

(defn active? [conditions]
  (true? (:active? conditions)))

(defn describe
  "One startup log line for a profile. Nothing else inspects a profile."
  [{:keys [latency-ms jitter-ms]}]
  (if (pos? (long (or latency-ms 0)))
    (str latency-ms "ms"
         (when (pos? (long (or jitter-ms 0))) (str " +-" jitter-ms "ms")))
    "direct"))
