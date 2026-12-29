(ns windows.updates
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [windows.support :refer [project disposable! check ps! put! start!]])
  (:import [com.sun.net.httpserver HttpServer HttpHandler]
           [java.net InetSocketAddress]
           [java.nio.file Files]))

(def scripts ["desktop-package.ps1" "desktop-update.ps1" "build-desktop-update.ps1"])
(def inputs (into scripts ["test/update-fixture.ps1" "test/windows/updates.clj" "test/windows/support.clj"
                           "test/windows/verify.clj" "../../deps.edn"]))

(defn- channel! [root behavior]
  (let [server (HttpServer/create (InetSocketAddress. "127.0.0.1" 0) 0)]
    (.createContext server "/"
      (reify HttpHandler
        (handle [_ exchange]
          (with-open [ex exchange]
            (let [path (.getPath (.getRequestURI ex))]
              (cond
                (= :redirect @behavior)
                (do (.set (.getResponseHeaders ex) "Location" "/unexpected")
                    (.sendResponseHeaders ex 302 -1))
                (or (= "/manifest.json" path) (re-matches #"/intelligence-[0-9.]+-windows-x64.zip" path))
                (let [file (io/file root "out" (subs path 1)) body (Files/readAllBytes (.toPath file))]
                  (when (and (= path "/manifest.json") (string? @behavior))
                    (put! file @behavior)
                    (reset! behavior nil))
                  (.sendResponseHeaders ex 200 (alength body))
                  (.write (.getResponseBody ex) body))
                :else (.sendResponseHeaders ex 404 -1)))))))
    (.start server)
    server))

(defn- fixture! [root]
  (doseq [[base entries]
          {"dist/My Agent Runner" ["webview.dll" "desktop_shell.dll" "resources/runner-ui.js"
                                   "AppIcon.ico" "licenses/THIRD_PARTY_NOTICES.md" "licenses/wire_edn.cljs"
                                   "licenses/Jolt-NOTICE" "licenses/webview-LICENSE"]
           ".runtime/desktop-build/server" ["my-agent-server.exe" "bridge_java.dll" "BAML-LICENSE"
                                            "public/js/my-agent-web-rf2/main.js" "public/styles/my-agent-stylex.js"
                                            "licenses/rust.txt" "licenses/npm.txt" "licenses/jvm-embedded.txt" "jvm-libraries.txt"]
           ".runtime/shell-build/_deps/webview2_sdk-src" ["LICENSE.txt"]}
          entry entries]
    (put! (io/file root base entry) ""))
  (doseq [script scripts] (io/copy (io/file project script) (io/file root script)))
  (ps! {:cwd root} "-File" (io/file project "test/update-fixture.ps1")))

(defn- exercise! [root source behavior]
  (let [file #(io/file root %)
        runner (file "dist/My Agent Runner") install (file "My Agent Runner")
        manifest (file "out/manifest.json") data (file "data/local/server/data")
        state (file "My Agent Runner.desktop-update") pending (io/file state "pending.json")
        helper (io/file install "resources/desktop-update.ps1")
        channel-version #(get (json/read-str (slurp (io/file install "resources/desktop-channel.json"))) "version")
        ps (fn [args & [failure]] (apply ps! {:cwd root :failure failure} args))
        handoff! (fn [dir & [failure mode]]
                   (let [token (str (random-uuid))
                         exe (io/file (if (= mode "wrong") runner install) "my-agent-runner.exe")
                         host (start! {:cwd root} [exe "--handoff" token (or mode "exit")])]
                     (try
                       (with-open [reader (io/reader (.getInputStream host))]
                         (check (= "waiting" (.readLine reader)) "Host did not open the handoff event")
                         (ps ["-File" (io/file dir "desktop-update.ps1") (.pid host) install
                              (io/file dir "payload.zip") "-Handoff" token] failure)
                         (when-not (= mode "wrong")
                           (check (and (.waitFor host 2 java.util.concurrent.TimeUnit/SECONDS)
                                       (zero? (.exitValue host))) "Helper did not acknowledge the live host")))
                       (finally (when (.isAlive host) (.destroyForcibly host) (.waitFor host))))))
        package (fn [dir isolated?] ["-Command" (str ". ./desktop-package.ps1; New-DesktopPackage (Join-Path $pwd '" dir
                                                     "') 0.1.0 '" source "' public.xml $" isolated?)])
        build ["-File" "build-desktop-update.ps1" "-DesktopSource" source "-DesktopPublicKey" "public.xml"
               "-SigningKey" "private.xml" "-OutputDirectory" "out" "-IsolatedTest"]
        version (file ".runtime/runner-app-version.txt")
        cache (file "data/desktop-updates/0.3.1") payload (io/file cache "payload.zip")
        zip (file "out/desktop-0.3.1-windows-x64.zip")
        stage! (fn [dir archive]
                 (.mkdirs dir)
                 (doseq [n ["desktop-update.ps1" "desktop-channel.json"]]
                   (io/copy (io/file install "resources" n) (io/file dir n)))
                 (io/copy archive (io/file dir "payload.zip"))
                 dir)
        script (io/file cache "desktop-update.ps1")
        query ["-File" script "-Check"] recover ["-File" script "-Recover" "-InstallDirectory" install]
        unchanged! #(check (and (= % (slurp data)) (not (.exists pending))) "Data changed or transaction left pending")]
    (fixture! root)
    (ps (package "My Agent Runner" true))
    (ps ["-Command" ". ./desktop-package.ps1; New-DesktopPackage (Join-Path $pwd plain) 0.1.0 '' '' $false"])
    (check (not (.exists (file "plain/resources/desktop-channel.json"))) "Unexpected update channel")
    (ps ["-Command" ". ./desktop-update.ps1; Assert-Space $pwd.Path 1PB"] "Insufficient space")
    (ps (package "insecure" false) "Invalid Desktop channel")
    (doseq [n ["runtime/bin/java.exe" "worker.jar" "clj-kondo.exe"]] (put! (io/file runner "intelligence" n) "worker"))
    (put! (io/file runner "my-agent-kernel.exe") "")
    (put! version "0.3.1")
    (ps build)
    (put! data "fail")
    (let [install! (stage! cache zip) response (json/read-str (ps query))
          original (slurp manifest)]
      (check (= (str (get response "origin") "/" (.getName zip)) (get-in response ["manifest" "releases" 0 "url"])) "Wrong release URL")
      (handoff! install! "Runner identity mismatch" "wrong")
      (handoff! install! "Handoff not committed" "cancel")
      (check (not (.exists (file "data/starts"))) "Uncommitted handoff relaunched the host")
      (unchanged! "fail")
      (reset! behavior :redirect)
      (ps query "manifest unavailable")
      (reset! behavior nil)
      (put! manifest (json/write-str (update (json/read-str original) "signature"
                                             #(str (if (str/starts-with? % "A") "B" "A") (subs % 1)))))
      (ps query "Invalid Desktop signature")
      (put! manifest original)
      (ps (conj build "-Withdraw" "0.3.1"))
      (let [withdrawn (slurp manifest)]
        (check (true? (get-in (json/read-str (ps query)) ["manifest" "releases" 0 "yanked"])) "Withdrawal not visible")
        (handoff! install! "Withdrawn")
        (check (= "started\n" (slurp (file "data/starts"))) "Failed update did not restart the old host once")
        (put! manifest original)
        (io/copy (byte-array (.length payload)) payload)
        (handoff! install! "changed Desktop ZIP")
        (io/copy zip payload)
        (with-open [_ (io/output-stream (io/file (.getParentFile data) "desktop.lock"))]
          (handoff! install! "desktop.lock"))
        (unchanged! "fail")
        (handoff! install! "probe failed: 9")
        (unchanged! "fail")
        (put! data "good")
        (reset! behavior withdrawn)
        (handoff! install! "Withdrawn")
        (unchanged! "good")
        (put! manifest original))
      (doseq [step [:probe :before-switch :after-switch]]
        (let [id (str/replace (str (random-uuid)) "-" "") probe (io/file (.getParentFile cache) (str "probe-" id))]
          (put! pending (json/write-str {:id id :phase (if (= step :probe) "probe" "switch") :from "0.1.0" :to "0.3.1"}))
          (if (= step :probe)
            (put! (io/file probe "partial") "")
            (do (check (.renameTo install (io/file state (str "previous-" id))) "Cannot stage interrupted switch")
                (when (= step :after-switch)
                  (ps ["-Command" "Expand-Archive out/desktop-0.3.1-windows-x64.zip 'My Agent Runner'"]))))
          (ps recover)
          (unchanged! "good")
          (check (and (not (.exists probe)) (= "0.1.0" (channel-version))) (str "Recovery failed: " step))))
      (handoff! install!)
      (unchanged! "good")
      (check (not (.exists payload)) "Payload not consumed")
      (put! data "new work")
      (ps recover)
      (unchanged! "new work")
      (check (= "0.3.1" (channel-version)) "Recovery reverted accepted version")
      (check (not-any? #(.exists (io/file install %)) ["intelligence" "my-agent-kernel.exe"]) "Unexpected bundled worker"))
    (let [component ["-File" helper "-DataDirectory" (file "data") "-Intelligence"]
          jar (file "data/components/code-v1/intelligence/worker.jar")
          offer #(-> (ps ["-File" helper "-Check"]) json/read-str (get-in ["manifest" "releases"]) last (get "url"))
          dll (io/file install "resources/server/bridge_java.dll")
          delta "desktop-0.3.2-from-0.3.1-windows-x64.zip"]
      (ps (conj component "install"))
      (check (= "worker" (slurp jar)) "Missing worker")
      (put! version "0.3.2")
      (put! (io/file runner "intelligence/worker.jar") "new")
      (put! (io/file runner "resources/runner-ui.js") "new UI")
      (ps build)
      (put! dll "changed")
      (check (str/ends-with? (offer) "/desktop-0.3.2-windows-x64.zip") "Expected full fallback")
      (put! dll "")
      (check (str/ends-with? (offer) (str "/" delta)) "Expected delta")
      (put! data "good")
      ;; Once startup is allowed, the new process may have written user data.
      ;; Detect a failed relaunch without silently going back to the old code.
      (put! (file "data/fail-start") "")
      (handoff! (stage! (file "data/desktop-updates/0.3.2") (io/file root "out" delta))
                "Desktop exited before startup: 12")
      (unchanged! "good")
      (check (= "0.3.2" (channel-version)) "Startup failure reverted the accepted version")
      (check (and (= "new UI" (slurp (io/file install "resources/runner-ui.js"))) (.exists dll)) "Delta incomplete")
      (let [worker (file "out/intelligence-0.3.2-windows-x64.zip") valid (Files/readAllBytes (.toPath worker))]
        (io/copy (byte-array (alength valid)) worker)
        (ps (conj component "install") "Invalid worker signature")
        (check (= "worker" (slurp jar)) "Bad worker replaced valid one")
        (io/copy valid worker))
      (ps (conj component "install"))
      (check (= "new" (slurp jar)) "Worker not replaced")
      (ps (conj component "remove"))
      (check (not (.exists jar)) "Worker not removed"))))

(defn verify! []
  (disposable!
    (fn [root]
      (let [behavior (atom nil) server (channel! root behavior)]
        (try (exercise! root (str "http://127.0.0.1:" (.getPort (.getAddress server)) "/manifest.json") behavior)
             (finally (.stop server 0)))))))
