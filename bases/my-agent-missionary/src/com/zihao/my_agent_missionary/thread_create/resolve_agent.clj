(ns com.zihao.my-agent-missionary.thread-create.resolve-agent
  "Which Agent one Thread freezes.

   Three sources answer the same question, in this order: the definition a parent
   already froze (a spawn names no Agent and inherits the parent's), one row of
   the account's directory, or a built-in the Server ships. The directory refuses
   an Agent this account cannot select, and that refusal is the `:invalid_agent`
   its callers already answer with — the cell decides nothing about identity.

   Execution runtime ownership is separate from Agent Definition resolution and
   lives in `thread-runtime` / `:thread/freeze-model`.

   IO is injected: `:agents` is `{:resolve! (fn [user-id agent-id] definition)}`."
  (:require [com.zihao.my-agent-missionary.agent-definition :as agent-definition]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [missionary.core :as m]))

(defn- resolve-agent
  [{:keys [agents]} {:keys [user-id agent-id inherited-config]}]
  (let [{:keys [resolve!]} agents
        definition (or (:agent-definition inherited-config)
                       (resolve! user-id agent-id))]
    {:definition definition}))

(def cell
  {:id :thread/resolve-agent
   :execution :missionary/task
   :doc "优先沿用父线程的定义，否则从账户解析 Agent。"
   :requires [:agents]
   :impl (fn [resources data]
           (m/via m/blk
             (cell-workflow/guard #(resolve-agent resources data))))
   :schema {:input [:map
                    [:user-id :string]
                    ;; An Agent id is forwarded from the request: the directory
                    ;; is what refuses one it cannot resolve.
                    [:agent-id {:optional true} :any]
                    [:inherited-config {:optional true} [:maybe :map]]]
            :output [:or
                     [:map
                      [:definition agent-definition/definition-schema]]
                     cell-workflow/refused]}})
