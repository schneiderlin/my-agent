(ns com.zihao.my-agent-web.rf2.ui.thread-list.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.interface.thread :as chat-model]
   [com.zihao.my-agent-web.rf2.ui.agents.model :as agents]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-host]
   [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as runner-picker]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as settings-model]
   [com.zihao.my-agent-web.rf2.ui.thread-list.paths :as paths]))

(def new-thread-action "thread-list/new-thread")
(def close-new-thread-modal-action "thread-list/close-new-thread-modal")
(def set-new-thread-model-action "thread-list/set-new-thread-model")
(def set-new-thread-workflow-action "thread-list/set-new-thread-workflow")
(def set-new-thread-runtime-action "thread-list/set-new-thread-runtime")
(def set-new-thread-runtime-model-action "thread-list/set-new-thread-runtime-model")
(def set-new-thread-runtime-thought-level-action "thread-list/set-new-thread-runtime-thought-level")
(def set-new-thread-agent-action "thread-list/set-new-thread-agent")
(def set-new-thread-execution-profile-action "thread-list/set-new-thread-execution-profile")
(def set-new-thread-reasoning-effort-action "thread-list/set-new-thread-reasoning-effort")
(def set-new-thread-workdir-action "thread-list/set-new-thread-workdir")
(def set-new-thread-task-enabled-action "thread-list/set-new-thread-task-enabled")
(def set-new-thread-task-schema-action "thread-list/set-new-thread-task-schema")
(def set-new-thread-task-goal-action "thread-list/set-new-thread-task-goal")
(def create-thread-action "thread-list/create-thread")
(def add-local-folder-action "thread-list/add-local-folder")
(def open-add-workdir-modal-action "thread-list/open-add-workdir-modal")
(def close-add-workdir-modal-action "thread-list/close-add-workdir-modal")
(def set-add-workdir-path-action "thread-list/set-add-workdir-path")
(def set-add-workdir-name-action "thread-list/set-add-workdir-name")
(def create-workdir-action "thread-list/create-workdir")

(def default-new-thread-modal
  {:open? false
   :runtime "builtin"
   :workflow "agent"
   :execution-profile "tools"
   :model-id nil
   :reasoning-effort nil
   :runner-id nil
   :workdir-id nil
   :folder-add nil
   :task-enabled? false
   :task-schema "search-tree"
   :task-goal ""})

(def runtime-capabilities
  {"builtin" {:id "builtin"
              :owns-model? false
              :supports-bot? true
              :supports-sandbox? true
              :allowed-agents nil
              :presets? false
              :preset-selection? false
              :runtime-models? false}
   "dsh" {:id "dsh"
          :owns-model? true
          :supports-bot? false
          :supports-sandbox? false
          :allowed-agents #{"normal"}
          :presets? true
          :preset-selection? true
          :runtime-models? false}
   "agy" {:id "agy"
          :owns-model? true
          :supports-bot? false
          :supports-sandbox? false
          :allowed-agents #{"normal"}
          :presets? true
          :preset-selection? false
          :runtime-models? true}})

(def default-add-workdir-modal
  {:open? false
   :path ""
   :name ""
   :return-to nil
   :error nil})

(defn- normalize-select-value
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    (nil? value) nil
    :else (str value)))

(defn- input-value
  [value]
  (or (normalize-select-value value) ""))

