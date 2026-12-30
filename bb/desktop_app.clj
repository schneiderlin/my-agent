(ns desktop-app
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn
                                babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.profile :as profile]
            [carte.rule :refer [defrule input parallel]]
            [carte.runtime :as rt]
            [carte.scheduler :as scheduler]
            [carte.tree :as tree]
            [clojure.string :as str]
            [server-assets :as assets]
            [server-build :as server]
            [server-cljs :as cljs]
            [server-libs :as libs]))

(def mac "projects/my-agent-runner-macos")
(def bundle "My Agent Runner.app")
(def ui "my-agent-runner-desktop")

(defn- stdout [& args]
  (str/trim (:out (apply process/shell {:out :string} args))))

(defrule intelligence []
  (let [root "projects/code-intelligence" kondo (input :kondo)
        cli (input :clojure) modules (input :server-modules)]
    (rt/file kondo)
    (rt/file (fs/path (input :jdk) "release"))
    (doseq [jar (input :worker-jars)] (rt/file jar))
    (fs/with-temp-dir [tmp {}]
      (let [dest (fs/path tmp "intelligence") copy (fs/path tmp "copy")]
        (doseq [p ["deps.edn" "package.clj"]]
          (rt/materialize! (rt/file (fs/path root p)) (fs/path tmp p)))
        (doseq [p ["src" "java"]]
          (rt/materialize! (rt/directory (fs/path root p)) (fs/path tmp p)))
        (fs/create-dir (fs/path tmp "classes"))
        (process/shell {:dir tmp} cli "-Srepro" "-M" "package.clj" (str dest) kondo modules)
        ;; jlink shares legal notices through relative links. Keep a self-contained tree.
        (process/shell "cp" "-RL" (str dest) (str copy))
        (rt/import-directory! copy)))))

(defrule host []
  (input :apple-tools)
  (let [openssl (input :openssl)]
    (doseq [p ["lib/libssl.3.dylib" "lib/libcrypto.3.dylib" "LICENSE.txt"]]
      (rt/file (fs/path openssl p)))
    (doseq [p ["native/launcher.c" "native/desktop_shell.m" "native/music_player.m"
               "native/html_snapshot.m" "native/html_snapshot_internal.h" "assets/AppIcon.png"]]
      (rt/file (fs/path mac p)))
    (rt/file "components/my-agent-runner/src/my_agent_runner/version.clj")
    (rt/file "components/my-agent-runner-ui/resources/public/my-agent-runner-ui/styles.css")
    (fs/with-temp-dir [tmp {}]
      (process/shell {:extra-env {"OPENSSL_PREFIX" openssl}}
                     "bash" (str mac "/build-app.sh") "--carte-host" (str tmp))
      (rt/import-directory! (fs/path tmp "host-build/host/Contents")))))

(defrule jolt [target]
  (let [kernel? (= target :kernel) compiler (input :jolt)]
    (rt/file compiler)
    (input :apple-tools)
    (fs/with-temp-dir [tmp {}]
      (let [runner "components/my-agent-runner" out (fs/path tmp "binary")
            project (fs/create-dirs (fs/path tmp mac))]
        (doseq [component [runner "components/my-agent-runner-state" "components/agent-runner-wire"]]
          (let [dir (fs/create-dirs (fs/path tmp component))]
            (rt/materialize! (rt/file (fs/path component "deps.edn")) (fs/path dir "deps.edn"))
            (rt/materialize! (rt/directory (fs/path component "src")) (fs/path dir "src"))))
        (if kernel?
          (process/shell {:dir (fs/path tmp runner)} compiler "build" "--dev" "--signable"
                         "-m" "my-agent-runner.kernel.main" "-o" (str out))
          (do (rt/materialize! (rt/file (fs/path mac "deps.edn")) (fs/path project "deps.edn"))
              (fs/create-dir (fs/path project ".runtime"))
              (rt/materialize! (get-in (host) [:entries "Frameworks"]) (fs/path project ".runtime/native"))
              (process/shell {:dir project} compiler "build" "--signable"
                             "-m" "my-agent-runner.desktop" "-o" (str out))))
        (rt/import-file! out)))))

(defrule updater []
  (input :apple-tools)
  (let [source (str mac "/native/desktop_update.swift")]
    (rt/file source)
    (fs/with-temp-dir [tmp {}]
      (let [out (fs/path tmp "desktop-update")]
        (process/shell "swiftc" "-target" "arm64-apple-macos13" "-O" source "-o" (str out))
        (rt/import-file! out)))))

