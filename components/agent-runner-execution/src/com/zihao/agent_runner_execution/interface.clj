(ns com.zihao.agent-runner-execution.interface
  "JVM test/embedding adapter for the shared execution core. Product native
   execution is my-agent-runner.runtime, using the same admission contract."
  (:require [missionary.core :as m]
            [com.zihao.agent-runner-execution.store :as store]
            [com.zihao.agent-runner-wire.interface :as wire]))

(defn service
  "Opens one durable JVM execution runtime over the shared admission contract.

  The process owner calls this once. It owns the execution ledger, the workers,
  and the accepted-before-started ordering: `accept!` is committed before the
  tool task starts, so a restart still knows a request was admitted. On open,
  executions left `running` by a previous process are completed with the
  `:execution_interrupted` failure, because their side effects are unknown.

  Parameters:
  - `path` — SQLite file path of the execution ledger; parent directories are
    created.
  - `tool-task` — function of one admitted request map returning a cold task that
    completes with a structured machine result (`wire/validate!` is applied to
    it). Its failures become a `wire/failure` result, so a crashing tool never
    poisons the ledger.

  Returns: runtime map:
  - `:handle!` — function of one `wire/handle-execution!` message map, applying
    `:execute`, `:poll` or `:ack` against the ledger.
  - `:shutdown!` — zero-argument teardown that marks the runtime closed, closes
    the database, and cancels the running tasks.

  `:handle!` throws `ex-info` (`:code :execution_stopped`) after shutdown, plus
  the `wire/handle-execution!` errors for an invalid key, request or operation.
  Cancelling a Runner connection must never call `:shutdown!`; shutdown is the
  process owner's decision."
  [path tool-task]
  (let [db (store/open! path)
        runtime (atom {:closed? false :tasks {}})
        finish! (fn [key value]
                  (locking runtime
                    (when-not (:closed? @runtime)
                      (try (store/complete! db key value)
                           (finally (swap! runtime update :tasks dissoc key))))))
        start! (fn [key request]
                 (swap! runtime assoc-in [:tasks key] nil)
                 (let [task (m/via m/blk (wire/validate! (m/? (tool-task request))))
                       cancel (task #(finish! key %)
                                #(finish! key (wire/failure (or (:code (ex-data %)) :tool_failed)
                                                             (or (ex-message %) (str %)))))]
                   (when (contains? (:tasks @runtime) key)
                     (swap! runtime assoc-in [:tasks key] cancel))))]
    {:handle! (fn [message]
                (locking runtime
                  (when (:closed? @runtime)
                    (throw (ex-info "Execution runtime is stopped" {:code :execution_stopped})))
                  (wire/handle-execution! {:lookup #(store/lookup db %) :accept! #(store/accept! db %1 %2)
                                 :deliver! #(store/deliver! db %) :start! start!} message)))
     :shutdown! (fn []
                  (let [tasks (locking runtime
                                (when-not (:closed? @runtime)
                                  (let [tasks (keep identity (vals (:tasks @runtime)))]
                                    (reset! runtime {:closed? true :tasks {}})
                                    (.close db) tasks)))]
                    (doseq [cancel tasks] (cancel))))}))
