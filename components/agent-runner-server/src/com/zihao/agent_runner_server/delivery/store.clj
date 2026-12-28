(ns com.zihao.agent-runner-server.delivery.store
  "Server-owned durable dispatch intents and result/ACK handoff."
  (:require [clojure.edn :as edn]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]
            [com.zihao.agent-sqlite.interface :as sqlite]))

(def ^:private options {:builder-fn rs/as-unqualified-lower-maps})

(defn initialize! [db]
  (when-not (:delivery db) (sqlite/ensure-schema! db "runner_deliveries.sql")))

(defn load! [db key]
  (if-let [store (:delivery db)] ((:load! store) key)
  (when-let [row (jdbc/execute-one! db
                  ["SELECT * FROM runner_deliveries WHERE execution_key = ?" (pr-str key)] options)]
    {:key key :request (edn/read-string (:request_edn row))
     :result (some-> (:result_edn row) edn/read-string)
     :phase (keyword (:phase row))})))

(defn accept! [db key request]
  (if-let [store (:delivery db)] ((:accept! store) key request)
  (let [encoded-key (pr-str key)
        encoded-request (pr-str request)]
    (sqlite/with-write-transaction [tx db]
      (jdbc/execute! tx
        ["INSERT OR IGNORE INTO runner_deliveries VALUES (?, ?, NULL, 'pending')"
         encoded-key encoded-request])
      (let [row (load! tx key)]
        (when-not (= request (:request row))
          (throw (ex-info "Execution key reused with another request" {:code :execution_key_conflict})))
        row)))))

(defn complete! [db key result]
  (if-let [store (:delivery db)] ((:settle! store) key result true)
  ;; The result and ACK obligation become durable in the SAME commit. The
  ;; session may consume this result later, or already have been cancelled.
  (let [encoded-result (pr-str result)
        encoded-key (pr-str key)]
    (sqlite/with-write-lock db
      (jdbc/execute! db
        ["UPDATE runner_deliveries SET result_edn = ?, phase = 'ack'
          WHERE execution_key = ? AND phase = 'pending'" encoded-result encoded-key])))))

(defn compact! [db key original projected]
  (if-let [store (:delivery db)] ((:compact! store) key original projected)
  (let [update-sql ["UPDATE runner_deliveries SET result_edn = ?
                     WHERE execution_key = ? AND phase IN ('ack','done') AND result_edn = ?"
                    (pr-str projected) (pr-str key) (pr-str original)]]
    (sqlite/with-write-lock db (jdbc/execute! db update-sql)))))

(defn settle-without-ack! [db key result]
  (if-let [store (:delivery db)] ((:settle! store) key result false)
  ;; A lost result or refused execution is terminal, with no Runner result to acknowledge.
  (sqlite/with-write-lock db
    (when-not (= 1 (:next.jdbc/update-count
                     (jdbc/execute-one! db
                       ["UPDATE runner_deliveries SET result_edn = ?, phase = 'done'
                         WHERE execution_key = ? AND phase = 'pending' AND result_edn IS NULL"
                        (pr-str result) (pr-str key)])))
      (throw (ex-info "Runner delivery is no longer pending" {:code :delivery_settlement_conflict}))))))

(defn acknowledged! [db key]
  (if-let [store (:delivery db)] ((:acknowledged! store) key)
  (let [encoded-key (pr-str key)]
    (sqlite/with-write-lock db
      (jdbc/execute! db
        ["UPDATE runner_deliveries SET phase = 'done' WHERE execution_key = ? AND phase = 'ack'"
         encoded-key])))))

(defn unfinished [db]
  (if-let [store (:delivery db)] ((:unfinished store))
  (mapv #(edn/read-string (:execution_key %))
    (jdbc/execute! db ["SELECT execution_key FROM runner_deliveries WHERE phase != 'done'"] options))))
