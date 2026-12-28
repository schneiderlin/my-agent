(ns my-agent-runner.execution-records
  "Native SQLite v2 ledger. Requests remain as deduplication identities after ACK.
   No v1 import: v2 has a separate file and schema. Storage failure is fatal."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [db.sqlite :as sqlite]
            [jolt.ffi :as ffi]
            [my-agent-runner.logging :as log]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.windows :as windows]
            [com.zihao.agent-runner-wire.result :as result]
            [com.zihao.agent-runner-wire.wire :as wire])
  (:import [java.math BigInteger]
           [java.security MessageDigest]))

(ffi/defcfn posix-exit! "_exit" [:int] :void)

(def ^:private schema-version 2)
(def ^:private corrupted-record-result
  (result/failure :execution_record_corrupted
    "Stored execution data was corrupted before this Runner upgrade; the original result cannot be recovered."))
(def ^:private corrupted-request
  {:migration/error :corrupted-execution-request})

(def ^:private create-executions-table-sql
  "CREATE TABLE runner_executions (
     execution_key TEXT PRIMARY KEY,
     request_edn BLOB NOT NULL CHECK (typeof(request_edn) = 'blob'),
     state TEXT NOT NULL CHECK (state IN ('running','completed','delivered')),
     result_edn BLOB CHECK (result_edn IS NULL OR typeof(result_edn) = 'blob'),
     CHECK ((state = 'completed' AND result_edn IS NOT NULL)
        OR (state != 'completed' AND result_edn IS NULL)))")

(defn- encode-edn [value]
  (.getBytes (pr-str value) "UTF-8"))

(defn- decode-edn [value]
  (edn/read-string (String. value "UTF-8")))

(defn- wire-size [result]
  (alength (.getBytes (wire/encode result) "UTF-8")))

(defn- migrate-result-sizes! [db]
  (sqlite/query db "ALTER TABLE runner_executions ADD COLUMN result_wire_bytes INTEGER" [])
  ;; Backfill one body at a time, before any workers can access the ledger.
  (doseq [{:keys [execution_key]} (sqlite/query db "SELECT execution_key FROM runner_executions WHERE state = 'completed'" [])]
    (let [row (first (sqlite/query db "SELECT result_edn FROM runner_executions WHERE execution_key = ?" [execution_key]))]
      (sqlite/query db "UPDATE runner_executions SET result_wire_bytes = ? WHERE execution_key = ?"
                    [(wire-size (decode-edn (:result_edn row))) execution_key]))))

(defn- read-legacy-edn [value]
  (try {:value (edn/read-string value)}
       (catch Throwable _ {:corrupted? true})))

(defn- table-exists? [db table]
  (boolean (seq (sqlite/query db
                  "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?"
                  [table]))))

(defn- database-version [db]
  (:user_version (first (sqlite/query db "PRAGMA user_version" []))))

(defn- migrate-legacy-executions! [db]
  (sqlite/query db (str/replace create-executions-table-sql
                     "CREATE TABLE runner_executions"
                     "CREATE TABLE runner_executions_migrating") [])
  (let [corrupted-count
        (reduce
          (fn [count {:keys [execution_key request_edn state result_edn]}]
            (let [request-read (read-legacy-edn request_edn)
                  result-read (when result_edn (read-legacy-edn result_edn))
                  corrupted? (or (:corrupted? request-read) (:corrupted? result-read))
                  state (if (and corrupted? (not= state "delivered")) "completed" state)
                  request (if (:corrupted? request-read) corrupted-request (:value request-read))
                  stored-result (cond
                                  (= state "delivered") nil
                                  corrupted? corrupted-record-result
                                  result-read (:value result-read)
                                  :else nil)]
              (sqlite/query db
                "INSERT INTO runner_executions_migrating
                   (execution_key, request_edn, state, result_edn) VALUES (?, ?, ?, ?)"
                [execution_key (encode-edn request) state
                 (when stored-result (encode-edn stored-result))])
              (if corrupted? (inc count) count)))
          0
          (sqlite/query db "SELECT * FROM runner_executions" []))]
    (sqlite/query db "DROP TABLE runner_executions" [])
    (sqlite/query db "ALTER TABLE runner_executions_migrating RENAME TO runner_executions" [])
    corrupted-count))

