(ns com.zihao.my-agent-web.rf2.ui.print-signage.scenes
  (:require
   [clojure.string :as str]
   [com.zihao.my-agent-classic-ui.interface :as agent-ui]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.sub :as shell-sub]
   [com.zihao.my-agent-web.rf2.ui.details.view :as details]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [com.zihao.re-frame-playbook.interface :as pb]
   [re-frame.core :as rf]
   [reagent.core :as r]))

(def ^:private preview-styles
  ".print-signage { container-type:inline-size; border:2px solid var(--web-ui-color-border-strong);
     background:var(--web-ui-color-surface); color:var(--web-ui-color-text); }
   .print-signage .print-layout { display:grid; grid-template-columns:minmax(150px,25%) minmax(0,1fr);
     height:620px; overflow:hidden; }
   .print-signage .print-layout[data-pane=details] { grid-template-columns:minmax(150px,25%) minmax(0,1fr) minmax(160px,25%); }
   .print-signage .print-rail, .print-signage .print-drawer { min-height:0; min-width:0; overflow:auto;
     background:var(--web-ui-color-surface-muted); padding:var(--web-ui-space-2); }
   .print-signage .print-rail { border-inline-end:1px solid var(--web-ui-color-border); }
   .print-signage .print-drawer { border-inline-start:1px solid var(--web-ui-color-border); }
   .print-signage .print-rail > .agent-chat { background:transparent; color:inherit; }
   .print-signage :is(.agent-chat__title-filter,.agent-chat__workdir-filter) { background:var(--web-ui-color-surface); color:inherit;
     border:1px solid var(--web-ui-color-border); border-radius:var(--web-ui-radius-control);
     box-sizing:border-box; width:100%; min-width:0; padding:var(--web-ui-space-2); }
   .print-signage :is(.agent-chat__title-filter,.agent-chat__workdir-filter)::placeholder { color:var(--web-ui-color-text-muted); }
   .print-signage .print-conversation { min-width:0; min-height:0; display:flex; flex-direction:column; }
   .print-signage .print-heading { display:flex; align-items:center; gap:var(--web-ui-space-2);
     padding:var(--web-ui-space-2) var(--web-ui-space-3); border-bottom:1px solid var(--web-ui-color-border); }
   .print-signage .print-title { margin:0; min-width:0;
     font-size:var(--web-ui-type-heading-size); font-weight:var(--web-ui-type-heading-weight); overflow-wrap:anywhere; }
   .print-signage .print-back { display:none; align-items:center; justify-content:center; flex:0 0 auto;
     width:44px; height:44px; padding:0; background:transparent; border:0; color:inherit; cursor:pointer; }
   .print-signage .print-back:focus-visible { outline:2px solid var(--web-ui-color-focus); outline-offset:-2px; }
   .print-signage .print-conversation > .agent-chat { box-sizing:border-box; padding:var(--web-ui-space-3);
     background:transparent; color:inherit;
     flex:1; min-height:0; height:auto; overflow:auto; gap:var(--web-ui-space-3); overflow-wrap:anywhere; }
   .print-signage .agent-chat__user-message { background:transparent; border:0;
     border-radius:var(--web-ui-radius-panel);
     border-bottom:1px solid var(--web-ui-color-border); margin:0; max-width:none; align-self:stretch;
     padding:0 0 var(--web-ui-space-3); }
   .print-signage .print-conversation [data-item-type=user]::before,
   .print-signage .print-conversation [data-item-type=assistant]::before {
     display:block; color:var(--web-ui-color-text-muted); font-size:var(--web-ui-type-label-size);
     font-weight:var(--web-ui-type-label-weight); margin-bottom:var(--web-ui-space-1); }
   .print-signage .print-conversation [data-item-type=user]::before { content:'你'; }
   .print-signage .print-conversation [data-item-type=assistant]::before { content:'Agent'; }
   .print-signage .agent-chat__select { display:block; width:100%; background:transparent;
     color:inherit; text-align:start; padding:var(--web-ui-space-2);
     border:1px solid transparent; border-radius:var(--web-ui-radius-control); }
   .print-signage .agent-chat__select:not([data-selected=true]):hover { border-color:var(--web-ui-color-border); }
   .print-signage .agent-chat__select[data-selected=true] { background:var(--web-ui-color-selection);
     color:var(--web-ui-color-selection-text); border-color:var(--web-ui-color-selection);
     border-inline-start-color:var(--web-ui-color-selection); box-shadow:none; }
   .print-signage .print-rail button[data-selected=true] span { color:inherit; }
   .print-signage .agent-chat__thread-title { min-width:0; white-space:normal; overflow:visible;
     overflow-wrap:anywhere; text-align:start; }
   .print-signage .print-rail .agent-chat__thread-attention-running { display:none; }
   .print-signage .print-rail :is(.agent-chat__thread-attention-unread,.agent-chat__thread-attention-unread-failed) { background:currentColor; }
   .print-signage .print-rail [data-thread-status] { display:inline-block; margin-top:var(--web-ui-space-1);
     font-size:var(--web-ui-type-caption-size); font-weight:var(--web-ui-type-label-weight); }
   .print-signage .print-rail [data-thread-status=failed] { color:var(--web-ui-color-danger); }
   .print-signage .print-rail button[data-selected=true] [data-thread-status=failed] { text-decoration:underline; }
   .print-signage .print-rail button [data-thread-status=waiting-user],
   .print-signage .print-rail button[data-selected=true] [data-thread-status=waiting-user],
   .print-signage .print-stamp {
     background:var(--web-ui-color-warning-muted); color:var(--web-ui-color-warning); }
   .print-signage .print-rail [data-thread-status=waiting-user] { padding-inline:var(--web-ui-space-1); }
   .print-signage .print-approval { margin:var(--web-ui-space-2) var(--web-ui-space-3) var(--web-ui-space-3);
     border:2px solid var(--web-ui-color-border-strong); }
   .print-signage .print-stamp { margin:0; border-bottom:1px solid var(--web-ui-color-border-strong);
     font-size:var(--web-ui-type-label-size); font-weight:var(--web-ui-type-heading-small-weight); }
   .print-signage .print-stamp, .print-signage .print-approval-body { padding:var(--web-ui-space-2); }
   .print-signage .print-approval-body p { margin:0 0 var(--web-ui-space-2); }
   .print-signage .print-result { margin:0; padding:var(--web-ui-space-2) var(--web-ui-space-3);
     border-top:1px solid var(--web-ui-color-border); }
   .print-signage .agent-chat__tool-group { border:0; border-block:1px solid var(--web-ui-color-border);
     background:transparent; border-radius:0; min-width:0; }
   .print-signage .agent-chat__tool-group-summary { padding:var(--web-ui-space-2) 0; color:var(--web-ui-color-text-muted);
     font-weight:var(--web-ui-type-label-weight); cursor:pointer; }
   .print-signage .agent-chat__tool-group-summary span + span { margin-inline-start:var(--web-ui-space-2); }
   .print-signage .agent-chat__tool-group-items { margin:0; padding:0; min-width:0; }
   .print-signage .agent-chat__compact-tool { min-width:0; margin:0; padding:var(--web-ui-space-2) 0;
     background:transparent; border:0; border-top:1px solid var(--web-ui-color-border); border-radius:0; }
   .print-signage .agent-chat__compact-tool[data-error=true] .agent-chat__tool-meta { color:var(--web-ui-color-danger); }
   .print-signage .agent-chat__tool-meta { color:var(--web-ui-color-text-muted); }
   .print-signage .agent-chat__tool-toggle { color:var(--web-ui-color-text); background:transparent; border:0;
     text-decoration:underline; text-underline-offset:.2em; padding:var(--web-ui-space-2); cursor:pointer; }
   .print-signage .agent-chat__tool-content { min-width:0; margin:0; padding:var(--web-ui-space-2);
     background:var(--web-ui-color-surface-muted); border:0; border-radius:0; }
   .print-signage .agent-chat__tool-data { background:transparent; margin:0; padding:0; border:0; }
   .print-signage .agent-chat__tool-data + .agent-chat__tool-data { margin-top:var(--web-ui-space-2); }
   .print-signage .agent-chat__tool-arg-block-label, .print-signage .agent-chat__tool-data.tool-result::before {
     display:block;
     font-size:var(--web-ui-type-caption-size); font-weight:var(--web-ui-type-label-weight);
     color:var(--web-ui-color-text-muted); }
   .print-signage .agent-chat__tool-data.tool-result::before { content:'Output'; }
   .print-signage .agent-chat__tool-code { margin:0; padding:0; max-width:100%; background:transparent;
     color:inherit; border:0; white-space:pre-wrap; overflow-wrap:anywhere; }
   .print-signage .print-composer { flex:none; min-width:0; border-top:1px solid var(--web-ui-color-border-strong);
     background:var(--web-ui-color-surface-muted); padding:var(--web-ui-space-2) var(--web-ui-space-3); }
   .print-signage .print-composer-part { width:100%; min-width:0; max-width:none; box-sizing:border-box;
     margin:0; padding:0; border:0; border-radius:0; box-shadow:none; background:transparent; }
   .print-signage .print-composer-input { display:block; width:100%; box-sizing:border-box; border:0;
     border-radius:var(--web-ui-radius-control);
     min-height:44px; max-height:100px; resize:none; background:var(--web-ui-color-surface);
     color:var(--web-ui-color-text); padding:var(--web-ui-space-2); font:inherit; }
   .print-signage .print-composer-input::placeholder { color:var(--web-ui-color-text-muted); }
   .print-signage .print-composer-toolbar { display:flex; justify-content:space-between; align-items:center;
     padding-top:var(--web-ui-space-1); }
   .print-signage .print-composer-action { display:inline-grid; place-items:center; width:44px; height:44px;
     padding:0; border:1px solid transparent; border-radius:var(--web-ui-radius-control);
     background:transparent; color:var(--web-ui-color-text); }
   .print-signage .print-send { color:var(--web-ui-color-accent-contrast); background:var(--web-ui-color-accent); }
   .print-signage .print-composer-action:disabled { color:var(--web-ui-color-text-muted);
     background:transparent; cursor:not-allowed; }
   .print-signage .print-composer :focus-visible, .print-signage .agent-chat__tool-group :focus-visible {
     outline:2px solid var(--web-ui-color-focus); outline-offset:-2px; }
   @keyframes print-signage-stamp { from { clip-path:inset(0 0 100% 0); } to { clip-path:inset(0); } }
   @keyframes print-signage-drawer { from { transform:translateX(12px); opacity:.45; } to { transform:none; opacity:1; } }
   @media (prefers-reduced-motion:no-preference) {
     .print-signage:not([data-reduced=true]) .print-stamp {
       animation:print-signage-stamp var(--web-ui-motion-fast) var(--web-ui-motion-ease-standard); }
     .print-signage:not([data-reduced=true]) .print-drawer {
       animation:print-signage-drawer var(--web-ui-motion-normal) var(--web-ui-motion-ease-standard); }
   }
   @container (max-width:660px) {
     .print-signage .print-layout, .print-signage .print-layout[data-pane=details] { grid-template-columns:minmax(0,1fr); }
     .print-signage .print-back { display:inline-flex; }
     .print-signage .print-layout:not([data-pane=threads]) .print-rail,
     .print-signage .print-layout:not([data-pane=conversation]) .print-conversation { display:none; }
   }")

