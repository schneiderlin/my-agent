(ns my-agent-runner.sandbox
  "Explicit Windows host access. A workspace is a cleanup boundary, not isolation."
  (:require [babashka.fs :as fs]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.shell :as shell]
            [my-agent-runner.windows :as windows]))

(defn configured-root [ledger-path]
  (when (and platform/windows? (= "1" (System/getenv "MY_AGENT_WINDOWS_NATIVE")))
    (str ledger-path ".workspaces")))

(defn- require! [ok]
  (when-not ok (throw (ex-info "Windows Native workspace unavailable" {:code :sandbox_unavailable}))))

(defn- link? [path]
  (if platform/windows? (windows/reparse-point? path) (fs/sym-link? path)))

(defn- workspace [{:keys [sandbox-root]} thread]
  (require! (and sandbox-root (string? thread)
                 (re-matches #"[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}" thread)))
  (when (fs/exists? sandbox-root) (require! (not (link? sandbox-root))))
  (fs/path sandbox-root thread))

(defn- existing! [path]
  (require! (and (fs/directory? path) (not (link? path))))
  (str path))

(defn- remove-tree! [path]
  ;; NTFS junctions are not symbolic links. Never enumerate their targets.
  (when (and (not (link? path)) (fs/directory? path))
    (doseq [child (fs/list-dir path)] (remove-tree! child)))
  (fs/delete path))

(defn control! [{:keys [sandbox-root gate state processes] :as rt} {:keys [action thread]}]
  (require! sandbox-root)
  (when-not (= action "probe")
    (let [path (workspace rt thread)]
      (case action
        "create" (do (fs/create-dirs path) (existing! path))
        ("sleep" "resume") (existing! path)
        "destroy"
        (let [retired (fs/path sandbox-root (str thread ".deleting"))]
          (locking gate
            (require! (not-any? #(= thread (:sandbox-thread %)) (vals (:workers @state))))
            (processes/stop-work! processes {:thread-id thread})
            (when (fs/exists? path)
              (existing! path)
              (fs/move path retired)))
          (when (fs/exists? retired) (remove-tree! retired)))
        (require! false))))
  (cond-> {:state :ok :type "windows-native"}
    (and platform/windows? (= action "create"))
    (assoc :shell_instructions (shell/windows-instructions
                                 (shell/windows-shell (System/getenv "MY_AGENT_RUNNER_SHELL"))))))

(defn bind-request [rt {:keys [session-id sandbox workdir runner_plugin_id call] :as request}]
  (require! (and (= "windows-native" sandbox) (nil? workdir) (nil? runner_plugin_id)
                 (#{"read_file" "grep" "glob" "write_file" "edit_file" "apply_patch" "bash"
                    "execution_status" "execution_cancel" "view_media" "render_media"} (:name call))))
  (assoc request :workdir (existing! (workspace rt session-id))))
