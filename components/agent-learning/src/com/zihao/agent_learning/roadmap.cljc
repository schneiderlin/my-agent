(ns com.zihao.agent-learning.roadmap
  (:require [clojure.string :as str]
            [com.zihao.agent-learning.schema :as schema :refer [present? value]]))

(def ^:private empty-roadmap {:nodes [] :edges [] :focus-node-id nil})
(def ^:private statuses ["not_started" "in_progress" "mastered"])
(def ^:private operations ["add_node" "update_node" "remove_node" "add_edge" "remove_edge" "set_focus"])
(def ^:private string-field {"type" "string" "minLength" 1})
(def ^:private node-ids {"type" "array" "items" string-field})
(def ^:private ref-fields {"turn-id" {"type" "integer" "minimum" 0}
                           "round-id" {"type" "integer" "minimum" 0}
                           "tool-id" string-field})

(defn- tool [name description required properties]
  {:name name :description description
   :input-schema {"type" "object" "required" required "properties" properties}})

(def tool-definitions
  [(tool "read_learning_roadmap" "Read the current thread roadmap (null if none), including node statuses, focus and question references. Use list_learning_questions for question text and answers." [] {})
   (tool "edit_learning_roadmap" "Apply all operations together or apply none. Add nodes to create a roadmap. Removing a node removes its edges and links, not questions. Focus does not change status. Returns the updated roadmap." ["operations"]
         {"operations" {"type" "array" "minItems" 1
                        "items" {"type" "object" "required" ["op"]
                                 "description" "add_node needs node_id and title; status defaults to not_started. update_node needs node_id and changes only the supplied title/status. remove_node needs node_id. add_edge and remove_edge need from_node_id and to_node_id. set_focus needs node_id (null clears focus)."
                                 "properties" {"op" {"type" "string" "enum" operations}
                                               "node_id" {"type" ["string" "null"]}
                                               "title" string-field
                                               "status" {"type" "string" "enum" statuses}
                                               "from_node_id" string-field "to_node_id" string-field}}}})
   (tool "list_learning_questions" "List answered questions with question text, submitted answer and current node links. Omit both filters for the whole thread. Continue with the returned cursor and same filters." []
         {"node_id" string-field "unlinked_only" {"type" "boolean"} "cursor" string-field})
   (tool "set_learning_question_links" "Replace all roadmap links for an answered question. Pass [] to unlink it. This does not change the question, answer or learning status." ["question_ref" "node_ids"]
         {"question_ref" {"type" "object" "required" ["turn-id" "round-id" "tool-id"] "properties" ref-fields}
          "node_ids" node-ids})])

(defn- text? [x] (and (string? x) (not (str/blank? x))))

(defn- invalid! [code message] (throw (ex-info message {:code code})))

