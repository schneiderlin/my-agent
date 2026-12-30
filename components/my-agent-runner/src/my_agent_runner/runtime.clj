(ns my-agent-runner.runtime
  "Process-owned native execution. A socket can observe work, never own it."
  (:require [babashka.fs :as fs]
            [my-agent-runner.delivery :as delivery]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.external-agent :as external-agent]
            [my-agent-runner.local-context :as context]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.logging :as log]
            [my-agent-runner.memory :as memory]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.plugins :as plugins]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.protocol :as protocol]
            [my-agent-runner.resources :as resources]
            [my-agent-runner.sandbox :as sandbox]
            [my-agent-runner.shell :as shell]
            [my-agent-runner.thread-workdir :as thread-workdir]
            [my-agent-runner.tools :as tools]
            [my-agent-runner.tools.execution :as tool-execution]
            [com.zihao.agent-runner-wire.execution.core :as execution]
            [com.zihao.agent-runner-wire.result :as result]))

(defn start!
  [{:keys [data-dir directories-path plugin-dir server runner-id device-name interval-ms process-lock process-config on-worktree-changed]
    :or {interval-ms 1000}}]
  (log/log! :runner-starting)
  (let [lock (or process-lock (locks/acquire! (locks/runner-lock-path) false))]
    (try
      (when-not (and (string? runner-id) (seq runner-id))
        (throw (ex-info "A Server-assigned Runner ID is required" {})))
      (try (fs/create-dirs data-dir)
           (catch Throwable error
             (throw (ex-info "Runner runtime data could not be prepared"
                             {:code :runtime-data :startup-stage :prepare-runtime-data} error))))
      (let [ledger-path (records/ledger-path data-dir runner-id)
            store (try (records/open ledger-path runner-id)
                       (catch Throwable error
                         (throw (ex-info "Runner execution ledger could not be opened"
                                         {:code :execution-storage :startup-stage :open-execution-ledger} error))))]
        (try
          (records/fail-incomplete! store
            (result/failure :execution_interrupted
              "Runner stopped before storing a result; side effects are unknown. Not rerun."))
          (let [rt {:store store :processes (processes/registry (or process-config {})) :lock lock
                    :device-name device-name :runner-id runner-id :server server
                    :sandbox-root (sandbox/configured-root ledger-path)
                    :memory-store (memory/open data-dir)
                    :plugin-dir (or plugin-dir (fs/path (fs/real-path data-dir) "plugins"))
                    :on-worktree-changed on-worktree-changed
                    :thread-workdirs (thread-workdir/open (str ledger-path ".worktrees.edn"))
                    :directories (directories/open-config (or directories-path (str (fs/path data-dir "directories.edn"))))
                    :transport (atom nil) :external-agents (atom {}) :mcp-bridge (atom nil) :gate (Object.)
                    :state (atom {:accepting? true :workers {}})}
                started (assoc rt :delivery (delivery/start! store (:directories rt) (:transport rt) interval-ms))]
            (log/log! :runner-started)
            started)
          (catch Throwable error (records/close! store) (throw error))))
      (catch Throwable error (locks/release! lock) (throw error)))))

(defn set-transport! [rt transport] (reset! (:transport rt) transport) nil)

