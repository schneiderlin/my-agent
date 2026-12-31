(ns com.zihao.agent-session.mail
  "Validation and message conversion for Thread-to-Thread sends.

   The text stays exactly what the sender wrote: the receiving model reads who
   sent it from a `[from <handle>]` line that
   `com.zihao.agent-session.message` renders out of `:source`. `:from-handle` is
   resolved by the send edge from the sender's own id, never chosen by a caller.
   `:origin` is the sender's position (turn/round/tool call) captured by the tool
   that is writing: it lets a reader jump to the call, and it is the only part of
   `:source` a caller states rather than the edge resolves."
  (:require [clojure.string :as str]
            [com.zihao.agent-session-state.interface :as state]))

(def max-message-codepoints 16384)

(defn- fail! [code message data]
  (throw (ex-info message (merge {:code code} data))))

(defn message [{:keys [user-id from-thread from-handle to-thread text origin images attachments]}]
  (when-not (and (string? user-id) (not (str/blank? user-id)))
    (fail! :mail_invalid_sender "Mail requires the owning account." {}))
  (when-not (and (string? from-thread) (not (str/blank? from-thread)))
    (fail! :mail_invalid_sender "Mail requires a sending Thread." {}))
  (when-not (and (string? to-thread) (not (str/blank? to-thread)))
    (fail! :mail_invalid_recipient "Mail requires a receiving Thread." {}))
  (when (= from-thread to-thread)
    (fail! :mail_self_send "A Thread cannot message itself." {}))
  (when-not (and (string? text) (not (str/blank? text)))
    (fail! :mail_invalid_body "Mail requires non-blank text." {}))
  (let [length (.codePointCount ^String text 0 (.length ^String text))]
    (when (> length max-message-codepoints)
      (fail! :mail_message_too_long
             (str "A message may hold at most " max-message-codepoints
                  " characters; this one held " length ".")
             {:codepoints length})))
  ;; The sender's own reference, stamped here so nothing downstream can choose
  ;; it. A Thread created before handles existed still names itself by its id.
  (cond-> {:text text
           :source (state/thread-source (state/thread-reference {:id from-thread
                                                                 :handle from-handle})
                                        origin)}
    (seq images) (assoc :images images)
    (seq attachments) (assoc :attachments attachments)))
