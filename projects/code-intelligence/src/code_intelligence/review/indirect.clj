(ns code-intelligence.review.indirect
  (:require [clojure.string :as str]
            [datahike.api :as d]))

(defn- site [{:keys [line] :code/keys [from]}]
  (str from " L" line " -> "))

(defn- hit [rule ref evidence]
  (assoc (select-keys ref [:path :line :column])
         :rule rule :owner (:code/from ref) :evidence evidence))

(defn- storage-paths [db callers]
  (let [sites (d/q '[:find ?owner ?site ?kind ?callee
                     :in $ [?kind ...] :where [?e :call-kind ?kind] [?e :owner ?owner]
                     [?e :site ?site] [?e :callee ?callee]] db [:sql :filesystem])
        sinks (into (sorted-map) (for [[owner line kind callee] (reverse (sort sites))]
                                   [owner (str owner " L" line " -> " (name kind) ": " callee)]))]
    ;; Reverse breadth-first traversal: keep one shortest path per entry, including cycles.
    (loop [depth 1 seen (set (keys sinks)) frontier sinks hits []]
      (if (or (> depth 3) (empty? frontier))
        hits
        (let [paths (into (sorted-map)
                          (for [[target suffix] frontier
                                {:code/keys [from] :as ref} (callers [:clj target])
                                :when (not (seen from))]
                            [from (hit :indirect-storage ref (str (site ref) suffix))]))]
          (recur (inc depth) (into seen (keys paths)) (update-vals paths :evidence)
                 (into hits (for [[owner path] paths
                                  :when (not (or (str/ends-with? owner "!")
                                                 (str/includes? owner ".interface/")))] path))))))))

(defn- atom-paths [db callers]
  (for [global (d/q '[:find [?g ...] :where [?e :global ?g]] db)
        middle (callers [:cljs global])
        entry (callers [:cljs (:code/from middle)])]
    (assoc (hit :indirect-atom entry (str (site entry) (site middle) global))
           :subject (str (:code/from entry) " @ " (:path entry) ":" (:line entry) ":" (:column entry)
                         " via " (site middle) global))))

(defn findings [db references]
  (let [callers (group-by (juxt :lang :code/refers) (filter :code/from references))]
    (concat (storage-paths db callers) (atom-paths db callers))))
