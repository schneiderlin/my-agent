(ns code-intelligence.review.cohesion
  (:require [clojure.set :as set]
            [clojure.string :as str]))

(defn- position [x] [(:row (meta x)) (:col (meta x))])

(defn- dependencies [{:keys [bindings uses]} nodes]
  (let [positions (map position (filter symbol? nodes))]
    ;; Callback parameters and nested locals are internal to this expression.
    (set/difference (set (keep uses positions)) (set (keep bindings positions)))))

(defn- slice [ids deps later end]
  (let [outputs (set/intersection (ids end) later)]
    (when (= 1 (count outputs))
      (loop [i (dec end) needed (deps end) outside later indices (list end) best nil]
        (if (neg? i)
          best
          ;; A skipped binding is another consumer. Never hide its dependencies
          ;; inside the group, including sibling names from one destructuring.
          (if (or (not-any? needed (ids i)) (some outside (ids i)))
            (recur (dec i) needed (into outside (deps i)) indices best)
            (let [inputs (into (set/difference needed (ids i)) (deps i))
                  selected (conj indices i)]
              (recur (dec i) inputs outside selected
                     (if (and (>= (count selected) 3) (<= 1 (count inputs) 2))
                       {:indices selected :output (first outputs) :inputs inputs} best)))))))))

(defn binding-graph [code {:keys [bindings names] :as refs} [_ pairs & body]]
  (when (vector? pairs)
    (let [lhs (vec (take-nth 2 pairs))]
      {:names names :lines (mapv (comp :row meta) lhs)
       :ids (mapv #(into #{} (keep (comp bindings position)) (code %)) lhs)
       :deps (mapv #(dependencies refs (code %)) (partition 2 pairs))
       :consumers (dependencies refs (code body))})))

(defn- connected [neighbors start]
  (loop [seen #{} frontier #{start}]
    (if (empty? frontier)
      seen
      (recur (into seen frontier) (set/difference (set (mapcat neighbors frontier)) seen frontier)))))

(defn independent-groups [{:keys [names ids deps consumers]}]
  (when (>= (count ids) 5)
    ;; Vertices are binding pairs. Shared parameters outside this let are not edges.
    (let [pair (into {} (for [[i xs] (map-indexed vector ids) x xs] [x i]))
          edges (for [[i xs] (map-indexed vector deps) j (keep pair xs)] [i j])
          neighbors (reduce (fn [m [i j]] (-> m (update i conj j) (update j conj i))) {} edges)
          groups (->> (keep pair consumers) (map #(connected neighbors %)) distinct
                      (filter #(>= (count %) 2)) (sort-by #(apply min %)))
          label #(str/join ", " (mapcat (fn [i] (sort (map (comp str names) (ids i)))) (sort %)))]
      (when (>= (count groups) 2)
        {:rule :independent-bindings :evidence (str/join " | " (map label groups))}))))

(defn finding [{:keys [names lines ids deps consumers]}]
  (when (>= (count ids) 3)
    (let [later (vec (reverse (reductions into consumers (reverse (rest deps)))))
          slices (keep #(slice ids deps (later %) %) (range 2 (count ids)))
          labels #(str/join ", " (sort (map (comp str names) %)))]
      (when-let [{:keys [indices output inputs]} (first (sort-by (comp - count :indices) slices))]
        {:rule :local-cohesion
         :evidence (str "inputs " (labels inputs)
                        " | bindings " (str/join ", " (map (comp labels ids) indices))
                        " | output " (names output) " L" (lines (last indices))
                        (when (> (inc (- (last indices) (first indices))) (count indices))
                          " | non-contiguous"))}))))