(defn- execute! [{:keys [gate state] :as rt} request]
  (let [{:keys [workdir tool thread-id turn-id unified-execution?] :as request} (protocol/request request)
        kind (:kind tool)]
    (try
      (let [workdir (if (or (#{:switch-worktree :unsupported :read-memory :edit-memory} kind) (tool-execution/tool-kind? kind))
                      workdir
                      (thread-workdir/resolve-directory (:thread-workdirs rt) thread-id workdir))
            scope {:thread-id thread-id :turn-id turn-id :workdir workdir}
            launched (locking gate
                       (cond
                         (not (:accepting? @state)) {:result (tools/cancelled)}
                         (= :unsupported kind) {:result (result/failure :unsupported_tool
                                                          "This Runner does not support this tool and may need an upgrade.")}
                         (#{:bash :runner-plugin} kind)
                         {:execution (tool-execution/start! (:processes rt) scope
                                       (if (= :bash kind)
                                         (assoc (select-keys tool [:command :env]) :dir (:workdir tool))
                                         (plugins/launch-request (:plugin-dir rt) tool)))}
                         :else {:outside true}))]
        (cond
          (:execution launched) (tool-execution/await!
                                  (:processes rt) scope
                                  {:id (get-in launched [:execution :id])
                                   :unified-execution? unified-execution?
                                   :wait-ms (or (:wait-ms tool) 10000)})
          (:outside launched) (let [request (assoc request :workdir workdir)]
                                (cond
                                  (= :switch-worktree kind)
                                  (let [switched? (thread-workdir/switch! (:thread-workdirs rt) thread-id workdir (:path tool))]
                                    (when-let [notify! (:on-worktree-changed rt)] (notify!))
                                    (tools/succeeded
                                      (if switched?
                                        "Switched this thread to the requested worktree."
                                        "This thread is using its original project directory.")))
                                  (tool-execution/tool-kind? kind)
                                  (tool-execution/execute! (:processes rt) (update request :tool assoc :thread-id thread-id))

                                  :else (tools/execute! (assoc request :memory-store (:memory-store rt)))))
          :else (:result launched)))
      (catch Exception error (tools/failed (ex-message error))))))

(defn- start-worker! [{:keys [gate state]} id attrs run!]
  ;; Caller holds the process gate through registration, including on reconnect.
  (let [worker (future (try (run!)
                            (finally (locking gate (swap! state update :workers dissoc id)))))]
    (swap! state assoc-in [:workers id] (assoc attrs :future worker))))

(defn- upload! [{:keys [state store result-transport] :as rt} key id]
  (when-not (and (:upload! result-transport) (string? id) (re-matches #"[A-Za-z0-9_-]+" id))
    (throw (ex-info "Expected negotiated result upload and a valid upload_id" {:code :invalid_operation})))
  (let [worker-id [:upload key]
        active (get-in @state [:workers worker-id :upload-id])
        saved (execution/handle! {:lookup #(records/lookup-state store %)} {:op :poll :key key})]
    (cond
      active {:state (if (= active id) :uploading :busy)}
      (not= :completed (:state saved)) saved
      :else
      (do
        (start-worker! rt worker-id {:upload-id id}
          (fn []
            (try
              (when-let [result (get-in (records/lookup store key nil false) [:response :result])]
                ((:upload! result-transport) id result))
              (catch Exception error
                ;; Only the Server schedules retries. Never log HTTP bodies or credentials.
                (log/log! :result-delivery-retry {:exception-class (.getName (class error))})))))
        {:state :uploading}))))

(defn handle!
  "Serialize admission and worker launch, not tool work or HTTP transfers."
  [{:keys [gate state store result-transport] :as rt} {:keys [op key request query] :as message}]
  (locking gate
    (when-not (:accepting? @state) (throw (ex-info "Runner is shutting down" {:code :execution_stopped})))
    (if (= :upload op)
      (upload! rt key (:upload_id query))
      ;; A duplicate can recover its receipt even after workspace cleanup. Only
      ;; resolve the local path for a new admission, never as part of its key.
      (let [bound (delay (if (contains? request :sandbox) (sandbox/bind-request rt request) request))]
        (execution/handle!
          {:lookup (if (= :ack op)
                     #(records/lookup-state store %)
                     #(records/lookup store % (:inline-limit result-transport) (= :execute op)))
           :accept! (fn [id original]
                      (protocol/request @bound)
                      (records/accept! store id original))
           :deliver! #(records/acknowledge! store %)
           :start! (fn [id original]
                     (start-worker! rt id (when (:sandbox original) {:sandbox-thread (:session-id original)})
                       (fn []
                         (let [value (try (result/validate! (execute! rt @bound))
                                          (catch Exception error (result/failure :invalid_tool_result (ex-message error))))]
                           (records/store-result! store id value)))))}
          message)))))

(defn pending-results [rt] (records/pending-results (:store rt)))

(defn local-context [{:keys [plugin-dir]} {:keys [workdir]}]
  (cond-> (assoc (resources/catalog workdir (platform/home-dir) plugin-dir)
                 :agents-md (context/agents-md workdir))
    platform/windows? (assoc :shell-instructions
                        (try (shell/windows-instructions (shell/windows-shell (System/getenv "MY_AGENT_RUNNER_SHELL")))
                             (catch Exception error (str "Runner OS: Windows. Shell unavailable: " (ex-message error)))))))

(defn quiesce-if-idle! [{:keys [gate state processes]}]
  (locking gate
    (when (and (empty? (:workers @state)) (processes/idle? processes))
      (swap! state assoc :accepting? false) true)))

(defn quiesce-for-account-change! [{:keys [gate state processes] :as rt}]
  (locking gate
    (when (and (empty? (:workers @state)) (processes/idle? processes) (empty? (pending-results rt)))
      (swap! state assoc :accepting? false) true)))

(defn begin-update! [{:keys [gate state external-agents] :as rt} launch!]
  ;; Keep admission closed between the idle check and process handoff.
  (locking gate
    (locking external-agents
      (when-not (and (:accepting? @state) (not-any? :process (vals @external-agents))
                     (quiesce-for-account-change! rt))
        (throw (ex-info "Runner is working" {:code :busy})))
      (try (launch!)
           (catch Throwable error
             (swap! state assoc :accepting? true)
             (throw error))))))

(defn stop! [{:keys [gate state] :as rt}]
  (log/log! :runner-stopping)
  (locking gate (swap! state assoc :accepting? false))
  (external-agent/stop! (:external-agents rt) (:mcp-bridge rt))
  (processes/shutdown! (:processes rt))
  (doseq [worker (vals (:workers @state))] @(:future worker))
  (delivery/stop! (:delivery rt))
  (locking gate
    (when-not (:closed? @state)
      (records/close! (:store rt)) (locks/release! (:lock rt))
      (swap! state assoc :closed? true)))
  nil)
