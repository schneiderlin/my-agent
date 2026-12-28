(ns my-agent-runner.update-install
  "Hand a verified payload to a detached helper that replaces the installed
   application after this process has exited.

   A Runner cannot replace itself. On Windows the executable and its DLLs are
   locked while they run; on macOS a process that swapped its own bundle would
   keep executing the old code from memory while the disk holds a new bundle.
   So the only work done in-process is writing the helper, starting it detached,
   and quitting: the helper waits for this process to disappear, swaps the
   application, and opens it again. Mac also clears quarantine and updates
   LaunchServices. A failed swap puts the previous application back.

   Nothing here is a background service: the helper is one file in the updates
   directory, run once per install."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [jolt.process :as process]
            [my-agent-runner.kernel-socket :as kernel-socket]
            [my-agent-runner.logging :as log]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.update-download :as update-download]
            [my-agent-runner.windows :as windows]))

(def script-name "apply-update.sh")

(def log-name "install.log")

(def previous-name ".MyAgentRunner.previous.app")

(def script
  "Replace the installed application once the running process is gone.

   Arguments: RUNNER_PID, INSTALLED_APP, PAYLOAD. The previous bundle is kept
   until the replacement is in place, so a failed move can be undone instead of
   leaving the user without an application."
  (str "#!/bin/sh\n"
       "set -eu\n"
       "pid=\"$1\"; app=\"$2\"; payload=\"$3\"\n"
       "dir=$(CDPATH= cd -- \"$(dirname -- \"$0\")\" && pwd)\n"
       "exec >>\"$dir/" log-name "\" 2>&1\n"
       "echo \"[update] waiting for pid $pid to exit\"\n"
       "i=0\n"
       "while kill -0 \"$pid\" 2>/dev/null; do\n"
       "  i=$((i+1))\n"
       "  [ \"$i\" -gt 900 ] && { echo '[update] runner did not exit'; exit 1; }\n"
       "  sleep 0.2\n"
       "done\n"
       "stage=\"$dir/stage\"\n"
       "rm -rf \"$stage\"\n"
       "mkdir -p \"$stage\"\n"
       "echo '[update] unpacking'\n"
       "ditto -x -k \"$payload\" \"$stage\" || { echo '[update] unpack failed'; exit 1; }\n"
       "new=\"$stage/$(ls \"$stage\" | head -n 1)\"\n"
       "[ -d \"$new\" ] || { echo '[update] payload is not an application'; exit 1; }\n"
       "parent=$(dirname \"$app\")\n"
       "previous=\"$parent/" previous-name "\"\n"
       "rm -rf \"$previous\"\n"
       "echo '[update] swapping'\n"
       "mv \"$app\" \"$previous\" || { echo '[update] cannot move the installed app'; exit 1; }\n"
       "if ! mv \"$new\" \"$app\"; then\n"
       "  echo '[update] move failed; restoring'\n"
       "  mv \"$previous\" \"$app\"\n"
       "  exit 1\n"
       "fi\n"
       "xattr -cr \"$app\" 2>/dev/null || true\n"
       "'/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister' -f \"$app\" 2>/dev/null || true\n"
       "if ! open -a \"$app\"; then\n"
       "  echo '[update] cannot open the new app; restoring'\n"
       "  rm -rf \"$app\"\n"
       "  mv \"$previous\" \"$app\"\n"
       "  open -a \"$app\" || true\n"
       "  exit 1\n"
       "fi\n"
       "rm -rf \"$previous\" \"$stage\"\n"
       "rm -f \"$payload\" \"$dir/meta.edn\"\n"
       "echo '[update] done'\n"))

(defn- windows-installation [data-dir]
  (when-let [local (System/getenv "LOCALAPPDATA")]
    (let [exe (fs/path (kernel-socket/executable-path))
          expected (fs/path local "Programs" "My Agent Runner" "my-agent-runner.exe")
          dir (fs/parent expected)]
      (when (and (= exe expected)
                 (= exe (fs/real-path exe))
                 (not (.startsWith (fs/real-path data-dir) dir))
                 (every? #(fs/regular-file? (fs/path dir "resources" %))
                         ["apply-update.ps1" "install-client.ps1"]))
        dir))))

