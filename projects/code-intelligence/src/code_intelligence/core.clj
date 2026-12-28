(ns code-intelligence.core
  (:require [clojure.string :as str]
            [code-intelligence.clojure-facts :as clj]
            [datahike.api :as d]
            [datahike.experimental.versioning :as version])
  (:import [code_intelligence JavaFacts]))

(def profile "javac21/kondo-2026.08.04/v1")
(defonce ^:private root
  (delay (let [cfg {:store {:backend :memory :id (random-uuid)} :keep-history? false :schema-flexibility :read}]
           (d/create-database cfg) (d/connect cfg))))
(defonce ^:private branches (atom []))

(defn- branch [scope]
  (or (some #(when (= scope (:scope %)) %) @branches)
      (let [id (keyword (str (random-uuid))) conn @root]
        (when (= 4 (count @branches))
          (version/delete-branch! conn (:id (first @branches)))
          (swap! branches #(vec (rest %))))
        (version/branch! conn :db id)
        (let [entry {:scope scope :id id :units (atom [])
                     :base (version/branch-as-db (:store @conn) id)}]
          (swap! branches conj entry) entry))))

;; The worker serializes publication. Rebuild from the empty branch value so
;; the new unit cannot see facts from a removed file or an older profile.
(defn- publish [{:keys [scope snapshot files path]} rule extract]
  (let [{:keys [base units]} (branch scope)
        key [rule snapshot path (mapv (juxt :path :blob) files)]]
    (or (some (fn [[k db]] (when (= k key) db)) @units)
        (let [unit (str (random-uuid))
              tx (map-indexed (fn [i fact] (assoc fact :db/id (- -1 i) :unit unit :caller path)) (extract))
              db (if (seq tx) (d/db-with base (vec tx)) base)]
          (swap! units #(vec (take 2 (cons [key db] %)))) db))))

(defn- java-requests [text]
  (let [package (second (re-find #"\bpackage\s+([\w.]+)\s*;" text))
        imports (map second (re-seq #"\bimport\s+(?:static\s+)?([\w.]+)\s*;" text))]
    (distinct (concat (for [s imports] (str (str/replace s "." "/") ".java"))
                      (for [s (distinct (re-seq #"\b[A-Z][\w$]*\b" text))]
                        (str (when package (str (str/replace package "." "/") "/")) s ".java"))))))

(defn- java-facts [files path]
  ;; javac otherwise silently chooses one of two source roots for the same type.
  (let [groups (vals (group-by (fn [{:keys [path text]}]
                                 [(second (re-find #"\bpackage\s+([\w.]+)\s*;" text))
                                  (last (str/split path #"/"))]) (rest files)))
        variants (reduce (fn [sets group]
                           (when (> (* (count sets) (count group)) 8)
                             (throw (ex-info "Too many competing roots" {})))
                           (vec (for [s sets f group] (conj s f)))) [[(first files)]] groups)]
    (for [inputs variants
          [row col width target line column signature kind]
          (JavaFacts/extract (into {} (map (juxt :path :text) inputs)) path)]
    {:row row :col col :end (+ col width) :path target :line line :column column
     :signature signature :variant "java" :evidence kind})))

(defn- results [targets]
  (let [items (->> targets (group-by (juxt :path :line :column :signature)) vals
                   (map #(assoc (first %) :variant (str/join "/" (sort (distinct (map :variant %))))))
                   (sort-by (juxt :path :line :column)) vec)]
    (case (count items)
      0 {:status "unresolved" :reason "no-reliable-source"}
      1 {:status "resolved" :targets items}
      {:status "candidates" :targets items})))

(defn query [{:keys [path line column files discover] :as request}]
  (let [java? (str/ends-with? path ".java")
        refs (when (and discover (not java?)) (clj/uses (clj/facts profile (first files)) line column))]
    (if discover
      {:need (vec (take 2048 (if java? (java-requests (:text (first files))) (clj/requests refs))))}
      (let [db (publish request profile #(if java? (java-facts files path) (clj/resolutions profile files)))
            ids (d/q '[:find [?e ...] :in $ ?row ?x :where [?e :row ?row]
                       [?e :col ?a] [?e :end ?b] [(<= ?a ?x)] [(< ?x ?b)]] db line column)]
        (results (d/pull-many db [:path :line :column :signature :variant :evidence] ids))))))
