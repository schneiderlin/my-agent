(ns com.zihao.my-agent-missionary.legacy-audit
  "Offline only. Inspect a frozen copy, never open a live host or replay mail."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-session.interface :as sessions]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn open-copy [root filename]
  (let [file (io/file root filename)]
    (when-not (.isFile file)
      (throw (ex-info "Missing source database" {:file filename})))
    (jdbc/get-connection
     (str "jdbc:sqlite:" (.toASCIIString (.toURI file)) "?mode=ro"))))

(defn- rows [db sql]
  (jdbc/execute! db [sql] {:builder-fn rs/as-unqualified-lower-maps}))

(def ^:private tables
  {"accounts.sqlite" #{"account_users" "account_sessions" "account_identities" "account_grants"
                       "account_mail_cooldown" "account_local" "account_runners" "account_credentials"}
   "models.sqlite" #{"model_providers" "user_models"}
   "server.sqlite" #{"sessions" "session_summaries" "session_compactions" "session_executions"
                     "deleted_sessions" "turns" "rounds" "tool_results" "runner_catalogue" "runner_deliveries"
                     "agent_inbox" "agent_messages" "agent_message_cursors" "agent_definitions" "account_tags"
                     "session_tags" "product_preferences" "product_images" "product_image_blobs" "graph_model_slots"
                     "graph_run_history" "spaces" "space_members" "space_bots" "space_bot_threads" "space_avatars"
                     "space_subscriptions" "space_wakes" "space_links" "space_private_work" "space_shared_history"
                     "space_sandboxes" "space_compute" "space_posts" "space_memories" "items" "item_activity"
                     "item_receipts" "inbox_triggers" "inbox_trigger_receipts"}})

(defn- inventory [root]
  (into {} (for [[file allowed] tables]
             [file (with-open [db (open-copy root file)]
                     (into {} (for [{:keys [name]} (rows db "SELECT name FROM sqlite_master WHERE type='table'")
                                    :when (not (str/starts-with? name "sqlite_"))
                                    :let [quoted (str/replace name "\"" "\"\"")
                                          n (:n (first (rows db (str "SELECT count(*) n FROM \"" quoted "\""))))]
                                    :when (pos? n)]
                                (if (allowed name) [name n]
                                    (throw (ex-info "Unmapped nonempty table" {:file file}))))))])))

