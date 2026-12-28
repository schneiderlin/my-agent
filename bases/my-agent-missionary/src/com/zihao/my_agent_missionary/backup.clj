(ns com.zihao.my-agent-missionary.backup
  "One account, not a database dump. No SQL, paths or schema from the archive
   are executed. Import runs only under the Desktop child's exclusive lock."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.io DataInputStream DataOutputStream File]
           [java.nio.file Files StandardCopyOption]
           [java.util Base64]
           [java.util.zip CRC32 CheckedInputStream ZipEntry ZipFile ZipOutputStream]))

(def ^:private owned "user_id=?")
(def ^:private child "session_id IN (SELECT id FROM sessions WHERE user_id=?)")

;; Order and columns are the v1 wire format. Never include login credentials,
;; pending executions, delivery queues, scheduled jobs or machine permissions.
(def ^:private tables
  [["models.model_providers" "id,user_id,config_edn,credential,deleted" owned]
   ["models.user_models" "id,user_id,provider_id,config_edn" owned]
   ["product_preferences" "user_id,enter_to_send,auto_thread_title,design_system" owned]
   ["agent_definitions" "user_id,id,name,prompt,tool_ids" owned]
   ["account_tags" "id,user_id,name,color,created_at" owned]
   ["product_image_blobs" "user_id,sha256,bytes" owned]
   ["product_images" "id,user_id,name,media_type,sha256" owned]
   ["sessions" "id,user_id,metadata_edn,control_edn" owned]
   ["session_summaries" "id,user_id,summary_edn" owned]
   ["turns" "session_id,turn_id,turn_edn" child]
   ["rounds" "session_id,turn_id,round_id,round_edn" child]
   ["tool_results" "session_id,turn_id,round_id,tool_id,output_edn" child]
   ["session_compactions" "session_id,sequence,cut_turn_id,cut_round_id,record_edn" child]
   ["session_tags" "session_id,tag_id" (str child " AND tag_id IN (SELECT id FROM account_tags WHERE user_id=?1)")]])

(defn- check! [ok]
  (when-not ok (throw (ex-info "Invalid or incompatible My Agent backup" {}))))

(defn- db-path [dir db]
  (let [f (io/file dir (str db ".sqlite"))]
    (check! (.isFile f))
    (.getAbsolutePath f)))

(defn- connect [dir]
  (jdbc/get-connection {:dbtype "sqlite" :dbname (db-path dir "server") :busy_timeout 5000}))

(defn- attach! [conn dir]
  (jdbc/execute! conn ["ATTACH DATABASE ? AS models" (db-path dir "models")])
  (jdbc/execute! conn ["ATTACH DATABASE ? AS accounts" (db-path dir "accounts")]))

(def ^:private opts {:builder-fn rs/as-unqualified-lower-maps})
(def ^:private entry-name "my-agent-v1.rows")
(def ^:private max-row (* 64 1024 1024))
(def ^:private max-total Integer/MAX_VALUE)

(defn- write-row! [^DataOutputStream out row]
  (let [b (.getBytes (json/write-str row :escape-unicode false) "UTF-8")]
    (check! (<= (alength b) max-row))
    (.writeInt out (alength b))
    (.write out b)))

