(ns com.zihao.my-agent-missionary.thread-create.freeze-config
  "Build the initial display config and each execution's secret-free snapshot.
   Compaction must budget the exact prompt, tools and skill rows being sent."
  (:require [com.zihao.agent-skill.interface :as skill]
            [com.zihao.my-agent-missionary.agent-definition :as agent-definition]
            [missionary.core :as m]))

(def ^:private overhead-allowance
  "Tokens the prompt framing costs on top of the context it quotes."
  1024)

(defn config
  [{:keys [user-id model session-definition context runtime runner-skills server-skills]}]
  (let [config (assoc model
                      :user-id user-id
                      :runtime (or runtime {:kind :builtin})
                      :agent-definition session-definition
                      :workflow-kind (or (:workflow-kind session-definition) "default")
                      :creation-context
                      {:agents-md (:agents_md context)
                       :shell-instructions (:shell_instructions context)
                       :skills (skill/merge-catalog runner-skills server-skills)})]
    (assoc config :context-overhead-tokens
           (+ overhead-allowance
              (alength (.getBytes
                        (pr-str [session-definition (:creation-context config)])
                        "UTF-8"))))))

(def cell
  {:id :thread/freeze-config
   :execution :missionary/task
   :doc "合并指令和技能，记录上下文开销，生成线程配置。"
   :requires []
   :impl (fn [_ data]
           (m/sp
             {:config (config data)}))
   :schema {:input [:map
                    [:user-id :string]
                    ;; An Agent that owns its model froze no selection.
                    [:model [:maybe [:map [:remote-model {:optional true} [:maybe :string]]]]]
                    [:session-definition agent-definition/definition-schema]
                    [:context :map]
                    [:runtime {:optional true} [:maybe :map]]
                    [:runner-skills [:vector :map]]
                    [:server-skills [:vector :map]]]
            :output [:map [:config :map]]}})
