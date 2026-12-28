(ns my-agent-runner.code-worker
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [jolt.process :as process]
            [my-agent-runner.kernel-socket :as socket]
            [my-agent-runner.platform :as platform]))

(defonce ^:private active (atom nil))
(defonce ^:private gate (Object.))

(defn stop! []
  (when-let [p (:process (first (swap-vals! active (constantly nil))))]
    (.destroyForcibly p)))

(defonce ^:private component (atom nil))

(defn configure! [script data-dir confirm!]
  (reset! component {:script script :data data-dir :confirm! confirm!
                     :dir (fs/file data-dir "components/code-v1/intelligence")}))

(defn installed? []
  (when-let [dir (:dir @component)] (fs/regular-file? (fs/path dir "worker.jar"))))

(defn manage! [action]
  (locking gate
    (stop!)
    (let [{:keys [script data]} @component
          ps (str (System/getenv "SystemRoot") "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe")
          child (process/process (if platform/windows?
                                   [ps "-NoProfile" "-NonInteractive" "-ExecutionPolicy" "Bypass"
                                    "-File" (str script) "-Intelligence" action "-DataDirectory" (str data)]
                                   (conj script action "intelligence"))
                                 {:in "" :out :string :err :string})]
      (when-not (zero? (:exit @child)) (throw (ex-info "Component update failed" {}))))))

(defn- start! []
  (let [dir (if-let [{:keys [dir confirm!]} @component]
              (do (if (installed?)
                    (when-not platform/windows? (manage! "verify"))
                    (do (when-not (confirm!) (throw (ex-info "Component declined" {})))
                        (manage! "install")))
                  dir)
              (fs/file (fs/parent (socket/executable-path))
                       (if platform/windows? "intelligence" "../Resources/intelligence")))
        binary #(str (fs/file dir (str % (when platform/windows? ".exe"))))
        pb (doto (ProcessBuilder. [(binary "runtime/bin/java") "-Xmx384m" "-XX:TieredStopAtLevel=1"
                                   (str "-Dci.kondo=" (binary "clj-kondo"))
                                   "-cp" (if platform/windows? "worker.jar;lib/*" "worker.jar:lib/*")
                                   "clojure.main" "-m" "code-intelligence.main"])
             (.directory dir) (.redirectError java.lang.ProcessBuilder$Redirect/DISCARD))]
    ;; A mismatched JAVA_HOME makes environ print a warning before the first frame.
    (doseq [k ["JAVA_HOME" "CLASSPATH" "JAVA_TOOL_OPTIONS" "JDK_JAVA_OPTIONS" "_JAVA_OPTIONS"]]
      (.remove (.environment pb) k))
    (locking platform/process-launch-lock (.start pb))))

(defn- exchange! [p request]
  (let [id (str (random-uuid))
        body (.getBytes (pr-str (assoc request :protocol 1 :id id)) "UTF-8")
        n (alength body) out (.getOutputStream p) in (.getInputStream p)]
    (when (> n 4194304) (throw (ex-info "Input too large" {})))
    (.write out (.getBytes (format "%08d" n) "UTF-8"))
    (.write out body) (.flush out)
    (let [size (parse-long (String. (.readNBytes in 8) "UTF-8"))]
      (when-not (and size (<= 1 size 524288)) (throw (ex-info "Bad frame" {})))
      (let [reply (edn/read-string (String. (.readNBytes in size) "UTF-8"))]
        (when-not (and (= 1 (:protocol reply)) (= id (:id reply))) (throw (ex-info "Unexpected reply" {})))
        (dissoc reply :protocol :id)))))

(defn query! [request]
  (locking gate
    (let [old (:process @active) p (if (and old (.isAlive old)) old (start!))
          _ (reset! active {:process p})
          task (future (exchange! p request))]
      (try
        (let [result (deref task 20000 nil)]
          (when-not result (throw (ex-info "Worker timeout" {})))
          result)
        (catch Throwable e (stop!) (future-cancel task) (throw e))))))
