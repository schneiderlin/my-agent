(ns com.zihao.my-agent-minimal-ui.settings.view
  (:require [com.zihao.my-agent-minimal-ui.controls :as controls]
            [com.zihao.my-agent-minimal-ui.icons :as icons]
            [com.zihao.my-agent-minimal-ui.shell-style :as sx]
            [com.zihao.re-frame-component.interface :as component]
            [reagent.core :as r]))

(defn- connection-label
  [t connection]
  (case connection
    :connected nil
    :connecting (t :common/connecting)
    :reconnecting (t :common/reconnecting)
    :authorization-required (t :machine/authorization-required)
    :upgrade-required (t :machine/update-required)
    (t :common/offline)))

(defn- directory-row
  [t {:keys [id name path available?]} on-remove]
  [:li (sx/merge-attrs {:data-directory-id id
                        :data-available (str (boolean available?))}
                       :settingsDirectoryRow)
   [:span (sx/attrs :settingsDirectoryCopy)
    [:strong name]
    [:span path]]
   [:button
    (sx/merge-attrs
     {:type "button"
      :aria-label (t :common/remove-named name)
      :data-action "native/remove-directory"
      :on-click #(on-remove id)}
     :settingsQuietAction)
    (t :common/remove)]])

(defn notification
  [{:keys [t enabled? permission unavailable? pending? error? on-change]}]
  [:section (sx/merge-attrs {:data-section "system-notifications"
                             :data-setting-target "notifications" :tab-index -1
                             :data-permission (name permission)
                             :aria-busy pending?}
                            :settingsSection :settingsJumpTarget)
   [:div (sx/attrs :settingsSectionHeading)
    [:h2 (sx/attrs :settingsSectionTitle) (t :machine/notifications)]
    [:p (sx/attrs :settingsSectionDescription) (t :machine/notifications-description)]]
   [controls/preference-switch
    {:id "runner-notifications"
     :title (t :machine/notifications-enabled)
     :description (t :machine/notifications-local)
     :checked? enabled?
     :disabled? (or unavailable? pending?)
     :attrs {:data-action "native/set-notifications-enabled"}
     :on-change on-change}]
   [:p (sx/merge-attrs {:role (if error? "alert" "status")
                        :aria-live "polite"
                        :data-field "notification-status"}
                       :settingsStatus
                       (when error? :settingsStatusError))
    (cond
      error? (t :machine/notifications-save-failed)
      pending? (t :common/saving)
      unavailable? (t :machine/notifications-unavailable)
      (= :denied permission) (t :machine/notifications-denied)
      (= :not-determined permission) (t :machine/notifications-not-determined)
      enabled? (t :machine/notifications-on)
      :else (t :machine/notifications-off))]])

(defn- megabytes
  [bytes]
  (when (number? bytes)
    (str (js/Math.round (/ bytes (* 1024 1024))))))

(defn- update-status-line
  "One bounded line for the latest release-channel decision, or nil when the
   channel has not been asked yet."
  [t {:keys [status code version size received]}]
  (let [percent (when (and (number? received) (number? size) (pos? size))
                  (js/Math.round (* 100 (/ received size))))]
    (case status
      :checking (t :machine/checking-updates)
      :available (if (and (number? received) (pos? received))
                   (t :machine/update-partial (str (megabytes received) " MB"))
                   (t :machine/update-available
                      (str "v" version (when size (str " · " (megabytes size) " MB")))))
      :downloading (t :machine/update-downloading
                      (str "v" version " · " (megabytes received) " / " (megabytes size) " MB")
                      (str (or percent 0)))
      :downloaded (t :machine/update-downloaded (str "v" version))
      :installing (t :machine/update-installing)
      :up-to-date (t :machine/update-up-to-date)
      :error (if (= :not-published code)
               (t :machine/update-not-published)
               (t :machine/update-check-failed))
      nil)))

(defn- update-section
  "Release-channel state of the Runner on this computer: the check, the
   transfer, and the install. One primary action per state — the next step — so
   the section never offers two equally weighted buttons.

   The Runner owns every step: this panel sends the command and renders the
   decision it reports, so a published release never looks like an in-app
   upgrade until the Runner itself is ready to swap."
  [t update actions]
  (let [{:keys [status notes-url received]} update
        busy? (contains? #{:checking :downloading :installing} status)
        partial? (and (= status :available) (number? received) (pos? received))
        line (update-status-line t update)]
    [:section (sx/merge-attrs {:data-setting-target "updates" :tab-index -1}
                              :settingsSection :settingsJumpTarget)
     [:div (sx/attrs :settingsSectionHeading)
      [:h2 (sx/attrs :settingsSectionTitle) (t :machine/updates)]
      [:p (sx/attrs :settingsSectionDescription)
       (t :machine/updates-description)]]
     (when line
       [:p (sx/merge-attrs {:role (if (= status :error) "alert" "status")}
                           (if (= status :error) :settingsStatusError :settingsStatus))
        line])
     (when (= status :downloaded)
       [:p (sx/attrs :settingsSectionDescription) (t :machine/update-install-note)])
     [:div (sx/attrs :machineAccountActions)
      (case status
        :available
        [controls/button
         {:label (t (if partial? :machine/resume-download :machine/download-update))
          :variant :primary
          :data-action "native/download-update"
          :on-click (:download-update actions)}]

        :downloading
        [controls/button
         {:label (t :machine/cancel-download)
          :data-action "native/cancel-download"
          :on-click (:cancel-download actions)}]

        :downloaded
        [controls/button
         {:label (t :machine/update-install)
          :variant :primary
          :data-action "native/install-update"
          :on-click (:install-update actions)}]

        :installing
        [controls/button
         {:label (t :machine/update-install)
          :variant :primary
          :disabled? true
          :data-action "native/install-update"}]

        [controls/button
         {:label (t :machine/check-for-updates)
          :variant :primary
          :disabled? busy?
          :data-action "native/check-for-updates"
          :on-click (:check-for-updates actions)}])
      (when (= status :downloaded)
        [controls/button
         {:label (t :machine/discard-download)
          :data-action "native/discard-update"
          :on-click (:discard-update actions)}])
      (when (and (= status :available) notes-url)
        [controls/button
         {:label (t :machine/update-notes)
          :data-action "native/open-notes"
          :on-click (:open-notes actions)}])]]))

(defn- folder-section [t directories actions]
  [:section (sx/attrs :settingsSection)
   [component/disclosure
    {:button-attrs (sx/merge-attrs {:data-setting-target "folders"} :machineSectionTrigger)
     :trigger-children
     (list [:span (sx/attrs :machineSectionCopy)
            [:span (sx/attrs :settingsSectionTitle) (t :machine/starting-folders)]
            [:span (sx/attrs :machineSectionCount) (count directories)]]
           (component/disclosure-chevron (sx/attrs :disclosureGlyph)))
     :panel-attrs (sx/attrs :machineSectionPanel)
     :panel-children
     (list [:div (sx/attrs :machineFolderActions)
            [:p (sx/attrs :settingsPreferenceDescription) (t :machine/starting-folders-description)]
            [:button (sx/merge-attrs {:type "button" :data-action "native/add-directory"
                                      :on-click (:add-directory actions)}
                                     :machineAccountLink :machineAddFolder)
             [:span {:aria-hidden true} "＋ "] (t :machine/add-folder)]]
           (if (seq directories)
             [:ul (sx/attrs :settingsDirectoryList)
              (for [directory directories]
                ^{:key (:id directory)} [directory-row t directory (:remove-directory actions)])]
             [:p (sx/attrs :settingsEmptyState) (t :machine/no-folders)]))}]])

(defn- identity-options [identities]
  (let [label #(or (not-empty (:identity-value %)) (:user-id %))
        display-key (juxt :server label)
        counts (frequencies (map display-key identities))
        short-id #(subs (:user-id %) 0 (min 8 (count (:user-id %))))
        short-key (juxt display-key short-id)
        short-counts (frequencies (map short-key identities))]
    (mapv (fn [item]
            (let [suffix (when (> (counts (display-key item)) 1)
                           (if (= 1 (short-counts (short-key item)))
                                                           (short-id item)
                             (:user-id item)))]
              (assoc item :label (str (label item) (when suffix (str " · " suffix))))))
          identities)))

(defn- navigate-accounts! [event]
  (let [target (.-target event)
        next-row (case (.-key event)
                   "ArrowDown" (.-nextElementSibling target)
                   "ArrowUp" (.-previousElementSibling target)
                   "Home" (.. event -currentTarget -firstElementChild)
                   "End" (.. event -currentTarget -lastElementChild)
                   nil)]
    (when next-row
      (.preventDefault event)
      (.focus next-row))))

(defn- account-picker [t options current disabled? actions]
  (r/with-let [anchor* (r/atom nil)
               stop* (volatile! nil)
               close! (fn []
                        (when-let [anchor @anchor*] (.focus anchor))
                        (reset! anchor* nil))
               bind! (fn [panel]
                       (when-let [stop @stop*] (stop) (vreset! stop* nil))
                       (when panel
                         (let [anchor @anchor*
                               layer (component/anchor-bind-layer!
                                      panel {:topLayer true
                                             :contains #(.contains anchor %)
                                             :onDismiss #(if (= % "escape-key") (close!) (reset! anchor* nil))})
                               position (component/anchor-position!
                                         anchor panel {:side "bottom" :align "start" :sideOffset 5})]
                           (vreset! stop* #(do ((:stop position)) ((:stop layer))))
                           (.focus (or (.querySelector panel "[aria-current=true]")
                                       (.querySelector panel "button")))))
                       nil)]
    [:<>
     [:button (sx/merge-attrs {:type "button" :disabled disabled?
                               :aria-expanded (boolean @anchor*)
                               :aria-label (str (t :machine/account-select) ": " current)
                               :on-click #(reset! anchor* (when-not @anchor* (.-currentTarget %)))}
                              :settingsPickerInput :settingsSelectTrigger)
      [:span (sx/attrs :machineSectionCopy) current]
      (component/disclosure-chevron (sx/attrs :machinePickerArrow))]
     (when @anchor*
       [:div (sx/merge-attrs {:ref bind! :role "group" :aria-label (t :machine/account-select)
                              :on-key-down navigate-accounts!}
                             :settingsPickerPopup :settingsPickerList :settingsSelectPopup)
        (for [{:keys [server user-id label selected?]} options]
          ^{:key [server user-id]}
          [:button (sx/merge-attrs {:type "button" :title user-id :aria-current (str (boolean selected?))
                                    :data-action "native/select-identity"
                                    :on-click #(do (close!)
                                                   (when-not selected?
                                                     ((:select-identity actions) server user-id)))}
                                   :machineAccountOption)
           [:span (when selected? (icons/icon :check))]
           [:span (sx/attrs :settingsDirectoryCopy)
            [:strong label]
            [:span (sx/attrs :settingsPreferenceDescription) server]]])
        [:button (sx/merge-attrs {:type "button" :data-action "native/add-account"
                                  :on-click #(do (close!) ((:add-account actions)))}
                                 :machineAccountOption)
         [:span {:aria-hidden true} "+"] (t :machine/account-add)]])]))

(defn- account-control [t account identities settings busy? actions]
  (let [options (identity-options identities)
        selected (some #(when (:selected? %) %) options)
        label (or (:label selected) (not-empty (:identity-value account)))
        server (or (:server selected) (:server-url settings))
        current (cond
                  (= :signed-out (:status account)) (t :machine/account-signed-out)
                  label (str label (when (seq server) (str " · " server)))
                  :else (t :machine/account-loading))]
    [:div (sx/attrs :machineAccountRow)
     [component/disclosure
      {:attrs (sx/attrs :machineHelpHeading)
       :trigger-attrs (sx/attrs :machineHelpTrigger)
       :button-attrs (sx/merge-attrs {:aria-label (t :machine/local-account-description)} :machineHelp)
       :panel-attrs (sx/attrs :machineHelpPanel)
       :trigger-children (list "?")
       :body-children (list [:h2 (sx/attrs :settingsSectionTitle) (t :machine/local-account)])
       :panel-children (list [:p (sx/attrs :settingsSectionDescription) (t :machine/local-account-description)]
                             (when (some? identities)
                               [:p (sx/attrs :settingsSectionDescription) (t :machine/local-accounts-description)]))}]
     (if (some? identities)
       ^{:key (str busy?)} [account-picker t options current busy? actions]
       [:span (sx/attrs :machineSectionCopy) current])
     (case (:status account)
       :switching [:span (sx/attrs :settingsPreferenceDescription) (t :machine/account-switch-waiting)]
       :error [:span (sx/merge-attrs {:role "alert"} :settingsPreferenceDescription :settingsStatusError)
               (:message account)]
       nil)]))

(defn current-machine
  [{:keys [t actions just-connected? account-busy? notification portal]
    {:keys [device-name version connection last-connected directories settings account identities
            local? runner-update-check? update]} :machine}]
  (r/with-let [server-url* (r/atom (:server-url settings))]
    [:section {:data-settings-section "current-machine"}
     [:header (sx/merge-attrs {:data-setting-target "runner" :tab-index -1}
                              :settingsSectionHeader :settingsJumpTarget)
      [:div (sx/merge-attrs {} :settingsTitleRow :settingsTitleRowResponsive)
       [:div
        [:h1 (sx/attrs :settingsTitle) (t :settings/current-machine)
         (when (seq device-name) (str " · " device-name))]
        [:p (sx/attrs :settingsIntro)
         (t :machine/runner-summary
            (or version "—")
            (if just-connected?
              (t :machine/just-now)
              (or last-connected (t :machine/not-connected))))]]
       (when-let [label (connection-label t connection)]
         [:span (sx/merge-attrs
                 {:data-connection (some-> connection name)}
                 :settingsConnectionMark)
          label])]
      (when (and (not local?) (contains? #{:authorization-required :upgrade-required} connection))
        [:button
         (sx/merge-attrs
          {:type "button"
           :data-action (if (= :upgrade-required connection)
                          "native/update-runner"
                          "native/authorize")
           :on-click (:reconnect actions)}
          :settingsAction)
         (if (= :upgrade-required connection)
           (t :machine/update-runner)
           (t :machine/reconnect))])]
     (when-not local?
      [:section (sx/merge-attrs {:data-setting-target "device-account" :tab-index -1}
                               :settingsSection :settingsJumpTarget)
      [account-control t account identities settings account-busy? actions]
      [:div (sx/attrs :machineAccountActions :machineIdentityActions)
        (cond
          (= :confirming-sign-out (:status account))
          [:<>
           [:span (sx/attrs :machineAccountConfirmation)
            (t :machine/account-sign-out-confirm)]
           [:button
            (sx/merge-attrs
             {:type "button"
              :data-action "native/cancel-account-sign-out"
              :on-click (:cancel-account-sign-out actions)}
             :settingsQuietAction :machineAccountButton)
            (t :machine/account-cancel)]
           [:button
            (sx/merge-attrs
             {:type "button"
              :data-action "native/confirm-account-sign-out"
              :on-click (:confirm-account-sign-out actions)}
             :settingsQuietAction :machineAccountButton :machineAccountDangerButton)
            (t :machine/account-confirm-sign-out)]]

          (= :signed-out (:status account))
          [:button
           (sx/merge-attrs
            {:type "button"
             :data-action "native/authorize"
             :on-click (:authorize actions)}
            :settingsAction :machineAccountButton)
           (t :machine/account-connect)]

          :else
          [:<>
           [:button
            (sx/merge-attrs
             {:type "button"
              :disabled (= :signing-out (:status account))
              :data-action "native/switch-account"
              :on-click (:switch-account actions)}
             :machineAccountLink)
            (if (= :switching (:status account))
              (t :machine/account-switching)
              (if (some? identities)
                (t :machine/connection-settings)
                (t :machine/account-switch)))]
           [:button
            (sx/merge-attrs
             {:type "button"
              :disabled (contains? #{:switching :signing-out} (:status account))
              :data-action "native/request-account-sign-out"
              :on-click (:request-account-sign-out actions)}
             :machineAccountLink :machineAccountDangerButton)
            (if (= :signing-out (:status account))
              (t :machine/account-signing-out)
              (t :machine/account-sign-out))]])]])
     [folder-section t directories actions]
     (when-not local?
      [:section (sx/merge-attrs {:data-setting-target "server" :tab-index -1} :settingsSection :settingsJumpTarget)
      [:div (sx/attrs :settingsSectionHeading)
       [:h2 (sx/attrs :settingsSectionTitle) (t :machine/server)]
       [:p (sx/attrs :settingsSectionDescription)
        (t :machine/server-description)]]
      [:div (sx/attrs :settingsServerForm)
       [:input
        (sx/merge-attrs
         {:type "url"
          :value (or @server-url* "")
          :aria-label (t :machine/server-url)
          :data-action "native/edit-server-url"
          :on-change #(reset! server-url* (.. % -target -value))}
         :settingsServerInput)]
       [:button
        (sx/merge-attrs
         {:type "button"
          :disabled (= :saving (:status settings))
          :data-action "native/save-server-url"
          :on-click #((:save-server-url actions) @server-url*)}
         :settingsAction)
        (if (= :saving (:status settings))
          (t :common/saving)
          (t :machine/save-server))]]
      (when (= :error (:status settings))
        [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
         (:message settings)])])
     (when portal [:section (sx/attrs :settingsSection) portal])
     notification
     [:section (sx/merge-attrs {:data-setting-target "diagnostics" :tab-index -1} :settingsSection :settingsJumpTarget)
      [:div (sx/attrs :settingsSectionHeading)
       [:h2 (sx/attrs :settingsSectionTitle) (t :machine/diagnostics)]
       [:p (sx/attrs :settingsSectionDescription)
        (t :machine/diagnostics-description)]]
      [:div (sx/attrs :settingsPreferenceRow)
       [:span (sx/attrs :settingsPreferenceCopy)
        [:strong (sx/attrs :settingsPreferenceTitle)
         (t :machine/diagnostic-logging)]
        [:span (sx/attrs :settingsPreferenceDescription)
         (t :machine/diagnostic-logging-description)]]
       [:div (sx/attrs :appearanceControl)
        [controls/settings-select
         {:id "runner-diagnostic-logging"
          :label (t :machine/diagnostic-logging)
          :value (name (or (:diagnostic-logging settings) :standard))
          :options [{:value "standard" :label (t :machine/diagnostic-standard)}
                    {:value "detailed" :label (t :machine/diagnostic-detailed)}]
          :trigger-attrs {:data-action "native/set-diagnostic-logging"}
          :on-select (:set-diagnostic-logging actions)}]]]
      [:p (sx/attrs :settingsSectionDescription)
       (t :machine/diagnostic-privacy)]
      [:div (sx/attrs :machineAccountActions)
       [:button
        (sx/merge-attrs
         {:type "button"
          :data-action "native/open-logs"
          :on-click (:open-logs actions)}
         :settingsQuietAction)
        (t :machine/open-logs)]
       [:button
        (sx/merge-attrs
         {:type "button"
          :data-action "native/show-runner-settings"
          :on-click (:open-runner-settings actions)}
         :settingsQuietAction)
        (t :machine/open-runner-settings)]]]
     (when runner-update-check?
       [update-section t update actions])]))

(defn- settings-nav
  [t sections selected-id link-attrs icon]
  [:nav (sx/merge-attrs {:aria-label (t :settings/sections)} :settingsNav)
   (for [entries (partition-by :group sections)
         :let [group (:group (first entries))]]
     ^{:key (or group :sections)}
     [:div
      (when group [:h2 (sx/attrs :settingsNavHeading) (t group)])
      (for [{:keys [id href label-key description-key]} entries]
        ^{:key id}
        [:a
         (sx/merge-attrs
          (merge (link-attrs href)
                 {:data-route-id (name id)
                  :data-selected (str (= id selected-id))
                  :aria-current (when (= id selected-id) "page")})
          :settingsNavLink (when (= id selected-id) :settingsNavLinkSelected))
         [:span (sx/attrs :settingsNavCopy)
          [:strong (t label-key)]
          [:span (sx/attrs :settingsNavDescription) (t description-key)]]
         (icon :chevron-right {:size 14})])])])

(defn- focus-setting!
  [^js content target]
  (when content
    (let [node (or (some #(when (= target (.getAttribute % "data-setting-target")) %)
                         (array-seq (.querySelectorAll content "[data-setting-target]")))
                   content)]
      (.focus node #js {:preventScroll true})
      (.scrollIntoView node #js {:block "nearest"}))))

(defn- focus-on-navigation
  [target content*]
  ;; Change the focus marker independently of the form, preserving its draft.
  (r/with-let [frame (js/requestAnimationFrame #(focus-setting! @content* target))]
    nil
    (finally (js/cancelAnimationFrame frame))))

(defn shell
  [{:keys [t icon sections selected-id machine-available? link-attrs close-attrs
           items target focus-ready? status on-search content]}]
  (r/with-let [content* (atom nil)
               content-ref #(reset! content* %)]
    [:main (sx/attrs :settingsBody)
     [:header (sx/attrs :settingsHeader)
      [:div (sx/merge-attrs {} :settingsTitleRow :settingsTitleRowResponsive)
       [:div
        [:h1 (sx/attrs :settingsTitle) (t :settings/title)]
        [:p (sx/attrs :settingsIntro)
         (t (if machine-available?
              :settings/intro-with-machine
              :settings/intro))]]
       [:div (sx/attrs :settingsHeaderActions)
        [:a
         (sx/merge-attrs
          (merge close-attrs
                 {:aria-label (t :settings/close)
                  :data-action "settings/close"})
          :iconButton :settingsClose)
         (icon :x {:size 16})]]]
      [controls/settings-command
       {:items items
        :label (t :settings/search)
        :empty-label (t :settings/search-empty)
        :on-select (fn [id]
                     (when-let [href (some #(when (= id (:value %)) (:href %)) items)]
                       (on-search href #(focus-setting! @content* target))))}]]
     [:div (sx/attrs :settingsWorkspace)
      [settings-nav t sections selected-id link-attrs icon]
      [:div (sx/merge-attrs {:ref content-ref :tab-index -1} :settingsContent)
       (if status [:p {:role "status"} status] content)
       (when (and target focus-ready?)
         ^{:key [selected-id target]} [focus-on-navigation target content*])]]]))

(defn preview [{:keys [content]}]
  [:main (sx/attrs :settingsBody)
   [:div (sx/attrs :settingsContent) content]])
