(ns windows.installer
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [windows.support :as s :refer [project check ps! sha put! disposable!]])
  (:import [java.util.concurrent TimeUnit]))

(defn- probe! [& args]
  (apply ps! {:cwd project} "-File" "test/windows-probe.ps1" args))

(defn environment [] (json/read-str (probe! "Environment") :key-fn keyword))

(defn- isolated [root]
  (let [profile (io/file root "profile") local (io/file profile "AppData/Local")
        data (io/file local "My Agent Runner") tmp (io/file local "Temp")
        roaming (io/file profile "AppData/Roaming") win (System/getenv "SystemRoot")]
    (doseq [dir [data tmp roaming]] (.mkdirs dir))
    {:cwd root :data data
     :env (merge (select-keys (into {} (System/getenv)) ["SystemRoot" "SystemDrive" "ComSpec" "WINDIR" "ProgramFiles" "ProgramFiles(x86)" "ProgramData" "USERNAME" "PATHEXT" "PROCESSOR_ARCHITECTURE"])
                 {"SystemRoot" win "WINDIR" win "PATH" (str win "\\System32;" win ";" win "\\System32\\WindowsPowerShell\\v1.0")
                  "LOCALAPPDATA" (str local) "APPDATA" (str roaming) "USERPROFILE" (str profile) "HOME" (str profile)
                  "TEMP" (str tmp) "TMP" (str tmp) "MY_AGENT_RUNNER_TEST" "1" "MY_AGENT_RUNNER_TEST_APP_DATA" (str data)})}))

(defn- desktop-db [data]
  (let [root (io/file data "local/server") marker (io/file root "datalevin-only.edn")]
    (if (.exists marker)
      (let [{:keys [generation layout store]} (edn/read-string (slurp marker))]
        (check (and (= :datalevin store) (uuid? generation)) "Invalid Desktop database marker")
        (io/file (if (= :dtlv layout) (io/file root "dtlv" (str generation)) root) "data.mdb"))
      (io/file root "server.sqlite"))))

