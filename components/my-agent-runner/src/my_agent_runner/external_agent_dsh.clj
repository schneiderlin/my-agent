(ns my-agent-runner.external-agent-dsh
  "DeepSeek Harness (DSH) external agent driver."
  (:require [babashka.process :as process]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [jolt.http-client :as http]
            [my-agent-runner.execution-records :as records]))

(defn- launch-argv [env]
  (let [argv (some-> (System/getenv env) json/read-str)]
    (when-not (and (vector? argv) (seq argv) (every? string? argv))
      (throw (ex-info "Runner has no DSH bridge command" {:code :agent_not_configured})))
    argv))

(def ^:private default-permission-mode "danger-full-access")

;; One permission preset names both knobs in DSH's base composition:
;; `DSH_PERMISSION_MODE` feeds `sandbox-policy.mode` and selects the approval
;; policy (`danger-full-access` => `never`, anything else => `ask`), and the
;; permissions service derives its new-session default from that pair. The web
;; profile has no `--permission-mode` flag, so the environment is the only lever
;; that reaches preset Threads. `never` is what keeps an unattended Thread from
;; waiting forever on an approval prompt no client can answer.
(defn- permission-mode []
  (let [mode (System/getenv "MY_AGENT_DSH_PERMISSION_MODE")]
    (cond
      (nil? mode) default-permission-mode
      (str/blank? mode) (throw (ex-info "MY_AGENT_DSH_PERMISSION_MODE must name a DSH permission preset"
                                        {:code :agent_not_configured}))
      :else (str/trim mode))))

(defn presets! [workdir]
  (let [child (process/process (launch-argv "MY_AGENT_DSH_PRESET_ARGV")
                               {:dir workdir :in "" :err :inherit
                                :extra-env {"MY_AGENT_DSH_COMMAND" "list"}})
        output (future
                 (with-open [reader (io/reader (:out child) :encoding "UTF-8")]
                   (reduce (fn [result line]
                             (let [item (try (json/read-str line :key-fn keyword) (catch Exception _ nil))]
                               (if (= "preset.list" (:kind item)) (:presets item) result)))
                           nil (line-seq reader))))]
    (try
      (let [presets (deref output 10000 nil)]
        (when-not presets (throw (ex-info "DSH preset listing failed" {:code :agent_presets_unavailable})))
        {:state :ok :presets presets})
      (finally (when (.isAlive (:proc child)) (process/destroy-tree child))))))

(defn capabilities! [{:keys [external-agents]} {:keys [session_id workdir preset_id]}]
  (if-not preset_id
    {:state :ok :supports_images false}
    (let [child (locking external-agents
                  (when (get-in @external-agents [session_id :process])
                    (throw (ex-info "DSH session busy" {:code :session_busy})))
                  (let [child (process/process (launch-argv "MY_AGENT_DSH_PRESET_ARGV")
                                {:dir workdir :in "" :err :inherit
                                 :extra-env {"MY_AGENT_DSH_COMMAND" "capabilities"
                                             "MY_AGENT_DSH_PRESET" preset_id
                                             "MY_AGENT_DSH_SESSION_ID" (str "session-myagent-" session_id)
                                             "DSH_PERMISSION_MODE" (permission-mode)}})]
                    (swap! external-agents assoc-in [session_id :process] child)
                    child))
          result (future
                   (with-open [reader (io/reader (:out child) :encoding "UTF-8")]
                     (some (fn [line]
                             (let [item (try (json/read-str line :key-fn keyword) (catch Exception _ nil))]
                               (when (= "thread.capabilities" (:kind item)) item)))
                           (line-seq reader))))]
      (try
        (if-let [item (deref result 10000 nil)]
          {:state :ok :supports_images (true? (:supports_images item))}
          (throw (ex-info "DSH capability query failed" {:code :agent_capabilities_unavailable})))
        (finally
          (locking external-agents
            (when (.isAlive (:proc child)) (process/destroy-tree child))
            (swap! external-agents update session_id dissoc :process)))))))

