(ns com.zihao.my-agent-web.rf2.ui.agent-config.view
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.agent-config.event :as event]
   [com.zihao.my-agent-web.rf2.ui.agent-config.model :as model]
   [com.zihao.my-agent-web.rf2.ui.agent-config.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.design-system :as design-system]
   [com.zihao.my-agent-web.rf2.ui.runner-picker.view :as runner-picker]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [re-frame.views]))

(defn- runtime-render-model
  []
  (let [db @(rf/subscribe [sub/state-id])
        resource-query (model/current-resource-query db)
        resource-state (when resource-query
                         @(rf/subscribe [:rf/resource resource-query]))]
    (model/render-model db resource-state)))

(defn- state-name
  [state]
  (if (keyword? state) (name state) (str state)))

(defn- option-label
  [option]
  (or (:label option) (:value option) "Agent"))

(defn- workdir-label
  [t workdir]
  (or (:name workdir) (:path workdir) (:id workdir) (t :folder/untitled)))

(defn- scope-label
  [scope]
  (or scope "skill"))

(defn- agent-select-options
  [{:keys [agent-id agent-options]}]
  (if (seq agent-options)
    agent-options
    [{:value agent-id :label agent-id}]))

(rf/reg-view toolbar
  "Agent config toolbar: filters and refresh action."
  [t {:keys [agent-id runner-id workdir-id included-count total-count agent-options
             runners workdirs refreshing? settings?]}]
  [:div (sx/merge-attrs {} :agentConfigToolbar
                        (when settings? :agentConfigToolbarSettings))
   [:div (sx/attrs :agentConfigFilters)
    [:label (sx/merge-attrs {:for "rf2-agent-config-agent"} :label)
     [:span (t :agent/agent)]
     [:select#rf2-agent-config-agent
      (sx/merge-attrs
       {:value (or agent-id "")
        :data-action model/set-agent-action
        :on-change #(dispatch [event/select-agent-id
                               (.. % -target -value)])}
       :field)
      (for [option (agent-select-options {:agent-id agent-id
                                          :agent-options agent-options})]
        ^{:key (:value option)}
        [:option {:value (:value option)} (option-label option)])]]
    (when (seq runners)
      [runner-picker/picker
       {:id "rf2-agent-config-runner"
        :label (t :agent/runner)
        :runners runners
        :selected-id runner-id
        :on-select #(dispatch [event/select-runner-id %])
        :t t}])
    [:label (sx/merge-attrs {:for "rf2-agent-config-workdir"} :label)
     [:span (t :agent/workdir)]
     [:select#rf2-agent-config-workdir
      (sx/merge-attrs
       {:value (or workdir-id "")
        :data-action model/set-workdir-action
        :on-change #(dispatch [event/select-workdir-id
                               (.. % -target -value)])}
       :field)
      (for [workdir workdirs]
        ^{:key (:id workdir)}
        [:option {:value (:id workdir)} (workdir-label t workdir)])]]]
   [:div (sx/attrs :agentConfigToolbarMeta)
    [:span (sx/attrs :agentConfigCount)
     (t :agent/in-prompt included-count total-count)]
    [design-system/button
     {:label (t :common/refresh)
      :variant :secondary
      :loading? (boolean refreshing?)
      :disabled? (boolean refreshing?)
      :data-action model/refresh-action
      :on-click #(dispatch [event/refresh-id])}]]])

(defn- status-mark
  [t included-count total-count]
  [:span (sx/attrs :accountStatusMark)
   (t :agent/status included-count total-count)])

(defn- loading-state
  [t]
  [:div (sx/merge-attrs {:role "status" :aria-live "polite"} :accountNotice)
   [:span (sx/attrs :accountPulse)]
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :agent/loading-title)]
    [:p (t :agent/loading-description)]]])

(rf/reg-view error-state
  "Agent config load-error state with retry."
  [t {:keys [load-error capability?]}]
  [:div (sx/merge-attrs {:role "alert"} :accountNotice :accountNoticeError)
   (icons/icon :alert-triangle {:size 20})
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :agent/load-error-title)]
    [:p (or (:message load-error) (t :agent/load-error-description))]
    (when capability?
      [design-system/button
       {:label (t :common/try-again)
        :variant :primary
        :data-action model/refresh-action
        :on-click #(dispatch [event/refresh-id])}])]])

(defn- unavailable-state
  [t]
  [:div (sx/merge-attrs {:role "status"} :accountNotice)
   (icons/icon :lock {:size 20})
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :agent/unavailable-title)]
    [:p (t :agent/unavailable-description)]]])

(defn- needs-workdir-state
  [t]
  [:div (sx/merge-attrs {:role "status"} :accountNotice)
   (icons/icon :settings {:size 20})
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :agent/no-workdirs-title)]
    [:p (t :agent/no-workdirs-description)]
    [:a
     (sx/merge-attrs
      (merge (route-event/link-attrs
              (route/settings-section-href route/current-machine-settings-section-id))
             {:data-action "agent-config/manage-workdirs"})
      :accountPrimaryLink)
     (t :agent/manage-workdirs)
     (icons/icon :arrow-right {:size 14})]]])

(defn- empty-state
  [t]
  [:div (sx/merge-attrs {:role "status"} :accountNotice)
   (icons/icon :settings {:size 20})
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :agent/empty-title)]
    [:p (t :agent/empty-description)]]])