(def ^:private preview-thread-id "print-preview")

(def ^:private fixture-threads
  [{:id preview-thread-id :title "准备给同事看的预览" :status "waiting_user"
    :updated-at 1794978420000 :message-count 8}
   {:id "print-running" :title "检查中英混排 Accessibility Review 的长标题" :status "active"
    :updated-at 1794978060000 :message-count 3}
   {:id "print-failed" :title "验证夜间构建" :status "failed"
    :updated-at 1794977340000 :message-count 2}
   {:id "print-unread" :title "整理本周发布说明" :status "idle"
    :updated-at 1794891000000 :message-count 2}])

(def ^:private conversation-items
  [{:type :user :step-id "print-1" :content "准备设置页的本地预览和交接说明。不改配置，也不上传。"}
   {:type :assistant :step-id "print-2" :content "我会把已验证和待验证分开。先检查设置页能打开，再验证从侧栏进入和返回。"}
   {:type :tool :step-id "print-5" :tool "command" :arg {:command "npm run build"}
    :status "completed" :result "Build completed."}
   {:type :tool :step-id "print-6" :tool "command" :arg {:command "npm run preview"}
    :status "failed" :result "Port 4173 is already in use."}
   {:type :assistant :step-id "print-7" :content "构建已通过，但端口 4173 正被占用。预览未启动，我没有停止现有进程。"}
   {:type :user :step-id "print-3" :content "顺便试一下长名称和窄窗口，别让标题挡住右边的操作。"}
   {:type :assistant :step-id "print-4" :content "用「设计系统 Accessibility Review / 交接」测试。还会检查把窗口拖窄后，「更多」菜单是否能打开。"}
   {:type :user :step-id "print-8" :content "交接里把已经验证的和还没验证的分开写。"}
   {:type :assistant :step-id "print-9" :content "已验证：本地构建。待验证：预览启动后，从侧栏进入设置、返回，以及窄屏长标题和菜单。"}])

