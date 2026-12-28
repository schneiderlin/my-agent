(ns com.zihao.my-agent-missionary.freehand
  (:require [com.zihao.agent-session.interface :as session]))

(defn definition [normal-agent-base]
  (-> normal-agent-base
      (assoc :id "freehand" :name "FreeHand" :execution-strategy :freehand-v1)
      (update :prompt str "\n\n## Working Context\n\n"
                "You manage the working context. Use read_context to find old groups, and edit_context to remove a range, "
                "replace it with a note, or insert a note. This changes future model input, not the human's history. "
                "Keep the facts needed for the next step. When the task is done, answer without calling a tool.")
      (update :tools into
                [{:name "read_context"
                  :description "List working context group previews and indices. A tool batch is one group."
                  :input-schema {"type" "object" "properties" {"offset" {"type" "integer"}}}}
                 {:name "edit_context"
                  :description "Edit one range [from, through) of working context groups. Omit note to delete, give note to replace, or use equal bounds to insert. Read current indices again after an edit."
                  :input-schema {"type" "object" "required" ["from" "through"]
                                 "properties" {"from" {"type" "integer"} "through" {"type" "integer"}
                                               "note" {"type" "string"}}}}])))

(def modes
  {:freehand-v1 (fn [trace] {:capabilities (session/context-editing)
                             :record-request! (:record! @trace)})})
