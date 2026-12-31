(ns com.zihao.my-agent-missionary.spaces.execution
  "Space tools are closed over the server's conversation, never over a model-supplied actor."
  (:require [clojure.string :as str]
            [com.zihao.agent-memory.interface :as memory]
            [com.zihao.agent-skill.interface :as skill]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.file-edit :as file-edit]
            [com.zihao.my-agent-missionary.native-delivery :as delivery]
            [com.zihao.my-agent-missionary.items.tools :as item-tools]
            [com.zihao.my-agent-missionary.trigger-tools :as trigger-tools]
            [com.zihao.my-agent-missionary.learning :as learning]
            [com.zihao.my-agent-missionary.spaces.conversation :as conversation]
            [com.zihao.my-agent-missionary.spaces.observation :as observation]
            [com.zihao.my-agent-missionary.spaces.sandbox :as sandbox]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.thread-create.freeze-config :as snapshot]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [com.zihao.my-agent-missionary.thread-tools :as tools]
            [com.zihao.my-agent-missionary.threads :as threads]
            [missionary.core :as m]))

(defn- tool [name description fields]
  {:name name :description description
   :input-schema {"type" "object" "required" fields
                  "properties" (zipmap fields (repeat {"type" "string"}))}})

(def ^:private space-tools
  [(tool "space_post" "Publish text to this Space. No other response is public." ["text"])
   (tool "space_history" "Read group messages and your currently linked work." [])])

(defn- spawn-tool [description fields]
  (-> tools/spawn-tool
      (assoc :description description)
      (update-in [:input-schema "properties"]
                 #(merge (select-keys % ["name" "task" "agent_id" "model_id"])
                         (zipmap fields (repeat {"type" "string"}))))))

(def ^:private work-tools
  {"spawn_thread" (update-in (spawn-tool "Start work on a machine from list_sandboxes. Windows Native runs directly on the shared host." ["machine"])
                             [:input-schema "required"] conj "machine")
   "send_message" (assoc tools/send-tool :description "Queue text for your work in this Space by handle.")
   "read_thread" (tool "read_thread" "Read your shared work in this Space by handle." ["thread"])})

(def ^:private runner-tools
  #{"read_file" "grep" "glob" "write_file" "edit_file" "apply_patch" "bash"
    "switch_worktree" "execution_status" "execution_cancel" "view_media" "render_media"})

(def ^:private private-spawn
  (spawn-tool "Start independent work. Choose runner and workdir or a sandbox machine from list_environments. Only a Thread with a working directory can omit these to inherit it. Include all necessary context in task. Use agent_id 'learn-teach' for a lesson."
              ["runner" "workdir" "machine"]))

