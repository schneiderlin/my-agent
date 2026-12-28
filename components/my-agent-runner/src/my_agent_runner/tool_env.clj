(ns my-agent-runner.tool-env
  "Resolve one shell call's local tool environment without a shell or installation."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [my-agent-runner.platform :as platform])
  (:import [java.lang ProcessBuilder$Redirect]
           [java.util.concurrent CountDownLatch TimeUnit]))

(def ^:private default-timeout-ms 10000)
(def ^:private max-output-bytes (* 4 1024 1024))
(def ^:private shell-marker "__MY_AGENT_SHELL_ENV__")
(def ^:private no-install-env
  {"MISE_AUTO_INSTALL" "0" "MISE_NOT_FOUND_AUTO_INSTALL" "0"})

;; workdir -> {:stamp <config stamp> :env <shell env>}
;;
;; The user's shell is asked at most once per workdir until one of the files
;; that shapes its environment changes (rc files, /etc/paths.d, per-project
;; version files), so a freshly installed tool becomes visible as soon as the
;; install touched any of them - without polling and without a TTL window.
(defonce ^:private shell-env-cache (atom {}))

(defn merge-env
  "Later maps win. Windows names are case-insensitive and serialize uppercase."
  [windows? & envs]
  (if windows?
    (into (sorted-map)
          (reduce (fn [result [k v]]
                    (assoc result (str/upper-case (str k)) (str v)))
                  {} (mapcat seq (remove nil? envs))))
    (reduce merge {} (remove nil? envs))))

(defn- path-entries [path windows?]
  (if (str/blank? path)
    []
    (str/split path
               (re-pattern (java.util.regex.Pattern/quote
                            (if windows? ";" (str fs/path-separator))))
               -1)))

(defn- path-with [path directory windows?]
  (let [separator (if windows? ";" (str fs/path-separator))]
    (str (when (seq path) (str path separator)) directory)))

(defn discovery-plan
  "Pure executable selection. PATH discovery is supplied by the small IO layer."
  [{:keys [env windows? path-mise]}]
  (cond
    (contains? env "MISE_BIN")
    {:strategy :mise :source :explicit :mise-bin (get env "MISE_BIN")}

    path-mise
    {:strategy :mise :source :path :mise-bin (str path-mise)}

    (and (not windows?) (seq (get env "HOME")))
    {:strategy :mise :source :home
     :mise-bin (str (fs/path (get env "HOME") ".local" "bin" "mise"))}

    :else {:strategy :inherited}))

(defn executable-file?
  [path]
  (and (not (str/blank? (str path)))
       (fs/regular-file? path)
       (fs/executable? path)))

(defn- failure [message code workdir data]
  (ex-info (str message " for " workdir)
           (merge {:code code :strategy :mise :workdir workdir} data)))

(defn- read-bounded [stream workdir]
  (with-open [reader (io/reader stream)]
    (let [buffer (char-array 8192)
          output (StringBuilder.)
          dropped? (atom false)]
      (loop []
        (let [n (.read reader buffer)]
          (when (not= -1 n)
            (let [remaining (- max-output-bytes (.length output))
                  keep (min n remaining)]
              (when (pos? keep) (.append output buffer 0 keep))
              (when (< keep n) (reset! dropped? true))
              (recur)))))
      (when @dropped?
        (throw (failure "mise environment output exceeded its limit" :mise-output-limit workdir {})))
      (str output))))

(defn- destroy-tree! [^Process process]
  (doseq [handle (reverse (iterator-seq (.iterator (.descendants (.toHandle process)))))]
    (.destroyForcibly handle))
  (.destroyForcibly process)
  (.waitFor process 1000 TimeUnit/MILLISECONDS))

(defn- async-read [stream workdir]
  (let [done (CountDownLatch. 1)
        result (atom nil)
        thread (Thread. (fn []
                          (try
                            (reset! result {:value (read-bounded stream workdir)})
                            (catch Throwable error (reset! result {:error error}))
                            (finally (.countDown done)))))]
    (.setDaemon thread true)
    (.start thread)
    {:done done :result result :thread thread}))

(defn- await-read [{:keys [done result thread]} timeout-ms workdir]
  (when-not (.await done timeout-ms TimeUnit/MILLISECONDS)
    (.interrupt thread)
    (throw (failure "Cannot read mise resolver output" :mise-output-timeout workdir {})))
  (if-let [error (:error @result)]
    (throw error)
    (:value @result)))

