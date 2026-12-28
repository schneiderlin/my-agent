(ns code-intelligence.review.state
  (:require [clojure.string :as str]
            [datahike.api :as d]))

(defn globals [path ns-name forms resolve-at]
  (for [form forms
        :when (and (seq? form) (#{'def 'defonce} (first form)))
        :let [init (last form)]
        :when (and (seq? init) (#{'cljs.core/atom 'reagent.core/atom} (resolve-at (first init))))]
    {:global (str ns-name "/" (second form)) :path path
     :line (:row (meta form)) :column (:col (meta form))}))

(def writes '#{assoc assoc-in update update-in dissoc})

(defn- db-base? [x resolve-at frame-db]
  (or (= 'db x)
      (and (seq? x)
           (or (= :db (first x))
               (and frame-db (= frame-db (resolve-at (first x))))
               (and (writes (first x)) (db-base? (second x) resolve-at frame-db))))))

(defn- db-access [ns-name form threaded?]
  (let [[op arg k] form
        read? (or (keyword? op) (#{'get 'get-in} op))
        key (cond (keyword? op) op threaded? arg :else k)
        root (if (vector? key) (first key) key)]
    (when (and (qualified-keyword? root)
               (not= (str ns-name) (namespace root))
               (or read? (writes op)))
      {:operation (if read? :foreign-read :foreign-write) :dest (str root)})))

(defn accesses [ns-name x resolve-at frame-db]
  (when (seq? x)
    (let [[op arg] x
          db? (db-base? arg resolve-at frame-db)
          steps (when db?
                  (case op -> (drop 2 x) cond-> (take-nth 2 (drop 3 x)) nil))
          access (cond
                   (or (#{'deref 'clojure.core/deref 'cljs.core/deref} op)
                       (= 'cljs.core/deref (resolve-at op))) :read
                   (#{'cljs.core/reset! 'cljs.core/swap! 'cljs.core/compare-and-set!
                      'cljs.core/reset-vals! 'cljs.core/swap-vals!} (resolve-at op)) :write)]
      (concat
       (when (and access (symbol? arg) (resolve-at arg))
         [[x {:atom-access access :dest (str (resolve-at arg))}]])
       (when-let [fact (and db? (db-access ns-name x false))] [[x fact]])
       (for [step steps :when (seq? step) :let [fact (db-access ns-name step true)] :when fact]
         [step fact])))))

(defn atom-sinks [db]
  (d/q '[:find [(pull ?use [*]) ...] :where
         [?a :global ?id] [?use :dest ?id] [?use :atom-access]] db))

(defn atom-findings [db traces]
  (let [by-atom (group-by :dest traces)]
    (for [{:keys [global] :as definition} (d/q '[:find [(pull ?a [*]) ...] :where [?a :global]] db)
          :let [uses (by-atom global) layers (set (map :kind uses))
                handler? (some layers [:event :sub])]
          :when (or handler? (and (> (count layers) 1) (some #(= :write (:atom-access %)) uses)))]
      (assoc (select-keys definition [:path :line :column])
             :rule (if handler? :rf2-handler-atom :rf2-shared-atom) :owner global
             :evidence (->> uses
                            (map #(str (name (:kind %)) " " (name (:atom-access %)) " " (:path %) ":" (:line %)))
                            distinct sort (str/join "; "))))))
