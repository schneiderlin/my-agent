(ns com.zihao.agent-session-state.model-request
  "Associative updates for one model request's read model.")

(defn combine [a b]
  (cond-> (merge a b)
    (or (contains? a :text) (contains? b :text))
    (assoc :text (str (:text a) (:text b)))
    (or (contains? a :thinking) (contains? b :thinking))
    (assoc :thinking (str (:thinking a) (:thinking b)))
    (or (contains? a :tool-calls) (contains? b :tool-calls))
    (assoc :tool-calls (merge (:tool-calls a) (:tool-calls b)))))
