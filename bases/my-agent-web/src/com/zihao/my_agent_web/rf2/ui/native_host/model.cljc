(ns com.zihao.my-agent-web.rf2.ui.native-host.model
  (:require
   [com.zihao.my-agent-runner-state.interface :as runner-state]))

(def state-path [:rf2/native-host])

(defn normalize-state
  [state]
  (when (map? state)
    (-> (runner-state/normalize-state state)
        (update-in [:sign-in :status] #(some-> % keyword))
        (assoc :available? true))))

(defn native-state
  [db]
  (get-in db state-path))

(defn local-runner-id
  "Runner hosting this GUI, supplied by the native bridge. A browser has no
   local Runner, even when the active thread is bound to one."
  [db]
  (let [id (:runner-id (native-state db))]
    (when (some? id) (if (keyword? id) (name id) (str id)))))

(defn thread-worktree [state {:keys [id runner-id metadata]}]
  (let [{local-runner :runner-id :keys [entries]} (:worktree-bindings state)]
    (when (and local-runner (= local-runner (or runner-id (:runner-id metadata))))
      (some #(when (= id (:thread-id %)) (:directory %)) entries))))

(defn available?
  [db]
  (true? (:available? (native-state db))))
