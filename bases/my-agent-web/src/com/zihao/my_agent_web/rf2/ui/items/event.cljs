(ns com.zihao.my-agent-web.rf2.ui.items.event
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-web.rf2.route-event :as routes]
            [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
            [com.zihao.my-agent-web.rf2.ui.items.model :as model]
            [com.zihao.my-agent-web.rf2.ui.thread-reference :as reference]
            [re-frame.core :as rf]))

(rf/reg-fx ::post
  (fn [_ [page command]]
    (let [{:keys [dispatch]} (rf/capture-frame)]
      (-> (chat/request! {:url "/api/items/commands" :method :post :body command})
          (.then #(dispatch [::result page command % nil]))
          (.catch #(dispatch [::result page command nil (chat/error->data %)]))))))

(defn- error-message [error]
  (case (get-in error [:response-body :error :code])
    "item_conflict" "内容已变更。请对照最新版本，确认后再保存。"
    "question_resolved" "这个问题已经回答或撤销。"
    "item_closed" "请先重新打开工单。"
    "target_not_found" "找不到关联目标，请检查 ID 和访问权限。"
    "invalid_item" "请检查必填内容、重复的标签或选项，以及链接格式。"
    "保存失败，请重试。"))

(rf/reg-event ::result
  (fn [{:keys [db]} [_ page command result error]]
    (let [path (conj model/root page)
          local (get-in db path)]
      (when (= (:pending local) command)
        (if error
          {:db (update-in db path assoc :error (error-message error) :pending nil :failed command)
           :fx (when (= 401 (:http-status error)) [[:dispatch [connection/check-auth-id]]])}
          {:db (update-in db path
                 (fn [state]
                   (cond-> (dissoc state :pending :failed :error)
                     (#{"create" "edit" "edit-comment" "link" "ask" "comment"} (:op command))
                     (dissoc :editor)
                     (:ref command) (update :answers dissoc (:ref command)))))
           :fx (cond-> []
                 (= "link" (:op command)) (conj [:dispatch [connection/sync-id]])
                 (and (= "create" (:op command)) (= page (model/route-page db)))
                 (conj [:dispatch [routes/navigate-id (model/location (:item result))]]))})))))

(rf/reg-event ::action
  (fn [{:keys [db]} [_ page [op k v]]]
    (let [path (conj model/root page)
          {:keys [pending failed]} (get-in db path)]
      (case op
        :visit {:fx [[:dispatch [routes/navigate-id (if k (model/location k v) "/")]]]}
        :thread {:fx [[:dispatch [connection/select-id k {:new-tab? true}]]]}
        :source {:fx [[:dispatch [reference/open-by-id {:thread-id k :row-id v :prefer-group? true :new-tab? true}]]]}
        :set {:db (assoc-in db (into path k) v)}
        :editor {:db (update-in db path assoc :editor k :error nil) :fx [[:dispatch [connection/sync-id]]]}
        :more {:db (update-in db (conj path :limit) (fnil + 40) 40) :fx [[:dispatch [connection/sync-id]]]}
        :submit (when-not pending
                  (let [command (if (= k (dissoc failed :request)) failed (assoc k :request v))]
                    {:db (update-in db path assoc :pending command :error nil)
                     :fx [[::post [page command]]]}))))))