(rf/reg-view skill-row
  "Agent config skill row with its include toggle."
  [t {:keys [pending-paths]} {:keys [name display-name description path scope
                                     included? source]}]
  (let [pending? (contains? pending-paths path)]
    [:article
     (sx/merge-attrs
      {:data-skill-path path
       :data-included (str included?)
       :data-scope (scope-label scope)}
      :agentConfigRow)
     [:div (sx/attrs :agentConfigRowHead)
      [:div (sx/attrs :agentConfigSkillIdentity)
       [:div (sx/attrs :agentConfigSkillTitle)
        [:h2 (sx/attrs :agentConfigSkillName) display-name]
        [:span (sx/attrs :agentConfigScope) (scope-label scope)]
        (when source
          [:span (sx/attrs :agentConfigSource) source])]
       [:p (sx/attrs :agentConfigDescription) description]]
      [:button
       (sx/merge-attrs
        {:type "button"
         :role "switch"
         :aria-checked (str included?)
         :aria-label (t :agent/include-skill name)
         :disabled pending?
         :data-action model/toggle-action
         :data-skill-name name
         :on-click #(dispatch [event/toggle-id path (not included?)])}
        :agentConfigSwitch
        (when included? :agentConfigSwitchOn))
       [:span (sx/merge-attrs
               {}
               :agentConfigSwitchKnob
               (when included? :agentConfigSwitchKnobOn))]]]
     [:code (sx/attrs :agentConfigPath) path]]))

(defn- skills-state
  [t {:keys [empty?] :as render-model}]
  (cond
    empty? [empty-state t]
    :else [:div (sx/attrs :agentConfigList)
           (for [{:keys [path] :as skill} (:skills render-model)]
             ^{:key path}
             [skill-row t render-model skill])]))

(defn- body
  [t {:keys [state] :as render-model}]
  (case state
    :loading [loading-state t]
    :error [error-state t render-model]
    :unavailable [unavailable-state t]
    :needs-workdir [needs-workdir-state t]
    [skills-state t render-model]))

(defn- content
  [t {:keys [state capability? agent-id workdir-id included-count total-count
             command-error load-error refreshing?] :as render-model}
   settings?]
  [:<>
   (when (and capability? (not (contains? #{:unavailable :needs-workdir} state)))
     [toolbar t {:agent-id agent-id
                 :runner-id (:runner-id render-model)
                 :workdir-id workdir-id
                 :included-count included-count
                 :total-count total-count
                 :agent-options (:agent-options render-model)
                 :runners (:runners render-model)
                 :workdirs (:workdirs render-model)
                 :refreshing? refreshing?
                 :settings? settings?}])
   [:section (sx/merge-attrs
              {:data-region "agent-config-state"
               :data-state (state-name state)}
              :accountStateBody
              (when settings? :agentConfigStateSettings))
    [body t render-model]
    (when (and load-error (= state :ready))
      [:div (sx/merge-attrs {:role "status" :data-state "load-error"}
                            :agentConfigStatus)
       (or (:message load-error) (t :agent/stale-list))])
    (when command-error
      [:div (sx/merge-attrs {:role "alert" :data-state "command-error"}
                            :accountCommandError)
       (or (:message command-error) (t :agent/save-failed))])]
   [:footer (sx/merge-attrs {} :accountSafety
                            (when settings? :agentConfigSafetySettings))
    (icons/icon :lock {:size 13})
    [:span (t :agent/safety)]]])

(defn settings-content
  [{:keys [state locale] :as render-model}]
  (let [t (i18n/translator locale)]
    [:section {:data-settings-section "agent"
               :data-state (state-name state)}
     [:header (sx/attrs :settingsSectionHeader)
      [:h1 (sx/attrs :settingsTitle) (t :agent/title)]
      [:p (sx/attrs :settingsIntro) (t :agent/intro)]]
     [content t render-model true]]))

(defn render
  [{:keys [state included-count total-count locale] :as render-model}]
  (let [t (i18n/translator locale)]
    [:div (sx/merge-attrs
           {:class "my-agent-web-scope"
            :data-app "my-agent-web-rf2"
            :data-page "agent-config"
            :data-state (state-name state)}
           :accountPage)
     [:header (sx/attrs :accountMasthead)
      [:a (sx/merge-attrs (merge (route-event/link-attrs "/")
                                 {:data-action model/back-to-threads-action})
                          :accountBrand)
       [:strong "My Agent"]
       [:span (str "/ " (t :agent/title))]]
      [status-mark t included-count total-count]
      [:a (sx/merge-attrs (merge (route-event/link-attrs "/")
                                 {:data-action model/back-to-threads-action})
                          :accountBackLink)
       (icons/icon :arrow-left {:size 14})
       (t :nav/threads)]]
     [:main (sx/attrs :accountCanvas)
      [:article (sx/merge-attrs {:data-region "agent-config-ledger"} :accountLedger)
       [:header (sx/attrs :accountHeading)
        [:h1 (sx/attrs :accountTitle) (t :agent/title)]
        [:p (sx/attrs :accountIntro) (t :agent/intro)]]
       [content t render-model false]]]]))

(rf/reg-view ^{:rf/id ::page} page
  "Per-agent system-prompt skill catalog configuration page."
  [props]
  [render (merge (runtime-render-model)
                 {:locale @(subscribe (i18n/locale-query))}
                 props)])

(def panel page)

(rf/reg-view ^{:rf/id ::settings} settings-panel
  "Agent configuration content for the unified settings workspace."
  []
  [settings-content
   (merge (runtime-render-model)
          {:locale @(subscribe (i18n/locale-query))})])
