(ns com.zihao.agent-session.message
  "One stored inbound message, as the model reads it.

   This is the only place where an inbound message becomes a journal entry, and
   therefore the only place that renders review annotations and provenance into
   text. A live Turn and a recovered Turn both come through here, so a Thread
   cannot read a different transcript depending on whether it was running or
   reloaded.

   Provenance is decided in `docs/decisions/thread-messaging.md`: the send edge
   stamps `:source`, the receiving model reads it as a `[from <handle>]` first
   line, and `:source` itself never reaches a provider. Senders never compose
   that line — two authorities for one fact is how the two directions drifted
   apart before."
  (:require [clojure.string :as str]
            [com.zihao.agent-session.annotation :as annotation]
            [com.zihao.agent-session-state.interface :as state]))

(defn envelope
  "The first line a receiving model reads, or nil when the sender needs no label.

   Only agent mail is labelled: the model already knows who the user is, and a
   user prefix would be re-sent on every Turn of every conversation. Which name
   the sender reads under is `thread-reference/label`, the same rule a history
   read and a sender chip apply — a Thread without a handle is named by its id,
   so an old sender still reads as a sender instead of disappearing."
  [message]
  (when-let [label (state/thread-label (state/thread-reference-from-source (:source message)))]
    (str "[from " label "]\n")))

(defn journal-entry
  "One stored inbound message as the journal entry a Round reads.

   Annotations and the sender envelope are rendered into `:text`, `:source` is
   consumed rather than carried (the browser reads it from storage, the model
   reads it as that first line), and the owning Turn travels in metadata."
  [turn message]
  (let [rendered (annotation/model-message message)
        text (str (envelope message) (or (:text rendered) ""))]
    (with-meta (cond-> (-> rendered (dissoc :source :time) (assoc :role :user))
                 (not (str/blank? text)) (assoc :text text))
      {:session/turn turn})))

(defn human
  "Stamp a submitted message as the account's own input. The send edge calls
   this; a caller never chooses its own `:source`."
  [message]
  (assoc message :source {:kind :human}))