(defn- initialize-schema! [db runner-id]
  (sqlite/query db "BEGIN IMMEDIATE" [])
  (try
    (sqlite/query db "CREATE TABLE IF NOT EXISTS runner_identity (id TEXT PRIMARY KEY)" [])
    (sqlite/query db
      "INSERT INTO runner_identity SELECT ? WHERE NOT EXISTS (SELECT 1 FROM runner_identity)"
      [runner-id])
    (when-not (= runner-id (:id (first (sqlite/query db "SELECT id FROM runner_identity" []))))
      (throw (ex-info "Execution ledger belongs to another Runner" {:code :execution-storage})))
    (let [version (database-version db)
          executions? (table-exists? db "runner_executions")
          corrupted-count
          (cond
            (and (zero? version) (not executions?))
            (do (sqlite/query db create-executions-table-sql []) 0)

            (and (zero? version) executions?)
            (migrate-legacy-executions! db)

            (<= 1 version schema-version)
            (do (when-not executions?
                  (throw (ex-info "Execution ledger schema is incomplete"
                           {:code :execution-storage :schema-version version})))
                0)

            :else
            (throw (ex-info "Unsupported execution ledger schema version"
                     {:code :execution-storage :schema-version version})))]
      (when (< version schema-version)
        (migrate-result-sizes! db)
        (sqlite/query db (str "PRAGMA user_version = " schema-version) []))
      (sqlite/query db "CREATE TABLE IF NOT EXISTS external_executions (
                        session_id TEXT NOT NULL, execution_id TEXT NOT NULL,
                        state TEXT NOT NULL, PRIMARY KEY (session_id, execution_id))" [])
      (sqlite/query db "CREATE TABLE IF NOT EXISTS external_events (
                        session_id TEXT NOT NULL, execution_id TEXT NOT NULL,
                        sequence INTEGER NOT NULL, item_edn BLOB NOT NULL,
                        PRIMARY KEY (session_id, execution_id, sequence))" [])
      (sqlite/query db "UPDATE external_executions SET state = 'interrupted' WHERE state = 'running'" [])
      (sqlite/query db "COMMIT" [])
      corrupted-count)
    (catch Throwable error
      (try (sqlite/query db "ROLLBACK" []) (catch Throwable _))
      (throw error))))

(defn- query! [db sql params]
  (try (sqlite/query db sql params)
       (catch Throwable error
         (log/log! :execution-storage-error (log/error-fields error))
         (if platform/windows? (windows/immediate-exit! 1) (posix-exit! 1)))))

(defn ledger-path [data-dir runner-id]
  (let [digest (.digest (MessageDigest/getInstance "SHA-256") (.getBytes runner-id "UTF-8"))
        dir (fs/path data-dir "execution-ledgers-v2")]
    (fs/create-dirs dir)
    (str (fs/path dir (str (format "%064x" (BigInteger. 1 digest)) ".sqlite")))))

(defn- sqlite-path [path]
  ;; Windows SQLite also needs room for the rollback journal beside the ledger.
  (if (or (not platform/windows?) (= path ":memory:") (str/starts-with? path "\\\\?\\"))
    path
    (let [absolute (str (fs/normalize (fs/absolutize path)))]
      (cond
        (< (+ (count absolute) (count "-journal")) 260) path
        (str/starts-with? absolute "\\\\") (str "\\\\?\\UNC\\" (subs absolute 2))
        :else (str "\\\\?\\" absolute)))))

(defn open [path runner-id]
  (let [db (sqlite/open (sqlite-path path))]
    (try
      (sqlite/query db "PRAGMA synchronous = FULL" [])
      (let [corrupted-count (initialize-schema! db runner-id)]
        (when (pos? corrupted-count)
          (log/log! :execution-storage-recovered {:count corrupted-count})))
      {:db db :monitor (Object.)}
      (catch Throwable error (sqlite/close db) (throw error)))))

(defn close! [{:keys [db monitor]}] (locking monitor (sqlite/close db)))

