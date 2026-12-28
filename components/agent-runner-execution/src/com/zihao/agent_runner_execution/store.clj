(ns com.zihao.agent-runner-execution.store
  "Durable execution ledger. Access is serialized by the execution service."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [next.jdbc :as jdbc]
            [com.zihao.agent-runner-wire.interface :as result]))

(defn open! [path]
  (io/make-parents path)
  (let [db (jdbc/get-connection
             {:dbtype "sqlite" :dbname path :busy_timeout 5000 :synchronous "FULL"})]
    (try
      (jdbc/execute! db ["PRAGMA journal_mode=WAL"])
      (jdbc/execute! db ["CREATE TABLE IF NOT EXISTS runner_executions (
                          execution_key TEXT PRIMARY KEY, request_edn TEXT NOT NULL,
                          state TEXT NOT NULL, result_edn TEXT)"])
      (jdbc/execute! db
        ["UPDATE runner_executions SET state = 'completed', result_edn = ? WHERE state = 'running'"
         (pr-str (result/failure :execution_interrupted
                   "Runner stopped before storing a result; side effects are unknown"))])
      db
      (catch Throwable error (.close db) (throw error)))))

(defn lookup [db key]
  (when-let [row (jdbc/execute-one! db
                  ["SELECT request_edn, state, result_edn FROM runner_executions WHERE execution_key = ?"
                   (pr-str key)])]
    {:request (edn/read-string (:runner_executions/request_edn row))
     :response (cond-> {:state (keyword (:runner_executions/state row))}
                 (:runner_executions/result_edn row)
                 (assoc :result (edn/read-string (:runner_executions/result_edn row))))}))

(defn accept! [db key request]
  (jdbc/execute! db
    ["INSERT INTO runner_executions (execution_key, request_edn, state) VALUES (?, ?, 'running')"
     (pr-str key) (pr-str request)]))

(defn complete! [db key result]
  (jdbc/execute! db
    ["UPDATE runner_executions SET state = 'completed', result_edn = ? WHERE execution_key = ? AND state = 'running'"
     (pr-str result) (pr-str key)]))

(defn deliver! [db key]
  (jdbc/execute! db
    ["UPDATE runner_executions SET state = 'delivered', result_edn = NULL WHERE execution_key = ? AND state = 'completed'"
     (pr-str key)]))