(defn- durable-item? [item]
  (contains? #{"item.final" "request.usage" "execution.ended"} (:kind item)))

(defn start! [{:keys [transport external-agents store state]} {:keys [execution_id session_id workdir message preset_id recoverable?]}]
  (let [argv (launch-argv (if preset_id "MY_AGENT_DSH_PRESET_ARGV" "MY_AGENT_DSH_ARGV"))
        prompt (:text message)
        images (:images message)
        permission (permission-mode)]
    (when-not (and (string? prompt)
                   (or (not (str/blank? prompt)) (and preset_id (seq images)))
                   (or preset_id (empty? images)))
      (throw (ex-info "Invalid external agent prompt" {:code :invalid_message})))
    (locking external-agents
      (when-not (:accepting? @state)
        (throw (ex-info "Runner is stopping" {:code :runner_disconnected})))
      (when (and recoverable? (records/external-status store session_id execution_id))
        (throw (ex-info "External execution already admitted" {:code :execution_exists})))
      (when-let [{:keys [process title-only?]} (get @external-agents session_id)]
        (when process
          (if title-only?
            (when (.isAlive (:proc process)) (process/destroy-tree process))
            (throw (ex-info "External agent already running" {:code :execution_held})))))
      (let [session (get-in @external-agents [session_id :dsh-session])
            cmd (if preset_id argv
                  (cond-> (into argv ["--json" "--permission-mode" permission])
                    session (into ["--session-id" session])
                    true (conj "-")))
            steer-token (str (random-uuid))
            env (cond-> {"MY_AGENT_DSH_STEER_TOKEN" steer-token
                         "MY_AGENT_DSH_THREAD_ID" session_id
                         "DSH_PERMISSION_MODE" permission}
                  preset_id (assoc "MY_AGENT_DSH_INPUT" "json"
                                   "MY_AGENT_DSH_COMMAND" "run"
                                   "MY_AGENT_DSH_PRESET" preset_id
                                   "MY_AGENT_DSH_SESSION_ID" (str "session-myagent-" session_id)))
            _ (when recoverable? (records/accept-external! store session_id execution_id))
            child (try (process/process cmd {:dir workdir :in (if preset_id (json/write-str message) prompt)
                                        :err :inherit :extra-env env})
                       (catch Exception error
                         (when recoverable?
                           (records/append-external! store session_id execution_id
                                                     {:kind "execution.ended" :status "failed"}))
                         (throw error)))
            report (fn [item]
                     (if (and recoverable? (durable-item? item))
                       (records/append-external! store session_id execution_id item)
                       (when-let [send! (:send-agent-report! @transport)]
                         (try (send! {:kind "agent.report" :session_id session_id
                                      :execution_id execution_id :item item})
                              (catch Exception _ nil)))))]
        (swap! external-agents assoc session_id {:driver :dsh :process child :execution-id execution_id
                                                :dsh-session session :steer-token steer-token})
        (let [worker (future
                        (let [status (try
                                       (with-open [reader (io/reader (:out child) :encoding "UTF-8")]
                                         (doseq [line (line-seq reader)]
                                           (let [item (try (json/read-str line :key-fn keyword) (catch Exception _ nil))]
                                             (cond
                                               (and (= "session" (:type item)) (string? (:sessionId item)))
                                               (swap! external-agents assoc-in [session_id :dsh-session] (:sessionId item))

                                               (and (= "steer.ready" (:kind item)) (int? (:port item)) (< 0 (:port item) 65536))
                                               (swap! external-agents assoc-in [session_id :steer-port] (:port item))

                                               (contains? #{"item.delta" "item.open" "item.final" "item.discard"
                                                            "execution.ended" "thread.title" "request.usage"} (:kind item))
                                               (locking external-agents
                                                 (let [{:keys [execution-id cancelled? title-only?]} (get @external-agents session_id)]
                                                   (when (and (= execution-id execution_id) (not cancelled?))
                                                     (case (:kind item)
                                                       "execution.ended" (when (and preset_id (not title-only?))
                                                                           (swap! external-agents assoc-in [session_id :title-only?] true)
                                                                           (report item))
                                                       "thread.title" (when title-only? (report item))
                                                       (when-not title-only? (report item))))))))))
                                       (if (zero? (:exit @child)) "completed" "failed")
                                       (catch Exception _ "failed"))]
                          (locking external-agents
                            (let [{:keys [execution-id cancelled? title-only?]} (get @external-agents session_id)]
                              (when (= execution-id execution_id)
                                (swap! external-agents update session_id select-keys [:dsh-session])
                                (when-not title-only?
                                  (report {:kind "execution.ended" :status (if cancelled? "cancelled" status)})))))))]
          (swap! external-agents assoc-in [session_id :worker] worker)))))
  {:state :ok})

(defn rename! [{:keys [external-agents]} {:keys [session_id workdir preset_id title]}]
  (when-not (and (string? preset_id) (seq preset_id)
                 (string? title) (<= (count title) 1024) (not (str/blank? title)))
    (throw (ex-info "Expected a DSH preset and a nonempty title" {:code :invalid_title})))
  (let [child (locking external-agents
                (when-let [{:keys [process title-only?]} (get @external-agents session_id)]
                  (when process
                    (when-not title-only?
                      (throw (ex-info "Wait for the reply to finish before renaming" {:code :session_busy})))
                    (when (.isAlive (:proc process)) (process/destroy-tree process))))
                (let [child (process/process (launch-argv "MY_AGENT_DSH_PRESET_ARGV")
                              {:dir workdir :in title :err :inherit
                               :extra-env {"MY_AGENT_DSH_COMMAND" "rename"
                                           "MY_AGENT_DSH_PRESET" preset_id
                                           "MY_AGENT_DSH_SESSION_ID" (str "session-myagent-" session_id)
                                           "DSH_PERMISSION_MODE" (permission-mode)}})]
                  (swap! external-agents assoc session_id {:driver :dsh :process child})
                  child))
        result (future
                 (with-open [reader (io/reader (:out child) :encoding "UTF-8")]
                   (some (fn [line]
                           (let [item (try (json/read-str line :key-fn keyword) (catch Exception _ nil))]
                             (when (= "thread.title" (:kind item)) (select-keys item [:title :revision]))))
                         (line-seq reader))))]
    (try
      (if-let [title (deref result 15000 nil)]
        (assoc title :state :ok)
        (throw (ex-info "DSH did not confirm the title" {:code :agent_rename_failed})))
      (finally
        (locking external-agents
          (when (.isAlive (:proc child)) (process/destroy-tree child))
          (swap! external-agents dissoc session_id))))))

(defn steer! [{:keys [external-agents]} {:keys [session_id execution_id text]}]
  (when (or (not (string? text)) (str/blank? text) (> (count (.getBytes text "UTF-8")) 65536))
    (throw (ex-info "Steer requires text" {:code :invalid_steer})))
  (let [{:keys [process execution-id cancelled? steer-port steer-token]} (get @external-agents session_id)]
    (when-not (and process (= execution-id execution_id) (not cancelled?) steer-port (.isAlive (:proc process)))
      (throw (ex-info "External execution cannot receive Steer" {:code :steer_unavailable})))
    (let [status (:status (http/post (str "http://127.0.0.1:" steer-port "/steer")
                                    {:body text :headers {"Authorization" (str "Bearer " steer-token)}
                                     :throw-exceptions false :follow-redirects false
                                     :conn-timeout 1000 :socket-timeout 2000}))]
      (case status
        202 {:state :ok}
        409 (throw (ex-info "External execution no longer running" {:code :steer_unavailable}))
        (throw (ex-info "DSH rejected Steer" {:code :steer_failed}))))))

(defn cancel! [{:keys [external-agents]} {:keys [session_id execution_id]}]
  (locking external-agents
    (let [{:keys [process execution-id cancelled?]} (get @external-agents session_id)]
      (when (and process (= execution-id execution_id) (not cancelled?) (.isAlive (:proc process)))
        (process/destroy-tree process)
        (swap! external-agents assoc-in [session_id :cancelled?] true))))
  {:state :ok})
