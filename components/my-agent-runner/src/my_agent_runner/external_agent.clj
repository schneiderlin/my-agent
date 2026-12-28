(ns my-agent-runner.external-agent
  "Dispatcher for Runner-hosted external agent drivers (`:dsh`, `:agy`)."
  (:require [babashka.process :as process]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.external-agent-agy :as agy]
            [my-agent-runner.external-agent-dsh :as dsh]
            [my-agent-runner.mcp-bridge :as mcp-bridge]))

(defn- driver-kind [runtime]
  (case (some-> runtime name)
    "agy" :agy
    :dsh))

(defn presets!
  ([workdir] (dsh/presets! workdir))
  ([rt {:keys [workdir runtime]}]
   (case (driver-kind runtime)
     :agy (agy/presets! rt workdir)
     (dsh/presets! workdir))))

(defn capabilities! [rt {:keys [runtime] :as query}]
  (case (driver-kind runtime)
    :agy (agy/capabilities! rt query)
    (dsh/capabilities! rt query)))

(defn poll! [{:keys [store]} {:keys [session_id execution_id after]}]
  (when-not (and (string? session_id) (string? execution_id) (nat-int? after))
    (throw (ex-info "Invalid external execution cursor" {:code :invalid_request})))
  (assoc (records/poll-external store session_id execution_id after) :state :ok))

(defn start! [rt {:keys [runtime] :as query}]
  (case (driver-kind runtime)
    :agy (agy/start! rt query)
    (dsh/start! rt query)))

(defn rename! [rt {:keys [runtime] :as query}]
  (case (driver-kind runtime)
    :agy (throw (ex-info "Antigravity rename is handled on the Server" {:code :invalid_operation}))
    (dsh/rename! rt query)))

(defn steer! [{:keys [external-agents] :as rt} {:keys [session_id] :as query}]
  (case (get-in @external-agents [session_id :driver])
    :agy (agy/steer! rt query)
    (dsh/steer! rt query)))

(defn cancel! [{:keys [external-agents] :as rt} {:keys [session_id] :as query}]
  (case (get-in @external-agents [session_id :driver])
    :agy (agy/cancel! rt query)
    (dsh/cancel! rt query)))

(defn stop!
  ([external-agents] (stop! external-agents nil))
  ([external-agents mcp-bridge-atom]
   (let [workers (locking external-agents
                   (let [entries (vals @external-agents)]
                     (doseq [{:keys [process]} entries :when process]
                       (process/destroy-tree process))
                     (keep :worker entries)))]
     (doseq [worker workers] @worker)
     (when mcp-bridge-atom
       (when-let [bridge (first (swap-vals! mcp-bridge-atom (constantly nil)))]
         (mcp-bridge/stop! bridge))))))
