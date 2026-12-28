(ns com.zihao.agent-definition.schemas
  "The Agent declaration as data, so a workflow can name it instead of restating
   it.

   A declaration is what `resolve!` freezes into a Session's `:config`: a prompt,
   the tools it may call and the workflow kind it belongs to. `:tools` carry the
   wire shape the model adapter sends.

   This namespace is pure data and touches no registry. A process that wants
   these names composes them into its own registry once — `bin/myc-schema` does
   that for the manifest CLI — because two namespaces each installing a default
   registry would keep only the last one."
  )

(def schemas
  "Named schemas this brick owns. Keywords are namespaced by owner, so bricks
   cannot collide in one composed registry."
  {:agent.definition/tool
   [:map
    [:name :string]
    [:description :string]
    [:input-schema :map]]

   :agent.definition/definition
   [:map
    [:id :string]
    [:name [:maybe :string]]
    [:prompt :string]
    [:tool-ids [:vector :string]]
    [:tools [:vector :agent.definition/tool]]
    [:builtin? {:optional true} [:maybe :boolean]]
    [:workflow-kind {:optional true} [:maybe :string]]
    [:spawn-agent-id {:optional true} [:maybe :string]]]})
