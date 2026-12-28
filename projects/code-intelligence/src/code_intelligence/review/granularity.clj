(ns code-intelligence.review.granularity
  (:require [code-intelligence.review.cohesion :as cohesion]
            [datahike.api :as d]))

(defn- code [form]
  (tree-seq #(and (coll? %) (not (and (seq? %) (#{'quote 'comment 'defn 'defn-} (first %))))) seq form))

(defn- branch [form]
  (let [case? (= 'case (first form))
        arms (map last (partition-all 2 (drop (if case? 2 1) form)))
        sizes (mapv #(count (filter (fn [x] (and (seq? x) (symbol? (first x)))) (code %))) arms)]
    (when (and (>= (count sizes) 2) (<= (apply min sizes) 2) (>= (apply max sizes) 8)
               (not-any? #{'recur} (code form)))
      {:rule :branch-asymmetry :evidence (str (first form) " arm sizes " sizes)})))

(defn facts [path ns-name forms refs]
  (for [form forms :when (and (seq? form) (#{'def 'defn 'defn-} (first form)))
        :let [function? (not= 'def (first form))]
        node (code (vec (drop 2 form))) :when (and (seq? node) (:row (meta node)))
        hit (case (first node)
              (case cond) (when function? [(branch node)])
              let (let [graph (cohesion/binding-graph code refs node)]
                    [(when function? (cohesion/finding graph)) (cohesion/independent-groups graph)])
              nil) :when hit]
    (assoc hit :path path :owner (str ns-name "/" (second form))
           :line (:row (meta node)) :column (:col (meta node)))))

(defn findings [db]
  (d/q '[:find [(pull ?e [:path :owner :line :column :rule :evidence]) ...]
         :in $ [?rule ...] :where [?e :rule ?rule] [?e :evidence]]
       db [:branch-asymmetry :local-cohesion :independent-bindings]))