(defn- write-table! [tx uid ^DataOutputStream out [table columns where]]
  (let [cols (mapv keyword (str/split columns #","))]
    (reduce (fn [n row]
              (when (= table "sessions")
                (let [control (edn/read-string (:control_edn row))]
                  (when (or (:active? control) (:stopping? control)
                            (#{:running :stopping} (get-in control [:state :status])))
                    (throw (ex-info "Wait for all user tasks to finish before export" {})))))
              (write-row! out (mapv (fn [k]
                                      (let [v (get row k)]
                                        (if (= k :bytes) (.encodeToString (Base64/getEncoder) v) v))) cols))
              (inc n))
            0 (jdbc/plan tx [(str "SELECT " columns " FROM " table " WHERE " where) uid] opts))))

(defn export! [dir uid output]
  (upgrade/require-legacy! dir)
  (let [dest (io/file output)]
    (check! (and (not (str/blank? uid)) (str/ends-with? (str dest) ".mabackup") (not (.exists dest))))
    (with-open [conn (connect dir)]
      (attach! conn dir)
      (jdbc/execute! conn ["PRAGMA query_only=ON"])
      (jdbc/with-transaction [tx conn]
        (let [user (jdbc/execute-one! tx ["SELECT label FROM accounts.account_users WHERE user_id=? AND active=1" uid] opts)]
          (when-not user (throw (ex-info "Unknown or inactive account" {})))
          (let [tmp (Files/createTempFile (.toPath (.getParentFile (.getAbsoluteFile dest))) ".export-" ".tmp"
                                          (make-array java.nio.file.attribute.FileAttribute 0))]
            (try
              (let [counts
                    (with-open [zip (ZipOutputStream. (io/output-stream (.toFile tmp)))]
                      (.putNextEntry zip (ZipEntry. entry-name))
                      (let [out (DataOutputStream. zip)]
                        (write-row! out [uid (:label user)])
                        (into {} (for [[table :as spec] tables]
                                   (let [n (write-table! tx uid out spec)]
                                     (.writeInt out 0)
                                     (check! (< (.size out) Integer/MAX_VALUE))
                                     [table n])))))]
                (Files/move tmp (.toPath dest) (make-array StandardCopyOption 0))
                (select-keys counts ["sessions" "models.user_models" "agent_definitions"]))
              (finally (Files/deleteIfExists tmp)))))))))

(defn -main [& args]
  (try
    (when-not (and (= 6 (count args)) (= #{"--user-id" "--data-dir" "--output"} (set (take-nth 2 args))))
      (throw (ex-info "Usage: --data-dir ABSOLUTE_DIR --user-id ID --output ABSOLUTE_FILE.mabackup" {})))
    (let [{data-dir "--data-dir" user-id "--user-id" output "--output"} (apply hash-map args)]
      (check! (and (.isAbsolute (io/file data-dir)) (.isAbsolute (io/file output))))
      (println "Contains unencrypted API keys. Send privately to the owner only.")
      (prn (export! data-dir user-id output)))
    (catch Exception e
      (binding [*out* *err*] (println (if (ex-data e) (ex-message e) "Export failed; check paths and schema.")))
      (System/exit 1))))

(defn- read-row! [{:keys [^DataInputStream in remaining]}]
  (let [n (.readInt in)]
    (check! (and (<= 0 n max-row) (not (neg? (vswap! remaining - 4 n)))))
    (when (pos? n)
      (let [b (byte-array n)]
        (.readFully in b)
        (let [row (json/read-str (String. b "UTF-8"))]
          (check! (and (vector? row) (every? #(or (nil? %) (integer? %) (string? %)) row)))
          row)))))

(defn- localize [row {:keys [source user_id runner_id]}]
  (when (contains? row :user_id) (check! (= source (:user_id row))))
  (cond-> row
    (contains? row :user_id) (assoc :user_id user_id)
    (:bytes row) (update :bytes #(.decode (Base64/getDecoder) ^String %))
    (:metadata_edn row)
    (update :metadata_edn
            (fn [text]
              (let [m (edn/read-string text) control (edn/read-string (:control_edn row))]
                (check! (and (map? control) (not (:active? control)) (not (:stopping? control))
                             (not (#{:running :stopping} (get-in control [:state :status])))
                             (= source (get-in m [:config :user-id]))))
                (pr-str (cond-> (assoc-in m [:config :user-id] user_id)
                          (get-in m [:binding :runner-id]) (assoc-in [:binding :runner-id] runner_id))))))
    (:summary_edn row)
    (update :summary_edn (fn [text]
                           (let [s (edn/read-string text)]
                             (check! (= (:id row) (:id s)))
                             (pr-str (cond-> s (:runner-id s) (assoc :runner-id runner_id))))))))

(defn- read-table! [tx identity in [table columns]]
  (let [cols (mapv keyword (str/split columns #","))
        params (str/join "," (repeat (count cols) "?"))]
    (with-open [stmt (jdbc/prepare tx [(str "INSERT INTO " table " (" columns ") VALUES (" params ")")])]
      (loop [n 0]
        (if-let [values (read-row! in)]
          (do (check! (= (count cols) (count values)))
              (let [row (localize (zipmap cols values) identity)]
                (doseq [k cols :when (str/ends-with? (name k) "_edn")]
                  (let [value (edn/read-string (get row k))]
                    ;; Earlier tool results also used plain strings.
                    (check! (or (= :output_edn k) (map? value)))))
                (doseq [[i k] (map-indexed vector cols)]
                  (.setObject stmt (inc i) (get row k)))
                (.executeUpdate stmt))
              (recur (inc n)))
          n)))))

(defn- load! [tx file identity]
  (with-open [zip (ZipFile. ^File (io/file file))]
    (let [entry (.getEntry zip entry-name)]
      (check! (and (= 1 (.size zip)) entry (< 0 (.getSize entry) max-total)))
      (let [crc (CRC32.)
            in (DataInputStream. (CheckedInputStream. (.getInputStream zip entry) crc))
            input {:in in :remaining (volatile! (.getSize entry))}
            [source label] (read-row! input)]
        (check! (and (string? source) (seq source) (string? label)))
        (doseq [table (concat (map first (reverse tables))
                              ["session_executions" "agent_inbox" "runner_deliveries" "deleted_sessions"
                               "inbox_triggers" "inbox_trigger_receipts" "graph_run_history" "graph_model_slots"])]
          (jdbc/execute! tx [(str "DELETE FROM " table)]))
        (let [counts (mapv #(read-table! tx (assoc identity :source source) input %) tables)]
          (check! (and (zero? @(:remaining input)) (= -1 (.read in)) (= (.getValue crc) (.getCrc entry))))
          (doseq [sql ["SELECT id FROM sessions EXCEPT SELECT id FROM session_summaries"
                       "SELECT id FROM session_summaries EXCEPT SELECT id FROM sessions"
                       "SELECT provider_id FROM models.user_models EXCEPT SELECT id FROM models.model_providers"]]
            (check! (nil? (jdbc/execute-one! tx [sql]))))
          (zipmap (map first tables) counts))))))

(def ^:private databases ["server" "models"])

(defn recover! [dir]
  (upgrade/require-legacy! dir)
  ;; Leave the snapshots intact until both files have been restored. A second
  ;; crash during recovery must be just as recoverable as the first one.
  (let [pending (io/file dir "import-pending")]
    (when (.exists pending)
      (doseq [db databases]
        (let [name (str db ".sqlite")]
          (doseq [suffix ["-wal" "-shm" "-journal"]]
            (Files/deleteIfExists (.toPath (io/file dir (str name suffix)))))
          (Files/copy (.toPath (io/file pending name)) (.toPath (io/file dir name))
                      (into-array StandardCopyOption [StandardCopyOption/REPLACE_EXISTING]))))
      (Files/move (.toPath pending) (.toPath (io/file dir (str "recovered-" (random-uuid))))
                  (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE])))))

(defn accept! [dir]
  (upgrade/require-legacy! dir)
  (Files/move (.toPath (io/file dir "import-pending"))
              (.toPath (io/file dir (str "before-import-" (random-uuid))))
              (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE])))

(defn import! [dir file]
  (upgrade/require-legacy! dir)
  (check! (str/ends-with? (str/lower-case (str file)) ".mabackup"))
  (with-open [conn (connect dir)]
    (attach! conn dir)
    (let [identity (jdbc/execute-one! conn ["SELECT c.user_id,c.runner_id FROM accounts.account_local l
                                             JOIN accounts.account_credentials c ON l.credential_id=c.id
                                             JOIN accounts.account_users u USING(user_id)
                                             WHERE c.revoked=0 AND u.active=1 AND u.role='user'"] opts)
          stage (io/file dir (str ".snapshot-" (random-uuid)))]
      (check! (and (:user_id identity) (:runner_id identity) (.mkdir stage)))
      (doseq [[db schema] (map vector databases ["main" "models"])]
        (jdbc/execute! conn [(str "VACUUM " schema " INTO ?") (.getAbsolutePath (io/file stage (str db ".sqlite")))]))
      (Files/move (.toPath stage) (.toPath (io/file dir "import-pending"))
                  (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE]))
      (jdbc/with-transaction [tx conn] (load! tx file identity)))))
