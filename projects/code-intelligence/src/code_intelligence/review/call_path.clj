(ns code-intelligence.review.call-path
  (:require [clojure.string :as str]))

(defn trace [calls sinks [entry kind label]]
  ;; Keep the shortest evidence chain per helper, even for recursive definitions.
  (loop [queue (conj clojure.lang.PersistentQueue/EMPTY [entry []]) seen #{} hits []]
    (if-let [[source chain] (peek queue)]
      (if (seen source)
        (recur (pop queue) seen hits)
        (let [next-steps (for [{:keys [dest line]} (sort-by (juxt :line :column) (calls source))]
                           [dest (conj chain (str "L" line " " dest))])
              reached (for [hit (sinks source)]
                        (assoc hit :kind kind :label label :chain chain))]
          (recur (into (pop queue) next-steps) (conj seen source) (into hits reached))))
      hits)))

(defn finding [rule {:keys [kind label chain dest] :as hit}]
  (assoc (select-keys hit [:path :line :column]) :rule rule
         :owner (str (name kind) " " label)
         :evidence (str/join " -> " (conj chain dest))))
