(ns com.zihao.agent-memory.query
  (:require [clojure.string :as str]
            [datalevin.core :as d]
            [datalevin.query.resolve :as resolver]))

(defn attr? [k]
  (and (qualified-keyword? k) (not (#{"db" "db.fn" "memory.store"} (namespace k)))))

(defn- variable? [x]
  (and (simple-symbol? x) (str/starts-with? (name x) "?")))

(defn- scalar? [x]
  (or (nil? x) (string? x) (keyword? x) (boolean? x) (number? x) (uuid? x) (inst? x)))

;; Server-safe still includes indirect calls, nested queries and unbounded generators.
(def ^:private functions
  '#{= == != not= < <= > >= + - * / quot rem mod inc dec min max compare
     zero? pos? neg? even? odd? true? false? nil? some? not and or
     count empty? contains? get name namespace subs like not-like})

(defn- projection? [x]
  (or (variable? x)
      (and (seq? x) (variable? (second x))
           (if (= 'pull (first x))
             (and (= 3 (count x)) (vector? (last x)) (every? attr? (last x)))
             (and (= 2 (count x))
                  (contains? '#{sum avg min max count count-distinct median variance stddev}
                             (first x)))))))

(defn- expression? [[call out :as clause] params]
  (let [[op & args] call]
    (if (= 'fulltext op)
      (let [[db text] args
            s (get params text text)]
        (and (= 2 (count clause)) (= 2 (count args)) (= '$ db)
             (string? s) (<= 1 (count s) 512)
             (vector? out) (= 1 (count out)) (vector? (first out))
             (= 3 (count (first out))) (every? #(or (= '_ %) (variable? %)) (first out))))
      (and (contains? functions op)
           (or (= 1 (count clause)) (and (= 2 (count clause)) (variable? out)))
           (every? #(or (variable? %) (scalar? %)) args)))))

(defn- clause? [c params depth]
  (and (< depth 12)
       (cond
         (seq? c) (and (contains? '#{and or not} (first c)) (next c)
                       (every? #(clause? % params (inc depth)) (rest c)))
         (vector? c)
         (let [[e a v] c]
           (if (seq? e)
             (expression? c params)
             (and (= 3 (count c)) (attr? a) (or (variable? e) (pos-int? e) (= '_ e))
                  (or (variable? v) (= '_ v) (scalar? v)))))
         :else false)))

(defn execute [conn query inputs]
  (when-not (and (vector? query) (= :find (first query)))
    (throw (ex-info "Expected [:find ... :where ...]" {})))
  (let [[finds tail] (split-with projection? (rest query))
        [params clauses] (if (and (= :in (first tail)) (= '$ (second tail)))
                           (split-with variable? (drop 2 tail))
                           [[] tail])
        bindings (zipmap params inputs)]
    (when-not (and (seq finds) (= (count bindings) (count params) (count inputs))
                   (every? scalar? inputs) (= :where (first clauses)) (next clauses)
                   (every? #(clause? % bindings 0) (rest clauses)))
      (throw (ex-info "Unsupported memory query: use :find projections [:in $ ?vars] :where clauses and scalar inputs"
                      {:error :memory/query})))
    ;; Internal Datalevin API: keep the binding local to this account's read.
    (binding [resolver/*resolver-mode* :server-safe]
      (apply d/q (into query [:limit 100 :timeout 1500]) @conn inputs))))