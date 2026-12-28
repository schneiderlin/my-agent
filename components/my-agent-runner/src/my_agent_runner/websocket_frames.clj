(ns my-agent-runner.websocket-frames
  "Pure WebSocket text-fragment assembly at the native adapter boundary."
  (:require [clojure.data.json :as json])
  (:import [java.io PushbackReader StringReader]))

(def max-message-chars (* 32 1024 1024))

(def initial-state {:fragments ""})

(defn- parse-message [text]
  (let [reader (PushbackReader. (StringReader. text))
        message (json/read reader :key-fn keyword)]
    (loop [next-char (.read reader)]
      (cond
        (= -1 next-char) message
        (Character/isWhitespace (char next-char)) (recur (.read reader))
        :else (throw (ex-info "Multiple WebSocket messages in one callback"
                              {:reason :multiple-messages}))))))

(defn accept
  "Accept one adapter callback and return [next-state completed-message].
   completed-message is nil until the callback marks the final fragment."
  ([state data last?]
   (accept state data last? max-message-chars))
  ([{:keys [fragments]} data last? limit]
   (when-not (string? data)
     (throw (ex-info "Text JSON required" {:reason :text-required})))
   (let [text (str fragments data)]
     (when (> (count text) limit)
       (throw (ex-info "Runner message too large" {:reason :message-too-large})))
     (if last?
       [initial-state (parse-message text)]
       [{:fragments text} nil]))))
