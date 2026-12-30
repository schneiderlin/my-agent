(ns windows-runner
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.storage :as storage]
            [clojure.string :as str]))

(def win "projects/my-agent-runner-windows")
(def version-file "components/my-agent-runner/src/my_agent_runner/version.clj")
(def ^:dynamic *trusted-zip-sha* nil)

(defn version []
  (or (second (re-find #"\(def version \"(\d+\.\d+\.\d+)\"\)" (slurp version-file)))
      (throw (ex-info "Missing Runner version" {}))))

(defrule runner []
  (input :toolchain)
  (rt/file (fs/path (input :jdk) "release"))
  (doseq [tool ["jolt" "clj-kondo" "node"]] (rt/file (fs/which tool)))
  (doseq [root ["components/my-agent-runner" "components/my-agent-runner-state"
                "components/my-agent-runner-ui" "components/agent-runner-wire"
                "components/re-frame-component" "components/re-frame-i18n" "projects/code-intelligence"]]
    (rt/file (fs/path root "deps.edn"))
    (rt/directory (fs/path root "src")))
  (doseq [dir ["components/my-agent-runner/test" "projects/code-intelligence/java" "third_party"
               (fs/path win "native") (fs/path win ".runtime/offline/openssl") (fs/path win ".runtime/offline/ripgrep")]]
    (rt/directory dir))
  (doseq [file ["LICENSE" "THIRD_PARTY_NOTICES.md" "projects/code-intelligence/package.clj"
                "components/flow-transport/epl-v10.html" "components/flow-transport/src/com/zihao/flow_transport/wire_edn.cljs"
                "components/re-frame-component/LICENSE" "components/re-frame-playbook/LICENSE"
                "components/my-agent-runner-ui/resources/public/my-agent-runner-ui/styles.css"
                "projects/my-agent-runner-macos/assets/AppIcon.png"]]
    (rt/file file))
  (doseq [file ["deps.edn" "shadow-cljs.edn" "package.json" "package-lock.json" "apply-update.ps1" "install-client.ps1"]]
    (rt/file (fs/path win file)))
  (when-not *trusted-zip-sha*
    (process/shell {:dir win} "powershell.exe" "-NoProfile" "-ExecutionPolicy" "Bypass" "-File"
                   "build-package.ps1" "-OpenSslDirectory" (str (fs/absolutize (fs/path win ".runtime/offline/openssl")))))
  (when-not (= (version) (str/trim (slurp (fs/file win ".runtime/runner-app-version.txt"))))
    (throw (ex-info "Runner version mismatch" {})))
  (fs/with-temp-dir [tmp {:prefix "runner-"}]
    (let [zip (fs/path win "dist/my-agent-runner-windows-x64.zip")
          archive (if *trusted-zip-sha* (fs/copy zip (fs/path tmp "seed.zip")) zip)]
      ;; Only the explicit runner command can adopt a just-built ZIP. Never
      ;; accept an ambient dist tree, or leave an override in the environment.
      (when (and *trusted-zip-sha*
                 (not= (str "sha256:" (str/lower-case *trusted-zip-sha*))
                       (:digest (storage/register-file! rt/*storage* archive))))
        (throw (ex-info "Unexpected Runner ZIP" {})))
      (process/shell "tar.exe" "-xf" (str archive) "-C" (str tmp) "--exclude" "*/intelligence/*" "--exclude" "*/my-agent-kernel.exe")
      (update (rt/import-directory! (fs/path tmp "My Agent Runner")) :entries dissoc "README.md"))))
