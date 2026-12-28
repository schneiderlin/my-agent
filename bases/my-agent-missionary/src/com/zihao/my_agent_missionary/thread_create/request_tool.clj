(ns com.zihao.my-agent-missionary.thread-create.request-tool
  "The Server-tool entry to Thread creation.

   A spawn's tool arguments become the same `{:user-id :request}` a browser
   produces. The child inherits the parent's Runner and directory; Agent, model
   and workdir may be overridden, and an omitted Agent falls back to the parent's
   declared spawn default or to the parent's own frozen definition.

   A directory name stands for a registration: it must match exactly one path the
   parent's Runner reports, which is why `:directories` is a resource. Both
   failures are the tool's own codes, returned as a refusal so the caller answers
   the way it already does."
  (:require [clojure.string :as str]
            [com.zihao.cell.interface :refer [hint]]
            [missionary.core :as m]))

(defn- fail!
  "A refusal this cell decided on."
  [code message]
  (throw (ex-info message {:code code})))

(defn- refusal-of
  [error]
  (when-let [code (:code (ex-data error))]
    {:code code :message (ex-message error)}))

(defn- resolve-workdir
  "A directory name must match exactly one registration on the parent's Runner;
   a path is taken as written and the creation validates it."
  [directories user-id runner-id requested]
  (if (re-find #"[/\\]" requested)
    requested
    (let [matches (into #{}
                        (filter #(= requested (last (str/split % #"[/\\]+"))))
                        (directories user-id runner-id))]
      (case (count matches)
        1 (first matches)
        0 (fail! :runner_directory_not_allowed
                 (str "No directory named " (pr-str requested)
                      " is registered on this Thread's Runner. Use a registered path."))
        (fail! :ambiguous_workdir
               (str "More than one directory is named " (pr-str requested)
                    " on this Thread's Runner. Specify the full registered path."))))))

(defn- spawn-request
  "What a spawn's tool arguments become as a creation request."
  [{:keys [directories]}
   {:keys [user-id tool-args parent-session-id parent-config runner-id workdir]}]
  (let [config parent-config
        model-id (or (:model_id tool-args) (:model-id config))
        selected-agent-id (or (:agent_id tool-args)
                              (get-in config [:agent-definition :spawn-agent-id]))
        requested-workdir (:workdir tool-args)]
    {:user-id user-id
     :request {:runner_id runner-id
               :workdir (if requested-workdir
                          (resolve-workdir directories user-id runner-id requested-workdir)
                          workdir)
               :title (:title tool-args)
               :handle (:handle tool-args)
               :model_id model-id
               :agent_id selected-agent-id
               :effort (when (= model-id (:model-id config)) (:effort config))
               :parent_session_id parent-session-id
               :inherited_config (when-not selected-agent-id config)}}))

(def cell
  {:id :tool/create-request
   :execution :missionary/task
   :doc "工具派生线程：沿用父线程的 Runner，可改目录、Agent 和模型。宿主创建成功后才发送任务。"
   :requires [:directories]
   :impl (fn [resources data]
           (m/via m/blk
             (try (hint "目录简称必须唯一匹配；完整路径交给创建流程校验。未选 Agent 时先用派生默认值，再考虑继承父线程。"
                    (spawn-request resources data))
                  (catch clojure.lang.ExceptionInfo error
                    (if-let [refusal (refusal-of error)]
                      {:refusal refusal}
                      (throw error))))))
   :schema {:input [:map
                    [:user-id :string]
                    [:tool-args :map]
                    [:parent-session-id :string]
                    [:parent-config :map]
                    [:runner-id :string]
                    [:workdir :string]]
            :output [:or
                     [:map
                      [:user-id :string]
                      [:request
                       [:map
                        [:runner_id :string]
                        [:workdir :string]
                        [:agent_id [:maybe :string]]
                        [:model_id [:maybe :string]]
                        [:effort [:maybe :string]]
                        [:title [:maybe :string]]
                        [:handle [:maybe :string]]
                        [:parent_session_id [:maybe :string]]
                        [:inherited_config [:maybe :map]]]]]
                     [:map
                      [:refusal
                       [:map
                        [:code :keyword]
                        [:message :string]]]]]}})
