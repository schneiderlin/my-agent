(ns com.zihao.my-agent-minimal-ui.settings.preferences
  (:require [com.zihao.markdown-rendering.interface :as markdown]
            [com.zihao.my-agent-minimal-ui.controls :as controls]
            [com.zihao.my-agent-minimal-ui.conversation.render :as conversation]
            [com.zihao.my-agent-minimal-ui.shell-style :as sx]
            [com.zihao.my-agent-minimal-ui.tokens :as tokens]))

(defn conversation-settings
  [{:keys [enter-to-send? auto-thread-title? pending? error on-enter-to-send on-auto-thread-title t]}]
  [:section (sx/attrs :settingsSection)
   [:div (sx/attrs :settingsSectionHeading)
    [:h2 (sx/attrs :settingsSectionTitle) (t :account/conversation)]
    [:p (sx/attrs :settingsSectionDescription)
     (t :account/conversation-description)]]
    ;; The description names the gesture the switch currently selects, so the
    ;; two modes read differently instead of sharing one neutral sentence.
   [:div (sx/merge-attrs {:data-setting-target "send" :tab-index -1} :settingsJumpTarget)
    [controls/preference-switch
     {:id "account-enter-to-send"
      :title (t :account/enter-to-send)
      :description (t (if enter-to-send?
                        :account/enter-to-send-description
                        :account/modifier-enter-description))
      :checked? (boolean enter-to-send?)
      :disabled? pending?
      :on-change on-enter-to-send
      :attrs {:data-action "settings/toggle-enter-to-send"}}]]
   [:div (sx/merge-attrs {:data-setting-target "auto-title" :tab-index -1} :settingsJumpTarget)
    [controls/preference-switch
     {:id "account-auto-thread-title"
      :title (t :account/auto-thread-title)
      :description (t :account/auto-thread-title-description)
      :checked? (boolean auto-thread-title?)
      :disabled? pending?
      :on-change on-auto-thread-title
      :attrs {:data-action "settings/toggle-auto-thread-title"}}]]
   [:div
    (sx/merge-attrs
     {:role (if error "alert" "status")
      :aria-live "polite"
      :data-field "preference-status"}
     :settingsStatus
     (when error :settingsStatusError))
    (cond
      error (or (:message error) (t :common/save-failed))
      pending? (t :common/saving)
      :else "")]])

(defn general-panel
  [{:keys [conversation-settings? locale t options on-locale shortcut] :as props}]
  [:section {:data-settings-section "general"}
   [:header (sx/attrs :settingsSectionHeader)
    [:h2 (sx/attrs :settingsTitle) (t :settings/general)]]
   [:section (sx/merge-attrs {:data-setting-target "language" :tab-index -1} :settingsSection :settingsJumpTarget)
    [controls/settings-select {:id "settings-language"
                               :label (t :language/label)
                               :show-label? true
                               :value (name locale)
                               :options options
                               :trigger-attrs {:data-action "settings/set-locale"}
                               :on-select on-locale}]]
   [:div (sx/merge-attrs {:data-setting-target "command-shortcut" :tab-index -1}
                         :settingsSection :settingsJumpTarget)
    shortcut]
   (when conversation-settings?
     [conversation-settings props])])

(defn account-panel
  [{:keys [t on-sign-out]}]
  [:section {:data-settings-section "account"}
   [:header (sx/attrs :settingsSectionHeader)
    [:h2 (sx/attrs :settingsTitle) (t :settings/account)]]
   [:section (sx/attrs :settingsSection)
    [:div (sx/attrs :settingsSectionHeading)
     [:h2 (sx/attrs :settingsSectionTitle) (t :account/session)]
     [:p (sx/attrs :settingsSectionDescription)
      (t :account/session-description)]]
    [:div (sx/attrs :accountSessionRow)
     [:p (sx/attrs :settingsPreferenceDescription)
      (t :account/session-current)]
     [controls/button {:label (t :account/sign-out-my-agent)
                       :data-action "sign-out-my-agent"
                       :on-click on-sign-out}]]]])

(defn- typography-row [selections on-variant t]
  [:div (sx/attrs :settingsPreferenceRow :appearanceSelectRow)
   [:span (sx/attrs :settingsPreferenceCopy)
    [:span (sx/attrs :settingsPreferenceTitle) (t :minimal/typography)]
    [:span (sx/attrs :settingsPreferenceDescription) (t :minimal/typography-description)]]
   [:div (sx/attrs :appearanceControl)
    [controls/settings-select
     {:id "minimal-typography"
      :label (t :minimal/typography)
      :value (get-in (tokens/resolve-theme selections) [:selections :typography])
      :options (mapv (fn [id] {:value id :label (t (keyword "minimal" id))})
                     (keys (:variants tokens/typography)))
      :trigger-attrs {:data-action "minimal/select-typography"}
      :on-select #(on-variant :typography %)}]]])

(defn- typography-sample [source]
  (let [presentation (conversation/markdown-presentation)]
    [:div (sx/attrs :appearanceSample)
     [:div (:markdown-content presentation)
      (conversation/markdown-hiccup (markdown/parse source) presentation)]]))

(defn appearance-panel
  [{:keys [design-system loading? pending? error on-select t systems selections on-variant]}]
  [:section {:data-settings-section "appearance"}
   [:header (sx/attrs :settingsSectionHeader)
    [:h1 (sx/attrs :settingsTitle) (t :settings/appearance)]]
   [:section (sx/attrs :settingsSection)
    [:div (sx/attrs :settingsPreferenceRow :appearanceSelectRow)
     [:span (sx/attrs :settingsPreferenceCopy)
      [:span (sx/attrs :settingsPreferenceTitle) (t :appearance/design-system)]
      [:span (sx/attrs :settingsPreferenceDescription)
       (t (keyword "appearance.description" (name design-system)))]]
     [:div (sx/attrs :appearanceControl)
      [controls/settings-select
       {:id "appearance-design-system"
        :label (t :appearance/design-system)
        :value (name design-system)
        :disabled? pending?
        :options (mapv (fn [id] {:value (name id) :label (t (keyword "appearance" (name id)))})
                       systems)
        :trigger-attrs {:data-action "settings/select-design-system"}
        :on-select #(on-select (keyword %))}]]]
    (when on-variant
      [:<>
       [typography-row selections on-variant t]
       [typography-sample (t :minimal/typography-sample)]])
    (when (or pending? error)
      [:p (sx/merge-attrs {:role (if error "alert" "status")}
                          :settingsStatus (when error :settingsStatusError))
       (cond
         error (or (:message error) (t :common/save-failed))
         loading? (t :common/loading)
         :else (t :common/saving))])]])
