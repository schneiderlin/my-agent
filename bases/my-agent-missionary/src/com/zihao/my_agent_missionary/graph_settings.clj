(ns com.zihao.my-agent-missionary.graph-settings
  "Per-account extraction configuration and terminal extraction history.

   SQLite stores model choices and costs separately from account graph files.

   A slot holds a *stable* model id, resolved again at call time, so editing or
   replacing the catalogue row changes what the next extraction uses. That is the
   opposite of a Thread's frozen model config, which must keep rendering the
   selection it was created with."
  (:require [clojure.edn :as edn]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(def ^:private options {:builder-fn rs/as-unqualified-lower-maps})

(def history-limit
  "How many finished runs one account keeps in its read model. Terminal history
   is a debugging and retry surface, not an audit log."
  50)

(defn- invalid!
  [code message]
  (throw (ex-info message {:status 422 :code code})))

(defn- text
  [value]
  (when (and (string? value) (not (empty? value))) value))

(defn service
  "Extraction settings over the Server database and the caller's model catalogue.

   The catalogue is the only authority on which model ids exist, so saving a slot
   validates it there instead of trusting the client."
  [db catalogue]
  (sqlite/with-write-lock db
    (jdbc/execute! db ["CREATE TABLE IF NOT EXISTS graph_model_slots (
                         user_id TEXT PRIMARY KEY,
                         extractor_model_id TEXT,
                         auditor_model_id TEXT,
                         updated_at INTEGER NOT NULL)"])
    (jdbc/execute! db ["CREATE TABLE IF NOT EXISTS graph_run_history (
                         id TEXT PRIMARY KEY,
                         user_id TEXT NOT NULL,
                         source_id TEXT NOT NULL,
                         kind TEXT NOT NULL,
                         label TEXT,
                         status TEXT NOT NULL,
                         started_at INTEGER NOT NULL,
                         duration_ms INTEGER NOT NULL,
                         stages_edn TEXT NOT NULL,
                         error TEXT,
                         retryable INTEGER NOT NULL,
                         recorded_at INTEGER NOT NULL)"])
    (jdbc/execute! db ["CREATE INDEX IF NOT EXISTS graph_run_history_user
                        ON graph_run_history(user_id, recorded_at)"])
    ;; A run's refusal code is its own fact, not part of its message: the panel
    ;; and a retry decision read the code, a reader reads the message. The column
    ;; arrived after the table, so adding it is guarded by what the table already
    ;; has rather than by a migration number.
    (when-not (some #(= "code" (:name %))
                    (jdbc/execute! db ["PRAGMA table_info(graph_run_history)"]
                                   {:builder-fn rs/as-unqualified-lower-maps}))
      (jdbc/execute! db ["ALTER TABLE graph_run_history ADD COLUMN code TEXT"])))
  (letfn [(slots [db uid]
            (let [row (jdbc/execute-one! db
                                         ["SELECT extractor_model_id, auditor_model_id
                                           FROM graph_model_slots WHERE user_id=?" uid]
                                         options)]
              {:extractor (:extractor_model_id row)
               :auditor (:auditor_model_id row)}))
          (known? [uid id]
            (boolean (some #(= id (:id %)) (models/list-models catalogue uid))))
          (checked-slot [uid role id]
            (if-let [id (text id)]
              (if (known? uid id)
                id
                (invalid! :model_not_found
                          (str "That " role " model is not in this account's catalogue")))
              nil))
          (history-row [{:keys [id source-id kind label status started-at duration-ms
                                stages error code retryable]}]
            {:id id
             :source-id source-id
             :kind kind
             :label (text label)
             :status status
             :started-at started-at
             :duration-ms duration-ms
             :stages (or stages {})
             :error (text error)
             :code (text code)
             :retryable (boolean retryable)})]
    {:slots (partial slots db)
     :save-slots!
     (fn [uid {:keys [extractor auditor]}]
       (let [extractor (checked-slot uid "extractor" extractor)
             auditor (checked-slot uid "auditor" auditor)]
         (sqlite/with-write-transaction [tx db]
           (jdbc/execute! tx
                          ["INSERT INTO graph_model_slots
                            (user_id, extractor_model_id, auditor_model_id, updated_at)
                            VALUES (?,?,?,?) ON CONFLICT(user_id) DO UPDATE SET
                            extractor_model_id=excluded.extractor_model_id,
                            auditor_model_id=excluded.auditor_model_id,
                            updated_at=excluded.updated_at"
                           uid extractor auditor (System/currentTimeMillis)])
           (slots tx uid))))
     :require-slots!
     (fn [uid]
       (let [{:keys [extractor auditor] :as slots} (slots db uid)]
         (when-not (and extractor auditor)
           (invalid! :graph_models_missing
                     "Configure an extractor and an auditor model before extracting"))
         slots))
     :history
     (fn [uid]
       (into []
             (map (fn [row]
                    (history-row {:id (:id row)
                                  :source-id (:source_id row)
                                  :kind (:kind row)
                                  :label (:label row)
                                  :status (:status row)
                                  :started-at (:started_at row)
                                  :duration-ms (:duration_ms row)
                                  :stages (edn/read-string (:stages_edn row))
                                  :error (:error row)
                                  :code (:code row)
                                  :retryable (= 1 (:retryable row))})))
             (jdbc/execute! db
                            ["SELECT * FROM graph_run_history WHERE user_id=?
                              ORDER BY recorded_at DESC, id DESC LIMIT ?"
                             uid history-limit]
                            options)))
     :append-history!
     (fn [uid run]
       (let [{:keys [id source-id kind label status started-at duration-ms
                     stages error code retryable]} (history-row run)]
         (when-not (and (text id) (text source-id) (text kind) (text status)
                        (integer? started-at) (integer? duration-ms))
           (invalid! :invalid_graph_run "A run record needs an id, source, status and timing"))
         (sqlite/with-write-transaction [tx db]
           (jdbc/execute! tx
                          ["INSERT OR REPLACE INTO graph_run_history
                            (id, user_id, source_id, kind, label, status, started_at,
                             duration_ms, stages_edn, error, code, retryable, recorded_at)
                            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)"
                           id uid source-id kind label status started-at duration-ms
                           (pr-str (or stages {})) error code (if retryable 1 0)
                           (System/currentTimeMillis)])
           (history-row {:id id :source-id source-id :kind kind :label label
                         :status status :started-at started-at
                         :duration-ms duration-ms :stages (or stages {})
                         :error error :code code :retryable retryable}))))}))
