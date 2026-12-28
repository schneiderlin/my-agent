(ns code-intelligence.review.abstraction
  (:require [clojure.string :as str]
            [datahike.api :as d]))

(defn- sql? [arg]
  (let [s (if (vector? arg) (first arg) arg)]
    (and (string? s) (re-find #"(?is)^\s*(select\s+.+?\s+from|insert\s+(?:or\s+\w+\s+)?into|update\s+\S+\s+set|delete\s+from|create\s+table)\b" s))))

(defn- category [project-prefix ns-name op target args]
  (cond
    (or (#{"Files" "java.nio.file.Files"} (namespace op))
        (#{'clojure.java.io/file 'clojure.java.io/delete-file 'clojure.java.io/make-parents
           'clojure.core/slurp 'clojure.core/spit} target)) :filesystem
    (or (= "next.jdbc" (namespace target)) (some sql? args)) :sql
    (and (namespace target) (or (= (str ns-name) (namespace target))
                                (and project-prefix (str/starts-with? (namespace target) project-prefix)))) :project))

(defn- descend? [x]
  (and (coll? x) (not (and (seq? x) (#{'quote 'comment 'defn 'defn-} (first x))))))

(defn facts [path ns-name forms usages project-prefix]
  (for [form forms :when (and (seq? form) (#{'defn 'defn-} (first form)))
        call (tree-seq descend? seq (drop 2 form))
        :when (and (seq? call) (symbol? (first call)) (descend? call))
        :let [op (first call) {:keys [row col]} (meta op)
              target (or (usages [row col]) op)]
        :when row
        :let [kind (category project-prefix ns-name op target (rest call))] :when kind]
    {:path path :owner (str ns-name "/" (second form))
     :line (:row (meta form)) :column (:col (meta form))
     :call-kind kind :callee (str target) :site row}))

(defn- evidence [calls]
  (->> calls (group-by :callee)
       (map (fn [[target sites]] (str target " L" (apply min (map :site sites)))))
       sort (str/join ", ")))

(defn findings [db]
  (let [calls (d/q '[:find [(pull ?e [*]) ...] :where [?e :call-kind]] db)]
    (for [[location sites] (group-by #(select-keys % [:path :owner :line :column]) calls)
          :let [{:keys [project sql filesystem]} (group-by :call-kind sites)
                low (concat sql filesystem)
                ;; A SQL helper may also receive a dynamically built statement.
                storage (into #{(:owner location)} (map :callee low))
                project (remove #(storage (:callee %)) project)]
          :when (and (seq low) (>= (count (set (map :callee project))) 2))]
      (assoc location :rule :mixed-abstraction
             :evidence (str (evidence project)
                            (when (seq sql) (str " | SQL: " (evidence sql)))
                            (when (seq filesystem) (str " | FS: " (evidence filesystem))))))))