(defn- edit-one [graph args]
  (let [{:keys [nodes edges]} (or graph empty-roadmap)
        ids (set (map :id nodes))
        op (value args :op) id (value args :node-id)
        title (value args :title) status (value args :status)
        from (value args :from-node-id) to (value args :to-node-id)
        edge {:from from :to to}
        has-title? (present? args :title) has-status? (present? args :status)]
    (or
      (case op
        "add_node" (when (and (text? id) (text? title) (not (ids id))
                              (or (not has-status?) (some #{status} statuses)))
                     (update (or graph empty-roadmap) :nodes conj
                             {:id id :title title :status (or status "not_started") :question-refs []}))
        "update_node" (when (and (ids id) (or (not has-title?) (text? title))
                                 (or (not has-status?) (some #{status} statuses)))
                        (update graph :nodes #(mapv (fn [node]
                                                      (cond-> node
                                                        (and (= id (:id node)) has-title?) (assoc :title title)
                                                        (and (= id (:id node)) has-status?) (assoc :status status))) %)))
        "remove_node" (when (ids id)
                        (cond-> (assoc graph :nodes (filterv #(not= id (:id %)) nodes)
                                             :edges (filterv #(not (or (= id (:from %)) (= id (:to %)))) edges))
                          (= id (:focus-node-id graph)) (assoc :focus-node-id nil)))
        "add_edge" (when (and (ids from) (ids to) (not= from to))
                     (if (some #{edge} edges) graph (update graph :edges conj edge)))
        "remove_edge" (when (and (ids from) (ids to) (not= from to))
                        (assoc graph :edges (filterv #(not= edge %) edges)))
        "set_focus" (when (and graph (present? args :node-id) (or (nil? id) (ids id)))
                      (assoc graph :focus-node-id id))
        nil)
      (invalid! :invalid_roadmap_operation (str "Invalid roadmap operation: " op)))))

(defn edit [graph ops]
  (when-not (and (vector? ops) (seq ops))
    (invalid! :invalid_roadmap_operations "Supply a nonempty operations list."))
  (reduce edit-one graph ops))

(defn replace-links
  "Replace links only; identities and node status are independent of review."
  [graph ref node-ids strict?]
  (let [ids (set (map :id (:nodes graph)))
        selected (set (when (vector? node-ids) node-ids))]
    (when (and strict? (not (and (vector? node-ids) (every? ids node-ids))))
      (invalid! :invalid_roadmap_node "Every node ID must name an existing roadmap node."))
    (when graph
      (update graph :nodes
              #(mapv (fn [{:keys [id question-refs] :as node}]
                       (let [linked? (some #{ref} question-refs)]
                         (cond
                           (and (selected id) (not linked?)) (update node :question-refs conj ref)
                           (and (not (selected id)) linked?) (update node :question-refs (fn [refs] (filterv (complement #{ref}) refs)))
                           :else node))) %)))))

(defn answered-questions [{:keys [turns learning-roadmap]}]
  (let [links (reduce (fn [links {:keys [id question-refs]}]
                        (reduce (fn [m ref] (update m ref (fnil conj []) id)) links question-refs))
                      {} (:nodes learning-roadmap))]
    (for [[t turn] (sort-by key turns)
          [r round] (sort-by key (:rounds turn))
          {:keys [id name args]} (get-in round [:result :tool-calls])
          :when (= schema/question-tool name)
          :let [output (get-in round [:tools id :output])
                ref {:turn-id t :round-id r :tool-id id}]
          :when (and (= "succeeded" (:kind output)) (map? (:value output)))]
      {:question_ref ref :question (value args :prompt) :answer (:value output)
       :node_ids (get links ref [])})))

(defn list-questions [state args]
  (let [node (value args :node-id) unlinked (value args :unlinked-only)
        cursor (value args :cursor)
        cursor-for (fn [{:keys [question_ref]}]
                     (str (:turn-id question_ref) "/" (:round-id question_ref) "/" (:tool-id question_ref)))]
    (when (or (and (some? node) (not (text? node)))
              (and (some? unlinked) (not (boolean? unlinked)))
              (and node unlinked))
      (invalid! :invalid_question_filter "Use either node_id or unlinked_only, not both."))
    (let [all (answered-questions state)
          after (if (some? cursor)
                  (let [matched (drop-while #(not= cursor (cursor-for %)) all)]
                    (when (empty? matched) (invalid! :invalid_question_cursor "Use a cursor returned by a previous page."))
                    (rest matched))
                  all)
          page (take 26 (filter #(cond node (some #{node} (:node_ids %))
                                       unlinked (empty? (:node_ids %))
                                       :else true) after))
          items (vec (take 25 page))]
      {:questions items :cursor (when (= 26 (count page)) (cursor-for (peek items)))})))

(defn set-question-links [state args]
  (let [supplied (value args :question-ref)
        ref (into {} (map (fn [k] [k (value supplied k)])) [:turn-id :round-id :tool-id])]
    (when-not (some #(= ref (:question_ref %)) (answered-questions state))
      (invalid! :invalid_question_ref "The reference must name an answered question in this thread."))
    (replace-links (:learning-roadmap state) ref (value args :node-ids) true)))