(defn- run-mise-process! [mise-bin workdir inherited-env timeout-ms]
  (let [launch (fn []
                 (let [builder (ProcessBuilder. [mise-bin "env" "-C" workdir "--json"])
                       environment (.environment builder)]
                   (.clear environment)
                   (.putAll environment (merge inherited-env no-install-env))
                   (.directory builder (io/file workdir))
                   ;; Resolver diagnostics are never returned, so one bounded
                   ;; merged pipe avoids a second blocking reader future.
                   (.redirectErrorStream builder true)
                   (.start builder)))
        proc (if platform/windows?
               (locking platform/process-launch-lock (launch))
               (launch))
        output (async-read (.getInputStream proc) workdir)]
    (.close (.getOutputStream proc))
    (try
      (let [deadline (+ (System/nanoTime) (* 1000000 timeout-ms))]
        (loop []
          (when (and (.isAlive proc) (< (System/nanoTime) deadline))
            (Thread/sleep 5)
            (recur)))
        (when (.isAlive proc)
          (throw (failure "mise environment resolution timed out" :mise-timeout workdir {}))))
      (let [exit (.exitValue proc)
            out (await-read output 1000 workdir)]
        (when-not (zero? exit)
          (throw (failure (str "mise environment resolution failed (exit " exit ")")
                          :mise-exit workdir {:exit exit})))
        out)
      (finally
        (when (.isAlive proc) (destroy-tree! proc))
        (.interrupt (:thread output))))))

(defn parse-env
  "Parse a complete JSON string map without exposing its values in errors."
  [output workdir]
  (let [value (try
                (when-not (str/blank? output) (json/read-str output))
                (catch Exception _ nil))]
    (when-not (and (map? value)
                   (every? (fn [[k v]] (and (string? k) (string? v))) value))
      (throw (failure "mise returned malformed environment JSON" :mise-json workdir {})))
    value))

;; --- user shell ------------------------------------------------------------
;;
;; Everything a user installs ultimately lands on their shell's PATH: Homebrew
;; via /etc/paths.d, nvm/fnm/pyenv/conda/sdkman via rc files, mise/asdf via
;; activation hooks. Asking that shell once - instead of enumerating install
;; methods - covers all of them, including users who never installed mise.

(defn- shell-failure [message code workdir data]
  (ex-info (str message " for " workdir)
           (merge {:code code :strategy :shell :workdir workdir} data)))

(defn select-shell
  "First usable POSIX login shell. Never taken from the request."
  [executable?]
  (when-not platform/windows?
    (first (filter executable?
                   (remove str/blank? [(str (get (System/getenv) "SHELL"))
                                       "/bin/zsh"
                                       "/bin/sh"])))))

(defn- shell-process-env [inherited-env]
  (->> (into {} (System/getenv))
       (into (or inherited-env {}))
       ;; A stale mise session from the runner's own environment must not leak
       ;; into the shell we ask; let its activation hooks derive a fresh one.
       (remove (fn [[k _]] (str/starts-with? (str k) "__MISE")))
       (into {})
       (merge no-install-env {"TERM" "dumb"})))

