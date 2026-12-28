(ns com.zihao.agent-inbox.interface
  "Durable inbound messages. Writes participate in the caller's transaction."
  (:require [clojure.edn :as edn]
            [com.zihao.agent-inbox.trigger :as trigger]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(def ^:private options {:builder-fn rs/as-unqualified-lower-maps})

(defn trigger-registry
  "Host-only runtime presets. validate! checks the definition at each start;
   admit! [definition message] synchronously commits input or throws.
   Register {:id :thread-id :source :start!}. start! takes a map of callbacks
   (emit! message), (complete!) and (fail! error), and returns a zero-arg stop
   function. Async producers report terminal errors through fail!.
   Manage a preset by [thread-id id] with :pause!, :resume! or :delete!.
   :list-for takes a thread id. The host owns :shutdown!."
  [validate! admit!]
  (trigger/registry validate! admit!))

(defn after
  "A preset :start! that emits once after delay-ms from each start, then completes."
  [delay-ms message]
  (trigger/after delay-ms message))

(defn ensure-schema! [db]
  (sqlite/ensure-schema! db "agent_inbox.sql")
  (sqlite/with-write-transaction [tx db]
    (when-not (jdbc/execute-one! tx ["SELECT 1 FROM pragma_table_info('agent_inbox') WHERE name='delivery'"])
      ;; Old receipts predate configuration. Preserve their original semantics.
      (jdbc/execute! tx ["ALTER TABLE agent_inbox ADD COLUMN delivery TEXT NOT NULL
                          DEFAULT 'enqueue' CHECK (delivery IN ('steer', 'enqueue'))"])
      (jdbc/execute! tx ["UPDATE agent_inbox SET delivery='steer' WHERE kind='human'"])))
  db)

(defn delivery-for [delivery-by-source kind]
  (let [delivery (get delivery-by-source kind)]
    (when-not (and (keyword? kind) (contains? delivery-by-source kind))
      (throw (ex-info "Unregistered Inbox source" {:code :invalid_message_source :kind kind})))
    (when-not (#{:steer :enqueue} delivery)
      (throw (ex-info "Invalid Inbox delivery policy" {:code :invalid_delivery_policy :kind kind})))
    delivery))

(defn enqueue! [tx session-id delivery-by-source kind message]
  (let [delivery (delivery-for delivery-by-source kind)
        id (str (random-uuid))]
    (jdbc/execute-one! tx ["INSERT INTO agent_inbox (id, session_id, kind, delivery, message_edn) VALUES (?, ?, ?, ?, ?)"
                           id session-id (subs (str kind) 1) (name delivery) (pr-str message)])
    {:id id :message message}))

(def ^:private pending-sql
  "SELECT id, kind, delivery, message_edn FROM agent_inbox
   WHERE session_id = ? AND consumed = 0 ORDER BY position")

(defn- event [{:keys [id kind delivery message_edn]}]
  {:id id :kind (keyword kind) :delivery (keyword delivery) :message (edn/read-string message_edn)})

(defn pending-for [db session-id]
  (mapv event (jdbc/execute! db [pending-sql session-id] options)))

(defn ensure-triggers! [db]
  (sqlite/ensure-schema! db "inbox_triggers.sql"))

(defn trigger-records [tx scope value]
  (let [where (case scope :thread "thread=?" :owner "owner=?" :target "target=?"
                    :due "due<=?" :id "id=?" :startup "1=?")]
    (mapv #(edn/read-string (:record_edn %))
          (jdbc/execute! tx [(str "SELECT record_edn FROM inbox_triggers WHERE " where " ORDER BY rowid DESC") value] options))))

(defn save-trigger! [tx {:keys [id owner thread target next-at status] :as record}]
  (jdbc/execute-one! tx ["INSERT INTO inbox_triggers VALUES (?,?,?,?,?,?)
                          ON CONFLICT(id) DO UPDATE SET due=excluded.due,record_edn=excluded.record_edn"
                         id owner thread target (when (= :running status) next-at) (pr-str record)])
  record)

(defn trigger-receipt [tx thread request]
  (:id (jdbc/execute-one! tx ["SELECT id FROM inbox_trigger_receipts WHERE thread=? AND request=?" thread request] options)))

(defn register-trigger! [tx {:keys [thread id] :as record} request]
  (jdbc/execute-one! tx ["INSERT INTO inbox_trigger_receipts VALUES (?,?,?)" thread request id])
  (save-trigger! tx record))

(defn delete-trigger! [tx id]
  (jdbc/execute-one! tx ["DELETE FROM inbox_triggers WHERE id=?" id]))

(defn delete-triggers! [tx thread]
  (jdbc/execute-one! tx ["DELETE FROM inbox_triggers WHERE thread=?" thread])
  (jdbc/execute-one! tx ["DELETE FROM inbox_trigger_receipts WHERE thread=?" thread]))

(defn deliver-trigger!
  "Only the current definition can advance. The caller owns the transaction and
   notifies the Session after commit. A failed admission rolls back both writes."
  [^java.sql.Connection tx record advanced message]
  (when (= record (first (trigger-records tx :id (:id record))))
    (let [point (.setSavepoint tx)]
      (try
        (enqueue! tx (:thread record) {:trigger :enqueue} :trigger message)
        (save-trigger! tx advanced)
        (catch Exception e (.rollback tx point) (throw e))
        (finally (.releaseSavepoint tx point))))))

(defn first-pending [db session-id]
  (some-> (jdbc/execute-one! db [(str pending-sql " LIMIT 1") session-id] options) event))

(defn steer-pending? [db session-id]
  (boolean (jdbc/execute-one! db ["SELECT 1 FROM agent_inbox
                                   WHERE session_id=? AND consumed=0 AND delivery='steer' LIMIT 1"
                                  session-id])))

(defn pending-by-source [db session-id kind]
  (mapv #(edn/read-string (:message_edn %))
        (jdbc/execute! db ["SELECT message_edn FROM agent_inbox
                           WHERE session_id=? AND consumed=0 AND kind=? ORDER BY position"
                           session-id (subs (str kind) 1)] options)))

(defn prepend-legacy! [tx session-id messages]
  ;; Positions are global rowids. Allocate below the current minimum so existing
  ;; receipts and the order of interleaved senders stay intact.
  (doseq [message (reverse messages)]
    (jdbc/execute-one! tx ["INSERT INTO agent_inbox (position,id,session_id,kind,delivery,message_edn)
                            SELECT coalesce(min(position),1)-1, ?, ?, 'human', 'steer', ? FROM agent_inbox"
                           (str (random-uuid)) session-id (pr-str message)])))

(defn discard-pending! [tx session-id]
  (jdbc/execute! tx ["DELETE FROM agent_inbox WHERE session_id=? AND consumed=0" session-id]))

(defn delete-session! [tx session-id]
  (jdbc/execute! tx ["DELETE FROM agent_inbox WHERE session_id=?" session-id]))

(defn pending-session-ids [db]
  (into #{} (map :session_id)
        (jdbc/execute! db ["SELECT DISTINCT session_id FROM agent_inbox WHERE consumed = 0"] options)))

(defn consume! [tx session-id ids]
  (doseq [id ids]
    (when-not (= 1 (:next.jdbc/update-count
                     (jdbc/execute-one! tx ["UPDATE agent_inbox SET consumed = 1
                                             WHERE session_id = ? AND id = ? AND consumed = 0"
                                            session-id id])))
      (throw (ex-info "Inbox message is no longer pending"
                      {:code :inbox_consumption_conflict :session-id session-id :message-id id})))))
