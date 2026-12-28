(ns com.zihao.my-agent-web.rf2.ui.spaces.view
  (:require [com.zihao.agent-rf2-chat-surface.interface :as surface]
            [com.zihao.agent-rf2-chat-surface.interface.thread-selector :as threads]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.route-event :as routes]
            [com.zihao.my-agent-web.rf2.ui.items.view :as items]
            [com.zihao.my-agent-web.rf2.ui.mobile.event :as mobile]
            [com.zihao.my-agent-web.rf2.ui.spaces.chat :as chat]
            [com.zihao.my-agent-web.rf2.ui.spaces.event :as event]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as live]
            [com.zihao.my-agent-web.rf2.ui.spaces.model :as model]
            [com.zihao.my-agent-web.rf2.ui.spaces.source :as source]
            [re-frame.core :as rf]))

(defn- message [uid {:keys [author body created]}]
  [(if (= uid author) :me author)
   (.toLocaleString (js/Date. created) "zh-CN" #js {:month "numeric" :day "numeric" :hour "2-digit" :minute "2-digit"}) body])

(rf/reg-sub ::workspace
  (fn [db [_ query]]
    (let [{:keys [directory page posts detail error] :as state} (source/state db query)]
      (if directory
        (let [items (if (= :space (first page)) (mapv (partial message (:user-id directory)) posts)
                        (live/history-items (:turns detail)))]
          (model/project (merge directory (dissoc state :directory) {:messages {page items}})))
        {:live? true :page [:loading] :error (or error (when-not (surface/capability? db :spaces)
                                                      "此服务暂未启用 Spaces。"))}))))

(rf/reg-sub ::directory (fn [db _] (source/directory db)))
(rf/reg-sub ::private-avatar
  (fn [db [_ thread-id]]
    (let [{:keys [private bots]} (source/directory db)]
      (some (fn [[id thread]] (when (= thread thread-id) (get-in bots [id :avatar]))) private))))
(rf/reg-sub ::query (fn [db _] (source/route-query db)))
(rf/reg-sub ::private? (fn [db _] (when-let [directory (source/directory db)]
                                   (some? (live/private-thread directory (source/route-query db))))))

(def bot-names ::bot-names)
(rf/reg-sub bot-names :<- [::workspace nil] (fn [state _] (update-vals (:owned state) :name)))

(rf/reg-view navigation [{:keys [selector bot-names on-thread-select row-options]}]
  (let [context {:root-path []}
        workspace @(subscribe [::workspace nil])
        directory @(subscribe [threads/state context bot-names (:private workspace)])
        state (assoc workspace :emit #(dispatch [event/action nil %])
                     :items-navigation [items/navigation {}]
                     :row-options (merge directory row-options context {:dispatch dispatch})
                     :open-work! (fn [id]
                                   (dispatch [threads/select-id context id])
                                   (when on-thread-select (on-thread-select id)))
                     :t (i18n/translator @(subscribe (i18n/locale-query))))
        query @(subscribe [::query])]
    [:<>
     [minimal/spaces-navigation (cond-> state (:spaces state) (assoc :page (live/page state query))) selector]
     (when (:panel state)
       [minimal/spaces-dialog state])]))

(rf/reg-view panel [{:keys [mobile? query close!]}]
  (let [state (assoc @(subscribe [::workspace query]) :t (i18n/translator @(subscribe (i18n/locale-query))))
        emit (fn [[op arg :as intent]]
               (cond
                 (= :menu op)
                 (dispatch [mobile/back-to-threads-id])
                 (and (= op :panel) (nil? arg) (= (:panel state) (live/panel-for query)) (:panel query))
                 (if close! (close!) (dispatch [routes/navigate-id (live/location state (:page state))]))
                 :else (dispatch [event/action query intent])))]
    [:div {:data-region "spaces" :style {:height (if mobile? "100dvh" "100%") :min-height 0}}
     [minimal/spaces-workspace (merge state {:emit emit :mobile? mobile?}
                                      (when (and (:messages state) (not (:panel state)))
                                        (chat/props state emit)))]]))
