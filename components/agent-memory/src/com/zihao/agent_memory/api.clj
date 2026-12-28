(ns com.zihao.agent-memory.api
  (:require [clojure.string :as str]
            [com.zihao.agent-memory.query :as query]
            [com.zihao.agent-memory.store :as store]
            [datalevin.core :as d]))

(defn- check [ok message]
  (when-not ok (throw (ex-info message {}))))

(def ^:private attr? query/attr?)

(defn- q
  "[query & inputs] Vector Datalog, scalar :in $ ?vars, joins, and/or/not, comparisons, arithmetic, like/not-like, aggregates, (pull ?e [:memory/content]), [(fulltext $ ?text) [[?e _ ?s]]]. Example: (mem/q '[:find (count ?e) :in $ ?p :where [?e :memory/content ?s] [(like ?s ?p)]] \"%word%\"). 100 rows, 1500ms."
  [conn query & inputs]
  (query/execute conn query inputs))

(defn- pull
  "[pattern eid] Flat attribute vector or '[*], numeric entity id."
  [conn pattern eid]
  (check (and (pos-int? eid) (vector? pattern)
              (or (= '[*] pattern) (every? attr? pattern))) "Expected flat pull and numeric id")
  (when-let [result (d/pull @conn pattern eid)]
    (into {} (filter (fn [[k _]] (or (= :db/id k) (attr? k)))) result)))

(defn- transact!
  "[tx] Vector of entity maps (upsert by string :memory/id) or [:db/retract eid attr value]. Each call commits immediately."
  [conn tx]
  (check (and (vector? tx) (<= 1 (count tx) 100)
              (every? (fn [entry]
                        (cond
                          (map? entry) (every? #(or (= :db/id %) (attr? %)) (keys entry))
                          (vector? entry) (and (= 4 (count entry)) (= :db/retract (first entry))
                                               (pos-int? (second entry)) (attr? (nth entry 2))))) tx))
         "Expected entity maps or [:db/retract eid attr value]")
  (let [marker (:e (first (d/datoms @conn :ave :memory.store/initialized? true)))]
    (check marker "Missing memory initialization marker")
    (doseq [item (tree-seq coll? seq tx)]
      (when (map? item)
        (check (and (not (contains? item :memory.store/initialized?))
                    (or (not (contains? item :db/id))
                        (and (int? (:db/id item)) (not= marker (:db/id item)))))
               "Expected numeric, non-system entity id"))
      (when (qualified-keyword? item)
        (check (not (str/starts-with? (name item) "_")) "Reverse attributes are not writable")))
    (check (not-any? #(and (vector? %) (= marker (second %))) tx) "Protected memory entity"))
  (let [report (d/transact! conn tx)]
    {:changes (count (:tx-data report))}))

(defn- schema
  "[] or [keyword-namespace] Inspect attributes, e.g. (mem/schema :memory)."
  [conn & [ns-key]]
  (into {} (filter (fn [[k _]] (and (attr? k) (or (nil? ns-key) (= (name ns-key) (namespace k))))))
        (d/schema conn)))

(defn- update-schema!
  "[attrs] Add new attributes only: {:lesson/body {:db/valueType :db.type/string}}."
  [conn attrs] (store/extend! conn attrs))

(defn- search "[text] Full-text search, top ten snippets." [conn text] (store/search conn text))

(def ^:private db-ops
  (into {} (map (fn [v] [(str (:name (meta v))) v]))
        [#'schema #'q #'pull #'search #'transact! #'update-schema!]))

(def history-docs
  {"threads" "[opts] Account Threads, newest first; :max-rows, :include-archived, :include-forks."
   "read-thread" "[id opts] Bounded history; :turn, :round, :detail (e.g. \"full\"), :since."
   "resolve-location" "[location opts] Read source at {:thread-id ... :row-id ...}; :before, :after, :max-chars."})

(defn docs [history?]
  (let [entries (merge (sorted-map) (update-vals db-ops (comp :doc meta))
                       (when history? history-docs))]
    (str/join "\n" (for [[op doc] entries] (str "mem/" op " " doc)))))

(defn dispatch [connection uid op args]
  (let [f (db-ops op)]
    (check f "Unknown memory operation")
    (check (and (vector? args)
                (case op
                  "schema" (or (empty? args) (and (= 1 (count args)) (keyword? (first args))))
                  "q" (seq args)
                  "pull" (= 2 (count args))
                  (= 1 (count args)))) "Invalid memory operation arguments")
    (apply f (connection uid) args)))

(defn bind-ops [invoke history]
  (into (select-keys (update-keys history name) (keys history-docs))
        (for [op (keys db-ops)] [op (fn [& args] (invoke op (vec args)))])))

(defn operations [conn history]
  (bind-ops #(dispatch (constantly conn) nil %1 %2) history))
