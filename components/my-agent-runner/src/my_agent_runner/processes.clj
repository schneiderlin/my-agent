(ns my-agent-runner.processes
  "Runner-owned execution IDs, subprocess lifecycle, and bounded output.
   Reads use absolute byte offsets; the caller owns how far it has read."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [jolt.ffi :as ffi]
            [jolt.process :as process]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.tool-env :as tool-env]
            [my-agent-runner.windows :as windows])
  (:import [java.io ByteArrayOutputStream]
           [java.nio.charset StandardCharsets]
           [java.util Arrays UUID]))

(ffi/load-library)
(ffi/defcfn get-group "getpgid" [:int] :int)
(ffi/defcfn own-group "getpgrp" [] :int)
(ffi/defcfn signal-group "kill" [:int :int] :int)

(def ^:private limit-defaults
  {:running-buffer-bytes (* 1024 1024) :finished-buffer-bytes (* 50 1024)
   :finished-limit 256 :max-running-per-thread 32 :kill-grace-ms 300})

(def ^:private tool-defaults
  {:shell-family nil :tool-env-options {}})

(defn- split-config
  "Callers may hand one flat map (bundled tool paths beside retention limits) or
   the split shape. Normalizing here keeps `:limits` and `:tools` apart for every
   reader: retention budgets and tool wiring are different concerns."
  [config]
  {:limits (merge limit-defaults (:limits config) (select-keys config (keys limit-defaults)))
   :tools (merge tool-defaults (:tools config) (select-keys config (keys tool-defaults)))})

(defn registry
  "Every managed process of this Runner, with the policy that bounds their output.
   `:state` is live (entries by process id, finished ids for pruning); `:limits`
   and `:tools` are configuration."
  ([] (registry {}))
  ([config] (merge {:state (atom {:accepting? true :entries {} :finished []})
                    :monitor (Object.)}
                   (split-config config))))

(defn- terminal? [entry]
  (not= :running (:status @(:state entry))))

(defn- trim-output [{:keys [chunks start end] :as output} limit]
  (let [new-start (max start (- end limit))
        output (if (and (> new-start start) (contains? output :line-start?))
                 (assoc output :line-start?
                        (boolean (some (fn [{at :at bytes :bytes}]
                                         (let [i (- new-start at 1)]
                                           (and (<= 0 i) (< i (alength bytes)) (= 10 (aget bytes i)))))
                                       chunks)))
                 output)]
    (assoc output :start new-start
           :chunks (->> chunks
                        (keep (fn [{at :at bytes :bytes :as chunk}]
                                (let [n (alength bytes)]
                                  (cond
                                    (<= (+ at n) new-start) nil
                                    (< at new-start) {:at new-start :bytes (Arrays/copyOfRange bytes (int (- new-start at)) n)}
                                    :else chunk)))) vec))))

(defn- last-newline [bytes from end]
  (loop [i (dec end)]
    (when (>= i from)
      (if (= 10 (aget bytes i)) i (recur (dec i))))))

(defn- append! [entry limit bytes n]
  (when (pos? n)
    (let [newline (when (= :ndjson (:plugin-output entry)) (last-newline bytes 0 n))]
      (swap! (:state entry) update :output
             (fn [output]
               (-> (cond-> output newline (assoc :line-end (+ (:end output) newline 1)))
                   (update :chunks conj {:at (:end output) :bytes (Arrays/copyOf bytes n)})
                   (update :end + n)
                   (trim-output limit)))))))

(defn- drain! [entry stream limit]
  (future
    (try
      (let [buffer (byte-array 8192)]
        (loop []
          (let [n (.read stream buffer)]
            (when (pos? n) (append! entry limit buffer n) (recur)))))
      (catch Exception error
        (swap! (:state entry) assoc :output-error (ex-message error)))
      (finally (.close stream)))))

