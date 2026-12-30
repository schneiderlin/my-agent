(ns com.zihao.my-agent-web.rf2.ui.knowledge.view
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.knowledge.model :as model]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.event :as graph-event]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.runtime :as graph]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.sub :as graph-sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [re-frame.core :as rf]
   [reagent.core :as r]))

(defn- model-options
  "The Server owns one model catalogue per account, so a slot is one of its model
   ids; the label prefers the name the account gave the model."
  [catalog]
  (mapv (fn [{:keys [id name remote-model provider-label provider-source]}]
          (let [plan? (= "chatgpt-plan" (some-> provider-source clojure.core/name))]
            {:value id :label (str (when plan? (str provider-label " · ")) (or (not-empty name) remote-model id))
             :keywords (cond-> [id] (seq remote-model) (conj remote-model) plan? (conj "ChatGPT"))}))
        (:models catalog)))

(defn- selected-file-path
  [file]
  (let [relative (.-webkitRelativePath file)]
    (if (str/blank? relative) (.-name file) relative)))

(defn settings-content
  [{:keys [model-status extractor auditor pending? status file t import?
           on-extractor on-auditor on-save on-file on-import]}]
  (let [t (or t (i18n/translator :zh))
        options (model-options model-status)
        configured? (and (seq extractor) (seq auditor))
        plans (distinct (keep #(when (and (contains? (set [extractor auditor]) (:id %))
                                          (= "chatgpt-plan" (some-> % :provider-source name)))
                                 (:provider-label %)) (:models model-status)))]
    [:section {:data-settings-section "knowledge-extraction"
               :data-state (name (or (:kind status) :idle))}
     [:section (sx/attrs :settingsSection)
      [:div (sx/attrs :settingsSectionHeading)
       [:h2 (sx/attrs :settingsSectionTitle) (t :settings/knowledge)]
       [:p (sx/attrs :settingsSectionDescription)
        "Extractor 生成命题与推导链；Auditor 只判断命题是否已存在。两个模型槽必须独立配置，不会回退到 Thread 模型。"]]
      [:div (sx/merge-attrs {:data-setting-target "extractor" :tab-index -1} :settingsPreferenceRow :settingsJumpTarget)
       [:span (sx/attrs :settingsPreferenceCopy)
        [:span (sx/attrs :settingsPreferenceTitle) (t :settings/extractor)]
        [:span (sx/attrs :settingsPreferenceDescription) "读取教学内容并提出命题和 entailment chains。"]]
       [ds/combobox
        {:id "knowledge-extractor-model"
         :compact? true
         :label (t :settings/extractor)
         :placeholder (t :settings/model-placeholder)
         :empty-label (t :settings/model-empty)
         :value extractor
         :disabled? pending?
         :items options
         :on-select on-extractor}]]
      [:div (sx/merge-attrs {:data-setting-target "auditor" :tab-index -1} :settingsPreferenceRow :settingsJumpTarget)
       [:span (sx/attrs :settingsPreferenceCopy)
        [:span (sx/attrs :settingsPreferenceTitle) (t :settings/auditor)]
        [:span (sx/attrs :settingsPreferenceDescription) "探索现有图谱并做严格的同一性合并判断。"]]
       [ds/combobox
        {:id "knowledge-auditor-model"
         :compact? true
         :label (t :settings/auditor)
         :placeholder (t :settings/model-placeholder)
         :empty-label (t :settings/model-empty)
         :value auditor
         :disabled? pending?
         :items options
         :on-select on-auditor}]]
      (when (seq plans)
        [:p (sx/merge-attrs {} :settingsPreferenceRow :fieldHint)
         (str "保存后，知识提取和审核可在后台使用所选 ChatGPT 套餐：" (str/join "、" plans) "。")])
      [ds/button {:label (if (seq plans) "允许后台使用并保存" "保存知识提取模型")
                  :variant :primary
                  :disabled? (or pending? (not configured?))
                  :loading? (and pending? (= :saving (:operation status)))
                  :data-action "knowledge/save-models"
                  :on-click on-save}]
      [:div
       (sx/merge-attrs
        {:role (if (= :error (:kind status)) "alert" "status")
         :aria-live "polite"
         :data-field "knowledge-status"}
        :settingsStatus
        (when (= :error (:kind status)) :settingsStatusError))
       (:message status)]]
     (when import?
      [:section (sx/merge-attrs {:data-setting-target "import-notes" :tab-index -1} :settingsSection :settingsJumpTarget)
      [:div (sx/attrs :settingsSectionHeading)
       [:h2 (sx/attrs :settingsSectionTitle) (t :settings/import-notes)]
       [:p (sx/attrs :settingsSectionDescription)
        "文本笔记会经过同一套 Extract → Audit → Merge 流水线。重复导入同一路径会继续使用同一个 source id。"]]
      [:input
       (sx/merge-attrs
        {:type "file"
         :accept ".txt,.md,.markdown,text/plain,text/markdown"
         :disabled pending?
         :data-action "knowledge/select-notes"
         :on-change #(on-file (some-> % .-target .-files (aget 0)))}
        :field)]
      [ds/button {:label "导入所选笔记"
                  :disabled? (or pending? (nil? file) (not configured?))
                  :loading? (and pending? (= :importing (:operation status)))
                  :data-action "knowledge/import-notes"
                  :on-click on-import}]])]))

