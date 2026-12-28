(ns com.zihao.my-agent-missionary.model-backfill
  "Offline repair: freeze the model selection into existing session rows.

   Sessions created before the frozen model projection existed only carry the
   selection in `sessions.metadata_edn` (`:config`). The thread list reads
   `session_summaries`, so those rows must be filled in once for hover/details
   to render a model.

   Run this only while the Server is stopped: it rewrites the durable rows the
   Server loads as its in-memory index baseline at startup. It never starts a
   session runtime, never touches execution rows, and is idempotent — a row that
   already has `:model-id` is left alone."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.service :as product]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:gen-class))

(def ^:private sql-options {:builder-fn rs/as-unqualified-lower-maps})

(defn- rows [db sql & args]
  (jdbc/execute! db (into [sql] args) sql-options))

(defn- stored-configs
  "Session id → the model selection frozen into its creation metadata."
  [db]
  (into {}
        (map (fn [{:keys [id metadata_edn]}]
               [id (:config (edn/read-string metadata_edn))]))
        (rows db "SELECT id, metadata_edn FROM sessions")))

(defn- catalogue-names
  "Model id → current user-facing name. Sessions created before the name was
   frozen would otherwise print the remote-model slug; a deleted model simply
   has no entry and falls back to the frozen fields."
  [models-db-path]
  (if-not models-db-path
    {}
    (let [models-db (jdbc/get-datasource {:dbtype "sqlite" :dbname models-db-path
                                          :busy_timeout 5000})]
      (into {}
            (keep (fn [{:keys [id config_edn]}]
                    (when-let [name (:name (edn/read-string config_edn))]
                      [id name])))
            (rows models-db "SELECT id, config_edn FROM user_models")))))

(defn model-fields
  "The `:model-id`/`:model-label` a new session row would freeze for `config`,
   given the catalogue names that still exist."
  [config catalogue-names]
  (let [model-id (:model-id config)]
    (when model-id
      {:model-id model-id
       :model-label (product/frozen-model-label
                     (assoc config :name (or (:name config) (get catalogue-names model-id))))})))

(defn- backfill-row!
  "Classify one session row and write it when it still lacks the model fields."
  [db {:keys [dry-run?]} id config catalogue-names]
  (let [fields (model-fields config catalogue-names)]
    (sqlite/with-write-transaction [tx db]
      (let [summary (some-> (first (jdbc/execute! tx
                                                  ["SELECT summary_edn FROM session_summaries WHERE id = ?" id]
                                                  sql-options))
                            :summary_edn
                            edn/read-string)]
        (cond
          (nil? summary) :missing-summary
          (some? (:model-id summary)) :already-frozen
          (nil? fields) :no-frozen-model
          dry-run? :would-update
          :else (do (jdbc/execute! tx ["UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
                                       (pr-str (merge summary fields)) id])
                    :updated))))))

(defn backfill!
  "Fill `:model-id`/`:model-label` for every session row that predates the
   frozen model projection. `models-db-path` is optional; without it the label
   falls back to the frozen `:remote-model` instead of the catalogue name.

   Returns a report map of counts plus the ids that had no frozen model at all."
  ([server-db-path] (backfill! server-db-path nil {}))
  ([server-db-path models-db-path options]
   (let [db (store/open! server-db-path)
         configs (stored-configs db)
         catalogue-names (catalogue-names models-db-path)
         outcomes (into {}
                        (map (fn [[id config]]
                               [id (backfill-row! db options id config catalogue-names)]))
                        configs)]
       {:server-db server-db-path
        :sessions (count outcomes)
        :updated (count (filter #(= :updated (val %)) outcomes))
        :would-update (count (filter #(= :would-update (val %)) outcomes))
        :already-frozen (count (filter #(= :already-frozen (val %)) outcomes))
        :no-frozen-model (vec (keep (fn [[id outcome]] (when (= :no-frozen-model outcome) id))
                                    outcomes))
        :missing-summary (vec (keep (fn [[id outcome]] (when (= :missing-summary outcome) id))
                                    outcomes))})))

(defn -main
  "Usage: clojure -M:baml -m com.zihao.my-agent-missionary.model-backfill \\
            <server.sqlite> [models.sqlite] [--dry-run]

   Run with the Server stopped, then restart it so the index snapshot carries
   the frozen model fields. `--dry-run` may appear anywhere; the positional
   arguments are the server database and the optional models database."
  [& args]
  (let [dry-run? (boolean (some #{"--dry-run"} args))
        [server-db models-db] (remove #(str/starts-with? % "--") args)
        _ (when-not server-db
            (binding [*out* *err*]
              (println "Usage: <server.sqlite> [models.sqlite] [--dry-run]"))
            (System/exit 2))
        report (backfill! server-db models-db {:dry-run? dry-run?})]
    (println (pr-str report))
    (when (seq (:missing-summary report))
      (binding [*out* *err*]
        (println "Sessions without a summary row (skipped):"
                 (pr-str (:missing-summary report)))))))
