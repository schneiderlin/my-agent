(ns com.zihao.my-agent-missionary.thread-create.prepare-tools
  "What a frozen definition lets the model call.

   - the Runner's skill rows count only for a definition that can read them: a
     built-in Agent, one that declares no tool list at all, or one that selects
     `read_file`. An Agent that declares an empty list selected nothing and gets
     none;
   - the Server's skill rows are frozen only when the definition selects
     `load_skill`, and a child Thread inherits its parent's rows instead of
     rescanning the directory;
   - the edit tools are retargeted to the chosen model's wire schema, unless the
     Agent owns its model or the child reuses the parent's model selection;
   - a built-in definition with no Server packages does not advertise
     `load_skill` at all.

   IO is injected: `:file-edit` retargets the edit tools, `:skills` scans or
   reads the skill rows. The cell decides when to call them, so a session that
   never selects `load_skill` never reads the directory.

   The definition shape is `agent-definition/definition-schema`: the brick's own
   form with its names expanded, because a spec holding a *named* schema needs the
   name in Malli's default registry and this Server installs none.
"
  (:require [clojure.string :as str]
            [clojure.walk :as walk]
            [com.zihao.my-agent-missionary.agent-definition :as agent-definition]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [missionary.core :as m]))

(def ^:private read-file-tool
  "The tool whose presence means a definition can read Runner skill packages."
  "read_file")

(defn- inherited?
  "Whether this creation reuses a parent's frozen declaration."
  [inherited-config]
  (some? (:agent-definition inherited-config)))

(defn- add-plugin-tools [definition reports reserved]
  (let [taken (into (set reserved) (map :name) (:tools definition))
        reports (filter map? reports)
        counts (frequencies (map :name reports))
        tools (into []
                    (keep (fn [{:keys [plugin_id name description input_schema]}]
                            (when (and (string? plugin_id) (re-matches #"[a-z0-9][a-z0-9_-]{0,63}" plugin_id)
                                       (string? name) (re-matches #"[a-z][a-z0-9_]{0,63}" name)
                                       (= 1 (get counts name)) (not (contains? taken name))
                                       (string? description) (not (str/blank? description))
                                       (map? input_schema) (= "object" (or (:type input_schema) (get input_schema "type"))))
                              {:name name :description description :runner-plugin-id plugin_id
                               :input-schema (walk/postwalk
                                               #(if (map? %)
                                                  (into {} (map (fn [[k v]] [(if (keyword? k) (subs (str k) 1) k) v])) %)
                                                  %)
                                               input_schema)})))
                    reports)]
    (-> definition
        (update :tools into tools)
        (update :tool-ids into (map :name tools)))))

(defn prepare-tools
  [{:keys [file-edit skills]}
   {:keys [definition model runtime model-id context inherited-config]}]
  (let [external? (thread-runtime/external? runtime)
        tool-names (into #{} (map :name) (:tools definition))
        load-skill (:load-tool-name skills)
        ;; A nil tool list means unrestricted; an empty one means the Agent
        ;; selected nothing, which is not the same thing.
        runner-rows (vec (when (or (:builtin? definition)
                                   (not (:tool-ids definition))
                                   (contains? tool-names read-file-tool))
                           (:skills context)))
        server-rows (vec (when (contains? tool-names load-skill)
                           (if (inherited? inherited-config)
                             ((:rows skills) inherited-config)
                             ((:catalog skills) (:root skills)))))
        session-definition
        (cond-> definition
          (and (not external?)
               (or (not (inherited? inherited-config))
                   (not= model-id (:model-id inherited-config))))
          ((:for-model file-edit) model)

          (and (not (inherited? inherited-config))
               (:builtin? definition)
               (empty? server-rows))
          (update :tools #(filterv (comp (partial not= load-skill) :name) %))

          (and (not external?) (not (inherited? inherited-config))
               (:builtin? definition) (= (:id agent-definition/definition) (:id definition)))
          (add-plugin-tools (:plugin-tools context)
                            [load-skill "read" "write" "edit" "edit_file" "apply_patch" "bash_status" "bash_kill"
                             "read_memory" "edit_memory" "read_context" "edit_context"
                             "list_sessions" "list_propositions"]))
        plugins (into #{} (keep :runner-plugin-id) (:tools session-definition))]
    {:session-definition session-definition
     :runner-skills (filterv #(or (nil? (:plugin_id %)) (contains? plugins (:plugin_id %))) runner-rows)
     :server-skills server-rows}))

(def cell
  {:id :thread/prepare-tools
   :execution :missionary/task
   :doc "结合权限、模型和技能目录，确定可调用的工具。"
   :requires [:file-edit :skills]
   :impl (fn [resources data]
           (m/via m/blk
             (prepare-tools resources data)))
   :schema {:input [:map
                    [:definition agent-definition/definition-schema]
                    ;; An external runtime that owns its model has no catalogue selection.
                    [:model [:maybe [:map [:remote-model [:maybe :string]]]]]
                    [:runtime {:optional true} [:maybe :map]]
                    ;; Forwarded from the request: `:thread/freeze-model` has
                    ;; already refused a value that is not a model id, and a
                    ;; child Thread reuses its parent's selection verbatim.
                    [:model-id :any]
                    ;; What the Runner reported for this directory; the rows it
                    ;; may use are read from it, so one read feeds both steps.
                    [:context :map]
                    [:inherited-config [:maybe :map]]]
            :output [:map
                     [:session-definition agent-definition/definition-schema]
                     [:runner-skills [:vector :map]]
                     [:server-skills [:vector :map]]]}})
