(ns com.zihao.my-agent-web.rf2.ui.items.scenes
  (:require [com.zihao.agent-rf2-chat-surface.interface :as surface]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace :as desktop]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as slots]
            [com.zihao.my-agent-web.rf2.ui.items.model :as model]
            [com.zihao.my-agent-web.rf2.ui.spaces.chat :as chat]
            [com.zihao.my-agent-web.rf2.ui.spaces.model :as spaces]
            [com.zihao.re-frame-playbook.interface :as pb]
            [com.zihao.re-frame-workspace.interface.view :as ws]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def ticket {:id "cost" :title "降低模型调用成本" :status "open" :version 1 :labels ["模型" "灰度"]
             :description "目标：降低 **30%** 的成本。\n\n- 保留代码审查模型\n- 先观察三天" :updated 1797991680000})
(def question {:id "decision" :op "ask" :state "pending" :time 1797991680000
               :source {:thread "research" :handle "thread-139" :bot-name "Router"}
               :thread-ref {:thread-id "research" :handle "thread-139" :title "模型调用成本复盘"
                            :row-id "research/423/5/assistant/tool/ask"}
               :body "是否先灰度 10%？" :choices ["开始灰度" "暂不实施"] :recommended "开始灰度"})

(def examples
  [{:id "login" :title "排查登录后回到首页的问题" :status "open" :labels ["登录"] :pending 0
    :updated 1797990660000 :description "从工单链接进入，登录后应回到原工单。"}
   {:id "sync" :title "断线重连时保留草稿" :status "open" :labels ["移动端"] :pending 0
    :updated 1797988200000 :description "切换网络后，继续编辑未发出的评论。"}
   {:id "review" :title "整理代码审查的模型用量" :status "closed" :labels ["模型"] :pending 0
    :updated 1797901200000 :description "已按调用次数和输入长度汇总。"}])

(def router
  {:page [:thread :router] :threads {:router {:owner :me}} :bots {:router {:name "Router"}}
   :messages {[:thread :router] [[:me "10:04" "从工单链接进去，为什么登录后又回到了首页？"]
                                 [:router "10:05" "登录跳转只保留了路径，丢了工单 ID。直接打开首页再登录就不会遇到这个问题。"]
                                 [:me "10:06" "那从待回答的问题进去呢？"]
                                 [:router "10:07" "也会丢。需要一起保留工单和问题两个参数，登录后才能回到原问题。"]]}})

(rf/reg-event ::split
  (fn [{:keys [db]} _]
    (let [tabs (-> slots/initial
                   (update-in [:layout :hidden] dissoc :detail)
                   (update-in [:layout :views] dissoc :detail)
                   (slots/open-thread "router" nil)
                   (slots/open-item :items))
          split (:state (slots/command-result tabs {:op :split-active :edge :right}))]
      {:db (assoc db ::layout (-> split (slots/open-item :needs) (slots/open-item (:id ticket))))})))

(rf/reg-event ::command
  (fn [{:keys [db]} [_ command]]
    {:db (assoc db ::layout (:state (slots/command-result (::layout db) command)))}))

