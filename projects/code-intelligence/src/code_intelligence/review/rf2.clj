(ns code-intelligence.review.rf2
  (:require [code-intelligence.review.call-path :as path]
            [code-intelligence.review.state :as state]
            [datahike.api :as d]))

(def registrations
  '{re-frame.core/reg-event :event re-frame.core/reg-event-db :event re-frame.core/reg-event-fx :event
    re-frame.core/reg-sub :sub re-frame.core/reg-view :view re-frame.core/reg-view* :view
    re-frame.core/reg-fx :fx re-frame.core/reg-cofx :cofx})

(def operations
  '{cljs.core/random-uuid :nondeterminism cljs.core/rand :nondeterminism cljs.core/rand-int :nondeterminism
    js/Date.now :nondeterminism js/Math.random :nondeterminism js/performance.now :nondeterminism
    js/fetch :network js/setTimeout :timer js/setInterval :timer
    js/localStorage :storage js/sessionStorage :storage
    re-frame.core/dispatch :dispatch re-frame.core/dispatch-sync :dispatch
    re-frame.core/subscribe :subscribe})

(defn- position [x] [(:row (meta x)) (:col (meta x))])

(defn- code? [x]
  (and (coll? x) (not (and (seq? x) (#{'quote 'comment} (first x))))))

(defn facts [path ns-name forms usages frame-db]
  (let [resolve-at #(get usages (position %))
        boundary? #(and (seq? %) (symbol? (first %)) (registrations (resolve-at (first %))))]
    (concat
     (state/globals path ns-name forms resolve-at)
     (for [form (tree-seq #(and (code? %) (not (boundary? %))) seq (vec forms))
           :when (and (seq? form) (symbol? (first form)))
           :let [kind (registrations (resolve-at (first form)))
                 helper? (#{'defn 'defn-} (first form))]
           :when (or kind helper?)
           :let [owner (if kind (str path ":" (first (position form)) ":" (second form))
                           (str ns-name "/" (second form)))
                 body (if (and kind (not= :view kind)) (last form) (drop 2 form))
                 nodes (tree-seq #(and (code? %) (not (boundary? %))) seq body)]
           fact (concat [(if kind {:entry owner :kind kind :label (str (second form) " (" path ":" (:row (meta form)) ")")}
                             {:helper owner})]
                        (for [x nodes [site access] (state/accesses ns-name x resolve-at frame-db)
                              :let [[line column] (position site)] :when line]
                          (assoc access :source owner :path path :line line :column column))
                        (for [x nodes
                              :let [target (cond
                                             (symbol? x) (if (= "js" (namespace x)) x (resolve-at x))
                                             (and (seq? x) (= x '(.now js/Date))) 'js/Date.now)
                                    [line column] (position x)
                                    op (operations target)]
                              :when (and line target (or op (not (#{"js" "cljs.core" "re-frame.core"} (namespace target)))))]
                          (cond-> {:source owner :path path :line line :column column :dest (str target)}
                            op (assoc :operation op))))]
       fact))))

(defn- rule [kind operation]
  (cond
    (#{:fx :cofx} kind) nil
    (= operation :foreign-write) :rf2-foreign-write
    (= operation :foreign-read) :rf2-foreign-read
    (= kind :view) (when (= operation :network) :rf2-view-network)
    (= operation :nondeterminism) :rf2-unrecorded-input
    (#{:subscribe :dispatch} operation) :rf2-ambient-frame
    :else :rf2-inline-io))

(defn- finding [{:keys [kind operation] :as hit}]
  (when operation
    (when-let [id (rule kind operation)] (path/finding id hit))))

(defn findings [db]
  (let [calls (d/q '[:find [(pull ?e [*]) ...] :where [?e :dest ?fn] [?h :helper ?fn]] db)
        sinks (concat (d/q '[:find [(pull ?e [*]) ...] :where [?e :operation]] db) (state/atom-sinks db))
        entries (d/q '[:find ?entry ?kind ?label :where [?e :entry ?entry] [?e :kind ?kind] [?e :label ?label]] db)
        traces (mapcat (partial path/trace (group-by :source calls) (group-by :source sinks)) entries)]
    (concat (keep finding traces) (state/atom-findings db (filter :atom-access traces)))))
