(ns com.zihao.my-agent-missionary.thread-create.request-http
  "The browser entry to Thread creation.

   A signed-in browser selects a Runner, a directory, an Agent, a model and a
   title. That is the whole of what a body may carry here: anything else is
   dropped, so a browser cannot name a parent Thread or hand down a frozen
   definition — only a Server tool does that. The transport has already decoded
   the body under the route's size limit; this cell owns the route's contract.

   Values are forwarded as they arrive (`:any`): the creation refuses what it
   cannot use, answering with the code its caller already raises."
  (:require [missionary.core :as m]))

(def ^:private body-fields
  [:model_id :agent_id :effort :runner_id :workdir :title :handle :runtime :preset_id :bot_id :machine])

(defn- request
  "The fields one browser body may carry, in the wire spelling the creation
   reads."
  [body]
  (into {}
        (keep (fn [key] (when-let [entry (find body key)] [key (val entry)])))
        body-fields))

(def cell
  {:id :http/create-request
   :execution :missionary/task
   :doc "浏览器申请线程：只接受白名单字段，账户取自登录身份，不能指定父线程或继承配置。"
   :requires []
   :impl (fn [_ {:keys [user-id body]}]
           (m/sp
             {:user-id user-id
              :request (request body)}))
   :schema {:input [:map
                    [:user-id :string]
                    [:body :map]]
            ;; A field the body left out is absent, not broken.
            :output [:map
                     [:user-id :string]
                     [:request
                      [:map
                       [:runner_id {:optional true} :any]
                       [:bot_id {:optional true} :any]
                       [:machine {:optional true} :any]
                       [:workdir {:optional true} :any]
                       [:agent_id {:optional true} :any]
                       [:model_id {:optional true} :any]
                       [:effort {:optional true} :any]
                       [:title {:optional true} :any]
                       [:handle {:optional true} :any]
                       [:runtime {:optional true} :any]
                       [:preset_id {:optional true} :any]]]]}})