(defn- dedupe-path-entries
  [env]
  (let [path-key (some #(when (= "PATH" (str/upper-case (str %))) %) (keys env))]
    (cond-> (reduce-kv (fn [acc k v]
                        (if (str/starts-with? (str k) "__MISE")
                          acc
                          (assoc acc k v)))
                      {} env)
      path-key
      (update path-key
              (fn [value]
                (->> (str/split (str value) (re-pattern (str fs/path-separator)) -1)
                     (remove str/blank?)
                     distinct
                     (str/join (str fs/path-separator))))))))

(defn- parse-shell-env [output workdir]
  (let [start (.indexOf ^String output ^String shell-marker)]
    (when (neg? start)
      (throw (shell-failure "shell returned no environment markers" :shell-markers workdir {})))
    (let [from (+ start (count shell-marker))
          end (.indexOf ^String output ^String shell-marker from)]
      (when (or (neg? end) (<= end from))
        (throw (shell-failure "shell returned an incomplete environment block"
                              :shell-markers workdir {})))
      (->> (str/split (subs output from end) #"\u0000" -1)
           (keep (fn [entry]
                   (let [entry (str/replace entry "\r" "")]
                     (when-let [idx (str/index-of entry "=")]
                       (when (pos? idx)
                         [(subs entry 0 idx) (subs entry (inc idx))])))))
           (into {})
           (dedupe-path-entries)))))

(defn- run-shell-process!
  [shell workdir inherited-env timeout-ms]
  (let [script (str "printf " shell-marker "; env -0; printf " shell-marker)
        launch (fn []
                 (let [builder (ProcessBuilder. [shell "-l" "-i" "-c" script])
                       environment (.environment builder)]
                   (.clear environment)
                   (.putAll environment (shell-process-env inherited-env))
                   (.directory builder (io/file workdir))
                   (.redirectInput builder
                                   (ProcessBuilder$Redirect/from (io/file "/dev/null")))
                   ;; Merged pipe: rc chatter must not deadlock us, and the
                   ;; output is bounded by the same reader as the mise path.
                   (.redirectErrorStream builder true)
                   (.start builder)))
        proc (if platform/windows?
               (locking platform/process-launch-lock (launch))
               (launch))
        output (async-read (.getInputStream proc) workdir)]
    (.close (.getOutputStream proc))
    (try
      (let [deadline (+ (System/nanoTime) (* 1000000 timeout-ms))]
        (loop []
          (when (and (.isAlive proc) (< (System/nanoTime) deadline))
            (Thread/sleep 5)
            (recur)))
        (when (.isAlive proc)
          (throw (shell-failure "shell environment resolution timed out"
                                :shell-timeout workdir {}))))
      (let [exit (.exitValue proc)
            out (await-read output 1000 workdir)]
        (when-not (zero? exit)
          (throw (shell-failure (str "shell environment resolution failed (exit " exit ")")
                                :shell-exit workdir {:exit exit})))
        (parse-shell-env out workdir))
      (finally
        (when (.isAlive proc) (destroy-tree! proc))
        (.interrupt (:thread output))))))

(defn watched-paths
  "Files whose mtime decides whether a cached shell environment is still valid."
  [workdir]
  (let [home (or (not-empty (str (get (System/getenv) "HOME"))) "/")]
    (->> (concat
          (map #(str (fs/path home %))
               [".zshenv" ".zprofile" ".zshrc" ".zlogin" ".profile"
                ".bash_profile" ".bash_login" ".bashrc"
                ".config/fish/config.fish"])
          ["/etc/paths" "/etc/paths.d" "/etc/zshenv" "/etc/zprofile" "/etc/profile"]
          (map #(str (fs/path workdir %))
               ["mise.toml" ".mise.toml" ".tool-versions" ".nvmrc" ".node-version"]))
         distinct
         vec)))

(defn config-stamp
  "Cheap fingerprint of everything that can change a shell's PATH."
  [workdir]
  (mapv (fn [path]
          (let [file (fs/file path)]
            [path (when (fs/exists? file) (str (fs/last-modified-time file)))]))
        (watched-paths workdir)))

(defn- cached-shell-env!
  [workdir inherited {:keys [shell-bin run-shell! cache stamp timeout-ms executable?]}]
  (let [shell (or shell-bin (select-shell executable?))
        cache* (or cache shell-env-cache)
        stamp-fn (or stamp config-stamp)
        shell-fn (or run-shell! run-shell-process!)]
    (when shell
      (let [stamp* (stamp-fn workdir)
            cached (get @cache* workdir)]
        (if (and cached (= stamp* (:stamp cached)))
          (:env cached)
          (let [resolved (try
                           (shell-fn shell workdir inherited timeout-ms)
                           (catch Throwable _ nil))]
            (when resolved
              (swap! cache* assoc workdir {:stamp stamp* :env resolved}))
            resolved))))))

(defn- fallback-path [env mise-bin windows? which]
  (let [path-key (if windows?
                   (some #(when (= "PATH" (str/upper-case %)) %) (keys env))
                   "PATH")
        path (get env path-key)
        parent (some-> mise-bin fs/absolutize fs/parent str)]
    (if (and parent
             (not (some #(= parent %) (path-entries path windows?)))
             (not (which "mise" {:paths (path-entries path windows?)})))
      (assoc env (or path-key (if windows? "PATH" "PATH"))
             (path-with path parent windows?))
      env)))

(defn resolve-env
  "Return a fresh complete environment for one workdir.

   The user's own login shell is the primary source: it already contains
   whatever their installers and rc files produced. Only when that is
   unavailable do we fall back to mise (`mise env`), and finally to the
   inherited environment.

   Optional keys support deterministic tests: :env, :windows?, :which,
   :executable?, :run-mise!, :run-shell!, :shell-bin, :cache, :stamp,
   :timeout-ms."
  [workdir overrides {:keys [env windows? which executable? run-mise! timeout-ms path-prefix
                             shell-bin run-shell! cache stamp shell-env?]
                      :or {env (System/getenv) windows? platform/windows?
                           which fs/which executable? executable-file?
                           run-mise! run-mise-process! run-shell! run-shell-process!
                           shell-env? true
                           timeout-ms default-timeout-ms}}]
  (let [base (merge-env windows? env)
        inherited (cond-> base
                    (seq (str path-prefix))
                    (assoc "PATH" (if (seq (get base "PATH"))
                                    (str path-prefix (if windows? ";" fs/path-separator) (get base "PATH"))
                                    (str path-prefix))))
        overrides (merge-env windows? overrides)
        shell-env (when shell-env?
                    (cached-shell-env! workdir
                                       inherited
                                       {:shell-bin shell-bin :run-shell! run-shell!
                                        :cache cache :stamp stamp
                                        :timeout-ms timeout-ms :executable? executable?}))
        discovered (which "mise" {:paths (path-entries (get inherited "PATH") windows?)})
        plan (discovery-plan {:env (merge-env windows? inherited overrides)
                              :windows? windows? :path-mise discovered})]
    (cond
      (seq shell-env)
      (merge-env windows? inherited shell-env overrides)

      (= :inherited (:strategy plan))
      (merge-env windows? inherited overrides)

      :else
      (let [mise-bin (:mise-bin plan)]
        (when (and (= :explicit (:source plan)) (not (executable? mise-bin)))
          (throw (failure "MISE_BIN is not a usable executable" :invalid-mise-bin workdir {})))
        (if-not (executable? mise-bin)
          (merge-env windows? inherited overrides)
          (let [resolved (parse-env (run-mise! mise-bin workdir inherited timeout-ms) workdir)
                resolved (if (= :home (:source plan))
                           (fallback-path resolved mise-bin windows? which)
                           resolved)]
            (merge-env windows? inherited resolved overrides)))))))