(defn- native! [{:keys [data previous?] :as ctx} app]
  (let [log (io/file data "Logs/runner.log") offset (.length log)
        legacy (io/file data "local/server/server.sqlite")
        old-hash (when (.exists legacy) (sha legacy))
        server (io/file app "resources/server/my-agent-server.exe")
        p (s/start! ctx [(io/file app "my-agent-runner.exe") "--data-dir" data])]
    (try
      (loop [left 150]
        (check (.isAlive p) "Desktop exited during startup")
        (check (pos? left) "No fresh local Runner connection within 30 seconds")
        (when-not (and (> (.length log) offset)
                       (with-open [in (io/input-stream log)]
                         (.skipNBytes in offset)
                         (str/includes? (slurp in) "\"event\":\"transport-connected\"")))
          (Thread/sleep 200) (recur (dec left))))
      (loop [left 10]
        (let [{:keys [window children]} (json/read-str (probe! "Desktop" (.pid p)) :key-fn keyword)]
          (when-not (and window (some #{(str server)} children)
                         (some #(str/ends-with? (str/lower-case (str %)) "\\msedgewebview2.exe") children))
            (check (pos? left) "Missing visible host, packaged Native server or WebView2")
            (Thread/sleep 300) (recur (dec left)))))
      (let [db (desktop-db data)]
        (check (pos? (.length db)) "Missing local Desktop database")
        (when-not previous?
          (check (= "data.mdb" (.getName db)) "Desktop did not switch to Datalevin")
          (check (= old-hash (when (.exists legacy) (sha legacy))) "Desktop wrote to SQLite")))
      (finally
        (when (.isAlive p)
          (try (probe! "Quit" (.pid p))
               (finally (when-not (.waitFor p 15 TimeUnit/SECONDS) (.destroyForcibly p)))))))
    (check (and (not (.isAlive p)) (zero? (.exitValue p))) "Desktop did not quit cleanly")))

(defn- stage! [root]
  (let [app (io/file root "Desktop App")]
    (ps! {:cwd root} "-Command"
         (str ". '" (str/replace (str (io/file project "desktop-package.ps1")) "'" "''")
              "'; New-DesktopPackage (Join-Path $pwd 'Desktop App') (Get-Content -Raw '"
              (str/replace (str (io/file project ".runtime/runner-app-version.txt")) "'" "''") "').Trim() '' '' $true"))
    app))

(defn smoke! []
  (disposable! (fn [root] (native! (isolated root) (stage! root)))))

(defn check-setup! [tmp setup version source public-key]
  (s/run! {:cwd tmp :timeout 240} ["innounp.exe" "-x" "-m" setup])
  (let [app (io/file tmp "{tmp}/runner-package")
        config (json/read-str (slurp (io/file app "resources/desktop-channel.json")) :key-fn keyword)]
    (check (and (true? (:enabled config)) (false? (:isolated config)) (= version (:version config))
                (= (:source config) source) (= (:publicKey config) (str/trim (slurp public-key))))
           "Setup missing production channel")
    (disposable! (fn [root] (native! (isolated root) app)))
    app))

(defn -main [setup version source public-key python]
  (try
    (disposable!
      (fn [tmp]
        (let [app (check-setup! tmp setup version source public-key)
              ctx (isolated tmp)]
          (println (s/run! (assoc ctx :timeout 300)
                           [python "-B" (io/file project "native-image/desktop_smoke.py")
                            (io/file app "resources/server") tmp])))))
    (finally (shutdown-agents))))

(defn- replacement! [ctx install package & flags]
  (apply ps! ctx "-File" (io/file project "install-client.ps1") "-PackageDirectory" package
         "-InstallDirectory" install "-SkipNotificationIdentity" flags))

(defn- rollback! [{:keys [cwd] :as ctx} install]
  (let [package (io/file cwd "replacement") exe (io/file install "my-agent-runner.exe")
        before (sha exe) marker (io/file install "rollback-old-program.txt")]
    (doseq [name ["my-agent-runner.exe" "webview.dll" "desktop_shell.dll" "libcrypto-3-x64.dll"
                  "libssl-3-x64.dll" "bin/rg.exe" "resources/runner-ui.css"]]
      (put! (io/file package name) "fixture"))
    (replacement! (assoc ctx :failure "runner-ui.js") install package)
    (check (= before (sha exe)) "Incomplete replacement damaged the installed host")
    (put! (io/file package "resources/runner-ui.js") "fixture")
    (put! marker "old")
    (replacement! (assoc ctx :failure "Simulated pre-promotion failure") install package "-TestFailBeforePromotion")
    (check (and (= before (sha exe)) (= "old" (slurp marker))
                (not (.exists (io/file (.getParentFile install) "My Agent Runner.previous")))) "Rollback failed")
    (io/delete-file marker)))

(defn replacement-test! []
  (disposable! (fn [root]
                 (let [install (io/file root "My Agent Runner")]
                   (put! (io/file install "my-agent-runner.exe") "old")
                   (rollback! (isolated root) install)))))

(defn- compile! [root {:keys [runner? slim? channel-args]}]
  (let [version (str/trim (slurp (io/file project ".runtime/runner-app-version.txt")))
        setup (io/file project "dist" (str (if runner? "MyAgentRunner" "MyAgentDesktop") "-Setup-" version
                                           "-windows-x64" (when slim? "-slim") "-isolated-test.exe"))]
    (when-not slim?
      (check (= (get-in (edn/read-string (slurp (io/file project "offline-dependencies.edn"))) [:webview2 :sha256])
                (sha (io/file project ".runtime/offline/MicrosoftEdgeWebView2RuntimeInstallerX64.exe"))) "Wrong WebView2 installer"))
    (apply ps! {:cwd project :timeout 600} "-File" "build-offline-installer.ps1" "-SkipDependencies" "-IsolatedTest"
           "-UninstallDataDir" (io/file root "installed/.my-agent-runner-setup")
           (cond-> [] (not runner?) (conj "-Desktop") slim? (conj "-Slim")
             channel-args (into channel-args)))
    (check (pos? (.length setup)) "Isolated Setup missing")
    (println "Built" (.getName setup) (sha setup))
    setup))

(def silent ["/VERYSILENT" "/SUPPRESSMSGBOXES" "/NORESTART"])

(defn- setup-args [setup dir & extra]
  (into [setup] (concat silent ["/RUNNER_ISOLATED_TEST=1" (str "/DIR=" dir)] extra)))

(defn- refusals! [{:keys [cwd] :as ctx} setup]
  (let [foreign (io/file cwd "foreign") marker (io/file foreign "foreign-file.txt")
        download (io/file cwd "download folder" (.getName setup)) failed (io/file cwd "failed")]
    (put! marker "keep")
    (io/make-parents download)
    (io/copy setup download)
    (s/run! (assoc ctx :failure "") (setup-args download foreign))
    (let [logs (filter #(str/ends-with? (.getName %) ".log") (.listFiles (.getParentFile download)))]
      (check (and (= "keep" (slurp marker)) (not (.exists (io/file foreign "my-agent-runner.exe")))
                  (= 1 (count logs)) (str/includes? (slurp (first logs)) "not a My Agent Runner installation"))
             "Non-Runner destination was changed or not logged"))
    (s/run! (assoc ctx :failure "") (setup-args setup failed "/RUNNER_TEST_FAIL_BEFORE_PROMOTION=1" (str "/LOG=" (io/file cwd "failure.log"))))
    (check (not (.exists (io/file failed "my-agent-runner.exe"))) "Setup left a failed installation")))

(defn- running-refusal! [ctx setup install exe]
  (let [before (sha exe) p (s/start! ctx [exe "--preview" "--data-dir" (:data ctx)])]
    (try
      (s/run! (assoc ctx :failure "" :timeout 15) (setup-args setup install (str "/LOG=" (io/file (:cwd ctx) "running.log"))))
      (check (and (.isAlive p) (= before (sha exe))) "Setup replaced or killed the running host")
      (finally (when (.isAlive p) (.destroyForcibly p) (.waitFor p))))))

(defn- uninstall! [root ctx]
  (let [dir (io/file root "installed/.my-agent-runner-setup")
        unins (filter #(re-matches #"unins\d+\.exe" (.getName %)) (.listFiles dir))]
    (check (= 1 (count unins)) "Expected one isolated uninstaller")
    (s/run! ctx (into [(first unins)] (conj silent (str "/LOG=" (io/file root "uninstall.log")))))))

(defn- lifecycle! [root setup {:keys [runner? previous]} before]
  (let [ctx (assoc (isolated root) :timeout 180)
        install (io/file root "installed/My Agent Runner") backup (io/file root "installed/My Agent Runner.previous")
        meta-dir (io/file root "installed/.my-agent-runner-setup") shortcut (io/file meta-dir "My Agent Runner.lnk")
        exe (io/file install "my-agent-runner.exe") marker (io/file install "upgrade-marker.txt")
        data (io/file (:data ctx) "customer-data.txt")
        preserved! (fn [] (check (= "keep" (slurp data)) "Customer data changed")
                     (check (= (:identity before) (:identity (environment))) "Notification identity changed"))
        setup! (fn [& flags] (s/run! ctx (apply setup-args setup install (str "/LOG=" (io/file root "setup.log")) flags))
                 (preserved!))]
    (put! data "keep")
    (refusals! ctx setup)
    (setup!)
    (check (not (.exists backup)) "Fresh install created a backup")
    (let [{:keys [target id]} (json/read-str (probe! "Shortcut" shortcut) :key-fn keyword)]
      (check (and (= exe (io/file target)) (= "com.zihao.my-agent-runner" id)) "Wrong shortcut or Toast ID"))
    (when previous
      ;; Seed the old program before the first launch, not after creating a new-version database.
      (replacement! ctx install previous)
      (native! (assoc ctx :previous? true) install))
    (put! marker "old-program")
    (let [db (desktop-db (:data ctx))
          old-hash (when previous (sha db))]
      (setup! "/MERGETASKS=!startmenuicon")
      (when previous (check (= old-hash (sha db)) "Setup changed the previous local database")))
    (check (and (not (.exists marker)) (= "old-program" (slurp (io/file backup (.getName marker))))
                (not (.exists shortcut))) "Replacement, backup or shortcut opt-out failed")
    (when-not runner?
      (doseq [name ["my-agent-server.exe" "public/js/my-agent-web-rf2/main.js" "bridge_java.dll"]]
        (check (= (sha (io/file project ".runtime/desktop-build/server" name)) (sha (io/file install "resources/server" name)))
               (str "Wrong installed Desktop file: " name)))
      (native! ctx install))
    (setup!)
    (check (.exists shortcut) "Shortcut default not restored")
    (doseq [name ["my-agent-runner.exe" "bin/rg.exe" "resources/runner-ui.js" "libcrypto-3-x64.dll" "libssl-3-x64.dll"]]
      (check (= (sha (io/file project "dist/My Agent Runner" name)) (sha (io/file install name))) (str "Wrong installed " name)))
    (check (str/starts-with? (s/run! ctx [(io/file install "bin/rg.exe") "--version"]) "ripgrep 15.1.0") "Wrong rg")
    (running-refusal! ctx setup install exe)
    (rollback! ctx install)
    (preserved!)
    (ps! ctx "-File" (io/file project "test-preview.ps1") "-Binary" exe "-Log" (io/file (:data ctx) "Logs/runner.log") "-RequireBundledTools")
    (let [db (desktop-db (:data ctx))
          db-hash (when-not runner? (sha db))]
      (uninstall! root ctx)
      (preserved!)
      (when-not runner? (check (= db-hash (sha (desktop-db (:data ctx)))) "Uninstall changed the local database"))
      (check (not-any? #(.exists %) [exe backup shortcut]) "Uninstall left program files or shortcut")
      (check (not (:occupied (environment))) "Isolated uninstall registration remains"))))

(defn verify! [{:keys [previous] :as opts}]
  (when previous
    (check (.isFile (io/file previous "resources/server/my-agent-server.exe")) "Previous payload must be Desktop")
    (check (not= (sha (io/file previous "my-agent-runner.exe")) (sha (io/file project "dist/My Agent Runner/my-agent-runner.exe")))
           "Previous host matches candidate; cannot claim a cross-version upgrade"))
  (disposable!
    (fn [root]
      (let [setup (compile! root opts)]
        (when-not (:build-only? opts)
          (let [before (environment)]
            (check (not (:occupied before)) "Isolated test AppId already registered")
            (check (some #(and (seq %) (not= % "0.0.0.0")) (:webview before)) "Install WebView2 separately first")
            (try
              (lifecycle! root setup (update opts :previous #(when % (.getCanonicalFile (io/file %)))) before)
              (catch Exception failure
                (when (:occupied (environment))
                  (try (uninstall! root (isolated root))
                       (catch Exception cleanup (.addSuppressed failure cleanup))))
                (throw failure)))))))))
