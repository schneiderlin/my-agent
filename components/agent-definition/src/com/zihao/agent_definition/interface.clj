(ns com.zihao.agent-definition.interface
  "Account-owned Agent declarations. The host owns executable tools and supplies their schemas."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [com.zihao.agent-definition.schemas :as contract]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(def schemas
  "Named Malli schemas this brick owns, for a workflow that names a declaration
   instead of restating its fields. Composing them into a registry is the
   caller's job (`bin/myc-schema`), so requiring this namespace changes no
   global state."
  contract/schemas)

(defn- fail! [status code message]
  (throw (ex-info message {:status status :code code :message message})))

(defn- request-fields [tool-by-id {:keys [name prompt tool_ids] :as input}]
  (when-not (and (= (set (keys input)) #{:name :prompt :tool_ids})
                 (string? name) (not (str/blank? name)) (<= (count name) 80)
                 (string? prompt) (not (str/blank? prompt)) (<= (count prompt) 16000)
                 (vector? tool_ids) (= (count tool_ids) (count (distinct tool_ids)))
                 (every? tool-by-id tool_ids))
    (fail! 422 :invalid_agent_definition "Enter a name and system prompt, and select only available tools."))
  {:name (str/trim name) :prompt prompt :tool-ids tool_ids})

(defn- declaration [{:keys [id name prompt tool_ids]}]
  {:id id :name name :prompt prompt :tool-ids (edn/read-string tool_ids)})

(defn- public-agent [{:keys [id name prompt tool-ids builtin?]}]
  {:id id :name name :prompt prompt :tool_ids tool-ids :builtin (boolean builtin?)})

(defn service
  "Build the private directory on the host's shared datasource or definition store.
   Built-ins are ordered (default first). Their tool IDs can include host-only
   tools; only :selectable tools can be requested by accounts. Resolution returns
   a complete value to freeze, never a reference to a mutable catalogue row."
  [db builtins tools]
  (when-not (:definitions db) (sqlite/ensure-schema! db "agent_definitions.sql"))
  (let [store (:definitions db)
        default-id (:id (first builtins))
        builtins (mapv #(assoc % :builtin? true) builtins)
        builtin-by-id (into {} (map (juxt :id identity)) builtins)
        tool-by-id (into {} (map (juxt :name identity)) tools)
        selectable (into {} (filter (comp :selectable val)) tool-by-id)
        public-tools (into [] (comp (filter :selectable)
                                    (map (fn [{:keys [name description]}]
                                           {:id name :description description}))) tools)
        opts {:builder-fn rs/as-unqualified-lower-maps}]
    (letfn [(editable! [id]
              (when (contains? builtin-by-id id)
                (fail! 403 :builtin_agent "Built-in agents are read-only. Copy one to customize it.")))
            (change! [statement]
              (sqlite/with-write-lock db
                (when (zero? (:next.jdbc/update-count (jdbc/execute-one! db statement)))
                  (fail! 404 :agent_not_found "Agent not found."))))]
      {:resolve-behavior!
       (fn [{:keys [prompt tool-ids]}]
         (when-not (and (string? prompt) (<= (count prompt) 32000)
                        (vector? tool-ids) (= (count tool-ids) (count (distinct tool-ids)))
                        (every? selectable tool-ids))
           (fail! 422 :invalid_agent_definition "Select only available tools."))
         {:prompt prompt :tool-ids tool-ids :tools (mapv #(dissoc (selectable %) :selectable) tool-ids)})
       :list! (fn [uid]
                {:default_agent_id default-id
                 :agents (into (mapv public-agent builtins)
                               (map public-agent)
                               (if store ((:rows store) uid)
                                 (map declaration (jdbc/execute! db ["SELECT id, name, prompt, tool_ids FROM agent_definitions
                                                  WHERE user_id=? ORDER BY name COLLATE NOCASE, id" uid] opts))))
                 :tools public-tools})
       :resolve! (fn [uid requested-id]
                   (let [id (if (nil? requested-id) default-id requested-id)
                         agent (or (builtin-by-id id)
                                   (when (string? id)
                                     (if store ((:lookup store) uid id)
                                       (some-> (jdbc/execute-one! db ["SELECT id, name, prompt, tool_ids FROM agent_definitions
                                                                   WHERE user_id=? AND id=?" uid id] opts)
                                               declaration))))]
                     (when-not (and agent (every? tool-by-id (:tool-ids agent)))
                       (fail! 422 :invalid_agent "The selected agent is no longer available."))
                     (assoc agent :tools (mapv #(dissoc (tool-by-id %) :selectable) (:tool-ids agent)))))
       :create! (fn [uid input]
                  (let [{:keys [name prompt tool-ids] :as agent} (request-fields selectable input)
                        id (str (random-uuid))]
                    (if store ((:write! store) uid id agent :create)
                      (change! ["INSERT INTO agent_definitions (user_id, id, name, prompt, tool_ids) VALUES (?,?,?,?,?)"
                                uid id name prompt (pr-str tool-ids)]))
                    (public-agent (assoc agent :id id))))
       :update! (fn [uid id input]
                  (editable! id)
                  (let [{:keys [name prompt tool-ids] :as agent} (request-fields selectable input)]
                    (if store ((:write! store) uid id agent :update)
                      (change! ["UPDATE agent_definitions SET name=?, prompt=?, tool_ids=? WHERE user_id=? AND id=?"
                                name prompt (pr-str tool-ids) uid id]))
                    (public-agent (assoc agent :id id))))
       :delete! (fn [uid id]
                  (editable! id)
                  (if store ((:write! store) uid id nil :delete)
                    (change! ["DELETE FROM agent_definitions WHERE user_id=? AND id=?" uid id])))})))
