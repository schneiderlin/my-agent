(ns com.zihao.agent-session.tool-result
  "Server-side conversion of one committed tool output into the session envelope
   (`com.zihao.agent-session-state.tool-result`).

   A Runner tool already commits a machine result and a Server tool commits
   whatever its task returned, so this is the single place where both become the
   shape the session stores, publishes and reloads. It runs on write (the loop's
   outcome and any host commit) and on read (historical rows), which is what lets
   live and reloaded sessions agree without rewriting old data.

   Only the Server can do this: a structured payload also needs its model-facing
   text, and that rendering is JSON. The browser classifies and renders the
   envelope with the pure predicates instead."
  (:require [clojure.data.json :as json]
            [com.zihao.agent-session-state.interface :as state]))

(defn model-text
  "JSON rendering used for structured payloads. Unicode stays literal: escaped
   `\\uXXXX` text costs several tokens per character and hides the content from
   every reader."
  [value]
  (json/write-str value :escape-unicode false))

(defn normalize
  "One committed output value as an envelope.

   Pre-envelope rows stay readable, never rewritten: a bare payload map becomes
   `:value` with its model text, and the loop's failure text becomes `:message`
   with the reason recovered."
  [value]
  (cond
    (nil? value) nil
    (state/tool-result? value) value
    (map? value) (assoc (state/tool-result-valued value) :output (model-text value))
    (string? value)
    (if-let [message (state/tool-result-failure-message value)]
      (state/tool-result-failed message)
      (state/tool-result-succeeded value))
    :else (assoc (state/tool-result-valued value) :output (model-text value))))

(defn failure
  "The envelope for a tool task that threw. `error` is any Throwable; a code such
   as `execution_interrupted` survives because it changes what the model reads."
  [error]
  (state/tool-result-failed (or (ex-message error) (str error)) (:code (ex-data error))))
