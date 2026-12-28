(ns com.zihao.my-agent-missionary.thread-create.freeze-model
  "The runtime and model selection one Thread keeps.

   A built-in Thread freezes a model against the account's catalogue, so it
   keeps rendering the selection it was created with even after the catalogue
   row is renamed or deleted. An external runtime that owns its model (such as
   DSH) has no catalogue model to freeze and may carry a preset instead.

   This cell validates runtime availability, runtime+Agent compatibility, preset
   support, and catalogue model requirements.

   IO is injected:
   - `:models` is `(fn [user-id model-id effort] frozen)`, refusing unknown
     models or efforts via `ex-info`;
   - `:runtimes` is `{:enabled #{:builtin ...}}`."
  (:require [com.zihao.my-agent-missionary.agent-definition :as agent-definition]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [missionary.core :as m]))

(defn- freeze-model
  [{:keys [models runtimes]}
   {:keys [user-id definition runtime inherited-config model-id effort preset-id]}]
  (let [requested-runtime (or runtime (some-> inherited-config thread-runtime/runtime-kind))
        refusal (thread-runtime/validate-selection
                 {:enabled-runtimes (:enabled runtimes)
                  :runtime requested-runtime
                  :agent-id (:id definition)
                  :preset-id preset-id})]
    (if refusal
      {:refusal refusal}
      (let [kind (thread-runtime/parse-kind requested-runtime)]
        (cond
          (thread-runtime/owns-model? kind)
          {:model nil
           :runtime (thread-runtime/freeze kind preset-id model-id effort)}

          (not (and (string? model-id) (seq model-id)))
          {:refusal {:code :invalid_session
                     :status 400
                     :message "Choose a model for this Thread."}}

          :else
          {:model (models user-id model-id effort)
           :runtime (thread-runtime/freeze kind nil)})))))

(def cell
  {:id :thread/freeze-model
   :execution :missionary/task
   :doc "校验执行引擎与 Agent 组合，并固定账户模型或外部引擎配置。"
   :requires [:models :runtimes]
   :impl (fn [resources data]
           (m/via m/blk
             (cell-workflow/guard #(freeze-model resources data))))
   :schema {:input [:map
                    [:user-id :string]
                    [:definition agent-definition/definition-schema]
                    [:runtime {:optional true} [:maybe :string]]
                    [:inherited-config {:optional true} [:maybe :map]]
                    ;; Forwarded from the request; this cell decides whether the
                    ;; value is one it can freeze.
                    [:model-id :any]
                    [:effort {:optional true} :any]
                    [:preset-id {:optional true} :any]]
            :output [:or
                     [:map
                      ;; An external runtime that owns its model answers nil.
                      [:model [:maybe
                               [:map
                                [:model-id {:optional true} [:maybe :string]]
                                [:remote-model {:optional true} [:maybe :string]]]]]
                      [:runtime [:map [:kind :keyword]]]]
                     cell-workflow/refused]}})
