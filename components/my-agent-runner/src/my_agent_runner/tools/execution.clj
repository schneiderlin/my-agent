(ns my-agent-runner.tools.execution
  "Machine and kernel adapters for managed executions. `processes` owns IDs,
   Thread ownership, output retention and byte offsets, and process lifecycle.
   This namespace owns request scope, legacy aliases, and result presentation."
  (:require [clojure.string :as str]
            [my-agent-runner.files :as files]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.plugins :as plugins]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.schema :as schema]
            [my-agent-runner.tools :as tools]))

(def tool-output-bytes
  "Per-return window. Independent of how much the process actually retained."
  50000)

(def status-view-keys
  "The slice a kernel cell is shown, taken from the schema so the field list has
   exactly one home."
  (schema/keys-of schema/process-status-view))

(def tool-kinds
  "Machine-call kinds this namespace interprets, so a router can stay dumb."
  #{:execution-status :execution-cancel :bash-status :bash-kill})

(defn tool-kind? [kind]
  (contains? tool-kinds kind))

(defn- bounded [text]
  (let [{:keys [text truncated dropped-bytes]} (bounded/bound tool-output-bytes text)]
    (assoc (tools/succeeded text) :truncated truncated :dropped-bytes dropped-bytes)))

(defn- bash-result [{:keys [status output output-error exit-code id next-offset] :as snapshot} unified?]
  ;; Bash commands can exit nonzero without a tool failure. Preserve the exit
  ;; status and output; only a Runner collection failure becomes a failed tool.
  (let [result (if (and (= :failed status) (or output-error (nil? exit-code)))
                 (tools/failed output)
                 (bounded output))]
    (cond-> (assoc result :shell snapshot)
       (= :running status)
       (update :output #(str "[Shell process still running. Call "
                             (if unified? "execution_status with execution_id=" "bash_status with process_id=") id
                             " and offset=" next-offset " to check it; do not rerun the command.]"
                             (when (seq %) (str "\n" %))))

       (and (integer? exit-code) (not (zero? exit-code)) (string? (:output result)))
       (update :output #(str % (when-not (str/ends-with? % "\n") "\n")
                             "[exit " exit-code "]")))))

(defn result
  "Project a shared process snapshot using the launch tool's output contract."
  ([snapshot] (result snapshot false))
  ([snapshot unified?]
   (if (:plugin-output snapshot)
     (plugins/result snapshot)
     (bash-result snapshot unified?))))

(defn- request-args
  "Normalize one caller request into a process request. `scope` is where the call
   happens: the Thread and Turn that own the process, and the default workdir."
  [{:keys [workdir thread-id turn-id]} request]
  (merge request {:id (or (:process-id request) (:id request))
                  :thread-id thread-id :turn-id turn-id
                  :workdir (if-let [dir (:dir request)]
                             (files/resolve-path workdir dir)
                             workdir)
                  :wait-ms (or (:wait-ms request) (min 60000 (max 0 (or (:timeout-ms request) 0))))
                  :max-bytes (min tool-output-bytes (max 4 (or (:max-bytes request) tool-output-bytes)))}))

(defn start!
  "Start a command or a direct executable under the shared Runner registry.
   Return immediately; the caller waits separately, outside its admission gate."
  [process-registry scope request]
  (let [snapshot (processes/start! process-registry (assoc (request-args scope request) :wait-ms 0))]
    (select-keys snapshot [:id :status :exit-code])))

(defn await!
  [process-registry scope request]
  (result (processes/await-process process-registry (request-args scope request))
          (:unified-execution? request)))

(defn execute!
  "Follow a managed execution. Legacy Bash names and IDs are aliases for the
   same process operations."
  [process-registry {:keys [tool]}]
  (let [{:keys [kind execution-id process-id]} tool
        unified? (contains? #{:execution-status :execution-cancel} kind)
        request (assoc tool :id (if unified? execution-id process-id))]
    (case kind
      (:execution-status :bash-status) (result (processes/read-process process-registry request) unified?)
      (:execution-cancel :bash-kill) (result (processes/kill! process-registry request) unified?)
      (tools/failed "Unsupported shell tool"))))

(defn host!
  "Kernel-side process capability. `cell` is the running code cell: the hooks and
   the reply both travel back with it. `args` keeps the kernel wire name."
  [process-registry hooks cell {:keys [kind args]}]
  (case kind
    :process/start
    (let [snapshot (processes/start!
                     process-registry
                     (assoc (request-args cell args) :wait-ms 0
                            :on-complete (fn [state]
                                           ((:completed! hooks)
                                            cell {:process_id (:id state)
                                                  :exit_code (:exit-code state)
                                                  :duration_ms (:duration-ms state)
                                                  :tail (:output state)
                                                  :read_offset (:next-offset state)
                                                  :dropped_before (:dropped-before state)}))))
          id (:id snapshot)]
      ((:attach! hooks) cell {:kind "process" :process_id id :operation "start"
                              :status (name (:status snapshot))})
      (select-keys snapshot [:id :status :exit-code]))

    :process/status (select-keys (processes/read-process process-registry (assoc (request-args cell args) :wait-ms 0))
                                 status-view-keys)
    :process/read-output (processes/read-process process-registry (request-args cell args))
    :process/wait (processes/await-process process-registry (request-args cell args))
    :process/kill (processes/kill! process-registry (request-args cell args))
    (tools/failed "Unsupported shell capability")))