(defn settings-panel
  [models slots t import?]
  (r/with-let [extractor* (r/atom (:extractor slots))
               auditor* (r/atom (:auditor slots))
               pending?* (r/atom false)
               status* (r/atom nil)
               file* (r/atom nil)]
    [settings-content
     {:t t
      :import? import?
      :model-status models
      :extractor @extractor*
      :auditor @auditor*
      :pending? @pending?*
      :status @status*
      :file @file*
      :on-extractor #(reset! extractor* %)
      :on-auditor #(reset! auditor* %)
      :on-file #(reset! file* %)
      :on-save
      (fn []
        (reset! pending?* true)
        (reset! status* {:kind :pending :operation :saving :message "正在保存…"})
        (-> (chat-surface/request! {:url "/api/graph/models"
                                    :method :put
                                    :body {:extractor-model-id @extractor*
                                           :auditor-model-id @auditor*}})
            (.then (fn [slots]
                     (reset! extractor* (:extractor slots))
                     (reset! auditor* (:auditor slots))
                     (reset! status* {:kind :success :message "知识提取模型已保存。"})))
            (.catch (fn [error]
                      (reset! status* {:kind :error
                                       :message (:message (chat-surface/error->data error))})))
            (.finally (fn [] (reset! pending?* false)))))
      :on-import
      (fn []
        (when-let [file @file*]
          (reset! pending?* true)
          (reset! status* {:kind :pending :operation :importing :message "正在读取并提交笔记…"})
          (-> (.text file)
              (.then (fn [text]
                       (chat-surface/post-json!
                        "/api/graph/import"
                        {:file-path (selected-file-path file) :text text})))
              (.then (fn [result]
                       (reset! status*
                               (case (:outcome result)
                                 "completed" {:kind :success :message "笔记知识提取已完成。"}
                                 "partial" {:kind :error :message "笔记仅部分完成；已成功合并的内容已保留。"}
                                 "aborted" {:kind :error :message "笔记知识提取已中止；先前完成的分片已保留。"}
                                 "busy" {:kind :error :message "这份笔记正在提取。"}
                                 {:kind :error
                                  :message (or (:error result) "笔记知识提取失败。")}))))
              (.catch (fn [error]
                        (reset! status* {:kind :error
                                         :message (:message (chat-surface/error->data error))})))
              (.finally (fn [] (reset! pending?* false))))))}]))

(defn extract-control-content
  [{:keys [thread-id slots-status slots pending? running? message on-extract t]}]
  (let [t (or t (i18n/translator :zh))
        {:keys [state disabled?]} (model/extract-control-model
                                   {:thread-id thread-id
                                    :slots-status slots-status
                                    :slots slots
                                    :pending? pending?})]
    [:div {:data-knowledge-extract "manual"
           :data-state (name state)}
     [ds/button
      {:label (t (cond running? :knowledge/busy pending? :knowledge/starting :else :knowledge/extract))
       :size :small
       :disabled? (or running? disabled?)
       :loading? (or pending? (= :loading state))
       :data-action "knowledge/extract-thread"
       :on-click on-extract}]
     (when (#{:error :unconfigured} state)
       [:div (sx/attrs :settingsStatus)
        [:a (assoc (route-event/link-attrs "/settings/knowledge")
                   :data-action "knowledge/open-model-settings")
         (t (if (= :error state) :knowledge/check-models :knowledge/configure))]])
     (when message
       [:div (sx/merge-attrs {:role "status"} :settingsStatus)
        message])]))

(rf/reg-view extract-control
  [{:keys [thread-id locale]}]
  (r/with-let [slots-status* (r/atom :loading)
               slots* (r/atom nil)
               pending?* (r/atom false)
               message* (r/atom nil)
               _ (-> (chat-surface/get-json! "/api/graph/models")
                     (.then (fn [slots]
                              (reset! slots* slots)
                              (reset! slots-status* :ready)))
                     (.catch (fn [_]
                               (reset! slots-status* :error))))]
    (let [run @(subscribe [::graph-sub/thread-run thread-id])
          running? (= "running" (:status run))]
      [:<>
       [graph/observe dispatch thread-id]
       [extract-control-content
        {:thread-id thread-id :t (i18n/translator locale)
         :slots-status @slots-status*
         :slots @slots*
         :pending? @pending?*
         :running? running?
         :message (when-not (or running? @pending?*)
                    (or @message*
                        (when (= "failed" (:status run))
                          (i18n/tr locale :knowledge/run-failed))))
         :on-extract
         (fn []
           (reset! pending?* true)
           (reset! message* nil)
           ;; This endpoint expects a literal hyphen, not the usual thread_id.
           (-> (chat-surface/post-json! "/api/graph/extract" {"thread-id" thread-id})
               (.then (fn [result]
                        (if-let [run (:extraction result)]
                          (dispatch [::graph-event/submitted run])
                          (reset! message* (i18n/tr locale (if (= "nothing-to-extract" (:status result))
                                                             :knowledge/empty :knowledge/failed))))))
               (.catch (fn [error]
                         (reset! message* (or (.-message error) (i18n/tr locale :knowledge/failed)))))
               (.finally (fn [] (reset! pending?* false)))))}]])))