(defn- definition-for [{:keys [db memories sandbox default-agent-id personal-sandbox?]} definition identity {:keys [kind reply? owner work-id]}]
  (let [{:keys [settings id]} identity
        enabled (set (map :name (:tools definition)))
        memory? (and id (not (false? (:memory? settings))) (enabled "memory"))
        learning-tools (if (= kind :conversation) learning/graph-tool-names learning/tool-names)
        allowed (case kind
                  :conversation (cond-> (into space-tools (keep #(when (enabled %) (work-tools %)) (sort (keys work-tools))))
                                  (enabled "spawn_thread")
                                  (conj (tool "list_sandboxes" "List available machines in this Space, their isolation and remaining slots." [])))
                  :sandbox (filterv #(and (runner-tools (:name %)) (contains? (:tools sandbox) (:name %))) (:tools definition))
                  (:private :native)
                  (cond-> (if (= :native kind) (filterv #(runner-tools (:name %)) (:tools definition)) [])
                             (enabled "spawn_thread") (conj (tool "list_environments" "List the owner's online Native directories and personal Sandbox offers. Windows Native is not isolated." []) private-spawn)
                             (and (not reply?) (enabled "send_message")) (conj tools/send-tool)
                             (enabled "read_thread") (conj tools/read-tool)
                             (enabled "list_threads") (conj (if id (tool "list_threads" "List work started from this Thread." []) tools/list-tool))))
        allowed (cond-> (into allowed (filter #(learning-tools (:name %))) (:tools definition))
                  (or (#{:private :native} kind)
                      (and (= kind :sandbox) work-id (if personal-sandbox? (personal-sandbox? owner work-id)
                                                       (store/personal-sandbox? db owner work-id))))
                  (into (filter #(or (item-tools/tool-names (:name %)) (trigger-tools/tool-names (:name %))) (:tools definition)))
                  (enabled (:name tools/finish-tool)) (conj tools/finish-tool)
                  (and reply? (enabled "send_message")) (conj (assoc tools/send-tool :description "Report progress or results only to the assigning private chat by its handle."))
                  (and (enabled skill/load-skill-tool) (seq (:skills definition)))
                  (conj skill/tool-definition)
                  memory? (conj memory/bot-tool-definition))
        bot-spawn? (and id (some #(= "spawn_thread" (:name %)) allowed))
        definition (if bot-spawn?
                     (assoc definition :spawn-agent-id default-agent-id)
                     definition)
        agent (assoc definition :tools allowed :tool-ids (mapv :name allowed)
                     :prompt (str (str/replace (or (:prompt definition) "") tools/collab-prompt "")
                                  (when id (str "\nBot: " (:name identity) "\n" (:soul settings)))
                                  (when bot-spawn?
                                    (str "\nOmit agent_id to delegate to Normal. Use " (:definition identity)
                                         " only when the task requires this Bot's own instructions and tools."))
                                  (when (= :private kind) "\nThis private conversation runs on the server without a working directory. Delegate machine tasks to separate work Threads. Only your own unshared work is accessible here. Follow the owner's instructions about where to report results.")
                                  (when (and reply? (enabled "send_message")) "\nUnless the assignment specifies another destination, send your result back to the assigning [from <handle>] via send_message.")
                                  (when (= :conversation kind) "\nYou are in a group. Only space_post publishes a reply. You may stay silent.")))]
    (if memory? ((:snapshot memories) (memory/bot-uid id) agent) agent)))

(defn resolve! [{:keys [db freeze-model! native conversation-for] :as host} {:keys [agent-id config] :as metadata}]
  (if-let [{:keys [owner bot kind space] :as scope} (:collaboration config)]
    ;; Retired work remains readable; never infer host access for an old row.
    (let [_ (store/require! (#{:private :conversation :native :sandbox} kind) :unsupported_execution)
          scope (cond-> scope
                  (and db (:work-id scope)
                       (store/one db "SELECT 1 FROM space_private_work WHERE child=? AND parent=?"
                                  (:work-id scope) (:parent-session-id metadata))) (assoc :reply? true))
          current (when conversation-for (conversation-for scope))
          identity (if conversation-for (:identity current) (when bot (store/owned! db owner bot)))
          actor (when space (or (if conversation-for (:actor current) (store/subscription db space bot))
                                (store/reject! :subscription_revoked)))
          model (freeze-model! owner (:model-id config) (:effort config))
          agent (if (and (#{:private :conversation} kind) (contains? (:settings identity) :tool-ids))
                  (:definition identity) agent-id)
          selected (work/resolve-agent! host owner identity agent)
          skills (set (or (:skills selected) (when (= agent (:definition identity)) (get-in identity [:settings :skills]))))
          definition (definition-for host (assoc (file-edit/for-model selected model) :skills (vec skills)) identity scope)
          prior (when-not (= kind :private) (:creation-context config))
          result (snapshot/config {:user-id owner :model model :session-definition definition
                                   :runtime (thread-runtime/runtime-of config)
                                   :context {:agents_md (:agents-md prior) :shell_instructions (:shell-instructions prior)}
                                   :runner-skills (when (= kind :native)
                                                    (filterv #(and (not= skill/server-scope (:scope %))
                                                                   (skills (:name %))) (:skills prior)))
                                   :server-skills (when (seq skills)
                                                    (filterv #(skills (:name %)) (skill/catalog (:skill-root native))))})]
      (assoc result :collaboration (assoc scope :actor actor)))
    (threads/resolve-execution! native metadata)))

(defn- arg [call field] (get (:args call) field (get (:args call) (keyword field))))

(defn- evaluate-memory [{:keys [db memories]} {:keys [actor bot space owner]} code]
  (sqlite/with-write-lock db
    (when space (store/active! db actor))
    (store/require! (not (false? (get-in (store/owned! db owner bot) [:settings :memory?]))) :memory_disabled))
  ;; Never bind the Owner's Thread history to a Bot.
  ((:evaluate memories) (memory/bot-uid bot) {} code))

(defn spawn-args [{:keys [agent-definition model-id effort]} call]
  (let [model (or (arg call "model_id") model-id)]
    {:title (arg call "name") :task (arg call "task") :machine (arg call "machine")
     :agent-id (or (arg call "agent_id") (:spawn-agent-id agent-definition) (:id agent-definition))
     :model-id model :effort (when (= model model-id) effort)}))

(defn- group-tasks [{:keys [db session-ref] :as host} {:keys [actor space owner bot]} config]
  {"space_post" (fn [_ call] (m/via m/blk (conversation/post! (assoc host :sessions @session-ref) space actor (arg call "text"))))
   "space_history" (fn [_ _]
                     (m/via m/blk
                       (sqlite/with-write-lock db
                         (store/active! db actor)
                         {:messages (store/history db space 0)
                          :work (mapv #(select-keys (:summary ((:metadata-for @session-ref) owner (:thread %)))
                                                   [:handle :title :status])
                                      (store/rows db "SELECT thread FROM space_links WHERE space=? AND bot=?" space bot))})))
   "send_message" (fn [_ call] (work/send-task (assoc host :sessions @session-ref) actor (arg call "to") (arg call "text")))
   "read_thread" (fn [_ call]
                   (m/via m/blk
                     (sqlite/with-write-lock db
                       (let [id (:id ((:session-by-handle @session-ref) owner (arg call "thread")))]
                         (store/addressed! db actor id)
                         (dissoc (observation/snapshot db id) :thread)))))
   "list_sandboxes" (fn [_ _] (m/via m/blk {:machines (sandbox/offers host actor)}))
   "spawn_thread" (fn [_ call]
                    (m/via m/blk
                      (let [created (work/create! (assoc host :sessions @session-ref) owner actor
                                                  (spawn-args config call))]
                        {:ref (:handle created)})))})

(defn private-tasks [{:keys [db session-ref native private-work personal-offers child?] :as host} id {:keys [owner] :as scope} config]
  {"list_environments"
   (fn [_ _]
     (m/via m/blk
       {:native (work/directories (:catalogue native) owner)
        :sandboxes (if personal-offers (personal-offers owner) (sandbox/personal-offers host owner))}))
   "spawn_thread"
   (fn [context call]
     (let [{:keys [agent-id model-id machine task] :as args} (spawn-args config call)
           sessions (cond-> @session-ref
                      (:conn host) (assoc :reserve! (partial delivery/spawn! (:conn host) (delivery/input owner id context call task))))
           inherit? (not (or machine (arg call "runner") (arg call "workdir")))]
       (store/require! (nil? (arg call "environment")) :invalid_request)
       (work/spawn-task (assoc host :sessions sessions) scope id
                        (assoc args :agent_id agent-id :model_id model-id
                               :runner_id (or (arg call "runner") (when inherit? (:runner scope)))
                               :workdir (or (arg call "workdir") (when inherit? (:workdir scope)))))))
   "list_threads"
   (fn [_ _]
     (m/via m/blk
       {:rows (if private-work (private-work owner id) (store/private-work db owner id))}))
   "read_thread"
   (fn [_ call]
     (m/sp
       (let [target ((:session-by-handle @session-ref) owner (arg call "thread"))]
         (store/require! (if child? (child? id (:id target))
                            (store/one db "SELECT 1 FROM space_private_work WHERE parent=? AND child=?" id (:id target))) :unknown_thread)
         (m/? ((:read-thread! @session-ref) owner
               (into {:id (:id target)} (keep (fn [[key field]] (when-some [v (arg call field)] [key v])))
                     {:turn "turn" :round "round" :detail "detail" :since "since" :max-turns "max_turns" :max-chars "max_chars"}))))))})

(defn options [{:keys [db native active? sandbox session-ref] :as host} id config]
  (let [{:keys [owner kind bot space] :as scope} (:collaboration config)
        names (set (map :name (get-in config [:agent-definition :tools])))
        leased? (and (= :sandbox kind) (:runner? sandbox))
        handlers (if-let [tasks (:scope-tasks host)]
                   (tasks id scope config)
                   (case kind
                   :conversation (group-tasks host scope config)
                   :sandbox (when-not leased?
                              (into {} (for [operation (:tools sandbox)]
                                         [operation (fn [_ call] (m/via m/blk (sandbox/operate! host id operation (:args call))))])))
                   (:native :private) (private-tasks host id scope config)
                   (store/reject! :unsupported_execution)))
        finish (tools/finish-options config)
        tasks (merge handlers (:server-tools finish)
                     (item-tools/tasks (:items host) id (:handle config) config)
                     (trigger-tools/tasks (:triggers host) id config)
                     (when-let [learning (:learning-tasks host)] (learning id (:agent-definition config) owner))
                     (when (or (#{:native :private} kind) (:reply? scope))
                       (select-keys (tools/tool-tasks {:sessions-ref session-ref :conn (:conn host) :parent {:session-id id :config config}})
                                    (if bot ["send_message"] ["send_message" "list_threads" "read_thread"])))
                     (skill/tool-tasks {:root (:skill-root native) :config config})
                     (when (and bot (names "memory"))
                       {"memory" ((:memory-task host) id (partial (or (:evaluate-memory host) evaluate-memory) host scope))}))]
    (cond-> {:finish-tool-name (:finish-tool-name finish)
             :execution-allowed? (if-let [allowed? (:allowed? host)]
                                   #(allowed? id scope)
                                   #(and (active? owner) (or (nil? space) (some? (store/subscription db space bot)))))
             :allowed-tool-names (into (set (filter names (keys tasks)))
                                       (cond leased? (filter (:tools sandbox) names)
                                             (= :native kind) (filter runner-tools names)))
             :server-tools (select-keys tasks names)}
      (= :native kind) (assoc :unified-execution? (contains? names "execution_status"))
      leased? (assoc :unified-execution? (contains? names "execution_status")
                     :runner-binding-task (fn [{:keys [name args]}]
                                            (m/via m/blk ((or (:operate! host) sandbox/operate!) host id name args)))))))