(defn- normalize-dir-path
  [path]
  (when (string? path)
    (let [trimmed (str/trim path)]
      (when (seq trimmed)
        (cond
          (re-matches #"[/\\]+" trimmed) trimmed
          (re-matches #"[A-Za-z]:[/\\]+" trimmed) (subs trimmed 0 3)
          :else (str/replace trimmed #"[/\\]+$" ""))))))

(defn- normalize-folder-add
  [folder-add]
  (when (map? folder-add)
    (let [status (some-> (:status folder-add) keyword)]
      (when (contains? #{:picking :syncing :timeout :error} status)
        (cond-> {:status status
                 :runner-id (normalize-select-value (:runner-id folder-add))}
          (:path folder-add) (assoc :path (normalize-select-value (:path folder-add)))
          (:token folder-add) (assoc :token (:token folder-add)))))))

(defn native-directory-paths
  [state]
  (->> (get-in (native-host/native-state state) [:directories])
       (keep #(normalize-dir-path (or (:path %) (:id %))))
       vec))

(defn detect-added-directory
  [before-paths after-paths]
  (let [before-set (into #{} (keep normalize-dir-path) before-paths)]
    (some (fn [path]
            (let [norm (normalize-dir-path path)]
              (when (and norm (not (contains? before-set norm)))
                norm)))
          (reverse after-paths))))

(defn- find-runner-directory
  [runner path]
  (when-let [target (normalize-dir-path path)]
    (some (fn [dir]
            (when (= target (normalize-dir-path dir))
              dir))
          (:directories runner))))

(defn normalize-runtime
  [value]
  (let [rt (normalize-select-value value)]
    (if (contains? runtime-capabilities rt) rt "builtin")))

(defn available-runtimes
  [state]
  (let [runtimes (get-in state [:rf2/host :runtimes])
        normalized (into [] (comp (map normalize-select-value)
                                  (filter #(contains? runtime-capabilities %))
                                  (distinct))
                         runtimes)]
    (if (seq normalized) normalized ["builtin"])))

(defn runtime-capability
  [runtime-id]
  (get runtime-capabilities (normalize-runtime runtime-id)))

(defn external-runtime?
  [runtime-id]
  (not= "builtin" (normalize-runtime runtime-id)))

(defn runtime-owns-model?
  [runtime-id]
  (boolean (:owns-model? (runtime-capability runtime-id))))

(defn runtime-presets?
  [runtime-id]
  (boolean (:presets? (runtime-capability runtime-id))))

(defn runtime-preset-selection?
  [runtime-id]
  (boolean (:preset-selection? (runtime-capability runtime-id))))

(defn runtime-models?
  [runtime-id]
  (boolean (:runtime-models? (runtime-capability runtime-id))))

(defn normalize-new-thread-modal
  [modal]
  (let [modal (or modal {})]
    {:open? (boolean (:open? modal))
     :runtime (normalize-runtime (:runtime modal))
     :bot-id (:bot-id modal)
     :environment (or (:environment modal) "native")
     :machine (:machine modal)
     :agent-id (normalize-select-value (:agent-id modal))
     :preset-id (:preset-id modal)
     :runtime-model (normalize-select-value (:runtime-model modal))
     :runtime-thought-level (normalize-select-value (:runtime-thought-level modal))
     :rejected-agent-id (:rejected-agent-id modal)
     :workflow (if (= "learn-teach" (normalize-select-value (:workflow modal)))
                 "learn-teach"
                 "agent")
     :execution-profile (if (and (not= "learn-teach" (normalize-select-value (:workflow modal)))
                                 (= "clojure_eval" (:execution-profile modal)))
                          "clojure_eval"
                          "tools")
     :model-id (normalize-select-value (:model-id modal))
     :reasoning-effort (normalize-select-value (:reasoning-effort modal))
     :runner-id (normalize-select-value (:runner-id modal))
     :workdir-id (normalize-select-value (:workdir-id modal))
     :folder-add (normalize-folder-add (:folder-add modal))
     :task-enabled? (boolean (:task-enabled? modal))
     :task-schema (or (normalize-select-value (:task-schema modal)) "search-tree")
     :task-goal (input-value (:task-goal modal))}))

(defn normalize-add-workdir-modal
  [modal]
  (let [modal (or modal {})]
    {:open? (boolean (:open? modal))
     :path (input-value (:path modal))
     :name (input-value (:name modal))
     :return-to (:return-to modal)
     :error (:error modal)}))

(defn- current-active-thread
  [state]
  (or (chat-model/resolved-active-thread state)
      (:active-thread state)))

(defn- active-thread-model-id
  "Model the active thread was created with. The session row freezes it, so the
   new-thread modal can preselect the same model instead of the default one."
  [state]
  (some-> (current-active-thread state) :model-id normalize-select-value))

(defn- active-thread-workdir-id
  [state]
  (or (when (session/enabled? state) (:workdir-path (current-active-thread state)))
      (some-> (current-active-thread state) chat-model/thread-workdir-id normalize-select-value)
      (normalize-select-value (:active-thread-workdir-id state))))

(defn- default-model-id
  [state]
  (some (fn [option]
          (when (:default? option)
            (normalize-select-value (:value option))))
        (:model-options state)))

(defn- selectable-runner-id
  [state runner-id]
  (some (fn [runner]
          (when (and (= runner-id (:id runner))
                     (runner-picker/selectable? runner))
            (:id runner)))
        (:runners state)))

(defn- runner-id-for-workdir
  [state workdir-id preferred-runner-ids]
  (let [workdir-id (normalize-select-value workdir-id)
        owns-workdir? (fn [runner]
                        (and (runner-picker/selectable? runner)
                             (some #{workdir-id} (:directories runner))))]
    (when workdir-id
      (or (some (fn [runner-id]
                  (some #(when (and (= runner-id (:id %)) (owns-workdir? %))
                           (:id %))
                        (:runners state)))
                preferred-runner-ids)
          (some #(when (owns-workdir? %) (:id %)) (:runners state))))))

(defn model-option
  [model-options model-id]
  (some (fn [option]
          (when (= (normalize-select-value (:value option))
                   (normalize-select-value model-id))
            option))
        model-options))

(defn reasoning-effort-options
  [model-options model-id]
  (mapv normalize-select-value
        (or (:reasoning-efforts (model-option model-options model-id)) [])))

(defn default-reasoning-effort
  [model-options model-id]
  (normalize-select-value
   (:default-reasoning-effort (model-option model-options model-id))))

(defn resolved-reasoning-effort
  [model-options model-id effort]
  (let [options (reasoning-effort-options model-options model-id)
        effort (normalize-select-value effort)]
    (when (seq options)
      (or (some #{effort} options)
          (some #{(default-reasoning-effort model-options model-id)} options)
          (first options)))))

(defn runtime-model-option
  [runtime-models model-id]
  (let [target (normalize-select-value model-id)]
    (some (fn [option]
            (when (= target (normalize-select-value (:id option)))
              option))
          runtime-models)))

(defn runtime-thought-levels
  [runtime-models model-id]
  (let [option (runtime-model-option runtime-models model-id)]
    (mapv normalize-select-value
          (or (:thought-levels option) (:thought_levels option) []))))

(defn default-runtime-thought-level
  [runtime-models model-id]
  (let [option (runtime-model-option runtime-models model-id)]
    (normalize-select-value
     (or (:default-thought-level option) (:default_thought_level option)))))

(defn resolved-runtime-thought-level
  [runtime-models model-id level]
  (let [options (runtime-thought-levels runtime-models model-id)
        level (normalize-select-value level)]
    (when (seq options)
      (or (some #{level} options)
          (some #{(default-runtime-thought-level runtime-models model-id)} options)
          (first options)))))

(defn derive-open-new-thread-modal
  ([state]
   (derive-open-new-thread-modal state nil))
  ([state prefill]
   (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
         workdir (when (session/enabled? state)
                   (some #(when (= (:id %) (:workdir-id prefill)) %) (:workdirs state)))
         requested-workdir-id (normalize-select-value (or (:path workdir) (:workdir-id prefill)))
         requested-runner-id (normalize-select-value (or (:runner-id prefill) (:runner-id workdir)))
         active-runner-id (normalize-select-value (:runner-id (current-active-thread state)))
         preferred-runner-ids [requested-runner-id
                               (native-host/local-runner-id state)
                               (:runner-id modal)
                               active-runner-id]
         runner-id (or (runner-id-for-workdir state requested-workdir-id
                                              preferred-runner-ids)
                       (some #(selectable-runner-id state %) preferred-runner-ids)
                       (runner-picker/first-selectable-id (:runners state)))
         runner (some #(when (= runner-id (:id %)) %) (:runners state))
         workdir-id (if (:split-server? state)
                      (or (some #{requested-workdir-id} (:directories runner))
                          (some (set [(:workdir-id modal)
                                      (active-thread-workdir-id state)]) (:directories runner))
                          (first (:directories runner)))
                      (or requested-workdir-id
                          (:workdir-id modal)
                          (active-thread-workdir-id state)
                          (some-> (get-in state chat-surface/thread-selector-workdir-filter-path)
                                  not-empty
                                  normalize-select-value)
                          (some-> (:workdirs state) first :id normalize-select-value)))
          model-id (or (:model-id modal)
                       (active-thread-model-id state)
                       (default-model-id state))
          runtime (let [requested (normalize-runtime (or (:runtime prefill) (:runtime modal)))]
                    (if (some #{requested} (available-runtimes state)) requested "builtin"))]
      (assoc modal
             :open? true
             :runtime runtime
             :runner-id runner-id
             :model-id model-id
             :reasoning-effort (resolved-reasoning-effort
                                (:model-options state)
                                model-id
                                (:reasoning-effort modal))
             :workdir-id workdir-id
             :folder-add nil))))

(defn new-thread-command-input
  [modal]
  (let [{:keys [workflow execution-profile model-id reasoning-effort runner-id workdir-id
                task-enabled? task-schema task-goal]}
        (normalize-new-thread-modal modal)]
    (cond-> {}
      (not-empty runner-id) (assoc "runner_id" runner-id)
      (not-empty model-id) (assoc "model_id" model-id)
      (not-empty reasoning-effort) (assoc "reasoning_effort" reasoning-effort)
      (not-empty workdir-id) (assoc "workdir_id" workdir-id)
      (= "learn-teach" workflow) (assoc "workflow_kind" "learn-teach")
      (= "clojure_eval" execution-profile) (assoc "execution_profile" execution-profile)
      task-enabled? (assoc "task_enabled" true
                           "task_schema" (or task-schema "search-tree")
                           "task_goal" (or task-goal "")))))

(defn add-workdir-command-input
  [modal]
  (let [{:keys [path name]} (normalize-add-workdir-modal modal)]
    (cond-> {:path (or path "")}
      (not-empty name) (assoc :name name))))

(defn open-new-thread-modal
  ([state]
   (open-new-thread-modal state nil))
  ([state prefill]
   (assoc-in state paths/new-thread-modal-path
             (derive-open-new-thread-modal state prefill))))

(defn close-new-thread-modal
  [state]
  (update-in state paths/new-thread-modal-path assoc :open? false :folder-add nil))

(defn set-new-thread-runtime [state runtime-id]
  (let [runtime-id (normalize-select-value runtime-id)]
    (if (some #{runtime-id} (available-runtimes state))
      (let [{:keys [supports-bot? supports-sandbox? allowed-agents]} (runtime-capability runtime-id)]
        (update-in state paths/new-thread-modal-path
                   (fn [modal]
                     (cond-> (assoc (or modal {}) :runtime runtime-id :preset-id nil
                                    :runtime-model nil :runtime-thought-level nil)
                       (not supports-bot?) (assoc :bot-id nil)
                       (not supports-sandbox?) (assoc :environment "native" :machine nil :folder-add nil)
                       (seq allowed-agents) (assoc :agent-id (first allowed-agents))))))
      state)))

(defn set-new-thread-runtime-model
  [state model-id]
  (let [model-id (normalize-select-value model-id)
        models (get-in state [:ui :agent-presets :models])]
    (-> state
        (assoc-in (conj paths/new-thread-modal-path :runtime-model) model-id)
        (assoc-in (conj paths/new-thread-modal-path :runtime-thought-level)
                  (resolved-runtime-thought-level models model-id nil)))))

(defn set-new-thread-runtime-thought-level
  [state level]
  (let [model-id (get-in state (conj paths/new-thread-modal-path :runtime-model))
        models (get-in state [:ui :agent-presets :models])
        options (set (runtime-thought-levels models model-id))
        level (normalize-select-value level)]
    (if (contains? options level)
      (assoc-in state (conj paths/new-thread-modal-path :runtime-thought-level) level)
      state)))

(defn set-new-thread-agent [state agent-id]
  (let [agent-id (not-empty agent-id)
        runtime (normalize-runtime (get-in state (conj paths/new-thread-modal-path :runtime)))
        allowed (:allowed-agents (runtime-capability runtime))]
    (if (and (seq allowed) (not (contains? allowed agent-id)))
      state
      (assoc-in state (conj paths/new-thread-modal-path :agent-id) agent-id))))

(defn set-new-thread-environment [state environment machine]
  (let [runtime (normalize-runtime (get-in state (conj paths/new-thread-modal-path :runtime)))
        cap (runtime-capability runtime)]
    (if (and (not (:supports-sandbox? cap)) (not= "native" environment))
      state
      (update-in state paths/new-thread-modal-path assoc :environment environment :machine machine :folder-add nil))))

(defn agent-selection [state]
  (when (agents/available? state)
    (let [{:keys [bot-id agent-id rejected-agent-id]} (get-in state paths/new-thread-modal-path)]
      (if (and bot-id (nil? agent-id))
        {:id nil :valid? true :stale? false}
        (agents/selection (get-in state agents/directory-path) agent-id rejected-agent-id)))))

(defn preset-binding [state]
  (let [{:keys [open? runtime environment bot-id runner-id workdir-id]}
        (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))]
    (when (and open? (not bot-id) (not (#{"server" "sandbox"} environment))
               runner-id workdir-id (runtime-presets? runtime))
      {:runtime runtime :runner-id runner-id :workdir workdir-id})))

(defn set-new-thread-model
  [state model-id]
  (let [model-id (normalize-select-value model-id)]
    (-> state
        (assoc-in (conj paths/new-thread-modal-path :model-id) model-id)
        (assoc-in (conj paths/new-thread-modal-path :reasoning-effort)
                  (resolved-reasoning-effort (:model-options state)
                                             model-id
                                             nil)))))

(defn set-new-thread-bot [state id]
  (let [runtime (normalize-runtime (get-in state (conj paths/new-thread-modal-path :runtime)))
        supports-bot? (:supports-bot? (runtime-capability runtime))
        bot (get-in state [:space-directory :bots id])
        model-id (get-in bot [:settings :model-id])]
    (if (and (or (empty? id) supports-bot?)
             (or (empty? id) (= :me (:owner bot))))
      (cond-> (update-in state paths/new-thread-modal-path assoc :bot-id (not-empty id) :agent-id nil)
        (and model-id (some #(= model-id (:value %)) (:model-options state)))
        (set-new-thread-model model-id))
      state)))

(defn set-new-thread-workflow
  [state workflow]
  (assoc-in state (conj paths/new-thread-modal-path :workflow)
            (if (= "learn-teach" (normalize-select-value workflow))
              "learn-teach"
              "agent")))

(defn set-new-thread-execution-profile
  [state profile]
  (assoc-in state (conj paths/new-thread-modal-path :execution-profile)
            (if (= "clojure_eval" profile) "clojure_eval" "tools")))

(defn set-new-thread-reasoning-effort
  [state effort]
  (let [model-id (get-in state (conj paths/new-thread-modal-path :model-id))
        options (set (reasoning-effort-options (:model-options state) model-id))
        effort (normalize-select-value effort)]
    (if (contains? options effort)
      (assoc-in state (conj paths/new-thread-modal-path :reasoning-effort) effort)
      state)))

(defn set-new-thread-workdir
  [state workdir-id]
  (update-in state paths/new-thread-modal-path assoc
             :workdir-id (normalize-select-value workdir-id)
             :folder-add nil))

(defn set-new-thread-runner
  [state runner-id]
  (let [runner (some #(when (= runner-id (:id %)) %) (:runners state))]
    (if (runner-picker/selectable? runner)
      (-> state
          (assoc-in (conj paths/new-thread-modal-path :runner-id) runner-id)
          (assoc-in (conj paths/new-thread-modal-path :workdir-id)
                    (first (:directories runner)))
          (assoc-in (conj paths/new-thread-modal-path :folder-add) nil))
      state)))

(defn local-folder-picker-model
  [state new-thread-modal]
  (let [split? (boolean (:split-server? state))
        native? (not (#{"server" "sandbox"} (:environment new-thread-modal)))
        selected-runner-id (:runner-id new-thread-modal)
        runners (:runners state)
        selected-runner (some #(when (= selected-runner-id (:id %)) %) runners)
        selected-online? (runner-picker/selectable? selected-runner)
        native-host? (native-host/available? state)
        local-runner-id (native-host/local-runner-id state)
        local-runner (when local-runner-id
                       (some #(when (= local-runner-id (:id %)) %) runners))
        local-online? (runner-picker/selectable? local-runner)
        local-selected? (and native-host? (some? local-runner-id)
                             (= selected-runner-id local-runner-id))
        local-offline? (and native-host? (some? local-runner-id)
                            (or (and local-selected? (not selected-online?))
                                (and (nil? selected-runner-id) (not local-online?))))
        folder-add (:folder-add new-thread-modal)
        active-folder-add (when (and folder-add
                                     (= (:runner-id folder-add) selected-runner-id))
                            folder-add)
        status (:status active-folder-add)]
    (when (and split? native?)
      (cond
        (and local-selected? selected-online?)
        {:available? true
         :offline? false
         :has-selected-runner? true
         :runner-id local-runner-id
         :status status
         :path (:path active-folder-add)
         :disabled? (contains? #{:picking :syncing} status)}

        local-offline?
        {:available? true
         :offline? true
         :has-selected-runner? false
         :runner-id local-runner-id
         :status nil
         :disabled? true}

        :else
        {:available? false
         :offline? (not selected-online?)
         :has-selected-runner? (boolean (and selected-runner-id selected-online?))
         :status nil
         :disabled? true}))))

(defn begin-add-local-folder
  [state]
  (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        picker (local-folder-picker-model state modal)]
    (if (and (:open? modal) (:available? picker) (not (:disabled? picker)))
      (assoc-in state (conj paths/new-thread-modal-path :folder-add)
                {:status :picking :runner-id (:runner-id picker)})
      state)))

(defn finish-add-local-folder-cancelled
  [state runner-id]
  (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        folder-add (:folder-add modal)]
    (if (and (= :picking (:status folder-add))
             (= (normalize-select-value runner-id) (:runner-id folder-add)))
      (assoc-in state (conj paths/new-thread-modal-path :folder-add) nil)
      state)))

(defn fail-add-local-folder
  [state runner-id]
  (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        folder-add (:folder-add modal)]
    (if (and (:open? modal)
             (= :picking (:status folder-add))
             (= (normalize-select-value runner-id) (:runner-id folder-add))
             (= (:runner-id modal) (:runner-id folder-add)))
      (assoc-in state (conj paths/new-thread-modal-path :folder-add)
                {:status :error :runner-id (:runner-id folder-add)})
      state)))

(defn resolve-added-local-folder
  [state runner-id path token]
  (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        folder-add (:folder-add modal)
        runner-id (normalize-select-value runner-id)
        norm-path (normalize-dir-path path)]
    (if (and (:open? modal)
             (not (#{"server" "sandbox"} (:environment modal)))
             norm-path
             (= :picking (:status folder-add))
             (= runner-id (:runner-id folder-add))
             (= runner-id (:runner-id modal)))
      (let [runner (some #(when (= runner-id (:id %)) %) (:runners state))
            matched (find-runner-directory runner norm-path)]
        (if matched
          (update-in state paths/new-thread-modal-path assoc
                     :workdir-id matched
                     :folder-add nil)
          (assoc-in state (conj paths/new-thread-modal-path :folder-add)
                    {:status :syncing
                     :runner-id runner-id
                     :path norm-path
                     :token token})))
      state)))

(defn sync-local-folder-from-catalogue
  [state]
  (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        folder-add (:folder-add modal)]
    (if (and (:open? modal)
             (not (#{"server" "sandbox"} (:environment modal)))
             (contains? #{:syncing :timeout} (:status folder-add))
             (= (:runner-id modal) (:runner-id folder-add)))
      (let [runner (some #(when (= (:runner-id folder-add) (:id %)) %) (:runners state))
            matched (find-runner-directory runner (:path folder-add))]
        (if matched
          (update-in state paths/new-thread-modal-path assoc
                     :workdir-id matched
                     :folder-add nil)
          state))
      state)))

(defn timeout-sync-local-folder
  [state token]
  (let [modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        folder-add (:folder-add modal)]
    (if (and (:open? modal)
             (= :syncing (:status folder-add))
             (= token (:token folder-add)))
      (assoc-in state (conj paths/new-thread-modal-path :folder-add)
                {:status :timeout
                 :runner-id (:runner-id folder-add)
                 :path (:path folder-add)})
      state)))

(defn set-new-thread-task-enabled
  [state task-enabled?]
  (assoc-in state (conj paths/new-thread-modal-path :task-enabled?)
            (boolean task-enabled?)))

(defn set-new-thread-task-schema
  [state task-schema]
  (assoc-in state (conj paths/new-thread-modal-path :task-schema)
            (or (normalize-select-value task-schema) "search-tree")))

(defn set-new-thread-task-goal
  [state task-goal]
  (assoc-in state (conj paths/new-thread-modal-path :task-goal)
            (input-value task-goal)))

(defn open-add-workdir-modal
  [state]
  (let [return-to (when (get-in state (conj paths/new-thread-modal-path :open?))
                    :new-thread)]
    (-> state
        (assoc-in (conj paths/new-thread-modal-path :open?) false)
        (assoc-in paths/add-workdir-modal-path
                  (assoc default-add-workdir-modal
                         :open? true
                         :return-to return-to)))))

(defn close-add-workdir-modal
  [state]
  (let [return-to (get-in state (conj paths/add-workdir-modal-path :return-to))]
    (-> state
        (assoc-in paths/add-workdir-modal-path default-add-workdir-modal)
        (cond-> (= return-to :new-thread)
          (assoc-in (conj paths/new-thread-modal-path :open?) true)))))

(defn set-add-workdir-path
  [state value]
  (-> state
      (assoc-in (conj paths/add-workdir-modal-path :path) (input-value value))
      (assoc-in (conj paths/add-workdir-modal-path :error) nil)))

(defn set-add-workdir-name
  [state value]
  (-> state
      (assoc-in (conj paths/add-workdir-modal-path :name) (input-value value))
      (assoc-in (conj paths/add-workdir-modal-path :error) nil)))

(defn- record-command-intent
  [state intent]
  (assoc-in state paths/command-intent-path
            (assoc intent :source :thread-list)))

(defn create-thread-command-intent
  [state]
  (let [selection (agent-selection state)
        raw-modal (normalize-new-thread-modal (get-in state paths/new-thread-modal-path))
        runtime (:runtime raw-modal)
        owns-model? (runtime-owns-model? runtime)
        preset-selection? (runtime-preset-selection? runtime)
        runtime-models-enabled? (runtime-models? runtime)
        modal (cond-> raw-modal
                (not= "native" (:environment raw-modal))
                (dissoc :runner-id :workdir-id :preset-id :runtime-model :runtime-thought-level)
                owns-model? (dissoc :model-id :reasoning-effort))]
    (cond-> {:source :thread-list
      :action create-thread-action
      :op "threads/new"
      :input (new-thread-command-input modal)
      :modal modal}
      (session/enabled? state)
      (assoc :request {:url "/api/sessions" :method :post
                       :body (cond-> (case (:environment modal)
                                       "sandbox" {:machine (:machine modal)}
                                       {:runner-id (:runner-id modal) :workdir (:workdir-id modal)})
                               (external-runtime? runtime) (assoc :runtime runtime)
                               (:bot-id modal) (assoc :bot-id (:bot-id modal))
                               (not owns-model?) (assoc :model-id (:model-id modal))
                               (and preset-selection? (:preset-id modal)) (assoc :preset-id (:preset-id modal))
                               (and runtime-models-enabled? (not-empty (:runtime-model modal)))
                               (assoc :model-id (:runtime-model modal))
                               (and runtime-models-enabled? (not-empty (:runtime-thought-level modal)))
                               (assoc :effort (:runtime-thought-level modal))
                               (:id selection) (assoc :agent-id (:id selection))
                               (and (nil? selection) (= "learn-teach" (:workflow modal)))
                               (assoc :agent-id "learn-teach")
                               (:reasoning-effort modal) (assoc :effort (:reasoning-effort modal)))}))))

(defn create-workdir-command-intent
  [state]
  (let [modal (normalize-add-workdir-modal (get-in state paths/add-workdir-modal-path))]
    {:source :thread-list
     :action create-workdir-action
     :op "workdirs/add"
     :input (add-workdir-command-input modal)
     :return-to (:return-to modal)}))

(defn create-thread-requested
  [state]
  (record-command-intent state (create-thread-command-intent state)))

(defn create-workdir-requested
  [state]
  (-> state
      (assoc-in (conj paths/add-workdir-modal-path :error) nil)
      (record-command-intent (create-workdir-command-intent state))))

(defn new-thread-model-options
  "Filter-select options for the new-thread model picker. When no model option is
  marked :default?, a fallback option carrying default-model-label is prepended
  so the picker can represent the server-side default model."
  [model-options default-model-label]
  (let [model-options (vec (or model-options []))]
    (if (some :default? model-options)
      model-options
      (into [{:value "" :label (or default-model-label "") :default-fallback? true}]
            model-options))))

(defn build-render-model
  [state]
  (let [model-options (vec (or (:model-options state) []))
        new-thread-modal (normalize-new-thread-modal
                          (get-in state paths/new-thread-modal-path))
        {:keys [runtime bot-id environment machine]} new-thread-modal
        runtimes (available-runtimes state)
        runtime-cap (runtime-capability runtime)
        owns-model? (boolean (:owns-model? runtime-cap))
        external-runtime? (external-runtime? runtime)
        allowed-agents (:allowed-agents runtime-cap)
        agent-locked? (boolean (and (seq allowed-agents) (= 1 (count allowed-agents))))
        bot-disabled? (not (:supports-bot? runtime-cap))
        non-native-disabled? (not (:supports-sandbox? runtime-cap))
        sandboxes (get-in state [:space-directory :sandboxes])
        bots (->> (vals (get-in state [:space-directory :bots])) (filter #(= :me (:owner %))) (sort-by :name))
        stale-bot? (and bot-id (not (some #(= bot-id (:id %)) bots)))
        selection (agent-selection state)
        disallowed-agent? (boolean (and (seq allowed-agents) selection
                                        (not (contains? allowed-agents (:id selection)))))
        preset-binding (preset-binding state)
        preset-resource (get-in state [:ui :agent-presets])
        preset-resource (when (= preset-binding (:binding preset-resource)) preset-resource)
        directory (get-in state agents/directory-path)
        create-status (get-in state [:ui :command-status create-thread-action])
        local-folder-picker (local-folder-picker-model state new-thread-modal)]
    {:split-server? (:split-server? state)
     :fixed-agent? (session/enabled? state)
     :runtimes runtimes
     :runtime runtime
     :runtime-picker (when (> (count runtimes) 1)
                       {:value runtime :runtimes runtimes})
     :runtime-owns-model? owns-model?
     :external-runtime? external-runtime?
     :agent-locked? agent-locked?
     :bot-disabled? bot-disabled?
     :non-native-disabled? non-native-disabled?
     :bots (when (and selection (or bot-id (seq bots))) bots)
     :sandboxes sandboxes
     :stale-bot? stale-bot?
     :agent-picker (when selection
                     (assoc selection
                            :status (:status directory)
                            :locked? agent-locked?
                            :agents (cond->> (remove #(= (:id %) (:rejected-agent-id new-thread-modal))
                                                     (:agents directory))
                                      (seq allowed-agents)
                                      (filter #(contains? allowed-agents (:id %))))))
     :preset-resource preset-resource
     :local-folder-picker local-folder-picker
     :create-error (or (when-not owns-model? (:models-error state))
                       (when-not (and (:id selection) (agents/rejected-agent? (:error create-status)))
                         (get-in create-status [:error :message])))
     :runners (:runners state)
     :create-disabled?
     (boolean
      (or stale-bot?
          (and external-runtime? (or bot-id (not= environment "native")))
          disallowed-agent?
          (contains? #{:picking :syncing} (:status local-folder-picker))
          (and (not owns-model?) (or (:models-loading? state) (:models-error state)))
          (and preset-binding (runtime-preset-selection? runtime)
               (not (some #(= (:preset-id new-thread-modal) (:id %))
                          (:presets preset-resource))))
          (and preset-binding (runtime-models? runtime)
               (not (some #(= (:runtime-model new-thread-modal) (:id %))
                          (:models preset-resource))))
          (= :pending (:state create-status))
          (and selection (not (:valid? selection)))
          (and (:split-server? state)
           (not (and (or owns-model? (seq (:model-id new-thread-modal)))
                     (case environment
                       "server" false
                       "sandbox" (some #(= machine (:machine %)) sandboxes)
                       (some #(and (= (:runner-id new-thread-modal) (:id %))
                                   (runner-picker/selectable? %)
                                   (some #{(:workdir-id new-thread-modal)} (:directories %)))
                             (:runners state))))))))
     :workdirs (if (:split-server? state)
                 (mapv (fn [path] {:id path :path path})
                       (:directories
                        (some #(when (= (:runner-id new-thread-modal) (:id %)) %)
                              (:runners state))))
                 (vec (or (:workdirs state) [])))
     :model-options model-options
     :settings-available?
     (boolean (seq (settings-model/available-sections state)))
     :knowledge-graph-available?
     (chat-surface/capability? state :knowledge-graph)
     ;; One privileged role: the authenticated account's own role decides
     ;; whether the administrator console is reachable.
     :admin-available? (or (true? (get-in state [:account :super-admin?]))
                           (= "admin" (get-in state [:server-session :role])))
     :new-thread-modal new-thread-modal
     :add-workdir-modal (normalize-add-workdir-modal
                         (get-in state paths/add-workdir-modal-path))
     :command-intent (get-in state paths/command-intent-path)}))
