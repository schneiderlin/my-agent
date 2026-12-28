(ns com.zihao.agent-session-state.chat-row
  "The address of one row in a Thread's transcript.

   A row is named by where it stands in the projection: `<thread>/<turn>/…` for
   an input, `<thread>/<turn>/<round>/assistant/tool/<call>` for a tool. One
   namespace owns that grammar because two sides speak it and neither can see
   the other:

   - `session.model` paints every row under one of these ids, which the render
     carries as `data-item-id`;
   - a Thread reference asks the conversation to land on the row that a sender's
     `:source` `:origin` names, long after the projection composed its own.

   Written twice, the two drift, and the landing looks 'inaccurate' when the
   only thing wrong is that nothing answers to the id it asked for. Keep every
   constructor here, and treat a row id elsewhere as opaque: matching a row is
   comparing two of these strings, never building one by hand.")

(defn user
  "The input that opened a Turn: `<thread>/<turn>/user/<n>`."
  [thread-id turn-id n]
  (str thread-id "/" turn-id "/user/" n))

(defn pending
  "An input still waiting for the Thread to take a Turn:
   `<thread>/pending/<n>`."
  [thread-id n]
  (str thread-id "/pending/" n))

(defn assistant
  "One Round's answer: `<thread>/<turn>/<round>/assistant`."
  [thread-id turn-id round-id]
  (str thread-id "/" turn-id "/" round-id "/assistant"))

(defn thinking [assistant-row-id]
  (str assistant-row-id "/thinking"))

(defn tool
  "One tool call inside an answer row: `<answer row>/tool/<call>`."
  [assistant-row-id call-id]
  (str assistant-row-id "/tool/" call-id))

(defn from-source
  "The row a message's `:source` says sent it, or nil when nothing is named.

   Agent mail carries `:origin` — the Turn, Round and tool call the sender stood
   in when it wrote the message. Nil for a message the account typed itself, for
   mail committed before origins were recorded, and for an origin missing any of
   the three: navigation that lands nowhere is worse than navigation that only
   switches Threads."
  [source]
  (let [{:keys [thread-id origin]} source
        {:keys [turn round tool-call-id]} origin]
    (when (and (seq (str thread-id))
               (some? turn)
               (some? round)
               (seq (str tool-call-id)))
      (tool (assistant thread-id turn round) tool-call-id))))