(defn installable
  "Whether `app-path` is the kind of installation an update may replace: a
   bundle inside an Applications directory, not a build output."
  [{:keys [app-path]}]
  (and (string? app-path)
       (str/ends-with? app-path ".app")
       (fs/directory? app-path)
       (let [parent (str (fs/parent app-path))]
         (or (str/ends-with? parent "/Applications")
             (str/ends-with? parent "/Applications/")))))

(defn- write-script!
  [data-dir version]
  (let [path (fs/path (update-download/version-dir data-dir version) script-name)]
    (spit (str path) script)
    (fs/set-posix-file-permissions path "rwx------")
    path))

(defn- detached-argv
  "The helper must outlive this process and must not be one of the runtime's
   managed process groups, so it is started with its own session."
  [script-path runner-pid app-path payload]
  (let [sh (str (or (fs/which "sh") "/bin/sh"))
        base [sh (str script-path) (str runner-pid) app-path payload]]
    (cond
      (fs/which "setsid") (into [(str (fs/which "setsid"))] base)
      (fs/which "python3") (into [(str (fs/which "python3")) "-c"
                                  (str "import os,sys; os.setsid(); "
                                       "os.execvp(sys.argv[1], sys.argv[1:])")]
                                 base)
      :else nil)))

(defn- start-windows-helper! [installation payload files]
  (let [dir (fs/parent payload)
        resources (fs/path installation "resources")
        powershell (fs/path (System/getenv "SystemRoot") "System32"
                            "WindowsPowerShell" "v1.0" "powershell.exe")]
    ;; Run outside the directory that the helper will move.
    (doseq [name files]
      (fs/copy (fs/path resources name) (fs/path dir name) {:replace-existing true}))
    (windows/start-update-helper! (str powershell) (str (fs/path dir (first files)))
                                  (str installation) (str payload) (str dir))))

(defn start-desktop-helper! [payload runner-lock]
  (let [exe (fs/path (kernel-socket/executable-path))
        bin (fs/parent exe)
        installation (if platform/windows? bin (fs/parent (fs/parent bin)))]
    (when-not (and (= exe (fs/real-path exe))
                   (if platform/windows? (= "my-agent-runner.exe" (fs/file-name exe))
                       (and (= "my-agent-runner-core" (fs/file-name exe))
                            (installable {:app-path (str installation)}) (fs/writable? (fs/parent installation))))
                   (not (.startsWith (fs/real-path payload) installation)))
      (throw (ex-info "Unmanaged Desktop installation" {:code :unmanaged-install})))
    (if platform/windows?
      (start-windows-helper! installation payload ["desktop-update.ps1" "desktop-channel.json"])
      (process/process [(str (fs/path bin "desktop-update")) "install"
                        (str (.pid (java.lang.ProcessHandle/current))) (str payload) runner-lock]
                       {:dir (str (fs/parent payload)) :in "" :out :inherit :err :inherit}))))

(defn install!
  "Verify the payload again and start the swap. Returns `{:status :installing}`
   when the helper is running — the caller then quits — or an error the UI
   renders. The second verification is deliberate: the file has been sitting on
   disk since the download finished."
  [{:keys [data-dir version app-path] :as options}]
  (try
    (let [payload (fs/normalize (fs/absolutize (update-download/payload-path data-dir version)))
          meta-path (update-download/meta-path data-dir version)
          meta (when (fs/exists? meta-path) (read-string (slurp (str meta-path))))
          installation (when (and platform/windows? meta) (windows-installation data-dir))]
      (cond
        (nil? meta) {:status :error :code :missing}
        (not (if platform/windows? installation (installable options)))
        {:status :error :code :unmanaged-install}
        :else
        (let [verification (update-download/verify {:path payload
                                                    :size (:size meta)
                                                    :sha256 (:sha256 meta)})]
          (cond
            (not (:ok? verification)) {:status :error :code (:code verification)}
            (if platform/windows?
              (do (start-windows-helper! installation payload ["apply-update.ps1" "install-client.ps1"]) true)
              (when-let [argv (detached-argv (write-script! data-dir version)
                                             (.pid (java.lang.ProcessHandle/current))
                                             app-path (str payload))]
                (process/process argv {})
                true))
            (do (log/log! :update-install-started) {:status :installing :version version})
            :else {:status :error :code :unsupported-platform}))))
    (catch Exception error
      (log/log! :update-install-failed {:code (:code (ex-data error))})
      {:status :error :code :launch})))