(defn- mail [db]
  (let [tables (rows db "SELECT name FROM sqlite_master WHERE type='table'
                         AND name IN ('agent_messages','agent_message_cursors')")]
    (case (count tables)
      0 {:messages 0 :recipients 0}
      1 (throw (ex-info "Incomplete legacy mail schema" {}))
      2 (let [groups (rows db "SELECT count(*) AS n, min(m.seq) AS lo, max(m.seq) AS hi,
                                 c.consumed_seq AS cursor,
                                 sum(s.id IS NULL OR r.id IS NULL) AS orphan,
                                 sum(s.user_id IS NOT m.user_id OR r.user_id IS NOT m.user_id) AS owner_conflict,
                                 sum(EXISTS (SELECT 1 FROM agent_inbox i WHERE i.id=m.id OR
                                    (i.session_id=m.to_thread AND i.message_edn=m.message_edn))) AS overlap
                               FROM agent_messages m
                               LEFT JOIN sessions s ON s.id=m.from_thread
                               LEFT JOIN sessions r ON r.id=m.to_thread
                               LEFT JOIN agent_message_cursors c ON c.to_thread=m.to_thread
                               GROUP BY m.to_thread")
              cursors (:n (first (rows db "SELECT count(*) AS n FROM agent_message_cursors")))
              unsafe (remove (fn [{:keys [lo hi n cursor orphan owner_conflict overlap]}]
                               (and (= 1 lo) (= n hi cursor) (zero? orphan)
                                    (zero? owner_conflict) (zero? overlap))) groups)]
          (when (or (seq unsafe) (not= cursors (count groups)))
            (throw (ex-info "Unreconciled legacy deliveries"
                            {:recipients (count groups) :cursors cursors
                             :unsafe (count unsafe) :orphans (reduce + (map :orphan groups))})))
          {:messages (reduce + (map :n groups)) :recipients cursors}))))

(defn- checked-count [kind allowed records]
  (reduce (fn [n record]
            (when-not (and (map? record) (every? allowed (keys record)))
              (throw (ex-info "Unmapped source facts" {:kind kind :row (inc n)})))
            (inc n)) 0 records))

(defn audit! [root]
  (with-open [db (open-copy root "server.sqlite")]
    (let [users (io/file root "server-users")
          dirs (or (.listFiles users)
                   (when (and (java.nio.file.Files/notExists (.toPath users)
                                (into-array java.nio.file.LinkOption [java.nio.file.LinkOption/NOFOLLOW_LINKS]))
                              (empty? (rows db "SELECT 1 FROM graph_run_history LIMIT 1")))
                     []))]
      (when-not dirs (throw (ex-info "Missing graph inventory" {})))
      {:tables (inventory root)
       :mail (mail db)
       :summaries (checked-count :summary
                                 #{:runner-id :agent-id :activity-at :forked? :parent-session-id
                                   :stopping? :waiting-for-answer? :title :status :id :workdir
                                   :created-at :archived? :model-id :model-label :handle :bot-id
                                   :fork-position :hidden? :execution-held?}
                                 (map (comp edn/read-string :summary_edn)
                                      (rows db "SELECT summary_edn FROM session_summaries")))
       :items (checked-count :item #{:id :status :version :links :title :description :labels}
                             (map (comp edn/read-string :content_edn)
                                  (rows db "SELECT content_edn FROM items")))
       :coverage (reduce + (for [dir dirs :let [file (io/file dir "graph/coverage.jsonl")]
                                 :when (.exists file)]
                             (with-open [r (io/reader file)]
                               (checked-count :coverage #{"chatId" "foldedAt" "fp" "tokens"}
                                              (map json/read-str (line-seq r))))))})))

(defn- settled? [{:keys [active? stopping? held? paused? state batch]}]
  (and (not stopping?)
       (if active?
         ;; A paused round awaits retry. In a committed batch only the first
         ;; unfinished call can be active, and a question waits for the user.
         (if batch
           (let [next-call (first (remove #(contains? (:outputs batch) (:id %))
                                          (get-in batch [:result :tool-calls])))]
             (and (= :running (:status state)) (= "ask_user_question" (:name next-call))))
           paused?)
         (and (not held?) (#{:waiting :failed :cancelled :stopped :paused} (:status state))))))

(defn reconcile! [root {:keys [conn db]}]
  (let [snapshot @conn manifest (:store/import-manifest (d/entity snapshot [:store/key :main]))
        check (fn [kind ok] (when-not ok (throw (ex-info "Conversion mismatch" {:kind kind}))))
        total #(count (d/datoms snapshot :ave %))
        blockers (atom {})
        block! #(swap! blockers update % (fnil inc 0))]
    (check :inventory (= (:audit manifest) (audit! root)))
    (with-open [source (open-copy root "server.sqlite") accounts (open-copy root "accounts.sqlite")]
      (doseq [[attr expected] {:user/id (get-in manifest [:audit :tables "accounts.sqlite" "account_users"] 0)
                               :runner/paired-user (:pairs manifest) :thread/id (:summaries (:audit manifest))
                               :delivery/key (:deliveries manifest) :inbox/id (get-in manifest [:inbox :receipts])
                               :blob/key (get-in manifest [:images :blobs]) :image/id (get-in manifest [:images :images])
                               :proposition/key (get-in manifest [:graph :propositions]) :derivation/id (get-in manifest [:graph :derivations])
                               :coverage/key (get-in manifest [:audit :coverage])}]
        (check attr (= expected (total attr))))
      (doseq [{:keys [user_id active role]} (rows accounts "SELECT * FROM account_users")]
        (let [u (d/entity snapshot [:user/id user_id])]
          (check :account (= [(= 1 active) (keyword role)] [(:user/active? u) (:user/role u)]))))
      (doseq [{:keys [runner_id user_id]} (rows accounts "SELECT * FROM account_runners")]
        (check :runner (= user_id (:user/id (:runner/paired-user (d/entity snapshot [:runner/id runner_id]))))))
      (doseq [{:keys [id]} (rows source "SELECT id FROM sessions")]
        (let [old (sessions/load-session source id) new (sessions/load-session db id)]
          ;; Compare the complete history, including past cancellations. The
          ;; legacy queue is checked receipt by receipt below, outside live input.
          (check :session (and old (= (-> old (dissoc :writer-generation) (assoc :pending [])
                                         (assoc-in [:state :pending-inputs] []))
                                     (dissoc new :writer-generation))))
          (when-not (settled? new) (block! :thread))))
      (doseq [{:keys [id position session_id kind delivery consumed message_edn]}
              (rows source "SELECT * FROM agent_inbox ORDER BY position")]
        (let [r (d/entity snapshot [:inbox/id id])]
          (if (d/entid snapshot [:thread/id session_id])
            (check :inbox (= [position session_id (keyword kind) (keyword delivery) (= 1 consumed) (edn/read-string message_edn)]
                             [(:inbox/position r) (:thread/id (:inbox/thread r)) (:inbox/kind r) (:inbox/delivery r)
                              (:inbox/consumed? r) (:inbox/payload r)]))
            (check :orphan (and (nil? r) (= 1 consumed))))))
      (check :sequence (= (:n (first (rows source "SELECT coalesce(max(position),0) n FROM agent_inbox")))
                          (get-in manifest [:inbox :through])
                          (:counter/last (d/entity snapshot [:counter/key "inbox"]))))
      (doseq [[table verify] [["runner_deliveries"
                              (fn [{:keys [execution_key request_edn result_edn phase]}]
                                (let [r (d/entity snapshot [:delivery/key execution_key])]
                                  (check :delivery (= [(keyword phase) (edn/read-string request_edn) (some-> result_edn edn/read-string)]
                                                      [(:delivery/phase r) (:delivery/request r) (:delivery/result r)]))
                                  (when-not (= "done" phase) (block! :delivery))))]
                             ["product_image_blobs"
                              (fn [{:keys [user_id sha256 bytes]}]
                                (let [key [(d/entid snapshot [:user/id user_id]) sha256]]
                                  (check :blob (java.util.Arrays/equals ^bytes bytes ^bytes (:blob/bytes (d/entity snapshot [:blob/key key]))))))]]]
        (reduce (fn [_ row] (verify row)) nil (jdbc/plan source [(str "SELECT * FROM " table)] {:builder-fn rs/as-unqualified-lower-maps})))
      (doseq [phase [:allocating :releasing] _ (d/datoms snapshot :ave :sandbox/state phase)] (block! :sandbox))
      {:manifest manifest :blockers @blockers})))
