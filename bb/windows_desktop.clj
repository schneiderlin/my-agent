(ns windows-desktop
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [clojure.string :as str]
            [server-assets :as assets]
            [server-build :as server]
            [server-cljs :as cljs]
            [server-libs :as libs]
            [windows-native :as native]
            [windows-runner :as host :refer [win]]))

(def work ".runtime/carte-windows")
(def channel "https://my-agent.chat/runner-releases/desktop/manifest.json")
(def public-key (fs/path (fs/home) ".my-agent-release/public.xml"))

(defrule public []
  (tree/merge (tree/merge (assets/static-files) (assets/articles))
              (tree/directory {"js" (tree/directory {"my-agent-web-rf2" (cljs/release "my-agent-web-rf2")})
                               "articles-assets" (tree/directory {"main.js" (get-in (cljs/release "my-agent-articles") [:entries "main.js"])})})))

(defrule payload []
  (let [server (tree/merge (native/image) (assets/assets))
        inventory (get-in (libs/libraries) [:entries "jvm-libraries.txt"])]
    (tree/directory {"server" (assoc-in server [:entries "jvm-libraries.txt"] inventory)
                     "runner" (assoc-in (host/runner) [:entries "README.md"] (rt/file (fs/path win "README.md")))})))

(defn setup-name [version] (str "MyAgentDesktop-Setup-" version "-windows-x64.exe"))

(defrule setup [version]
  (let [{:strs [server runner]} (:entries (payload))
        name (setup-name version)]
    (rt/file public-key)
    (rt/file (fs/which "iscc"))
    ;; Give the unmodified offline installer its normal layout, never a mix of
    ;; old dist files and new CAS objects. No release or signing script runs.
    (fs/with-temp-dir [tmp {:prefix "ma-"}]
      (doseq [rel ["installer.iss" "build-offline-installer.ps1" "desktop-package.ps1" "desktop-update.ps1"
                   "install-client.ps1" "notification-identity.ps1" "assert-not-running.ps1" "uninstall-client.ps1"
                   ".runtime/offline/MicrosoftEdgeWebView2RuntimeInstallerX64.exe"
                   ".runtime/shell-build/_deps/webview2_sdk-src/LICENSE.txt"]]
        (let [dest (fs/path tmp rel)]
          (fs/create-dirs (fs/parent dest))
          (rt/materialize! (rt/file (fs/path win rel)) dest)))
      (spit (fs/file tmp ".runtime/runner-app-version.txt") version)
      (fs/create-dirs (fs/path tmp ".runtime/desktop-build"))
      (fs/create-dirs (fs/path tmp "dist"))
      (rt/materialize! server (fs/path tmp ".runtime/desktop-build/server"))
      (rt/materialize! runner (fs/path tmp "dist/My Agent Runner"))
      (process/shell {:dir tmp :out :string} "powershell.exe" "-NoProfile" "-ExecutionPolicy" "Bypass"
                     "-File" "build-offline-installer.ps1" "-Desktop" "-SkipDependencies"
                     "-DesktopSource" channel "-DesktopPublicKey" (str public-key))
      (tree/directory {name (rt/import-file! (fs/path tmp "dist" name))}))))

(defn build! [project target output]
  (let [{:keys [stats profile storage]} (rt/build! project target {:output output})]
    (prn {:target target :store-bytes (fs/size (fs/path work "store.edn"))
          :phases-ms (update-vals (:phases-ns profile) #(/ % 1e6))
          :writes (:writes profile) :storage storage
          :cargo (get-in stats [[:carte.rule/call :server-baml/cargo] :subbuild :metrics])
          :steps (into {} (for [[k v] stats :when (and (vector? k) (= :carte.rule/call (first k))
                                                        (not (#{:server-cljs/source-index :server-libs/component-jar} (second k))))]
                            [(vec (rest k)) (:reason v)]))})))

(defn -main [& [target seed & more]]
  (when (or more (and seed (not= target "runner")))
    (throw (ex-info "Use windows [setup|payload|native|public|runner [trusted-zip-sha256]]" {})))
  (let [target (or target "setup")
        shadow (cljs/inputs work)
        version (host/version)
        output (fs/path win "dist/carte" version)
        project (-> (server/project work (libs/classpath))
                    (update :inputs merge shadow (assets/inputs (:shadow-cli shadow)))
                    (update :inputs merge {:graal (System/getenv "GRAALVM_HOME")
                                           :toolchain (mapv #(System/getenv %) ["VCToolsVersion" "WindowsSDKVersion" "VSCMD_ARG_TGT_ARCH"])
                                           :cargo-target (str (fs/path (System/getenv "SYNAPSE_BAML_FORK_ROOT") "baml_language/target"))
                                           :smoke-public (str (fs/path work "public"))})
                    (update :rules merge {native/image ["bb/windows_native.clj"]
                                          host/runner ["bb/windows_runner.clj" (str win "/build-package.ps1") "scripts/package-notices.py"]
                                          public ["bb/windows_desktop.clj"] payload ["bb/windows_desktop.clj"]
                                          setup ["bb/windows_desktop.clj"]}))]
    (when (#{"public" "native" "payload" "setup"} target)
      (build! project (public) (fs/path work "public")))
    (case target
      "public" nil
      "runner" (binding [host/*trusted-zip-sha* seed] (build! project (host/runner) nil))
      "native" (build! project (native/image) nil)
      "payload" (build! project (payload) nil)
      "setup" (do (build! project (setup version) output)
                  (let [exe (str (fs/absolutize (fs/path output (setup-name version))))
                        cp (str/trim (:out (process/shell {:out :string} "clojure" "-Spath" "-M:windows-test")))]
                    (process/shell "java" "-cp" cp "clojure.main" "-m" "windows.installer"
                                   exe version channel (str public-key) (str (fs/which "python")))
                    (println "Verified" exe))))))
