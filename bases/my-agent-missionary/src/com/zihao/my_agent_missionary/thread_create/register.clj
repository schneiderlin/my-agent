(ns com.zihao.my-agent-missionary.thread-create.register
  "One Thread made durable.

   The last step of a creation writes the row: the id, the directory it belongs
   to, the frozen config, and the label a list reader shows without joining a
   mutable catalogue.

   Two things belong inside the cell rather than to its caller:

   - the write happens under the lock the Runner catalogue also takes, and the
     directory is validated again inside it. A Runner may disconnect, or stop
     reporting the directory, while the earlier steps run; a lock that only
     covered one of the two would leave that window open.
   - `:handle` is what the caller asked for, a base rather than the answer. The
     storage writer resolves it to a handle unique in the account (deriving one
     from the title when absent), so the handle is read back from the row instead
     of assumed.

   IO is injected: `:directory` is `(fn [runner-id workdir] binding)`, the
   account's directory authority bound to the caller's account; `:sessions` is
   the Session store; `:lock` is the object the Runner catalogue synchronizes on.
"
  (:require [com.zihao.agent-skill.interface :as skill]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [missionary.core :as m]))

(defn frozen-model-label
  "Display label for a frozen model selection: the name the user gave the model
   when the thread was created, else the remote model, else its catalogue id.
   Session rows freeze this so a list reader never joins a mutable catalogue."
  [{:keys [name remote-model model-id]}]
  (or (not-empty name) (not-empty remote-model) model-id))

(defn- thread-config [config]
  (if (:model-id config)
    (-> (select-keys config [:user-id :model-id :effort :workflow-kind :runtime :creation-context])
        (update-in [:creation-context :skills] #(filterv (fn [row] (not= skill/server-scope (:scope row))) %))
        (assoc :agent-definition
               (-> (select-keys (:agent-definition config) [:id :execution-strategy])
                   (assoc :tools (filterv :runner-plugin-id (get-in config [:agent-definition :tools]))))))
    config))

(defn- register
  [{:keys [directory sessions lock]} {:keys [user-id binding config title handle parent-session-id]}]
  (let [{:keys [runner-id workdir]} binding
        row (merge binding
                   {:user-id user-id
                    :title title
                    :handle handle
                    :parent-session-id parent-session-id
                    ;; What the Thread shows and routes by comes from the frozen
                    ;; config, never from the request that produced it.
                    :agent-id (get-in config [:agent-definition :id])
                    :model-id (:model-id config)
                    :model-label (frozen-model-label config)
                    :config (thread-config config)})]
    (locking lock
      (directory runner-id workdir)
      (if-let [reserve! (:reserve! sessions)]
        (reserve! row)
        (let [id (str (random-uuid))]
          ((:create! sessions) id row)
          {:thread-id id :handle (:handle (:summary ((:metadata-for sessions) user-id id)))})))))

(def cell
  {:id :thread/register
   :execution :missionary/task
   :doc "在锁内复查目录并写入线程，返回实际分配的唯一名称。"
   :requires [:directory :sessions :lock]
   :impl (fn [resources data]
           (m/via m/blk
             (cell-workflow/guard #(register resources data))))
   :schema {:input [:map
                    [:user-id :string]
                    ;; The Runner and the directory, as the binding step froze
                    ;; them: one pair, so the write cannot disagree with the
                    ;; check it repeats.
                    [:binding
                     [:map
                      [:runner-id :string]
                      [:workdir :string]]]
                    [:config :map]
                    [:title [:maybe :string]]
                    [:handle [:maybe :string]]
                    [:parent-session-id {:optional true} [:maybe :string]]]
            :output [:or
                     [:map
                      [:thread-id :string]
                      [:handle :string]]
                     cell-workflow/refused]}})
