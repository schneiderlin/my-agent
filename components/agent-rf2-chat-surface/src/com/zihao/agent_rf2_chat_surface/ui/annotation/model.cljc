(ns com.zihao.agent-rf2-chat-surface.ui.annotation.model
  "Which review notes a reader sees, keyed by the passage each one marks.

   A draft is pending until the learner's reply delivers it, and a reply travels
   on one of two channels: a message, or the tool result a question's answer
   becomes. Both are read here, so a note that already left stops looking
   pending — and stops being editable — whichever channel carried it."
  (:require [com.zihao.agent-rf2-chat-surface.session.model :as session]))

(defn busy-path [context thread-id]
  (into (:root-path context) [:ui :annotation :threads thread-id :pending-writes]))

(defn pending [db context thread-id]
  {:annotation-busy? (pos? (get-in db (busy-path context thread-id) 0))
   :annotation-drafts (:annotation-drafts (session/data db (session/read-key db thread-id)))})

(defn- answer-notes
  "The notes a user-authored tool result delivered, in conversation order."
  [turns]
  (for [[_ turn] turns
        [_ round] (:rounds turn)
        [_ tool] (:tools round)
        note (:annotations (:output tool))]
    note))

(defn notes-by-reply
  "`{[turn-id round-id] [note …]}` for every review note on screen.

  Parameters:
  - `session` — the session state a surface holds: `:turns`, `:pending-inputs`
    and the still-pending `:annotation-drafts`.

  Returns: notes in the order they were written, each carrying `:sent?` when a
  reply already delivered it. A draft keeps no `:sent?`, which is what the editor
  reads to decide whether the note may still be changed or deleted."
  [{:keys [turns pending-inputs annotation-drafts]}]
  (let [messages (into (vec pending-inputs) (mapcat :user-messages) (vals turns))]
    (group-by (juxt :turn-id :round-id)
              (into (vec annotation-drafts)
                    (map #(assoc % :sent? true))
                    (concat (mapcat :annotations messages) (answer-notes turns))))))
