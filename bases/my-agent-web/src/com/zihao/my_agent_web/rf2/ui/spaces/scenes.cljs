(ns com.zihao.my-agent-web.rf2.ui.spaces.scenes
  (:require [com.zihao.agent-rf2-chat-surface.interface.thread-selector :as selector]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.spaces.chat :as chat]
            [com.zihao.my-agent-web.rf2.ui.spaces.fixtures :as fixtures]
            [com.zihao.my-agent-web.rf2.ui.spaces.model :as model]
            [com.zihao.re-frame-playbook.interface :as pb]
            [re-frame.core :as rf]))

(rf/reg-event ::init
 (fn [{:keys [db]} [_ overrides]]
   {:db (cond-> (assoc db ::state (merge fixtures/workspace overrides))
          (:work overrides)
          (assoc :active-thread-id "retry"
                 :threads (into [{:id "audit" :title "检查表单可访问性"}
                                 {:id "notes" :title "整理发布说明"}] (:work overrides))
                 :ui {:thread-group-expanded {"thread-group:no-workdir" true}}))}))

(rf/reg-event ::archive
 (fn [{:keys [db]} [_ id]]
   {:db (update db :threads #(filterv (fn [row] (not= id (:id row))) %))}))

(rf/reg-event ::action
 (fn [{:keys [db]} [_ intent]]
   {:db (update (cond-> db
                  (= :visit (first intent)) (assoc :active-thread-id (some-> intent second second name))) ::state
                (fn [state]
                  (case (first intent)
                    :exit (assoc state :page [:home] :panel nil)
                    :bot-settings (assoc state :page [:bot (second intent)] :panel :settings)
                    :providers (assoc state :error "预览中不会跳转到模型设置。")
                    :invite (model/change state [:add (second intent)])
                    (model/change state intent))))}))

(rf/reg-sub ::workspace (fn [db _] (some-> (::state db) model/project)))

(rf/reg-view ^{:rf/id ::preview} preview [{:keys [preview-theme]}]
  [ds/theme (or preview-theme {:design-system :minimal})
   (when-let [state @(subscribe [::workspace])]
     (let [names (update-vals (:owned state) :name)
           directory @(subscribe [selector/state {:root-path []} names])
           state (assoc state :t (i18n/translator :zh))
           emit #(dispatch [::action %])
           filters? (= :filters (:panel state))
           options {:bot-work (:bot-work directory)
                    :private-rows {:bob {:status :idle :thread-preview {:created-at 1797991200000 :updated-at 1797991680000}}}
                    :archive-supported? true :generate-title-supported? true :tags-supported? true
                    :dispatch (fn [[event _ id :as action]]
                                (cond (= event selector/archive-id) (dispatch [::archive id])
                                      (= event selector/set-branch-expanded-id) (dispatch action)))}
           navigation (fn [selector]
                        [minimal/spaces-navigation
                         (assoc state :emit emit :open-work! #(emit [:visit [:thread (keyword %)]])
                                :row-options options) selector])]
       [:div {:data-region "spaces-preview"
              :style {:display "grid" :grid-template-columns "260px minmax(0, 1fr)"
                      :height "max(420px, calc(100dvh - 115px))"}}
         (if (:work state)
           [ds/thread-list {:t (:t state) :selector {:t (:t state) :directory-bot-names names} :navigation navigation}]
           (navigation nil))
         [minimal/spaces-workspace (merge (cond-> state filters? (dissoc :panel)) {:emit emit} (chat/props state emit))]
         (when filters? [minimal/spaces-dialog (assoc state :emit emit)])]))])

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :spaces :component ::preview
    :scope :page :title "Spaces"
    :states (mapv (fn [[id overrides]] [id {} {:initial-events [[::init overrides]]}])
                  [[:chat {}] [:members {:panel :members}] [:add-bot {:panel :add}]
                   [:bot-work {:page [:thread :retry]
                               :bots (assoc-in (:bots fixtures/workspace) [:bob :name] "Software Design Tutor")
                               :private {:bob "private-bob"}
                               :work [{:id "review" :title "检查登录流程" :bot-id :bob :status :running
                                       :agent-id "bot:bob" :model-label "DeepSeek V4" :runner-id "Server"}
                                      {:id "retry" :handle "retry" :title "登录失败回归测试" :parent-thread-id "review"
                                       :bot-id :bob :status "waiting_user" :agent-id "normal"
                                       :model-label "Claude Sonnet 4.6" :runner-id "Server"
                                       :created-at 1797991200000 :updated-at 1797991680000}]}]
                   [:filters {:panel :filters}]
                   [:create-space {:panel :new-space}]
                   [:home {:live? true :page [:home] :user-id "example-user"}]
                   [:no-model {:live? true :page [:home] :models [] :panel :new-bot}]
                   [:opening-chat {:live? true :page [:bot :bob] :messages {}}]
                   [:open-failed {:live? true :page [:bot :bob] :messages {} :error "无法打开私聊"}]
                   [:invite {:live? true :panel :invite}]
                   [:link {:panel :link}] [:observe {:page [:thread :login]}]
                   [:owner {:page [:thread :nav]}] [:create-bot {:panel :new-bot}]
                   [:settings {:page [:bot :bob] :panel :settings}]
                   [:empty {:page [:space :design] :messages {} :panel :link}]])}))
