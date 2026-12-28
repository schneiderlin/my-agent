(ns com.zihao.my-agent-web.rf2.ui.spaces.event
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-web.rf2.route-event :as routes]
            [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as live]
            [com.zihao.my-agent-web.rf2.ui.spaces.model :as model]
            [com.zihao.my-agent-web.rf2.ui.spaces.source :as source]
            [re-frame.core :as rf]))

(def action ::action)

(rf/reg-fx ::command
  (fn [_ [token request]]
    (let [{:keys [dispatch]} (rf/capture-frame)]
      (-> (chat/request! (assoc request :method :post))
          (.then #(dispatch [::accepted token %]))
          (.catch #(dispatch [::failed token (chat/error->data %)]))))))

(defn- navigate [location] {:fx [[:dispatch [routes/navigate-id location]]]})

;; A push can change the current selection before the HTTP receipt arrives.
;; Only the command's original page owns its draft and navigation target.
(rf/reg-event ::accepted
  (fn [{:keys [db]} [_ [query :as token] result]]
    (let [path (source/local-path query)
          {:keys [pending] :as local} (get-in db path)
          {:keys [page intent space]} pending
          [op] intent]
      (when (= token (:token pending))
        (let [target (live/after-mutation space intent result)
              next-state (cond-> (assoc local :pending nil :error nil)
                           (not= op :avatar) (assoc :panel nil)
                           (= op :send) (-> (update :drafts dissoc page)
                                            (update-in [:revisions page] (fnil inc 0))))]
          (cond-> {:db (assoc-in db path next-state)}
            (and target (or (nil? query) (= query (source/route-query db))))
            (merge (navigate (live/location nil target)))))))))

(rf/reg-event ::failed
  (fn [{:keys [db]} [_ [query :as token] error]]
    (when (= token (get-in db (into (source/local-path query) [:pending :token])))
      (let [message (case (get-in error [:response-body :error :code])
                      "unknown_member" "找不到该账号，请核对账号 ID。"
                      "invalid_avatar" "头像无法保存，请重新选择图片。"
                      "runner_offline" "Runner 已离线，请重新选择。"
                      "not_space_creator" "只有创建者可以管理成员。"
                      ("unknown_thread" "unknown_space" "unknown_bot") "对话已不可用。"
                      (or (:message error) "请求失败，请重试。"))]
        {:db (update-in db (source/local-path query) assoc :pending nil :error message)
         :fx (when (= 401 (:http-status error)) [[:dispatch [connection/check-auth-id]]])}))))

(rf/reg-event action
  (fn [{:keys [db]} [_ query [op arg value :as intent]]]
    (let [path (source/local-path query)
          {:keys [directory pending page] :as state} (source/state db query)
          [kind id] (when (vector? arg) arg)]
      (cond
        (= op :exit) (navigate "/")
        (= op :providers) (navigate "/settings/providers")
        (= op :retry-load) {:fx [[:dispatch [connection/retry-spaces-id]]]}
        (= op :draft) (when (and directory (= (second arg) (get-in state [:revisions (first arg)] 0)))
                        {:db (assoc-in db (into path [:drafts (first arg)]) value)})
        (or pending (not directory)) nil
        (= op :bot-settings) (navigate (str (live/location directory [:bot arg]) "&panel=settings"))
        (and (= op :panel) (#{:settings :members} arg) (not= arg (live/panel-for query)))
        (assoc (navigate (str (live/location directory page) "&panel=" (name arg)))
               :db (update-in db path assoc :panel nil))
        (= op :visit)
        (let [thread (get-in directory [:threads id])]
          (when (or (not= kind :thread) (and thread (model/visible? directory thread)))
            (assoc (if (and (= kind :thread) (not (:space thread)))
                     {:fx [[:dispatch [connection/select-id id]]]}
                     (navigate (live/location directory arg)))
                   :db (update-in db path assoc :panel nil))))
        (#{:panel :filter :toggle-tool} op)
        {:db (update-in db path #(dissoc (model/change (assoc % :page page :error nil) intent) :page))}
        :else (when-let [options (live/mutation state intent)]
                (let [token [query (random-uuid)]
                      command {:token token :intent [op arg] :page page :space (get-in options [:body :space])}]
                  {:db (update-in db path assoc :pending command :error nil)
                   :fx [[::command [token options]]]}))))))
