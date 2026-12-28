(ns com.zihao.my-agent-missionary.thread-create.accept
  "One creation request, normalised.

   Both entries — the browser command and a spawn tool — answer the same
   `{:user-id :request}`, and this cell decides whether that is a creation:

   - the account is the authenticated identity, so a request cannot claim it;
   - a Runner and a directory are required, and the fields a creation forwards
     (Agent, model, effort, preset) are the resolvers' to refuse;
   - `:title` and `:handle` may be absent but not of another type;
   - a parent Thread belongs to a Server tool, so a body cannot claim one.

   Inbound values are `:any` on purpose: this cell is the validator, and a schema
   that typed a value first would turn a refused request into a failed workflow
   instead of the `:invalid_session` a route answers with. The accepted shape is
   typed, because that is the contract the rest of the graph reads — every key it
   declares is one this cell always answers, `nil` included, so a later cell can
   require it at its own boundary."
  (:require [clojure.string :as str]
            [missionary.core :as m]))

(defn- text [value] (when (and (string? value) (not (str/blank? value))) value))

(defn- wire
  "The wire shape one creation request is read from; both entries produce it."
  [request]
  {:runner-id (:runner_id request)
   :workdir (:workdir request)
   :agent-id (:agent_id request)
   :model-id (:model_id request)
   :effort (:effort request)
   :title (:title request)
   :handle (:handle request)
   :runtime (:runtime request)
   :preset-id (:preset_id request)
   :parent-session-id (:parent_session_id request)
   :inherited-config (:inherited_config request)})

(defn- accept-request
  "One normalised creation request, or a refusal."
  [user-id request]
  (let [{:keys [runner-id workdir title handle runtime parent-session-id] :as fields} (wire request)]
    (if (and (text user-id)
             (text runner-id)
             (text workdir)
             (or (nil? title) (string? title))
             (or (nil? handle) (string? handle))
             (or (nil? runtime) (string? runtime))
             (or (nil? parent-session-id) (string? parent-session-id)))
      (assoc fields :user-id user-id)
      {:refusal {:code :invalid_session
                 :status 400
                 :message "A Thread needs an account, a Runner and a directory."}})))

(def ^:private refusal-schema
  [:map
   [:code :keyword]
   [:status {:optional true} :int]
   [:message :string]])

(def cell
  {:id :thread/accept
   :execution :missionary/task
   :doc "检查账户、Runner、目录和可选字段，接受后统一字段名。"
   :requires []
   :impl (fn [_ {:keys [user-id request]}]
           (m/sp
             (accept-request user-id request)))
   :schema {:input [:map
                    [:user-id {:optional true} [:maybe :string]]
                    [:request
                     [:map
                      [:runner_id {:optional true} :any]
                      [:workdir {:optional true} :any]
                      [:agent_id {:optional true} :any]
                      [:model_id {:optional true} :any]
                      [:effort {:optional true} :any]
                      [:title {:optional true} :any]
                      [:handle {:optional true} :any]
                      [:runtime {:optional true} :any]
                      [:preset_id {:optional true} :any]
                      [:parent_session_id {:optional true} :any]
                      [:inherited_config {:optional true} [:maybe :map]]]]]
            :output [:or
                     [:map
                       [:user-id :string]
                       [:runner-id :string]
                       [:workdir :string]
                       [:agent-id :any]
                       [:model-id :any]
                       [:effort :any]
                       [:title [:maybe :string]]
                       [:handle [:maybe :string]]
                       [:runtime [:maybe :string]]
                       [:preset-id :any]
                       [:parent-session-id [:maybe :string]]
                       [:inherited-config [:maybe :map]]]
                     [:map [:refusal refusal-schema]]]}})