(defn- members [pgid]
  ;; Ignore zombies: they hold neither pipes nor executable work. kill(0) alone
  ;; counts zombies and could otherwise keep a finished group running forever.
  (let [result @(process/process ["ps" "-eo" "pid=,pgid=,stat="]
                                {:in "" :out :string :err :string})]
    (when-not (zero? (:exit result))
      (throw (ex-info "Cannot inspect shell process groups" {})))
    (->> (str/split-lines (:out result))
         (keep (fn [line]
                 (let [[pid group status] (str/split (str/trim line) #"\s+")]
                   (when (and (= (str pgid) group) (not (str/starts-with? (or status "") "Z")))
                     (parse-long pid))))) vec)))

(defn- wait-until [predicate wait-ms]
  (let [deadline (+ (System/nanoTime) (* 1000000 (max 0 wait-ms)))]
    (loop []
      (cond (predicate) true
            (>= (System/nanoTime) deadline) false
            :else (do (Thread/sleep 10) (recur))))))

(declare snapshot)

(defn- finish! [{:keys [state monitor limits]} entry exit drains]
  (doseq [drain drains] @drain)
  (locking monitor
    (when-let [job (:windows entry)] (windows/close! job))
    (swap! (:state entry)
           (fn [s] (-> s
                       (assoc :status (cond (:kill-requested? s) :killed
                                            (:output-error s) :failed
                                            (zero? exit) :completed :else :failed)
                              :exit-code exit :leftover-processes 0)
                       (update :output trim-output (:finished-buffer-bytes limits)))))
    (swap! state
           (fn [s]
             (let [finished (conj (:finished s) (:id entry))
                   remove-count (max 0 (- (count finished) (:finished-limit limits)))]
               (-> s
                   (update :entries #(apply dissoc % (take remove-count finished)))
                   (assoc :finished (vec (drop remove-count finished))))))))
  (when-let [completed! (:on-complete entry)]
    (let [end (get-in @(:state entry) [:output :end])]
      (try (completed! (assoc (snapshot entry (max 0 (- end 4096)) 4096)
                             :duration-ms (- (System/currentTimeMillis) (:started-at entry))))
           (catch Throwable _)))))

(defn- isolate [argv]
  (cond
    (fs/which "setsid") (into [(str (fs/which "setsid"))] argv)
    (fs/which "python3") (into [(str (fs/which "python3")) "-c"
                               "import os,sys; os.setsid(); os.execvp(sys.argv[1],sys.argv[1:])"] argv)
    :else (throw (ex-info "Isolated processes require setsid or python3" {:code :missing-tool}))))

(defn- command-argv [command]
  (if-let [bash (fs/which "bash")]
    [(str bash) "-c" command]
    (throw (ex-info "bash is not installed" {:code :missing-tool}))))

(defn- send-input! [entry job p input]
  (future
    (try
      (if job
        (windows/send-input! job input)
        (with-open [out (:in p)] (.write out (.getBytes input "UTF-8"))))
      (catch Exception _
        (swap! (:state entry) assoc :output-error "Could not deliver process input")))))

(defn- start-entry! [{:keys [state monitor limits tools] :as rt}
                    {:keys [command executable input workdir thread-id turn-id env] :as request}]
  (when (or (and (str/blank? executable) (str/blank? command)) (str/blank? thread-id))
    (throw (ex-info "A command or executable and a thread ID are required" {})))
  (when-not (fs/directory? workdir) (throw (ex-info "Invalid working directory" {})))
  (locking monitor
    (when-not (:accepting? @state) (throw (ex-info "Runner is shutting down" {})))
    (when (>= (count (filter #(and (= thread-id (:thread-id %)) (not (terminal? %)))
                            (vals (:entries @state)))) (:max-running-per-thread limits))
      (throw (ex-info "Thread running-process limit reached" {:code :max-processes})))
    (let [effective-env (if executable (into {} (System/getenv))
                            (tool-env/resolve-env workdir env (:tool-env-options tools)))
          job (when platform/windows?
                (windows/launch! (assoc request :env effective-env
                                        :shell-family (:shell-family tools))))
          p (when-not platform/windows?
              (process/process (isolate (if executable [executable] (command-argv command)))
                               (cond-> {:dir workdir :extra-env effective-env}
                                 executable (assoc :err :inherit))))
          pid (if job (:pid job) (.pid (:proc p)))
          entry {:id (str "proc_" (UUID/randomUUID)) :thread-id thread-id :turn-id turn-id
                 :process p :pid pid :pgid pid :windows job :shell (:shell job)
                 :plugin-output (:plugin-output request)
                 :started-at (System/currentTimeMillis) :on-complete (:on-complete request)
                 :state (atom {:status :running :output (cond-> {:chunks [] :start 0 :end 0}
                                                          (= :ndjson (:plugin-output request)) (assoc :line-start? true))
                               :leftover-processes 0})}
          drains (if job
                   [(future
                      (try (windows/pump! job #(append! entry (:running-buffer-bytes limits) %1 %2))
                           (catch Exception error
                             (swap! (:state entry) assoc :output-error (ex-message error)))))]
                   (cond-> [(drain! entry (:out p) (:running-buffer-bytes limits))]
                     (not executable) (conj (drain! entry (:err p) (:running-buffer-bytes limits)))))
          drains (if executable (conj drains (send-input! entry job p (or input ""))) drains)]
      (when (and p (not executable)) (.close (:in p)))
      ;; Do not signal a group before the child has isolated itself. A command
      ;; that already exited needs no signal, but its output still gets drained.
      (when-not (or job (wait-until #(or (= pid (get-group pid)) (not (.isAlive (:proc p)))) 2000))
        (process/destroy-tree p)
        (.destroyForcibly (:proc p))
        (throw (ex-info "Shell did not establish an isolated process group" {})))
      (swap! state assoc-in [:entries (:id entry)] entry)
      (future
        (try
          (let [exit (if job (windows/wait! job) (.waitFor (:proc p)))]
            (loop []
              (let [live (if job (windows/active-count job) (count (members pid)))]
                (when (pos? live)
                  (swap! (:state entry) assoc :leftover-processes live)
                  (Thread/sleep 25)
                  (recur))))
            (finish! rt entry exit drains))
          (catch Exception error
            ;; Keep the entry running/killable rather than claiming its group
            ;; stopped when inspection failed.
            (swap! (:state entry) assoc :monitor-error (ex-message error)))))
      entry)))

(defn- owned-entry [{:keys [state]} id thread-id]
  (let [entry (get-in @state [:entries id])]
    (when-not (and entry (= thread-id (:thread-id entry)))
      (throw (ex-info "unknown process" {:code :unknown-process})))
    entry))

(defn- continuation? [bytes i]
  (= 0x80 (bit-and 0xC0 (bit-and 0xFF (aget bytes i)))))

(defn- line-window [bytes limit start offset {:keys [end line-start?]} status]
  (let [boundary (min (alength bytes) limit)
        ;; Retention can cut through a line. Discard up to the next newline
        ;; before interpreting any retained bytes as an event.
        from (if (and (> start offset) (not line-start?))
               (some (fn [i] (when (= 10 (aget bytes i)) (inc i))) (range boundary))
               0)
        to (when from (if-let [line (last-newline bytes from boundary)] (inc line) from))]
    {:output (if to (String. bytes (int from) (int (- to from)) StandardCharsets/UTF_8) "")
     :next-offset (if to (+ start to) offset)
     :dropped-before (if to (- (+ start from) offset) 0)
     :incomplete-line? (or (and (= :completed status) (= (+ start boundary) end) (< (or to 0) boundary))
                           (and (zero? (or to 0)) (= boundary limit)))}))

(defn- snapshot [entry offset max-bytes]
  (let [{:keys [output status exit-code signal leftover-processes output-error monitor-error]} @(:state entry)
        start (max offset (:start output))
        sink (ByteArrayOutputStream.)]
    ;; Read a few extra bytes to avoid splitting UTF-8 at the requested limit.
    (doseq [{at :at bytes :bytes} (:chunks output)]
      (let [from (max 0 (- start at))
            to (min (alength bytes) (- (+ start max-bytes 4) at))]
        (when (< from to) (.write sink bytes (int from) (int (- to from))))))
    (let [bytes (.toByteArray sink)
          n (alength bytes)
          from (loop [i 0] (if (and (< i n) (continuation? bytes i)) (recur (inc i)) i))
          boundary (min n (+ from max-bytes))
          to (if (< boundary n)
               (loop [i boundary] (if (and (> i from) (continuation? bytes i)) (recur (dec i)) i))
               ;; The final collected chunk may itself end midway through a
               ;; codepoint while a reader is still appending.
               (if (zero? n) 0
                   (let [lead (loop [i (dec n)] (if (and (pos? i) (continuation? bytes i)) (recur (dec i)) i))
                         b (bit-and 0xFF (aget bytes lead))
                         width (cond (< b 0x80) 1 (< b 0xE0) 2 (< b 0xF0) 3 :else 4)]
                     (if (< (- n lead) width) lead n))))]
      (cond-> {:id (:id entry) :status status :exit-code exit-code :signal signal :shell (:shell entry)
               :output (String. bytes (int from) (int (max 0 (- to from))) StandardCharsets/UTF_8)
               :next-offset (+ start (max from to)) :dropped-before (max 0 (- (+ start from) offset))
               :leftover-processes leftover-processes :output-error output-error :monitor-error monitor-error}
        (:plugin-output entry) (assoc :plugin-output (:plugin-output entry) :output-end (:end output))
        (= :ndjson (:plugin-output entry))
        (merge (line-window bytes max-bytes start offset output status))))))

(defn read-process
  "Read a caller-supplied absolute byte offset. Does not mutate any cursor.
   Returns `my-agent-runner.schema/process-snapshot`."
  [rt {:keys [id thread-id offset max-bytes wait-ms] :or {offset 0 max-bytes 50000 wait-ms 10000}}]
  (when (or (neg? offset) (< max-bytes 4))
    (throw (ex-info "offset must be nonnegative; max-bytes must be at least 4" {})))
  (let [entry (owned-entry rt id thread-id)
        mode (:plugin-output entry)]
    (wait-until #(or (terminal? entry)
                     (case mode
                       :json false
                       :ndjson (> (get-in @(:state entry) [:output :line-end] 0) offset)
                       (> (get-in @(:state entry) [:output :end]) offset)))
                (min 60000 (max 0 wait-ms)))
    (case mode
      :json (snapshot entry 0 50000)
      :ndjson (snapshot entry offset 50000)
      (snapshot entry offset (min (* 1024 1024) max-bytes)))))

(defn start!
  "Start a host shell or direct executable; waiting never kills the process.
   Returns `my-agent-runner.schema/process-snapshot`."
  [rt {:keys [wait-ms] :or {wait-ms 10000} :as request}]
  (let [entry (start-entry! rt request)]
    (wait-until #(terminal? entry) (min 60000 (max 0 wait-ms)))
    (snapshot entry 0 50000)))

(defn await-process
  "Finish a start-call wait after launch has crossed the cancellation gate."
  [rt {:keys [id thread-id wait-ms] :or {wait-ms 10000}}]
  (let [entry (owned-entry rt id thread-id)]
    (wait-until #(terminal? entry) (min 60000 (max 0 wait-ms)))
    (snapshot entry 0 50000)))

(defn kill!
  [rt {:keys [id thread-id offset] :or {offset 0}}]
  (let [entry (owned-entry rt id thread-id)
        monitor (:monitor rt)]
    (when-not (terminal? entry)
      (if-let [job (:windows entry)]
        ;; Serialize handle use against finish!/CloseHandle. Windows has no
        ;; general SIGTERM equivalent: explicit kill is forceful job termination.
        (locking monitor
          (when-not (terminal? entry)
            (swap! (:state entry) assoc :kill-requested? true :signal :terminate-job)
            (windows/kill! job)))
        (do
          (when (or (<= (:pgid entry) 1) (= (:pgid entry) (own-group)))
            (throw (ex-info "Refusing unsafe process-group signal" {})))
          (swap! (:state entry) assoc :kill-requested? true :signal :term)
          (signal-group (- (:pgid entry)) 15)
          (when-not (wait-until #(empty? (members (:pgid entry))) (:kill-grace-ms (:limits rt)))
            (swap! (:state entry) assoc :signal :kill)
            (signal-group (- (:pgid entry)) 9))))
      (when-not (wait-until #(terminal? entry) 5000)
        (throw (ex-info "Owned process termination not confirmed" {:id id}))))
    (snapshot entry offset 50000)))

(defn stop-work!
  "Terminate matching owned groups, including those whose start-call was ACKed.
   Passing a turn-id narrows cleanup to that Turn; Server selects child work."
  [rt {:keys [thread-id turn-id]}]
  (let [entries (filter #(and (or (nil? thread-id) (= thread-id (:thread-id %)))
                             (or (nil? turn-id) (= turn-id (:turn-id %)))
                             (not (terminal? %))) (vals (:entries @(:state rt))))]
    (mapv #(kill! rt {:id (:id %) :thread-id (:thread-id %)}) entries)))

(defn idle?
  "True when no owned shell group is still running."
  [{:keys [monitor state]}]
  (locking monitor
    (every? terminal? (vals (:entries @state)))))

(defn shutdown! [{:keys [monitor state] :as rt}]
  (locking monitor (swap! state assoc :accepting? false))
  (stop-work! rt {}))
