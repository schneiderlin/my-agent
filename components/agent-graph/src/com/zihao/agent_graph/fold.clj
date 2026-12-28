(ns com.zihao.agent-graph.fold
  "Project account assertions in the order each identity was first recorded."
  (:require [clojure.string :as str]))

(defn unique-strings [values] (vec (distinct (remove nil? values))))

(def ^:private location (juxt :chat-id :message-id))

(defn same-point? [a b] (= (location a) (location b)))

(defn unique-points [points]
  (let [by-location (group-by location points)]
    (mapv (comp first by-location) (distinct (map location points)))))

(defn chain-key [premises conclusion]
  (str (str/join "+" (sort premises)) ">" conclusion))

;; Storage ids are opaque, so never use a delimiter string as a database key.
(def derivation (juxt :conclusion (comp set :premises)))

(defn- project [key-fn rows]
  (let [by-key (group-by key-fn rows)]
    (mapv (fn [k]
            (let [[original & more :as history] (by-key k)
                  evidence (unique-points (mapcat :provenance history))]
              (cond-> (assoc original :provenance evidence)
                (= key-fn :id)
                (assoc :aliases
                       (unique-strings
                        (concat (:aliases original)
                                (mapcat (fn [{:keys [statement aliases]}]
                                          (cond->> aliases
                                            (not= statement (:statement original)) (cons statement)))
                                        more)))))))
          (distinct (map key-fn rows)))))

(defn fold-lines [nodes chains]
  {:nodes (project :id nodes) :chains (project derivation chains)})

(defn- follows? [rules {:keys [premises conclusion]}]
  ;; Forward chaining: all premises of a rule must be established together.
  (loop [known (set premises)]
    (let [next-known (reduce (fn [facts rule]
                               (if (every? facts (:premises rule))
                                 (conj facts (:conclusion rule)) facts)) known rules)]
      (cond (contains? next-known conclusion) true
            (= known next-known) false
            :else (recur next-known)))))

(defn simplify-chains
  ([chains] (simplify-chains [] chains))
  ([history candidates]
   ;; Test only new rules. Historical arguments can prove a shortcut but cannot
   ;; themselves be removed by extraction. Preserve every citation of a kept rule.
   (let [rules (map first (vals (group-by derivation candidates)))
         kept (reduce (fn [remaining rule]
                        (let [others (disj remaining rule)]
                          (if (follows? (concat history others) rule) others remaining)))
                      (set rules)
                      (sort-by (juxt (comp - count :premises) :id) rules))
         wanted (set (map derivation kept))]
     (filterv (comp wanted derivation) candidates))))
