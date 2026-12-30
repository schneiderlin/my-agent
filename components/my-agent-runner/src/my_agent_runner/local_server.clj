(ns my-agent-runner.local-server
  "Own exactly one Missionary child. EOF on its private stdin means quit."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [jolt.process :as process]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.windows :as windows]))

(defn packaged-launch [resources]
  (let [dir (fs/path resources "server")]
    (when (fs/directory? dir)
      {:dir (str dir) :assets ["public"]
       :command (if platform/windows?
                  [(str (fs/path dir "my-agent-server.exe"))]
                  [(str (fs/path resources "intelligence/runtime/bin/java"))
                   (str "-Dbaml.bridge.lib=" (fs/path (fs/parent resources) "Frameworks/libbridge_java.dylib"))
                   "@server.args"])})))

(defn development-launch []
  (when-let [project (System/getenv "MY_AGENT_DESKTOP_PROJECT")]
    (let [dir (str (fs/real-path project))
          config (edn/read-string (slurp (str (fs/path dir "config.dev.edn"))))
          resources (System/getenv "MY_AGENT_DESKTOP_RESOURCES")
          cp (System/getenv "MY_AGENT_DESKTOP_CLASSPATH")]
      (when (str/blank? cp) (throw (ex-info "Missing Desktop development classpath" {})))
      {:dir dir :assets (:asset-roots config)
       :devctl? (= "1" (System/getenv "MY_AGENT_DESKTOP_DEVCTL"))
       :chatgpt? (and (not platform/windows?) (not= "0" (System/getenv "MY_AGENT_DESKTOP_SIWC")))
       :command (into (cond-> [(if-let [home (not-empty (System/getenv "JAVA_HOME"))]
                                 (str (fs/path home "bin" (if platform/windows? "java.exe" "java")))
                                 "java")]
                        (seq resources) (conj (str "-Dmy-agent.desktop-resources=" resources))
                        (seq (:external-runtimes config))
                        (conj (str "-Dmy-agent.dev.external-runtimes="
                                   (str/join "," (map name (:external-runtimes config))))))
                      ["-cp" cp "clojure.main" "-m" "com.zihao.my-agent-missionary.desktop"])})))

(defn stop! [{:keys [child writer]}]
  (when child
    (try (.close writer) (catch java.io.IOException _ nil))
    (when (= ::timeout (deref child 10000 ::timeout))
      (process/destroy child)
      (when (= ::timeout (deref child 5000 ::timeout))
        (throw (ex-info "Local Server did not exit" {:code :local-stop}))))))

(defn request! [{:keys [reader writer child]} command]
  (locking writer
    (.write writer (str command "\n"))
    (.flush writer)
    (let [response (future
                     (loop []
                       (if-let [line (.readLine reader)]
                         (if (str/starts-with? line "desktop:")
                           (json/read-str (subs line 8) :key-fn keyword)
                           (recur))
                         (throw (ex-info "Local Server closed the control pipe" {})))))
          result (deref response (cond (str/starts-with? command "import") 600000
                                       (#{"start" "start-siwc" "probe"} command) 90000
                                       :else 5000) ::timeout)]
      (when (= ::timeout result)
        (process/destroy child)
        (throw (ex-info "Local Server timed out" {:code :local-timeout})))
      result)))

(defn start! [{:keys [command assets dir probe? chatgpt? import-file]} data-dir]
  (let [argv (into (conj command (str (fs/absolutize data-dir))) assets)
        child (process/process argv {:dir dir :err :inherit})
        server {:child child :reader (io/reader (:out child)) :writer (io/writer (:in child))}]
    (try
      (when platform/windows?
        (let [job (windows/own-server! (:proc child))]
          (future (try @child (finally (windows/close-handle job))))))
      (let [identity (request! server (cond probe? "probe"
                                            import-file (str (if chatgpt? "import-siwc\n" "import\n")
                                                             (json/write-str import-file))
                                            chatgpt? "start-siwc"
                                            :else "start"))]
        (when-not (and (re-matches #"http://127\.0\.0\.1:[0-9]+" (:server identity))
                       (seq (:runner_id identity)) (seq (:token identity)))
          (throw (ex-info "Invalid local Server response" {})))
        (assoc server :identity identity))
      (catch Throwable error
        (stop! server)
        (throw error)))))
