(ns com.zihao.agent-db.interface
  "One local store per host. Only the host supplies migrations and initial data."
  (:require [clojure.java.io :as io]
            [com.zihao.agent-db.interface.schema :as storage]
            [datalevin.core :as d]))

(def options {:closed-schema? true :validate-data? true :wal? false})

(defn retract-targets! [tx ids]
  ;; Remove derived tuples before Datalevin nulls their target ref. Both
  ;; writes belong to the caller's transaction, including any tombstone.
  (let [targets (vec ids)]
    (when (:chunk/target (d/schema tx))
      (let [chunks (for [id targets dt (d/datoms @tx :ave :chunk/target id)]
                     [:db/retractEntity (:e dt)])]
        (when (seq chunks) (d/transact! tx (vec chunks)))))
    (when (seq targets) (d/transact! tx (mapv #(vector :db/retractEntity %) targets)))))

(defn schema [declarations]
  (reduce (fn [acc part]
            (reduce-kv (fn [m attr spec]
                         (when (or (contains? m attr) (= "db" (namespace attr)))
                           (throw (ex-info "Duplicate or reserved attribute" {:attribute attr})))
                         (assoc m attr spec)) acc part))
          storage/schema declarations))

(defn layout [root]
  (let [dir (io/file root)
        names (set (.list dir))
        legacy (filter names ["server.sqlite" "accounts.sqlite" "models.sqlite"])]
    (cond
      (not (.exists dir)) :fresh
      (nil? (.list dir)) :incomplete
      (empty? names) :fresh
      (and (= 3 (count legacy)) (not (names "data.mdb"))
           (every? #(pos? (.length (io/file dir %))) legacy)) :legacy
      (and (empty? legacy) (every? #(pos? (.length (io/file dir %))) ["data.mdb" "VERSION"])) :candidate
      :else :incomplete)))

(defn- check-mode! [conn]
  (let [flags (d/get-env-flags (d/datalog-kv conn))]
    (when (or (not= options (select-keys (d/opts conn) (keys options)))
              (some #{:rdonly-env :nosync :nometasync :mapasync} flags))
      (throw (ex-info "Unexpected database mode" {:flags flags})))))

(defn- actual-schema [conn]
  (let [attrs (d/schema conn)]
    (into {} (for [[attr spec] attrs
                   :when (not (#{:db/created-at :db/updated-at :db/fn :db/ident :db/udf} attr))]
               [attr (cond-> (dissoc spec :db/aid)
                       (and (:db/tupleAttrs spec)
                            (= (:db/tupleTypes spec) (mapv (comp :db/valueType attrs) (:db/tupleAttrs spec))))
                       (dissoc :db/tupleTypes))]))))

(defn- upgrade! [conn expected migrations]
  (let [actual (actual-schema conn)]
    (when-not (= (:store/key expected) (:store/key actual))
      (throw (ex-info "Unknown database" {})))
    (let [version (:store/version (d/pull @conn [:store/version] [:store/key :main]))
          latest (inc (count migrations))]
      (when-not (and (pos-int? version) (<= version latest))
        (throw (ex-info "Missing or unsupported store version" {:version version})))
      (let [pending (drop (dec version) migrations)
            renamed (reduce (fn [m {:keys [rename]}]
                              (reduce-kv (fn [m old new]
                                           (cond
                                             (and (contains? m old) (not (contains? m new)))
                                             (-> m (assoc new (get m old)) (dissoc old))
                                             (and (contains? m new) (not (contains? m old))) m
                                             :else (throw (ex-info "Ambiguous rename" {:attribute old}))))
                                         m rename)) actual pending)]
        (doseq [[attr spec] renamed]
          (when-not (= spec (expected attr))
            (throw (ex-info "Unknown or incompatible attribute" {:attribute attr}))))
        ;; Run cutover guards before adding attributes that the old binary cannot open.
        (doseq [{:keys [preflight!]} pending :when preflight!] (preflight! @conn))
        (let [missing (apply dissoc expected (keys renamed))]
          (when (seq missing) (d/update-schema conn missing)))
        (doseq [[offset {:keys [rename transform]}] (map-indexed vector pending)]
          ;; Datalevin renames are atomic and replayable after a process stop.
          (when (seq rename) (d/update-schema conn nil nil rename))
          (d/with-transaction [tx conn]
            (d/transact! tx (conj (vec (when transform (transform @tx)))
                                  {:store/key :main :store/version (+ version offset 1)}))))))))

(defn open!
  "Initialize a new directory or validate an existing one before any schema change.
   An offline import may commit bounded batches. Without the final baseline a
   failed candidate cannot reopen and must be rebuilt in another directory."
  ([root declarations migrations initialize!] (open! root declarations migrations initialize! nil))
  ([root declarations migrations initialize! optional]
  (let [kind (layout root)
        expected (schema declarations)
        fresh? (= kind :fresh)]
    (when-not (or fresh? (and (= kind :candidate) (nil? initialize!)))
      (throw (ex-info "Unsafe target directory" {:layout kind})))
    (let [conn (if fresh? (d/create-conn (str root) expected options)
                   (d/create-conn (str root)))]
      (try
        (check-mode! conn)
        (let [expected (if (and (not fresh?) (some (d/schema conn) (keys optional)))
                         (schema (conj declarations optional)) expected)]
          (when-not fresh? (upgrade! conn expected migrations))
          (when-not (= expected (actual-schema conn))
            (throw (ex-info "Incomplete store schema" {}))))
        (when fresh?
          (when initialize! (initialize! conn))
          (d/transact! conn [{:store/key :main :store/version (inc (count migrations))}]))
        conn
        (catch Throwable t (d/close conn) (throw t)))))))

(defn close! [conn] (d/close conn))
