(ns com.zihao.my-agent-web.rf2.ui.controls
  "My Agent shell controls and Playbook previews."
  (:require [com.zihao.design-system.interface.controls :refer [badge button native-select notice tabs text-field textarea-field]]
            [com.zihao.design-system.interface.stylex :refer [recipe-attrs]]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]))

(defn- public-attrs
  "Keep semantic/behavioral attributes public without exposing styling hooks."
  [attrs]
  (dissoc attrs :class :className :style))

(defn context-compaction
  "Read-only disclosure; native details owns keyboard and expansion behavior."
  [{:keys [status timestamp reason input-tokens summary error expanded?]}]
  [:details (merge (recipe-attrs :fieldGroup)
                         {:data-context-compaction true :data-state status :open (boolean expanded?)})
   [:summary (recipe-attrs :typeCaption)
    (case status
      "compacting" "Compacting context…"
      "scheduled" "Context compaction scheduled"
      "failed" "Context compaction failed"
      "cancelled" "Context compaction cancelled"
      "Context compacted")
    (when timestamp [:time {:date-time timestamp} (str " · " timestamp)])
    (when reason [:span (str " · " reason)])
    (when (some? input-tokens) [:span (str " · " input-tokens " input tokens")])]
   (when error [notice {:tone :warning} error])
   (when summary [:pre (recipe-attrs :rlmText) summary])])

(defn kernel-status
  "Controlled kernel status; the host owns lifecycle state and restart effects."
  [{:keys [status-label tone kernel-id generation notice-text pending? disabled?
           on-restart attrs]}]
  [:section (merge (recipe-attrs :fieldGroup) (public-attrs attrs))
   [:div (recipe-attrs :previewRow)
    [badge {:tone (or tone :neutral)} status-label]
    [button {:label "Restart Kernel"
             :loading? pending?
             :disabled? disabled?
             :on-click on-restart
             :attrs {:data-action "details/restart-kernel"}}]]
   (when (or kernel-id (some? generation))
     [:code (recipe-attrs :typeCaption)
      (str (or kernel-id "—")
           (when (some? generation) (str " · generation " generation)))])
   (when notice-text
     [notice {:tone :warning :attrs {:data-kernel-loss true}} notice-text])
   [:span (recipe-attrs :fieldHint)
    "Restart drops variables and kernel tasks. History and Runner processes remain; code is not replayed."]])

(defn design-system-preview
  "Preview primitives under the enclosing theme root."
  []
  [:<>
   [:section (recipe-attrs :previewPanel)
    [:section (recipe-attrs :previewSection)
     [:div (recipe-attrs :typeDisplay) "My Agent"]
     [:div (recipe-attrs :previewTypeHeading) "Heading / 标题"]
     [:p (recipe-attrs :previewTypeBody)
      "Body text uses one complete family, size, weight and line-height role."]
     [:div (recipe-attrs :previewRow)
      [:span (recipe-attrs :previewTypeLabel) "Label / 标签"]
      [:span (recipe-attrs :typeCaption) "Caption / 辅助信息"]
      [:code (recipe-attrs :typeCode) "code --flag=value"]]]
    [:section (recipe-attrs :previewSection)
     [:div (recipe-attrs :typeHeadingSmall) "Actions"]
     [:div (recipe-attrs :previewRow)
      [button {:label "Primary" :variant :primary}]
      [button {:label "Secondary"}]
      [button {:label "Danger" :variant :danger}]
      [button {:label "Loading" :loading? true}]
      [button {:label "Disabled" :disabled? true}]]]
    [:section (recipe-attrs :previewSection)
     [:div (recipe-attrs :typeHeadingSmall) "Fields and selection"]
     [:div (recipe-attrs :previewStack)
      [text-field {:id "web-ui-preview-field"
                   :label "Text field"
                   :value "A durable semantic value"
                   :hint "Hints and errors share the same field rhythm."}]
      [text-field {:id "web-ui-preview-error-field"
                   :label "Field error"
                   :value "Invalid value"
                   :error "Use a valid workspace path."}]
      [text-field {:id "web-ui-preview-disabled-field"
                   :label "Disabled field"
                   :value "Managed by the connected runner"
                   :disabled? true}]
      [textarea-field {:id "web-ui-preview-textarea"
                       :label "Structured prompt"
                       :value "Extract only facts supported by the source."
                       :code? true
                       :hint "Long-form and code-like input share field states."}]
      [native-select {:id "web-ui-preview-native-select"
                      :label "Native select"
                      :value "default"
                      :options [{:value "default" :label "Default option"}
                                {:value "secondary" :label "Secondary option"}]}]
      [ds/combobox
       {:id "web-ui-preview-select"
        :label "Combobox"
        :show-label? true
        :items [{:value "default" :label "Default option"}
                {:value "long"
                 :label "A deliberately long option that exercises overflow behavior"
                 :keywords ["/workspace/a/very/long/path"]}
                {:value "disabled" :label "Unavailable option" :disabled true}]
        :value "default"
        :on-select (fn [_])}]]]
    [:section (recipe-attrs :previewSection)
     [:div (recipe-attrs :typeHeadingSmall) "Navigation"]
     [tabs {:selected-id :workflow
            :items [{:id :workflow :label "Workflow"}
                    {:id :review :label "Review"}
                    {:id :disabled :label "Disabled" :disabled? true}]
            :on-select (fn [_])}]]
    [:section (recipe-attrs :previewSection)
     [:div (recipe-attrs :typeHeadingSmall) "Status and feedback"]
     [:div (recipe-attrs :previewRow)
      (for [tone [:neutral :success :warning :danger :info :review]]
        ^{:key (name tone)} [badge {:tone tone} (name tone)])]
     [:div (recipe-attrs :previewStack)
      [notice {:tone :success :title "Connected"} "The runner is ready."]
      [notice {:tone :warning :title "Attention"} "Review the pending change before continuing."]
      [notice {:tone :danger :title "Could not save"} "Retry after checking the connection."]]]
    [:section (recipe-attrs :previewSection)
     [:div (recipe-attrs :typeHeadingSmall) "Empty and overflow"]
     [:div (recipe-attrs :emptyState)
      [:strong "Nothing here yet"]
      [:span "Empty states remain compact and explain the next useful action."]]]]])
