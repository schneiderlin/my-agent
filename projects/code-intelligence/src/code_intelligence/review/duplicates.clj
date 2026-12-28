(ns code-intelligence.review.duplicates
  (:require [clojure.string :as str]
            [datahike.api :as d])
  (:import [java.security MessageDigest]))

(defn- expressions [form]
  (filter seq? (tree-seq #(and (coll? %) (not (and (seq? %) (#{'quote 'comment} (first %))))) seq form)))

(defn- signature [form]
  ;; Keep literals significant without putting source text in the database.
  (let [bytes (.getBytes (binding [*print-length* nil *print-level* nil *print-meta* false] (pr-str form)) "UTF-8")]
    (str (java.math.BigInteger. 1 (.digest (MessageDigest/getInstance "SHA-256") bytes)))))

(defn facts [path ns-name forms]
  (for [form forms :when (and ns-name (seq? form) (#{'defn 'defn-} (first form)))
        :let [body (vec (drop-while #(or (string? %) (map? %)) (drop 2 form)))
              calls (expressions body)
              whole (when (>= (count calls) 8) (signature body))]
        [kind site key] (concat
                         (when whole [[:body form whole]])
                         (for [x calls :when (and (#{'and 'or} (first x)) (:row (meta x))
                                                 (>= (count (expressions x)) 6))]
                           [:predicate x (signature x)]))]
    {:copy-kind kind :copy-key key :whole (or whole "") :module (str ns-name)
     :path path :owner (str ns-name "/" (second form)) :line (:row (meta site)) :column (:col (meta site))}))

(defn findings [db]
  (let [sites (d/q '[:find [(pull ?e [*]) ...] :where [?e :copy-key]] db)]
    (distinct
     (for [[[kind _] copies] (group-by (juxt :copy-kind :copy-key) sites)
           :when (and (> (count (set (map :module copies))) 1)
                      (or (= :body kind) (some #(empty? (:whole %)) copies)
                          (> (count (set (map :whole copies))) 1)))
           :let [members (sort-by (juxt :path :line :column)
                                  (distinct (map #(select-keys % [:path :owner :line :column]) copies)))
                 locations (map #(str (:owner %) " @ " (:path %) ":" (:line %) ":" (:column %)) members)]]
       (assoc (first members)
              :rule :duplicate-logic :subject (str (name kind) " " (str/join ", " locations))
              :evidence (str (name kind) " copies " (count members) " | " (str/join "; " (rest locations))))))))
