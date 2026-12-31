(ns com.zihao.my-agent-missionary.threads
  "Thread creation, shared by the browser command and by Server tools.

   Browser and spawned Threads share a fixed Agent ID, a replaceable model
   selection and a Runner context captured at creation. The host resolves the
   current Server definitions for each Turn and explicit retry.

   Both entries use thread-create.workflow to acquire the Runner context."
  (:require [com.zihao.agent-runner-server.interface :as registry]
            [com.zihao.agent-skill.interface :as skill]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [com.zihao.my-agent-missionary.file-edit :as file-edit]
            [com.zihao.my-agent-missionary.thread-create.freeze-config :as snapshot]
            [com.zihao.my-agent-missionary.thread-create.prepare-tools :as tools]
            [com.zihao.my-agent-missionary.thread-create.register :as register]
            [com.zihao.my-agent-missionary.thread-create.request-tool :as tool-request]
            [com.zihao.my-agent-missionary.thread-create.workflow :as creation]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [missionary.core :as m]))

(defn- fail! [status code]
  (throw (ex-info (name code) {:status status :code code})))

(def frozen-model-label
  "Display label for a frozen model selection; the row that freezes it owns it."
  register/frozen-model-label)

(defn query
  "One cold query against a bound Runner. A Thread may only be created on an
   online Runner that still reports the directory, so absence is a conflict
   rather than an empty answer."
  [runners runner-id op params]
  (m/sp
    (let [request (:request-task (registry/lookup runners runner-id))]
      (when-not request (fail! 409 :runner_offline))
      (let [reply (m/? (request {:op op :query params}))]
        (when-not (= :ok (:state reply))
          (case [op (get-in reply [:error :code])]
            [:agent-steer "steer_unavailable"] (fail! 409 :steer_unavailable)
            [:agent-rename "session_busy"] (fail! 409 :session_busy)
            [:agent-capabilities "session_busy"] (fail! 409 :session_busy)
            [:agent-capabilities "invalid_operation"] (fail! 409 :runner_upgrade_required)
            [:agent-start-recoverable "invalid_operation"] (fail! 409 :runner_upgrade_required)
            [:agent-execution-poll "invalid_operation"] (fail! 409 :runner_upgrade_required)
            [:agent-start-recoverable "execution_exists"] (fail! 409 :execution_exists)
            [:plugin-status "invalid_operation"] (fail! 409 :runner_upgrade_required)
            [:plugin-install "invalid_operation"] (fail! 409 :runner_upgrade_required)
            [:plugin-install "plugin_platform_unsupported"] (fail! 409 :plugin_platform_unsupported)
            [:plugin-install "plugin_install_conflict"] (fail! 409 :plugin_install_conflict)
            [:plugin-install "plugin_install_busy"] (fail! 409 :plugin_install_busy)
            (fail! 502 :runner_query_failed)))
        (dissoc reply :state)))))

(defn- refuse!
  "The error a creation's caller already raises for one refusal.

   The cell answered data; a route or a tool turns it back into the `ex-info`
   its own callers expect. `:status` travels only when a cell or the boundary it
   called decided one — the transport maps the codes that carry none."
  [{:keys [code status message]}]
  (throw (ex-info (or message (name code))
                  (cond-> {:code code :message message}
                    status (assoc :status status)))))

(defn- skill-resources [root]
  {:catalog skill/catalog :rows skill/server-rows :load-tool-name skill/load-skill-tool :root root})

(defn resolve-execution!
  "Resolve a Turn or explicit retry without asking the Runner again. The stored
   plugin tools are the only Runner tool reports admitted at creation."
  [{:keys [freeze-model! resolve-agent! skill-root]} {:keys [agent-id config]}]
  (let [{:keys [user-id model-id effort creation-context agent-definition]} config
        model (freeze-model! user-id model-id effort)
        definition (resolve-agent! user-id agent-id)
        context {:agents_md (:agents-md creation-context)
                 :shell_instructions (:shell-instructions creation-context)
                 :skills (remove #(= skill/server-scope (:scope %)) (:skills creation-context))
                 :plugin-tools (keep (fn [{:keys [name description input-schema runner-plugin-id]}]
                                       (when runner-plugin-id
                                         {:plugin_id runner-plugin-id :name name :description description
                                          :input_schema input-schema}))
                                     (:tools agent-definition))}
        data {:user-id user-id :definition definition :model model :context context
              :runtime (thread-runtime/runtime-of config)}]
    (snapshot/config (merge data (tools/prepare-tools {:file-edit {:for-model file-edit/for-model}
                                                       :skills (skill-resources skill-root)} data)))))

(defn create!
  "Cold task: create one runtime-ready Thread and return
   {:thread-id id :handle handle}.

   `request` is the wire shape a caller holds (`:runner_id`, `:workdir`, ...);
   `:thread/accept` normalises it, and the account travels beside it because it
   is the authenticated identity rather than a request field.

   Keep Runner queries before validation: a query failure takes precedence over
   a bad Agent or model. The store assigns the final handle."
  [{:keys [sessions catalogue runners freeze-model! resolve-agent! skill-root enabled-runtimes]}
   {:keys [user-id request]}]
  (m/sp
    (let [resources {:agents {:resolve! resolve-agent!}
                     :runtimes {:enabled (thread-runtime/enabled-kinds enabled-runtimes)}
                     :directory (:validate-directory! ((:for-user catalogue) user-id))
                     :lock runners
                     :query-runner (partial query runners)
                     :models freeze-model!
                     :file-edit {:for-model file-edit/for-model}
                     :skills (skill-resources skill-root)
                     :sessions sessions}
          result (m/? (cell-workflow/step creation/cell resources {:user-id user-id :request request}))]
      (if-let [refusal (:refusal result)]
        (refuse! refusal)
        (select-keys result [:thread-id :handle])))))

(defn spawn!
  "Cold task: create a Thread for another Thread and hand it that task.

   A child inherits the parent's Runner. Agent, workdir, and model can be
   overridden. An omitted Agent uses the parent's declared spawn default, or
   inherits the parent's Agent ID if it has no spawn default.
   The task travels through the Session's own send entry, which stamps the
   sender from the parent's identity."
  [{:keys [sessions catalogue] :as deps}
   {:keys [session-id config runner-id workdir]}
   {:keys [title handle task origin model_id agent_id] requested-workdir :workdir}]
  (m/sp
    (let [user-id (:user-id config)
          ;; A spawn's arguments become a creation request; a directory that is
          ;; unknown or ambiguous is the tool's own failure, with its code.
          directories (fn [user-id runner-id]
                        (get-in ((:snapshot ((:for-user catalogue) user-id))) [runner-id :directories]))
          input {:user-id user-id
                 :tool-args (cond-> {:title title :handle handle}
                              requested-workdir (assoc :workdir requested-workdir)
                              model_id (assoc :model_id model_id)
                              agent_id (assoc :agent_id agent_id))
                 :parent-session-id session-id
                 :parent-config config
                 :runner-id runner-id
                 :workdir workdir}
          result (m/? (cell-workflow/step tool-request/cell {:directories directories} input))
          _ (when-let [refusal (:refusal result)]
              (throw (ex-info (:message refusal) {:code (:code refusal)})))
          created (m/? (create! deps {:user-id user-id :request (:request result)}))]
      ;; Only the legacy SQLite host has no durable reservation entry.
      (when-not (:reserve! sessions)
        (m/? ((:send-message! sessions) {:kind :agent :user-id user-id
                                       :session-id (:thread-id created)
                                       :from-thread session-id
                                       :origin origin
                                       :text task})))
      created)))
