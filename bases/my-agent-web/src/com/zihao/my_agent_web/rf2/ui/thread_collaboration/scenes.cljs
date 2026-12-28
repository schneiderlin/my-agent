(ns com.zihao.my-agent-web.rf2.ui.thread-collaboration.scenes
  (:require [com.zihao.agent-session-state.interface.chat :as row]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.re-frame-playbook.interface :as pb]
            [re-frame.core :as rf]))

(defn- exchange [from to call-id tool text]
  (let [source {:kind :agent :thread-id from :handle from
                :origin {:turn 0 :round 0 :tool-call-id call-id}}
        spawn? (= tool "spawn_thread")]
    {:sent {:type :tool :id (row/origin-id source) :tool tool
            :arg (if spawn? {:name to :task text} {:to to :text text})
            :ref {:thread to} :status :completed :success true}
     :received {:type :user :id (str to "/fixture/" call-id)
                :source source :content text}}))

(def ^:private runner
  {:id "runner-demo-library"
   :name "Demo Mac Mini"})

(defn- thread [handle title created-at activity-at]
  ;; The live Session index projects its last activity into the peek's Updated field.
  {:id handle :handle handle :title title :status :waiting
   :created-at created-at :updated-at activity-at
   :model-label "Demo Model"
   :runner-id (:id runner) :workdir "/Users/demo/workspace/library"})

;; Fixed fictional examples. Never use a session export for replay data.
(def ^:private interface-audit
  (let [assignment (exchange "demo-library" "demo-search" "audit-assignment" "spawn_thread"
                             "请检查图书搜索接口。用《海岛日记》和《海岛植物》作为样书，验证按书名搜索能返回两本书。")
        clarification (exchange "demo-library" "demo-search" "clarification" "send_message"
                                "补充一个边界：空白输入不要显示整份书单，应该返回空列表。")
        report (exchange "demo-search" "demo-library" "audit-report" "send_message"
                         "已检查。搜索 `海岛` 返回两本，搜索 `日记` 只返回第一本。空格和空字符串都返回空列表。")
        acceptance (exchange "demo-library" "demo-search" "audit-accepted" "send_message"
                             "复查通过。还试了不存在的书名，页面显示空状态。可以合并搜索示例了。")]
    {:active-thread-id "demo-library"
     :runners [runner]
     :threads [(thread "demo-library" "图书目录" 1704067200000 1704067800000)
               (thread "demo-search" "图书搜索" 1704067260000 1704067740000)]
     :conversation-items-by-thread-id
     {"demo-library" [{:type :assistant :id "audit-context"
                       :content "我来整理图书目录页，另开一个会话检查搜索接口。"}
                      (:sent assignment)
                      {:type :assistant :id "audit-exception"
                       :content "目录页已经有全部书目。搜索框清空后不用再重复展示一遍。"}
                      (:sent clarification)
                      (:received report)
                      (:sent acceptance)]
      "demo-search" [(:received assignment)
                     (:received clarification)
                     {:type :assistant :id "audit-check"
                      :content "我分别检查部分匹配、单条匹配和空白输入，确认没有重复结果。"}
                     (:sent report)
                     (:received acceptance)]}}))

(def ^:private map-editor
  (let [handoff (exchange "demo-guide" "demo-floor" "editor-handoff" "spawn_thread"
                          "请在图书馆导览图上标出借书台和儿童阅览区，并检查从入口到阅览区的路线。")]
    {:active-thread-id "demo-guide"
     :runners [runner]
     :threads [(thread "demo-guide" "新读者指南" 1704153600000 1704153780000)
               (thread "demo-floor" "编辑楼层图" 1704153720000 1704153960000)]
     :conversation-items-by-thread-id
     {"demo-guide" [{:type :assistant :id "editor-context"
                     :content "指南缺一张一楼导览图。我来写借阅说明，请另一个会话补上路线。"}
                    (:sent handoff)]
      "demo-floor" [(:received handoff)
                    {:type :assistant :id "editor-result"
                     :content "已在图上标出两处位置。从入口直走经过借书台，再向左转就能到儿童阅览区。"}]}}))

(rf/reg-event ::initialize
 (fn [_ [_ fixture]] {:db fixture}))

(rf/reg-event ::open-thread
 (fn [{:keys [db]} [_ {:keys [thread anchor-row-id]}]]
   {:db (if (contains? (:conversation-items-by-thread-id db) thread)
          (assoc db :active-thread-id thread ::anchor-row-id anchor-row-id)
          db)}))

(rf/reg-event ::anchor-consumed
 (fn [{:keys [db]} _] {:db (dissoc db ::anchor-row-id)}))

(rf/reg-sub ::navigation
 (fn [db _] (select-keys db [:active-thread-id ::anchor-row-id])))

(rf/reg-view* ::replay
 (fn [{:keys [preview-theme]}]
   (let [{:keys [active-thread-id ::anchor-row-id]} @(rf/subscribe [::navigation])
         dispatch (:dispatch (rf/capture-frame))]
     [:div {:data-active-thread-id active-thread-id}
      [ds/theme preview-theme
       [:div {:style {:display "flex" :flex-direction "column"
                      :height "min(540px, 65vh)" :min-height "240px" :min-width 0}}
        [ds/conversation
         {:read-only? true
          :on-open-thread #(dispatch [::open-thread %])
          :anchor-row-id anchor-row-id
          :on-anchor-consumed #(dispatch [::anchor-consumed])}]]]])))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :collaboration-replay :component ::replay
    :title "Thread Collaboration Replay"
    :states [[:interface-audit {} {:initial-events [[::initialize interface-audit]]}]
             [:map-editor {} {:initial-events [[::initialize map-editor]]}]]}))
