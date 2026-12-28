(ns my-agent-runner.inbound
  "Connection-scoped request queue. Execution workers belong to the process."
  (:require [my-agent-runner.external-agent :as external-agent]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.plugin-install :as plugin-install]
            [my-agent-runner.resources :as resources]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.sandbox :as sandbox])
  (:import [java.util.concurrent ArrayBlockingQueue TimeUnit]))

(defn dispatch! [rt send! {:keys [op request-id query] :as message}]
  (when-not (and (string? request-id) (seq request-id))
    (throw (ex-info "Expected v2 request_id" {:code :runner_protocol})))
  (let [response
        (try
          (case op
            (:execute :poll :ack :upload) (runtime/handle! rt message)
            :windows-native (sandbox/control! rt query)
            :agent-presets (external-agent/presets! rt query)
            :agent-capabilities (external-agent/capabilities! rt query)
            :agent-start (external-agent/start! rt query)
            :agent-start-recoverable (external-agent/start! rt (assoc query :recoverable? true))
            :agent-execution-poll (external-agent/poll! rt query)
            :agent-cancel (external-agent/cancel! rt query)
            :agent-steer (external-agent/steer! rt query)
            :agent-rename (external-agent/rename! rt query)
            :ping {:state :ok}
            :plugin-status (assoc (plugin-install/status (:plugin-dir rt)) :state :ok)
            :plugin-install {:state :ok :plugin (plugin-install/install! (:plugin-dir rt) (:server rt) query)}
            :context (let [{:keys [agents-md skills shell-instructions plugin-tools]} (runtime/local-context rt query)]
                       {:state :ok :agents_md agents-md :shell_instructions shell-instructions
                        :plugin_tools plugin-tools
                        :skills (mapv #(-> % (update :scope name) (update :source name)) skills)})
            :resources (assoc (resources/snapshot (:workdir query) (platform/home-dir)
                                                  (assoc query :plugin-dir (:plugin-dir rt))) :state :ok)
            (throw (ex-info "Unsupported Runner operation" {:code :invalid_operation})))
          (catch Exception error
            {:state :rejected :error {:code (name (or (:code (ex-data error)) :request_failed))
                                     :message (ex-message error)}}))]
    ;; A failed reply write cannot undo a persisted admission or ACK.
    (send! {:op :reply :request-id request-id :response response})))

(defn create [rt _on-error]
  {:messages (ArrayBlockingQueue. 128) :runtime rt :gate (Object.) :stopped (atom false)})

(defn start! [rt on-error] (create rt on-error))

(defn enqueue-message! [{:keys [messages gate stopped]} message]
  (locking gate
    (when (or @stopped (not (.offer messages message)))
      (throw (ex-info "Runner inbound queue unavailable" {:code :runner_disconnected})))))

(defn enqueue! [inbound message] (enqueue-message! inbound message))

(defn poll-message! [{:keys [messages]} timeout-ms]
  (.poll messages timeout-ms TimeUnit/MILLISECONDS))

(defn stop! [{:keys [gate stopped]}] (locking gate (reset! stopped true)) nil)