(rf/reg-event ::initialize
 (fn [_ [_ execution-log?]]
   {:db {:active-thread-id preview-thread-id
         :threads (cond-> fixture-threads execution-log? (assoc-in [0 :status] "idle"))
         :ui {:thread-attention {:seen-at {"print-failed" 0 "print-unread" 0}}}}}))

(rf/reg-event ::select-thread
 (fn [{:keys [db]} [_ thread-id]]
   (let [row (some #(when (= thread-id (:id %)) %) (:threads db))]
     {:db (-> db
              (assoc :active-thread-id thread-id)
              (assoc-in [:ui :thread-attention :seen-at thread-id] (:updated-at row)))})))

(rf/reg-event ::confirm-request
 (fn [{:keys [db]} _]
   {:db (assoc-in db [:threads 0 :status] "active")}))

(rf/reg-view workspace
  [{:keys [details? narrow? reduced? execution-log?]}]
  (r/with-let [pane* (r/atom (if narrow? :threads :conversation))
               sections* (r/atom #{})
               drafts* (r/atom (if execution-log? {preview-thread-id "先把本地构建结果补到交接说明。"} {}))
               sent* (r/atom {})
               transcript* (volatile! nil)]
    (let [{:keys [active-thread-id] :as db} @(subscribe [shell-sub/app-db-id])
          {:keys [title status]} (some #(when (= active-thread-id (:id %)) %) (:threads db))
          main-thread? (= preview-thread-id active-thread-id)
          draft (get @drafts* active-thread-id "")
          t (i18n/translator :zh)]
      [:div {:style {:max-width (if narrow? "390px" "1120px")}}
       [ds/theme {:design-system :classic}
        [:section.print-signage {:data-reduced (boolean reduced?) :aria-label "印刷标牌线程工作区"}
         [:style preview-styles]
         [:div.print-layout {:data-pane (if details? "details" (name @pane*))}
          [:aside.print-rail {:aria-label "线程列表"}
           [agent-ui/thread-selector
            {:mobile? true :t t
             :create-enabled? false :actions-enabled? false :thread-preview-enabled? false
             :select-via-callback? true :show-row-status? true :show-row-meta? false
             :on-thread-select (fn [id]
                                 (when (= :threads @pane*) (reset! pane* :conversation))
                                 (dispatch [::select-thread id]))}]]
          [:section.print-conversation {:aria-label "对话"}
           [:header.print-heading
            [:button.print-back {:type "button" :aria-label "返回线程列表"
                                 :on-click #(reset! pane* :threads)}
             (icons/icon :chevron-left {:size 20})]
            [:h2.print-title title]]
           (agent-ui/conversation-render
            {:active-thread-id active-thread-id :read-only? true
             :scroll-node-ref #(vreset! transcript* %)
             :items (into (if main-thread? conversation-items
                              [{:type :assistant :step-id active-thread-id
                                :content (case status
                                           "active" "正在验证窄窗口下「更多」是否还能点到。"
                                           "failed" "构建失败：产物目录不可写，未生成预览包。"
                                           "发布说明草稿已整理。")}])
                          (get @sent* active-thread-id))
             :tool-groups-expanded? execution-log?
             :collapsed-tool-sections @sections*
             :dispatch (fn [[event-id section]]
                         (when (= event-id :com.zihao.agent-rf2-chat-surface.ui.conversation.event/toggle-tool-section-requested)
                           (swap! sections* #(if (contains? % section) (disj % section) (conj % section)))))
             :mobile? narrow?})
           (when (and main-thread? (not execution-log?))
             (if (= "waiting_user" status)
               [:section.print-approval {:aria-label "等待确认"}
                [:h3.print-stamp "等待你确认"]
                [:div.print-approval-body
                 [:p "临时改用 4174 启动预览？"]
                 [ds/button {:variant :primary :label "同意，改用 4174"
                             :on-click #(dispatch [::confirm-request])}]]]
               [:p.print-result {:role "status"} "已确认，继续启动预览（Playbook 模拟）。"]))
           (when (not= "waiting_user" status)
             [:form.print-composer
              {:on-submit (fn [event]
                            (.preventDefault event)
                            (when-not (str/blank? draft)
                              (swap! sent* update active-thread-id (fnil conj [])
                                     {:type :user :step-id (str "print-local-" (count (get @sent* active-thread-id)))
                                      :content draft})
                              (swap! drafts* dissoc active-thread-id)
                              (r/after-render
                               #(when-let [node @transcript*]
                                  (set! (.-scrollTop node) (.-scrollHeight node))))))}
              [:textarea.print-composer-input {:aria-label "消息" :value draft
                                              :on-change #(swap! drafts* assoc active-thread-id (.. % -target -value))}]
              [:div.print-composer-toolbar
               [:button.print-composer-action.print-send {:type "submit" :disabled (str/blank? draft)} "发送"]]])]
          (when details?
            [:div.print-drawer
             [details/render {:t t :active-thread-id active-thread-id :detail-loaded? true
                              :resource {:display-state :ready}
                              :session {:id active-thread-id :title title
                                        :status (case status "active" :running (keyword status))}
                              :agent {:id "coding-assistant"}
                              :binding {:workdir "workspace/web"}
                              :model {:label "代码模型"}
                              :context {:percent 14.1 :fill-percent 14.1
                                        :used-label "18k" :limit-label "128k"}}]])]]]])))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :print-signage :component ::workspace
    :title "Print Signage · 印刷标牌" :scope :page
    :states [[:workspace {} {:initial-events [[::initialize]]}]
             [:execution-log {:execution-log? true} {:initial-events [[::initialize true]]}]
             [:details {:details? true} {:initial-events [[::initialize]]}]
             [:narrow {:narrow? true} {:initial-events [[::initialize]]}]
             [:reduced-motion {:reduced? true} {:initial-events [[::initialize]]}]]}))
