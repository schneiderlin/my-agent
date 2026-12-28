(ns code-intelligence.review.hiccup
  (:require [clojure.string :as str]
            [datahike.api :as d]))

(defn- label-text? [x]
  (cond
    (string? x) (not (str/blank? x))
    (symbol? x) true
    (vector? x) (and (keyword? (first x)) (re-find #"^(span|code|strong)(\.|$)" (name (first x)))
                     (some label-text? (rest x)))
    (seq? x) (case (first x)
               if (every? label-text? (drop 2 x))
               str true
               false)))

(defn- nodes [form {:keys [scope-class in-scope labeled?] :as context}]
  (let [head (when (vector? form) (first form))
        native? (and (keyword? head) (not (namespace head)))
        [tag & shorthand] (when (or native? (symbol? head)) (str/split (name head) #"\."))
        tag (some-> tag (str/split #"#") first)
        attrs (when (and tag (map? (second form))) (second form))
        own (into (set shorthand) (when (string? (:class attrs)) (str/split (:class attrs) #"\s+")))
        scoped? (or in-scope (contains? own scope-class))
        {:keys [row col]} (meta form)
        children (if tag (drop (if attrs 2 1) form) form)
        option? #(and (vector? %) (= :option (first %)))]
    (concat
     (when (and row tag
                (if (= tag "select")
                  (or (:on-change attrs) (:name attrs) (:default-value attrs) (some option? children))
                  (or attrs (and native? (or (seq shorthand) (empty? children)
                                             (#{"button" "form" "fieldset"} tag))))))
       [{:line row :column col :tag tag :native native?
         :controlled (and (contains? attrs :value) (contains? attrs :on-change))
         :type (str (get attrs :type "text"))
         :placeholder (contains? attrs :placeholder)
         :named (boolean (or labeled? (:aria-label attrs) (:aria-labelledby attrs) (:id attrs) (:title attrs)))
         :click (boolean (:on-click attrs))
         :dialog-backdrop (boolean (some #(and (vector? %) (= "dialog" (:role (second %)))) children))
         :keyboard (boolean (and (or (:on-key-down attrs) (:on-key-up attrs))
                                 (or (:tab-index attrs) (:tabIndex attrs))))
         :classes (str/join " " (sort own)) :in-scope scoped?
         :labels (boolean (some #(and (vector? %) (= :label (first %))) children))}])
     (when (and row (symbol? head) scoped?)
       [{:scope-site row :child (name head)}])
     ;; Only :children carries Hiccup here. Event payloads are not controls.
     (when-let [nested (:children (if (map? form) form attrs))]
       (nodes nested (assoc context :in-scope scoped?)))
     (when (and (sequential? form) (not (and (seq? form) (#{'quote 'comment} (first form)))))
       (let [child-context (assoc context :in-scope scoped? :labeled? (or labeled? (and (= tag "label") (some label-text? children))))]
         (mapcat #(nodes % child-context) children))))))

(defn facts [path ns-name forms refs scope-class]
  (concat
   (for [{:keys [from from-var target name row]} refs :when (and from-var target (not= "cljs.core" (namespace target)))]
     {:caller (str from "/" from-var) :target (str target) :child (str name) :site row})
   (for [form forms :when (and (seq? form) (symbol? (first form))
                               (#{"defn" "defn-" "def" "reg-view" "reg-view*" "defonce"} (name (first form))))
         fact (nodes form {:scope-class scope-class})]
     (assoc fact :path path :owner (str ns-name "/" (second form))))))

(defn- issues [{:keys [tag native controlled type placeholder named click keyboard dialog-backdrop]} callers]
  (let [field? (#{"input" "textarea" "ime-safe-input" "ime-safe-textarea"} tag)]
    (cond-> {}
      (and native (#{"button" "input" "textarea" "form" "fieldset" "select"} tag))
      (assoc :raw-control tag)
      (and native (= tag "select") (seq callers))
      (assoc :select-callers (str/join ", " (sort callers)))
      (and field? controlled (#{"text" "search" "email" "tel" "url" "password"} type))
      (assoc :ime-bypass (str tag " :value + :on-change"))
      (and field? placeholder (not named))
      (assoc :placeholder-only (str tag " without a visible literal label or explicit name"))
      (and native (#{"div" "span" "li" "tr"} tag) click (not keyboard) (not dialog-backdrop))
      (assoc :pointer-only (str tag " :on-click without both keyboard handler and tab index")))))

(defn findings [db]
  (let [refs (d/q '[:find ?target ?caller ?site :where
                    [?r :caller ?caller] [?r :site ?site] [?r :target ?target]
                    [?n :owner ?target] [?n :native true] [?n :tag "select"]] db)
        callers (reduce (fn [m [target caller row]] (update m target conj (str caller ":" row))) {} refs)]
    (for [[{:keys [owner] :as node}] (d/q '[:find (pull ?n [*]) :where [?n :tag]] db)
          [rule evidence] (issues node (callers owner))]
      (assoc (select-keys node [:path :line :column :owner]) :rule rule :evidence evidence))))
