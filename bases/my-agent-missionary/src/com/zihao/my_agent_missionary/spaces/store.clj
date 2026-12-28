(ns com.zihao.my-agent-missionary.spaces.store
  "Host-owned collaboration records in the Session datasource. The caller owns the transaction."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn open! [db] (sqlite/ensure-schema! db "spaces.sql"))
(defn new-id [] (str (random-uuid)))
(defn reject! [code] (throw (ex-info (name code) {:code code})))
(defn require! [ok code] (when-not ok (reject! code)))
(defn text! [s limit]
  (require! (and (string? s) (not (str/blank? s)) (<= (count s) limit)) :invalid_text)
  s)

(def ^:private opts {:builder-fn rs/as-unqualified-lower-maps})
(defn one [db sql & args] (jdbc/execute-one! db (into [sql] args) opts))
(defn rows [db sql & args] (jdbc/execute! db (into [sql] args) opts))

(defn private-work [db owner parent]
  (mapv #(select-keys (edn/read-string (:summary_edn %)) [:handle :title :status])
        (rows db "SELECT s.summary_edn FROM space_private_work w
                  JOIN session_summaries s ON s.id=w.child
                  WHERE w.parent=? AND s.user_id=?" parent owner)))

(defn private-chats [db bot-id]
  (mapv #(edn/read-string (:summary_edn %))
        (rows db "SELECT summary_edn FROM session_summaries s JOIN space_bot_threads t ON t.thread=s.id
                  WHERE t.bot=? AND t.kind='private'" bot-id)))

(defn upgrade-private-chats! [db]
  ;; Before session recovery, remove legacy Native bindings without rebuilding the journal.
  (sqlite/with-write-transaction [tx db]
    (doseq [{:keys [thread name metadata_edn summary_edn]}
            (rows tx "SELECT thread,b.name,s.metadata_edn,i.summary_edn FROM space_bot_threads t
                      JOIN space_bots b ON b.id=t.bot JOIN sessions s ON s.id=t.thread
                      JOIN session_summaries i ON i.id=t.thread WHERE t.kind='private'")
            :let [summary (edn/read-string summary_edn)]]
      (when-not (:hidden? summary)
        (let [metadata (-> (edn/read-string metadata_edn) (assoc :binding nil)
                           (update :config dissoc :creation-context))]
          (one tx "UPDATE sessions SET metadata_edn=? WHERE id=?" (pr-str metadata) thread)))
      (when (or (not (:hidden? summary)) (not= name (:title summary)))
        (one tx "UPDATE session_summaries SET summary_edn=? WHERE id=?"
             (pr-str (assoc summary :hidden? true :title name :runner-id nil :workdir nil)) thread)))))

(defn bot [db id]
  (some-> (one db "SELECT * FROM space_bots WHERE id=?" id) (update :settings edn/read-string)))

(defn owned! [db uid id]
  (let [b (bot db id)]
    (require! (and uid (= uid (:owner b))) :unknown_bot)
    b))

(defn bot-values [prior id settings]
  (let [values (merge {:trigger :all :soul "" :skills [] :memory? true}
                      (:settings prior) (select-keys prior [:name :definition])
                      (select-keys settings [:name :definition :model-id :trigger :soul :skills :memory? :prompt :tool-ids]))
        {:keys [name definition model-id trigger soul skills memory?] :as values}
        (if (contains? values :tool-ids)
          (-> values (assoc :definition (str "bot:" id)) (dissoc :memory?))
          values)]
    (text! name 100)
    (text! definition 256)
    (text! model-id 256)
    (require! (and (#{:all :mentions :off} trigger) (or (contains? values :tool-ids) (boolean? memory?))
                   (string? soul) (<= (count soul) 32000)
                   (vector? skills) (every? string? skills)) :invalid_bot_settings)
    values))

(defn save-bot! [tx uid id settings]
  (let [prior (when id (owned! tx uid id))
        id (or id (new-id))
        {:keys [name definition] :as values} (bot-values prior id settings)]
    (one tx "INSERT INTO space_bots VALUES (?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET
             name=excluded.name,definition=excluded.definition,settings=excluded.settings"
         id uid name definition (pr-str (dissoc values :name :definition)))
    (bot tx id)))

(defn member! [db space uid]
  (require! (one db "SELECT 1 FROM space_members WHERE space=? AND member=?" space uid) :unknown_space))

(defn admin! [db space uid]
  (member! db space uid)
  (require! (one db "SELECT 1 FROM spaces WHERE id=? AND creator=?" space uid) :not_space_creator))

(defn join! [tx space uid]
  (one tx "INSERT OR IGNORE INTO space_members VALUES (?,?,?)" space uid (new-id)))

(defn create-space! [tx uid title]
  (let [id (new-id)]
    (one tx "INSERT INTO spaces VALUES (?,?,?)" id (text! title 100) uid)
    (join! tx id uid)
    id))

(defn subscription [db space bot-id]
  (one db "SELECT * FROM space_subscriptions WHERE space=? AND bot=? AND generation IS NOT NULL" space bot-id))

(defn active! [db {:keys [space bot generation]}]
  (let [current (subscription db space bot)]
    (require! (and generation (= generation (:generation current))) :subscription_revoked)
    current))

(defn subscribe! [tx space bot-id session]
  (one tx "INSERT INTO space_subscriptions VALUES (?,?,?,?) ON CONFLICT(space,bot) DO UPDATE SET
           generation=coalesce(generation,excluded.generation)" space bot-id session (new-id))
  (subscription tx space bot-id))

(defn unsubscribe! [tx space bot-id]
  (one tx "DELETE FROM space_links WHERE space=? AND bot=?" space bot-id)
  (one tx "UPDATE space_subscriptions SET generation=NULL WHERE space=? AND bot=?" space bot-id))

(defn leave! [tx space member]
  (doseq [{:keys [id]} (rows tx "SELECT id FROM space_bots WHERE owner=?" member)]
    (unsubscribe! tx space id))
  (one tx "DELETE FROM space_compute WHERE space=? AND provider=?" space member)
  (one tx "DELETE FROM space_members WHERE space=? AND member=?" space member))

(defn link [db thread] (one db "SELECT * FROM space_links WHERE thread=?" thread))

(defn personal-sandbox? [db owner thread]
  (and (not (link db thread))
       (not (one db "SELECT 1 FROM space_shared_history WHERE thread=?" thread))
       (some? (one db "SELECT 1 FROM space_sandboxes s JOIN space_compute c ON c.generation=s.grant_id
                       WHERE s.thread=? AND s.owner=? AND c.space=?" thread owner (str "private:" owner)))))

(defn attach! [tx space uid thread bot-id]
  (member! tx space uid)
  (owned! tx uid bot-id)
  (require! (subscription tx space bot-id) :bot_not_in_space)
  (require! (one tx "SELECT 1 FROM space_sandboxes WHERE thread=? AND owner=? AND state IN ('ready','asleep')"
                 thread uid) :sandbox_required)
  (require! (not (link tx thread)) :already_linked)
  (one tx "INSERT OR IGNORE INTO space_shared_history VALUES (?)" thread)
  (one tx "DELETE FROM space_private_work WHERE child=?" thread)
  (one tx "INSERT INTO space_links VALUES (?,?,?,?)" thread space bot-id (new-id)))

(defn visible! [db space uid thread]
  (let [member (one db "SELECT generation FROM space_members WHERE space=? AND member=?" space uid)
        row (link db thread)]
    (require! member :unknown_space)
    (require! (= space (:space row)) :unknown_thread)
    (assoc row :membership (:generation member))))

(defn addressed! [db subscription thread]
  (active! db subscription)
  (let [row (link db thread)]
    (require! (= (select-keys subscription [:space :bot]) (select-keys row [:space :bot])) :unknown_thread)
    row))

(defn history [db space after]
  (rows db "SELECT seq,author,kind,body,created FROM space_posts WHERE space=? AND seq>? ORDER BY seq LIMIT 200"
        space after))

(defn view [db uid space]
  (member! db space uid)
  {:space (one db "SELECT s.*,a.version AS avatar FROM spaces s LEFT JOIN space_avatars a
                   ON a.kind='space' AND a.target=s.id WHERE s.id=?" space)
   :members (mapv :member (rows db "SELECT member FROM space_members WHERE space=?" space))
   :bots (rows db "SELECT b.id,b.name,b.owner,a.version AS avatar FROM space_bots b JOIN space_subscriptions s ON s.bot=b.id
                   LEFT JOIN space_avatars a ON a.kind='bot' AND a.target=b.id
                   WHERE s.space=? AND s.generation IS NOT NULL" space)
   :threads (rows db "SELECT thread,bot,generation FROM space_links WHERE space=?" space)})

(defn directory [db uid]
  {:bots (mapv #(update % :settings edn/read-string)
               (rows db "SELECT b.*,a.version AS avatar FROM space_bots b LEFT JOIN space_avatars a
                         ON a.kind='bot' AND a.target=b.id WHERE b.owner=?" uid))
   :spaces (rows db "SELECT s.* FROM spaces s JOIN space_members m ON s.id=m.space WHERE m.member=?" uid)})