(defn lookup
  ([store key] (lookup store key nil))
  ([store key inline-limit] (lookup store key inline-limit true))
  ([{:keys [db monitor]} key inline-limit request?]
   ;; SQLite evaluates CASE lazily: a large poll reads neither EDN blob.
   (when-let [row (locking monitor
                    (first (query! db "SELECT state, result_wire_bytes,
                                         CASE WHEN ? THEN request_edn END AS request_edn,
                                         CASE WHEN result_wire_bytes > ? THEN NULL ELSE result_edn END AS result_edn
                                       FROM runner_executions WHERE execution_key = ?"
                                   [(if request? 1 0) inline-limit (pr-str key)])))]
     (cond-> {:response (cond
                          (:result_edn row) {:state :completed :result (decode-edn (:result_edn row))}
                          (= "completed" (:state row)) {:state :result-available :size (:result_wire_bytes row)}
                          :else {:state (keyword (:state row))})}
       request? (assoc :request (decode-edn (:request_edn row)))))))

(defn lookup-state [{:keys [db monitor]} key]
  (locking monitor
    (when-let [row (first (query! db "SELECT state FROM runner_executions WHERE execution_key = ?" [(pr-str key)]))]
      {:response {:state (keyword (:state row))}})))

(defn accept! [{:keys [db monitor]} key request]
  (locking monitor
    (query! db "INSERT INTO runner_executions (execution_key, request_edn, state) VALUES (?, ?, 'running')"
            [(pr-str key) (encode-edn request)])))

(defn store-result! [{:keys [db monitor]} key result]
  (let [params [(encode-edn result) (wire-size result) (pr-str key)]]
    (locking monitor
      (query! db "UPDATE runner_executions SET state = 'completed', result_edn = ?, result_wire_bytes = ?
                  WHERE execution_key = ? AND state = 'running'" params))))

(defn acknowledge! [{:keys [db monitor]} key]
  (locking monitor
    (query! db "UPDATE runner_executions SET state = 'delivered', result_edn = NULL, result_wire_bytes = NULL
                WHERE execution_key = ? AND state = 'completed'" [(pr-str key)])))

(defn pending-results [{:keys [db monitor]}]
  (locking monitor
    (mapv (fn [row] {:key (edn/read-string (:execution_key row))
                     :result (decode-edn (:result_edn row))})
          (query! db "SELECT execution_key, result_edn FROM runner_executions WHERE state = 'completed'" []))))

(defn fail-incomplete! [{:keys [db monitor]} result]
  (locking monitor
    ;; Startup has no workers: surface recoverable diagnostics to the desktop.
    (try
      (sqlite/query db "UPDATE runner_executions SET state = 'completed', result_edn = ?, result_wire_bytes = ? WHERE state = 'running'"
                    [(encode-edn result) (wire-size result)])
      (catch Throwable error
        (throw (ex-info "Runner execution recovery failed"
                        {:code :execution-storage :startup-stage :open-execution-ledger} error))))))

(defn external-status [{:keys [db monitor]} session-id execution-id]
  (locking monitor
    (:state (first (query! db "SELECT state FROM external_executions
                              WHERE session_id = ? AND execution_id = ?" [session-id execution-id])))))

(defn accept-external! [{:keys [db monitor]} session-id execution-id]
  (locking monitor
    (query! db "INSERT INTO external_executions VALUES (?, ?, 'running')" [session-id execution-id])))

(defn append-external! [{:keys [db monitor]} session-id execution-id item]
  (locking monitor
    ;; The terminal event is authoritative even if the Runner exits before
    ;; updating the execution state.
    (query! db "INSERT INTO external_events
                SELECT ?, ?, coalesce(max(sequence), 0) + 1, ? FROM external_events
                WHERE session_id = ? AND execution_id = ?"
            [session-id execution-id (encode-edn item) session-id execution-id])
    (when (= "execution.ended" (:kind item))
      (query! db "UPDATE external_executions SET state = 'finished'
                  WHERE session_id = ? AND execution_id = ?" [session-id execution-id]))))

(defn poll-external [{:keys [db monitor] :as store} session-id execution-id after]
  (locking monitor
    {:execution_state (or (external-status store session-id execution-id) "missing")
     :events (mapv (fn [{:keys [sequence item_edn]}]
                     {:sequence sequence :item (decode-edn item_edn)})
                   (query! db "SELECT sequence, item_edn FROM external_events
                               WHERE session_id = ? AND execution_id = ? AND sequence > ?
                               ORDER BY sequence LIMIT 1" [session-id execution-id after]))}))
