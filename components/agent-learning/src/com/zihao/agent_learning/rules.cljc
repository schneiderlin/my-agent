(ns com.zihao.agent-learning.rules
  "Plan topology for historical learning calls."
  (:require [com.zihao.agent-learning.schema :as schema]))

(defn plan [args]
  {:nodes (mapv #(hash-map :id (schema/value % :id) :title (schema/value % :title))
                (schema/value args :nodes))
   :edges (mapv #(hash-map :from (schema/value % :from) :to (schema/value % :to))
                (schema/value args :edges))})