(defn- source-window [row]
  (let [group "tools:lookup"
        rows [{:id "prompt" :type :user :content "先确认灰度范围，再调整模型路由。"}
              {:id group :type :tool-group :summary {:item-count 2 :tool-count 2 :running-count 0 :pending-count 0 :error-count 0}}
              {:id "lookup" :type :tool :tool "read" :status :completed :arg {:path "usage"} :result "OK"}
              {:id row :type :tool :tool "item_write" :status :completed :arg {:op "ask"} :result "OK"}
              {:id "reply" :type :assistant :content "已在工单中提问，等你确认后再开始灰度。"}]]
    {:window {:request (surface/chat-window row) :start 0 :total 3 :top ["prompt" group "reply"]
              :keys (mapv :id rows) :children {group {:start 0 :total 2 :keys ["lookup" row]}}}
     :row-cache (into {} (map (juxt :id #(hash-map :rev 1 :data %))) rows)}))

(rf/reg-event ::action
  (fn [{:keys [db]} [_ page [op k v]]]
    {:db (case op
           :source (-> db (assoc :active-thread-id k :session-resource? true ::anchor v)
                       (assoc-in [:resources (surface/chat-key k)] {:status :success :data (source-window v)}))
           :landed (dissoc db ::anchor)
           :visit (cond-> (assoc-in db [::local k :focus] v)
                    (::layout db) (update ::layout slots/open-item k)
                    (not (::layout db)) (assoc ::page k))
           :set (assoc-in db (into [::local page] k) v)
           :editor (assoc-in db [::local page :editor] k)
           :submit (if (#{"answer" "cancel"} (:op k))
                     (assoc db ::resolution k)
                     (assoc-in db [::local page :error] "预览不会保存到个人工单。"))
           db)}))
(rf/reg-sub ::local (fn [db [_ page]] (get-in db [::local page])))
(rf/reg-sub ::resolution (fn [db _] (::resolution db)))
(rf/reg-sub ::page (fn [db _] (::page db)))
(rf/reg-sub ::layout (fn [db _] (::layout db)))
(rf/reg-sub ::source (fn [db _] [(:active-thread-id db) (::anchor db)]))

(rf/reg-view ticket-panel [{:keys [item-page blank? mobile?]}]
  (let [page item-page
        local @(subscribe [::local page])
        [thread anchor] @(subscribe [::source])
        resolution @(subscribe [::resolution])
        pending? (not (or blank? resolution))
        total (if pending? 1 0)
        tickets (when-not blank? (into [(assoc ticket :pending total)] examples))
        current (some #(when (= page (:id %)) %) tickets)
        rows (case page
               :items (model/filter-rows tickets local)
               :needs (when pending? [(assoc ticket :questions [question])]) nil)]
    (if thread
      [:div {:data-source-thread thread :style {:height "100%" :display "flex" :flex-direction "column"}}
       [ds/conversation {:t (i18n/translator :zh) :locale :zh :on-window-request identity
                         :anchor-row-id anchor :prefer-group? true
                         :on-anchor-consumed #(dispatch [::action page [:landed]])}]]
      [minimal/items-workspace
       (merge local {:page page :mobile? mobile? :load :success :emit #(dispatch [::action page %]) :total total :rows rows
                     :item current :targets tickets :labels (distinct (mapcat :labels tickets))
                     :focused-question (when (and (:focus local) pending?) question)
                     :activity (cond
                                 (not= page (:id ticket)) []
                                 resolution
                                 [(assoc question :state (if (= "answer" (:op resolution)) "answered" "cancelled"))
                                  (assoc resolution :id "reply" :question (:body question) :time 1797991700000)]
                                 :else [question])})])))

(defn- private-chat []
  ;; The composer checkpoints on unmount, after Playbook disposes the scene frame.
  (r/with-let [state (r/atom router)]
    (let [{:keys [history editor translate chat-dispatch]} (chat/props @state #(swap! state spaces/change %))]
      [:div {:style {:height "100%" :display "grid" :grid-template-rows "minmax(0, 1fr) auto"}}
       [minimal/conversation-render (assoc history :dispatch chat-dispatch)]
       [minimal/thread-input translate {:thread-id "router"} chat-dispatch editor]])))

(def renderers
  (assoc (zipmap [:items :needs :ticket] (repeat (fn [record] [ticket-panel record])))
         :conversation (fn [_] [private-chat])))

(rf/reg-view ^{:rf/id ::preview} preview [{:keys [initial blank? mobile? preview-theme]}]
  (let [layout @(subscribe [::layout])
        titles (into {} (map (juxt :id :title)) (conj examples ticket))]
    [ds/theme (or preview-theme {:design-system :minimal})
     (if layout
       [:div {:data-region "items-split" :data-app "my-agent-web-rf2" :style {:height "max(480px, calc(100dvh - 115px))"}}
        [ws/workspace {:state (desktop/labeled-layout layout {"router" {:title "Router"}} {} (i18n/translator :zh) nil titles)
                       :workspace-layout minimal/workspace-layout :renderers renderers
                       :on-command #(dispatch [::command %])}]]
       [:div {:style {:height "100dvh"}}
        [ticket-panel {:item-page (or @(subscribe [::page]) initial) :blank? blank? :mobile? mobile?}]])]))

(def scenes
  (pb/module-scenes {:app-ns "my-agent-web" :module-id :items :component ::preview :scope :page :title "Items"
                     :states [[:list {:initial :items}] [:ticket {:initial "cost"}]
                              [:workspace {} {:initial-events [[::split]]}]
                              [:mobile {:initial "cost" :mobile? true}]
                              [:needs {:initial :needs}] [:empty {:initial :items :blank? true}]]}))
