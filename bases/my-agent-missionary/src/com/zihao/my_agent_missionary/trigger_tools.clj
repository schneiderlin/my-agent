(ns com.zihao.my-agent-missionary.trigger-tools
  (:require [missionary.core :as m]))

(def definitions
  (let [string-field {"type" "string"}]
    [{:name "create_trigger"
      :description (str "Enqueue a future input in this thread. Give an instruction and one condition: at (ISO timestamp with offset), "
                        "interval (positive integer seconds), question_answered (target = question entry ID), item_closed or item_commented (target = item ID). "
                        "Already answered, closed or due fires immediately. Intervals and new comments repeat until paused or deleted.")
      :input-schema {"type" "object" "required" ["kind" "instruction"]
                     "properties" {"kind" {"type" "string" "enum" ["at" "interval" "question_answered" "item_closed" "item_commented"]}
                                   "instruction" string-field "at" string-field "seconds" {"type" "integer" "minimum" 1}
                                   "target" string-field}}}
     {:name "list_triggers" :description "List this thread's triggers, creators and delivery progress."
      :input-schema {"type" "object" "properties" {}}}
     {:name "delete_trigger" :description "Delete a trigger you created here. Already queued inputs remain."
      :input-schema {"type" "object" "required" ["id"] "properties" {"id" string-field}}}]))

(def tool-names (set (map :name definitions)))

(defn tasks [{:keys [agent!]} thread {:keys [user-id collaboration agent-definition]}]
  (when-not (or (:space collaboration) (= :conversation (:kind collaboration)))
    (let [creator {:type :agent :agent (:id agent-definition) :bot (:bot collaboration)}]
      (into {} (for [{:keys [name runner-plugin-id]} (:tools agent-definition)
                     :when (and (tool-names name) (not runner-plugin-id))]
                 [name (fn [{:keys [turn round] :as context} {:keys [args id]}]
                         (m/via m/blk
                           (agent! user-id creator
                                   (merge (select-keys context [:writer-generation])
                                          {:thread thread :request [turn round id]
                                           :op ({"create_trigger" "create" "list_triggers" "list" "delete_trigger" "delete"} name)}
                                          (into {} (for [k [:kind :target :seconds :at :instruction :id]
                                                         :let [v (get args (clojure.core/name k) (get args k))]
                                                         :when (some? v)] [k v]))))))])))))