(defrule resources []
  (let [worker (intelligence) js (cljs/release ui)]
    (doseq [p ["LICENSE" "THIRD_PARTY_NOTICES.md" "package-lock.json" "node_modules/.package-lock.json"
               "components/flow-transport/epl-v10.html" "components/flow-transport/src/com/zihao/flow_transport/wire_edn.cljs"
               "components/re-frame-component/LICENSE" "components/re-frame-playbook/LICENSE"]]
      (rt/file p))
    (rt/directory "third_party")
    (fs/with-temp-dir [tmp {}]
      (let [main (fs/path tmp "runner-ui.js") licenses (fs/path tmp "licenses")]
        (fs/create-dir (fs/path tmp "intelligence"))
        (rt/materialize! (get-in worker [:entries "lib"]) (fs/path tmp "intelligence/lib"))
        (rt/materialize! (get-in js [:entries "main.js"]) main)
        (process/shell "python3" "scripts/package-notices.py" (str licenses) (str main))
        (tree/directory {"runner-ui.js" (rt/import-file! main)
                         "licenses" (rt/import-directory! licenses)})))))

(defrule app []
  (let [[base core kernel worker update-bin {:keys [entries]}]
        (parallel (host) (jolt :core) (jolt :kernel) (intelligence) (updater) (server/desktop))
        binaries (tree/directory {"my-agent-runner-core" core "my-agent-kernel" kernel
                                  "desktop-update" update-bin})
        ;; Run the Runner UI release after the server releases: Shadow shares a manifest cache.
        assets (tree/merge (resources) (tree/directory {"intelligence" worker "server" (entries "server")}))
        contents (tree/merge base (tree/directory
                                   {"MacOS" binaries
                                    "Frameworks" (tree/directory (select-keys entries ["libbridge_java.dylib"]))
                                    "Resources" assets}))]
    (doseq [p ["core.plist" "java.plist"]] (rt/file (fs/path mac "native" p)))
    (fs/with-temp-dir [tmp {}]
      (let [dest (fs/path tmp bundle) plist (str (fs/path dest "Contents/Info.plist"))
            read-key #(stdout "plutil" "-extract" % "raw" "-o" "-" plist)]
        (rt/materialize! (tree/directory {"Contents" contents}) dest)
        (process/shell "bash" (str mac "/seal-desktop.sh") (str dest)
                       (read-key "CFBundleVersion") (read-key "CFBundleIdentifier") "--carte")
        (tree/directory {bundle (rt/import-directory! dest)})))))

(defn -main [& args]
  (let [jobs (cond (empty? args) 4
                   (and (= 2 (count args)) (= "--jobs" (first args))) (parse-long (second args)))
        _ (when-not (pos-int? jobs) (throw (ex-info "Usage: bb desktop:app [--jobs N]" {:args args})))
        schedule (if (= jobs 1) scheduler/suspending (scheduler/parallel-suspending {:jobs jobs}))
        start (System/nanoTime) work ".runtime/carte" out (fs/path work "out/app")
        phases (volatile! {})
        shadow (profile/timed phases :shadow-cp (cljs/inputs work))
        cli (or (some-> (fs/which "clojure") str) (stdout "mise which clojure"))
        cp (profile/timed phases :worker-cp
             (:out (process/shell {:dir "projects/code-intelligence" :out :string} cli "-Srepro" "-Spath" "-M")))
        inputs {:clojure cli :worker-jars (filterv #(str/ends-with? % ".jar") (str/split (str/trim cp) #":"))
                :server-modules "jdk.crypto.ec,jdk.management,java.instrument,java.sql.rowset,java.management.rmi,jdk.charsets"
                :jolt (str (fs/which "jolt")) :kondo (str (fs/which "clj-kondo"))
                :openssl (profile/timed phases :openssl (or (System/getenv "OPENSSL_PREFIX") (stdout "brew --prefix openssl@3")))
                :apple-tools (profile/timed phases :apple-tools
                               [(stdout "xcrun --show-sdk-path") (stdout "clang --version") (stdout "swiftc --version")])}
        src "bb/desktop_app.clj"
        paths (profile/timed phases :server-cp (libs/classpath))
        project (-> (server/project work paths)
                    (update :inputs merge shadow (profile/timed phases :article-cp (assets/inputs (:shadow-cli shadow))) inputs)
                    (update :rules merge {host [src (str mac "/build-app.sh")] intelligence [src]
                                          jolt [src] updater [src] resources [src "scripts/package-notices.py"]
                                          app [src (str mac "/seal-desktop.sh")]}))
        {:keys [stats value profile storage]} (rt/build! project (app) {:output out :scheduler schedule})
        total (- (System/nanoTime) start)
        times (merge @phases (:phases-ns profile))
        times (assoc times :other (- total (reduce + (vals times))))
        report (assoc profile :phases-ns times :total-ns total :storage storage :jobs jobs)
        path (fs/file work "desktop-profile.edn")]
    (spit path (pr-str report))
    (binding [*out* *err*] (profile/print-summary report))
    (prn {:output (str (fs/path out bundle)) :bytes (tree/size value) :jobs jobs
          :total-ms (/ total 1e6) :cargo-ms (server/cargo-ms stats) :profile (str path)
          :steps (into {} (for [k [(app) (server/desktop) (host) (jolt :core) (jolt :kernel)
                                   (updater) (intelligence) (resources) (cljs/release ui)]]
                            [(vec (rest k)) (get stats k)]))})))
