(ns com.zihao.my-agent-runner-ui.view
  (:require
   [com.zihao.my-agent-runner-ui.i18n :as i18n]
   [com.zihao.re-frame-component.interface :as ui]
   [com.zihao.re-frame-component.interface.controls :as controls]
   [re-frame.core :as rf]
   [reagent.core :as r]))

(defn- icon
  [name]
  (let [paths
        (case name
          :check [[:path {:d "m5 12 4 4L19 6"}]]
          :chevron [[:path {:d "m9 18 6-6-6-6"}]]
          :copy [[:rect {:x "9" :y "9" :width "13" :height "13" :rx "2"}]
                 [:path {:d "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"}]]
          :external [[:path {:d "M15 3h6v6"}]
                     [:path {:d "M10 14 21 3"}]
                     [:path {:d "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"}]]
          :folder [[:path {:d "M3 7h5l2 2h11v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"}]
                   [:path {:d "M3 7V5a2 2 0 0 1 2-2h4l2 4"}]]
          :folder-plus [[:path {:d "M3 7h5l2 2h11v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"}]
                        [:path {:d "M3 7V5a2 2 0 0 1 2-2h4l2 4"}]
                        [:path {:d "M12 13v5M9.5 15.5h5"}]]
          :info [[:circle {:cx "12" :cy "12" :r "9"}]
                 [:path {:d "M12 11v5M12 8h.01"}]]
          :more [[:circle {:cx "5" :cy "12" :r "1"}]
                 [:circle {:cx "12" :cy "12" :r "1"}]
                 [:circle {:cx "19" :cy "12" :r "1"}]]
          :refresh [[:path {:d "M20 11a8 8 0 1 0 2 5"}]
                    [:path {:d "M20 4v7h-7"}]]
          :settings [[:circle {:cx "12" :cy "12" :r "3"}]
                     [:path {:d "M19.4 15a1.7 1.7 0 0 0 .34 1.88l.06.06-2.83 2.83-.06-.06A1.7 1.7 0 0 0 15 19.4a1.7 1.7 0 0 0-1 .6 1.7 1.7 0 0 0-.4 1.1V21h-4v-.1A1.7 1.7 0 0 0 8.6 19.4a1.7 1.7 0 0 0-1.88.34l-.06.06-2.83-2.83.06-.06A1.7 1.7 0 0 0 4.6 15a1.7 1.7 0 0 0-.6-1 1.7 1.7 0 0 0-1.1-.4H3v-4h.1A1.7 1.7 0 0 0 4.6 8.6a1.7 1.7 0 0 0-.34-1.88l-.06-.06 2.83-2.83.06.06A1.7 1.7 0 0 0 9 4.6a1.7 1.7 0 0 0 1-.6 1.7 1.7 0 0 0 .4-1.1V3h4v.1A1.7 1.7 0 0 0 15.4 4.6a1.7 1.7 0 0 0 1.88-.34l.06-.06 2.83 2.83-.06.06A1.7 1.7 0 0 0 19.4 9c.13.38.34.72.6 1 .3.25.67.39 1.1.4h.1v4h-.1c-.43.01-.8.15-1.1.4-.26.28-.47.62-.6 1Z"}]]
          :warning [[:path {:d "M10.3 3.6 2.2 18a2 2 0 0 0 1.8 3h16a2 2 0 0 0 1.8-3L13.7 3.6a2 2 0 0 0-3.4 0Z"}]
                    [:path {:d "M12 9v4M12 17h.01"}]]
          :power [[:path {:d "M12 2v10"}]
                  [:path {:d "M18.4 6.6a9 9 0 1 1-12.8 0"}]]
          [])]
    (into
     [:svg.runner-icon
      {:viewBox "0 0 24 24"
       :width "18"
       :height "18"
       :fill "none"
       :stroke "currentColor"
       :stroke-width "1.7"
       :stroke-linecap "round"
       :stroke-linejoin "round"
       :aria-hidden "true"}]
     paths)))

(defn- action!
  [on-action action payload]
  (when on-action
    (on-action action payload)))

(defn- button
  [{:keys [label action variant icon-name on-action payload disabled?]}]
  [:button.runner-button
   {:type "button"
    :class (str "runner-button--" (name (or variant :secondary)))
    :data-action (name action)
    :disabled disabled?
    :on-click #(action! on-action action payload)}
   (when icon-name [icon icon-name])
   [:span label]])

(def ^:private connection-tone
  {:connected :positive :connecting :pending :reconnecting :pending
   :offline :neutral :authorization-required :attention :upgrade-required :attention})

(defn render-status
  [{:keys [connection last-connected compact? locale]}]
  (let [t (i18n/translator locale)
        connection (if (contains? connection-tone connection) connection :offline)
        tone (connection-tone connection)]
    [:section.runner-status
     {:data-component "runner-status"
      :data-state (name connection)
      :data-tone (name tone)
      :class (when compact? "runner-status--compact")}
     [:div.runner-status__seal
      [:span.runner-status__signal]
      [icon (if (= tone :attention) :warning :check)]]
     [:div.runner-status__body
      [:div.runner-status__heading
       [:h2 (t connection)]
       (when last-connected
         [:span.runner-status__time
          (if (= :just-now last-connected) (t :just-now) last-connected)])]
      [:p (t (keyword (str (name connection) "-detail")))]]]))

(def status-id ::status)
(rf/reg-view* status-id {:doc "Runner connection status."} render-status)
(def status-view (rf/view status-id))

(defn- megabytes [bytes]
  (when (number? bytes)
    (str (js/Math.round (/ bytes (* 1024 1024))))))

(defn- update-status-line
  "One bounded line for the latest release-channel decision, or nil when the
   channel has not been asked yet."
  [{:keys [status code version size received]} locale]
  (let [t (i18n/translator locale)
        percent (when (and (number? received) (number? size) (pos? size))
                  (js/Math.round (* 100 (/ received size))))]
    (case status
      :checking [:span.runner-update-status {:role "status"} (t :checking-updates)]
      :available (if (and (number? received) (pos? received))
                   [:span.runner-update-status {:role "status"}
                    (t :update-partial (str (megabytes received) " MB"))]
                   [:span.runner-update-status {:role "status"}
                    (t :update-available
                       (str "v" version (when size (str " · " (megabytes size) " MB"))))])
      :downloading [:span.runner-update-status {:role "status"}
                    (t :update-downloading
                       (str "v" version " · " (megabytes received) " / " (megabytes size) " MB")
                       (str (or percent 0)))]
      :downloaded [:span.runner-update-status {:role "status"}
                   (case code
                     (:busy "busy") (t :update-busy)
                     (:handoff-timeout "handoff-timeout") (t :update-helper-timeout)
                     (:handoff-failed "handoff-failed") (t :update-helper-failed)
                     (t :update-downloaded (str "v" version)))]
      :installing [:span.runner-update-status {:role "status"} (t :update-installing)]
      :up-to-date [:span.runner-update-status {:role "status"} (t :update-up-to-date)]
      :error [:span.runner-update-status {:role "alert"}
              (t (case code
                   (:not-published "not-published") :update-not-published
                   (:unverified "unverified" :checksum "checksum") :update-unverified
                   :update-failed))]
      nil)))

(defn render-notice
  [{:keys [kind title detail on-action locale] :as notice}]
  (let [t (i18n/translator locale)
        status (update-status-line (:update notice) locale)]
   [:aside.runner-notice
   {:data-component "runner-notice"
    :data-kind (name (or kind :info))
    :role (if (= kind :network) "status" "alert")}
   [:div.runner-notice__icon [icon (if (= kind :network) :refresh :warning)]]
   [:div.runner-notice__copy
    [:strong (case kind :network (t :connection-interrupted) :upgrade (t :upgrade-required) title)]
    [:span (case kind :network (t :connection-interrupted-detail) :upgrade (t :update-detail) detail)]
    (when (and (= kind :upgrade) status) status)]
   (when (= kind :upgrade)
     [button {:label (t :update)
              :action :update-runner
              :variant :ink
              :on-action on-action}])]))

(def notice-id ::notice)
(rf/reg-view* notice-id {:doc "Actionable Runner notice."} render-notice)
(def notice-view (rf/view notice-id))

(defn render-startup-error
  [{:keys [code title detail stage diagnostic-id copy-status on-action locale]}]
  (let [t (i18n/translator locale)
        [zh-title zh-detail] (when (not= :en locale) (i18n/startup-diagnosis-zh code))
        copied? (= copy-status :copied)
        copy-error? (= copy-status :error)]
    [:section.runner-startup-error
     {:data-component "runner-startup-error"
      :data-code code
      :role "alert"}
     [:div.runner-startup-error__mark [icon :warning]]
     [:div.runner-startup-error__content
      [:h2 (or zh-title title)]
      [:p.runner-startup-error__detail (or zh-detail detail)]
      [:dl.runner-startup-error__reference
       [:div
        [:dt (t :error-code)]
        [:dd [:code code]]]
       [:div
        [:dt (t :startup-step)]
        [:dd stage]]
       [:div
        [:dt (t :reference)]
        [:dd [:code diagnostic-id]]]]
      [:p.runner-startup-error__support
       (t :diagnosis-help)]
      [:div.runner-startup-error__actions
       [button {:label (t :retry)
                :action :retry-startup
                :variant :ink
                :icon-name :refresh
                :on-action on-action}]
       [button {:label (t (cond copied? :diagnosis-copied copy-error? :diagnosis-copy-failed :else :copy-diagnosis))
                :action :copy-startup-diagnostics
                :icon-name (cond copied? :check copy-error? :warning :else :copy)
                :on-action on-action}]
       [button {:label (t :diagnostics-folder)
                :action :open-logs
                :icon-name :folder
                :on-action on-action}]
       [button {:label (t :exit)
                :action :quit-runner
                :icon-name :power
                :on-action on-action}]]]]))

(def startup-error-id ::startup-error)
(rf/reg-view* startup-error-id {:doc "Recoverable Runner startup failure."} render-startup-error)
(def startup-error-view (rf/view startup-error-id))

(defn render-authorization
  [{:keys [status user-code expires-in verification-uri copy-status sign-in on-action primary-action primary-label disabled? locale]}]
  (let [t (i18n/translator locale)
        [title detail action] (case status
                                :waiting [:approve :approve-detail :open-approval]
                                :denied [:denied :denied-detail :retry]
                                [:connect :connect-detail :open-browser])
        copied? (= copy-status :copied)
        copy-error? (= copy-status :error)
        sign-in-status (if (:error? sign-in) :error (:status sign-in))
        starting? (= sign-in-status :starting)
        feedback? (contains? #{:starting :waiting :error} sign-in-status)]
    [:section.runner-auth
     {:data-component "runner-authorization"
      :data-state (name status)}
     [:div.runner-auth__mark
      [:span "MY"]
      [:span "AGENT"]]
     [:div.runner-auth__content
      [:h2 (t title)]
      [:p (t detail)]
      (when (= status :waiting)
        [:div.runner-auth__code-block
         [:span.runner-auth__code-label (t :one-time-code)]
         [:div.runner-auth__code-row
          [:code.runner-auth__code user-code]
          [:button.runner-auth__copy-button
           {:type "button"
            :data-action "copy-authorization-code"
            :data-state (name (or copy-status :idle))
            :aria-label (t (cond copied? :code-copied copy-error? :code-copy-failed :else :copy-code))
            :aria-live "polite"
            :on-click #(action! on-action :copy-authorization-code {:code user-code})}
           [icon (cond copied? :check copy-error? :warning :else :copy)]
           [:span (t (cond copied? :copied copy-error? :retry :else :copy))]]]
         [:span.runner-auth__expiry (t :expires (if (number? expires-in) (t :seconds expires-in) expires-in))]])
      (when feedback?
        [:p.runner-auth__feedback
         {:data-state (name sign-in-status)
          :role (if (= sign-in-status :error) "alert" "status")}
         (if (= :en locale)
           (:message sign-in)
           (t (case sign-in-status
                :starting :opening-workspace
                :waiting :finish-in-browser
                :sign-in-failed)))])
      [:div.runner-auth__actions
       [button {:label (or primary-label (t action))
                :action (or primary-action :authorize)
                :variant :ink
                :icon-name :external
                :payload {:verification-uri verification-uri}
                :disabled? (or starting? disabled?)
                :on-action on-action}]
       (when (and (not= primary-action :sign-in)
                  (or (= status :denied)
                      (= sign-in-status :error)))
         [button {:label (t :change-server)
                  :action :show-settings
                  :variant :secondary
                  :on-action on-action}])]]]))

(def authorization-id ::authorization)
(rf/reg-view* authorization-id {:doc "Runner browser authorization."} render-authorization)
(def authorization-view (rf/view authorization-id))

(defn- directory-row
  [{:keys [id name path available? detail]} on-action t]
  [:li.runner-directory
   {:data-directory-id id
    :data-state (if available? "available" "unavailable")}
   [:div.runner-directory__glyph [icon :folder]]
   [:div.runner-directory__content
    [:div.runner-directory__name-line
     [:strong name]
     (when-not available?
       [:span.runner-directory__badge (t :unavailable)])]
    [:code.runner-directory__path path]
    (when detail [:span.runner-directory__detail (if available? detail (t :folder-unavailable))])]
   [:button.runner-icon-button.runner-directory__menu
    {:type "button"
     :data-action "directory-menu"
     :aria-label (t :folder-actions name)
     :on-click #(action! on-action :directory-menu {:directory-id id})}
    [icon :more]]])

(defn render-directories
  [{:keys [directories directory-state on-action locale]}]
  (let [t (i18n/translator locale)]
   [:section.runner-directories
   {:data-component "runner-directories"
    :data-state (name directory-state)}
   [:header.runner-section-heading
    [:div
     [:h2 (t :folders)]
     [:p (t :folders-help)]]
    [button {:label (t :add-folder)
             :action :add-directory
             :variant :secondary
             :icon-name :folder-plus
             :on-action on-action}]]
   (if (seq directories)
     (into [:ul.runner-directory-list]
           (map (fn [directory]
                  ^{:key (:id directory)}
                  [directory-row directory on-action t]))
           directories)
     [:div.runner-directory-empty
      [icon :folder-plus]
      [:div
       [:strong (t :no-folders)]
       [:p (t :no-folders-help)]]
      [button {:label (t :choose-folder)
               :action :add-directory
               :variant :ink
               :on-action on-action}]])]))

(def directories-id ::directories)
(rf/reg-view* directories-id {:doc "Runner starting-folder shortcuts."} render-directories)
(def directories-view (rf/view directories-id))

(defn- identity-label
  [{:keys [identity-value user-id]}]
  (if (seq identity-value) identity-value user-id))

(defn- update-section
  "Release-channel state of this Runner: the check, the transfer, and the
   install. One primary action per state — the next step — so the section never
   asks the user to choose between two equally weighted buttons."
  [{:keys [version update on-action locale desktop-updates? auto-updates?]}]
  (let [t (i18n/translator locale)
        heading (t (if desktop-updates? :desktop-updates :updates))
        {:keys [status notes-url received]} update
        busy? (contains? #{:checking :downloading :installing} status)
        partial? (and (= status :available) (number? received) (pos? received))
        line (update-status-line update locale)]
    [:section.runner-settings__updates
     {:aria-label heading
      :data-component "runner-updates"
      :data-state (name (or status :idle))}
     [:h3.runner-field__label heading]
     (when version
       [:p.runner-field__help (t :current-version (str "v" version))])
     (when desktop-updates?
       [:label.runner-diagnostic-option {:data-selected (str (boolean auto-updates?))}
        [controls/input {:type "checkbox" :checked (boolean auto-updates?)
                         :data-action "set-auto-updates" :disabled (= status :installing)
                         :on-change #(action! on-action :set-auto-updates {:enabled (.. % -target -checked)})}]
        [:span.runner-diagnostic-option__copy
         [:strong (t :auto-updates)]
         [:span (t :desktop-install-note)]]])
     (when line line)
     (when (and (not desktop-updates?) (= status :downloaded))
       [:p.runner-field__help (t :update-install-note)])
     [:div.runner-settings__actions
      (case status
        :available
        [button {:label (t (if partial? :resume-download :download-update))
                 :action :download-update
                 :variant :ink
                 :on-action on-action}]

        :downloading
        [button {:label (t :cancel-download)
                 :action :cancel-download
                 :variant :secondary
                 :on-action on-action}]

        :downloaded
        [button {:label (t :update-install)
                 :action :install-update
                 :variant :ink
                 :on-action on-action}]

        :installing
        [button {:label (t :update-install)
                 :action :install-update
                 :variant :ink
                 :disabled? true
                 :on-action on-action}]

        [button {:label (t :check-for-updates)
                 :action :check-for-updates
                 :variant :secondary
                 :disabled? busy?
                 :on-action on-action}])
      (when (= status :downloaded)
        [button {:label (t :discard-download)
                 :action :discard-update
                 :variant :secondary
                 :on-action on-action}])
      (when (and (= status :available) notes-url)
        [button {:label (t :update-notes)
                 :action :open-external-url
                 :payload {:url notes-url}
                 :variant :secondary
                 :on-action on-action}])]]))

(defn- chatgpt-welcome [t dismiss!]
  [ui/popup-frame
   [:div.runner-chatgpt__welcome
    [:h3.runner-field__label (t :chatgpt-welcome)]
    [:p.runner-field__help (t :chatgpt-welcome-detail)]
    [controls/button {:class "runner-button runner-button--ink" :auto-focus true
                      :data-action "chatgpt-dismiss" :on-click dismiss!}
     (t :chatgpt-dismiss)]]
   :overlay-attrs {:class "runner-chatgpt__overlay"}
   :panel-attrs {:aria-label (t :chatgpt-welcome)}
   :on-dismiss dismiss!])

(defn- chatgpt-section [session locale on-action]
  (r/with-let [state* (r/atom {})
               {:keys [attach! request!]} (session state*)]
    (let [t (i18n/translator locale)
          {:keys [accounts active pending enabled model-count error busy? welcome?]} @state*
          current (some #(when (= active (:id %)) %) accounts)
          issue (when error
                  (cond
                    (= "revocation-unconfirmed" (name error)) :chatgpt-revocation
                    (re-find #"limit|quota" (name error)) :chatgpt-limit
                    (re-find #"auth|expired|denied" (name error)) :chatgpt-auth-error
                    :else :chatgpt-error))
          limit? (= issue :chatgpt-limit)
          action (fn [op label id primary?]
                   [controls/button
                    (cond-> {:class (if primary? "runner-button runner-button--ink" "runner-button")
                             :data-action (str "chatgpt-" op)
                             :disabled (or busy? pending)
                             :aria-label (when id
                                           (str (t label) ": "
                                                (some #(when (= id (:id %)) (:label %)) accounts)))
                             :on-click #(request! (cond-> {:op op} id (assoc :id id)))}
                      (= op "authorize") (assoc :data-oai-siwc-button ""))
                    (t label)])]
      [:section.runner-settings__updates.runner-chatgpt
       {:ref attach! :aria-label (t :chatgpt-plan) :data-component "runner-chatgpt"}
       [:h3.runner-field__label (t :chatgpt-plan)]
       [:p.runner-field__help (t :chatgpt-local)]
       [:div.runner-identity__copy {:role "status"}
        (cond
          pending [:strong (t :chatgpt-pending)]
          (and busy? (nil? accounts)) (t :chatgpt-loading)
          current [:strong (t (if enabled :chatgpt-enabled :chatgpt-disabled)) " · " (:label current)])
        (when (and (:connected current) (number? model-count))
          [:span (t :chatgpt-models model-count)])]
       (when issue
         [:div.runner-settings__feedback {:role "alert"} [icon :warning] [:span (t issue)]])
       [:p.runner-field__help (t :chatgpt-scope)]
       [:div.runner-settings__actions
        (cond
          enabled (action "disable" :chatgpt-disable nil false)
          (:connected current) (action "enable" :chatgpt-enable active (not limit?))
          (and (some? accounts) (empty? accounts)) (action "authorize" :chatgpt-continue nil (not limit?)))
        [controls/button {:class (if limit? "runner-button runner-button--ink" "runner-button")
                          :data-action "chatgpt-usage"
                          :on-click #(action! on-action :open-external-url {:url "https://chatgpt.com/settings/usage"})}
         (t :chatgpt-usage) [icon :external]]
        (when issue (action "status" :chatgpt-retry nil false))]
       (when (seq accounts)
         [:ul.runner-identity-list
          (for [{:keys [id label connected]} accounts]
            ^{:key id}
            [:li.runner-identity {:aria-current (when (= id active) "true")}
             [:div.runner-identity__copy
              [:strong label]
              [:span (when (= id active) (str (t :chatgpt-current) " · "))
               (t (if connected :chatgpt-connected :chatgpt-expired))]]
             [:div.runner-settings__actions
              (when (and connected (not= id active) (not enabled))
                (action "select" :chatgpt-select id false))
              (when (and connected (= id active)) (action "refresh" :chatgpt-refresh id false))
              (when (and (not enabled) (or (not connected) (and (= id active) issue (not limit?))))
                (action "authorize" :chatgpt-continue id false))
              (action "sign-out" :chatgpt-disconnect id false)]])])
       (when enabled [:p.runner-field__help (t :chatgpt-switch)])
       (when (and (not enabled) (seq accounts))
         [:div.runner-settings__actions
          [:span.runner-field__help (t :chatgpt-add)]
          (action "authorize" :chatgpt-continue nil false)])
       [:p.runner-field__help (t :chatgpt-manage)]
       (when welcome? [chatgpt-welcome t #(swap! state* dissoc :welcome?)])])))

(defn render-settings
  [{:keys [settings servers identities account authorization sign-in authorization-copy-status
           chatgpt-available? chatgpt-session
           version update on-action locale local? local-available? connection desktop-updates? auto-updates?]}]
  (let [t (i18n/translator locale)
        {:keys [server-url diagnostic-logging status message]} settings
        saved-servers (distinct (concat (when local-available? ["local"]) servers (map :server identities)
                                        (when (seq server-url) [server-url])))
        server-identities (filter #(= server-url (:server %)) identities)
        selected-identity (first (filter #(and (:selected? %)
                                               (= server-url (:server %)))
                                         identities))
        saving? (= status :saving)
        busy? (or saving? (= :starting (:status sign-in))
                  (contains? #{:confirming-sign-out :signing-out} (:status account)))]
    [:section.runner-settings
     {:data-component "runner-settings"
      :data-state (name status)}
     [:header.runner-settings__heading
      [:h2 (t (cond local? :local selected-identity :server :else :sign-in-title))]
      [:p (t (cond local? :local-help selected-identity :server-help :else :sign-in-help))]]
     [:label.runner-field
      [:span.runner-field__label (t :language)]
      [:select.runner-field__input
       {:value (name (or locale :zh)) :data-action "set-locale"
        :on-change #(action! on-action :set-locale {:locale (.. % -target -value)})}
       (for [{:keys [value label html-lang]} i18n/locale-options]
         ^{:key value} [:option {:value value :lang html-lang} label])]]
     (if local?
       [controls/button {:class "runner-button runner-button--primary"
                         :disabled (or busy? (not= :connected connection))
                         :on-click #(action! on-action :sign-in nil)}
        (t (if (= :connected connection) :open-workspace :opening-workspace))]
       [authorization-view
      (assoc (cond-> authorization
               (seq (:user-code sign-in))
               (merge (select-keys sign-in [:user-code :verification-uri :expires-in])
                      {:status :waiting}))
             :copy-status authorization-copy-status
             :sign-in sign-in
             :primary-action :sign-in
             :locale locale
             :disabled? (or busy? (not (seq server-url)))
             :primary-label (t (cond
                                 (= :starting (:status sign-in)) :opening-workspace
                                 (or (:error? sign-in) (= :error (:status sign-in))) :retry-sign-in
                                 (= :waiting (:status sign-in)) :reopen-sign-in
                                 selected-identity :open-workspace
                                 :else :sign-in))
             :on-action on-action)])
     (when (and local? (true? chatgpt-available?) chatgpt-session)
       [chatgpt-section chatgpt-session locale on-action])
     [:section.runner-settings__form {:aria-label (t :servers-and-accounts)}
      [:label.runner-field
       [:span.runner-field__label (t (if local-available? :workspace :saved-server))]
       [controls/native-select
        {:class "runner-field__input" :value (or server-url "")
         :disabled busy?
         :data-action "select-server"
         :on-select #(action! on-action :save-server-url {:server-url %})
         :items (concat (when-not (seq server-url) [{:value "" :disabled? true :label (t :choose-server)}])
                        (for [server saved-servers]
                          {:value server :label (if (= server "local") (t :local) server)}))}]]
      (when-not local?
       [:<>
      [:div.runner-field
       [:h3.runner-field__label (t :saved-accounts)]
       (if (seq server-identities)
         [:ul.runner-identity-list
          (for [{:keys [server user-id selected?] :as identity} server-identities]
            ^{:key [server user-id]}
            [:li.runner-identity {:data-selected (str (boolean selected?))}
             [:span.runner-identity__copy
              [:strong (identity-label identity)]
              [:span.runner-field__help server]]
             [:button.runner-button.runner-button--secondary
              {:type "button"
               :aria-pressed (boolean selected?)
               :disabled (or busy? selected?)
               :data-action "select-identity"
               :on-click #(action! on-action :select-identity {:server server :user-id user-id})}
              (t (if selected? :selected :select-account))]])]
         [:p.runner-field__help (t :no-accounts)])]
      [:div.runner-settings__actions
       [button {:label (t :add-account)
                :action :add-account
                :payload {:server server-url}
                :disabled? (or busy? (not (seq server-url)))
                :on-action on-action}]]
      [:p.runner-field__help (t :accounts-help)]])]
     (when (or selected-identity (= :confirming-sign-out (:status account)))
       [:section.runner-field {:aria-label (t :sign-out)}
        [:p.runner-field__help
         (t :sign-out-help (or (some-> selected-identity identity-label)
                              (:identity-value account) (t :current-account)))]
        (if (= :confirming-sign-out (:status account))
          [:div.runner-settings__actions
           [button {:label (t :cancel) :action :cancel-account-sign-out :on-action on-action}]
           [button {:label (t :confirm-sign-out) :action :confirm-account-sign-out :on-action on-action}]]
          [button {:label (t (if (= :signing-out (:status account)) :signing-out :sign-out))
                   :action :request-account-sign-out :disabled? busy? :on-action on-action}])])
     (when (= :error (:status account))
       [:p.runner-field__help {:role "alert"} (if (= :en locale) (:message account) (t :sign-out-failed))])
     ^{:key (str "server-form:" server-url)}
     [:form.runner-settings__form
      {:on-submit (fn [event]
                    (.preventDefault event)
                    (when-not busy?
                      (action! on-action :save-server-url
                               {:server-url (.get (js/FormData. (.-currentTarget event)) "server-url")})))}
      [:label.runner-field
       [:span.runner-field__label (t :new-server-url)]
       [controls/input
        {:class "runner-field__input" :type "url" :required true
         :name "server-url"
         :default-value (if local? "" (or server-url ""))
         :placeholder "https://agent.example.com"
         :autocomplete "url"
         :autocapitalize "none"
         :spellcheck false
         :aria-invalid (= status :error)
         :aria-describedby (str "runner-server-help"
                                (when (contains? #{:error :saved} status)
                                  " runner-server-feedback"))
         :disabled busy?}]
       [:span#runner-server-help.runner-field__help
        (t :server-url-help)]]
      (when (= status :error)
        [:div#runner-server-feedback.runner-settings__feedback
         {:role "alert"}
         [icon :warning]
         [:span (if (= :en locale) message (t :settings-failed))]])
      (when (= status :saved)
        [:div#runner-server-feedback.runner-settings__feedback.runner-settings__feedback--saved
         {:role "status"}
         [icon :check]
         [:span (t :server-saved)]])
      [:div.runner-settings__actions
       [:button.runner-button.runner-button--ink
        {:type "submit" :data-action "save-server-url" :disabled busy?}
        [:span (t (if saving? :switching-server :save-server))]]
       [button {:label (t :back)
                :action :show-overview
                :variant :secondary
                :disabled? saving?
                :on-action on-action}]
       [button {:label (t :open-logs)
                :action :open-logs
                :variant :secondary
                :disabled? saving?
                :on-action on-action}]]]
     [:fieldset.runner-settings__diagnostics
      {:data-component "runner-diagnostic-logging"
       :data-state (name diagnostic-logging)
       :disabled busy?}
      [:legend (t :diagnostic-logging)]
      [:p.runner-settings__diagnostics-intro
       (t :diagnostic-intro)]
      [:div.runner-settings__diagnostic-options
       (for [[mode detail] [[:standard :standard-detail] [:detailed :detailed-detail]]]
         ^{:key mode}
         [:label.runner-diagnostic-option
          {:data-selected (str (= mode diagnostic-logging))}
          [:input
           {:type "radio"
            :name "diagnostic-logging"
            :value (name mode)
            :checked (= mode diagnostic-logging)
            :data-action "set-diagnostic-logging"
            :on-change #(when (.. % -target -checked)
                          (action! on-action :set-diagnostic-logging {:mode mode}))}]
          [:span.runner-diagnostic-option__copy
           [:strong (t mode)]
           [:span (t detail)]]])]
      [:p.runner-settings__diagnostics-privacy
       [icon :info]
       [:span (t :diagnostic-privacy)]]]
     (when (or desktop-updates? (and (not local-available?) (seq server-url)))
       [update-section {:version version :update update :on-action on-action :locale locale
                        :desktop-updates? desktop-updates? :auto-updates? auto-updates?}])
     [:aside.runner-settings__note
      [icon :info]
      [:div
       [:strong (t :keep-folders)]
       [:p (t :keep-folders-detail)]]]]))

(def settings-id ::settings)
(rf/reg-view* settings-id {:doc "Runner Server connection settings."} render-settings)
(def settings-view (rf/view settings-id))

(defn- platform-label
  [platform]
  (case platform
    :windows "Windows"
    :linux "Linux"
    "macOS"))

(defn- sidebar
  [{:keys [device-name platform version page on-action locale]}]
  (let [t (i18n/translator locale)]
   [:aside.runner-sidebar
   [:div.runner-wordmark
    [:span.runner-wordmark__symbol "M"]
    [:div
     [:strong "My Agent"]
     [:span "Runner"]]]
   [:nav.runner-nav {:aria-label (t :sections)}
    [:button.runner-nav__item
     {:type "button"
      :aria-current (when (= page :overview) "page")
      :data-action "show-overview"
      :on-click #(action! on-action :show-overview nil)}
     [:span.runner-nav__index "01"]
     [:span (t :overview)]]
    [:button.runner-nav__item
     {:type "button"
      :aria-current (when (= page :settings) "page")
      :data-action "show-settings"
      :on-click #(action! on-action :show-settings nil)}
     [:span.runner-nav__index "02"]
     [:span (t :settings)]]]
   [:div.runner-sidebar__device
    [:span.runner-sidebar__rule]
    [:strong device-name]
    [:span (platform-label platform)]
    [:code (str "v" version)]]]))

(defn- app-header
  [{:keys [device-name platform page on-action locale]}]
  (let [t (i18n/translator locale)]
   [:header.runner-app-header
   [:div
    [:span.runner-app-header__platform (platform-label platform)]
    [:h1 (if (= page :settings) (t :settings) device-name)]]
   (when-not (= page :settings)
     [:button.runner-icon-button
      {:type "button"
       :data-action "open-settings"
       :aria-label (t :open-settings)
       :on-click #(action! on-action :show-settings nil)}
      [icon :settings]])]))

(defn- system-note [locale]
  (let [t (i18n/translator locale)]
   [:div.runner-system-note
   [icon :info]
   [:p
    [:strong (t :trusted)]
    (t :trusted-detail)]]))

(defn render-shell
  [{:keys [authorization notice startup-error on-action page locale] :as model}]
  [:div.runner-ui
   {:data-component "runner-shell"
    :data-connection (name (:connection model))}
   [sidebar model]
   [:main.runner-main
    [app-header model]
    [:div.runner-main__scroll
     (cond
       startup-error
       [startup-error-view (assoc startup-error :locale locale
                                    :copy-status (:startup-diagnostic-copy-status model)
                                    :on-action on-action)]

       (or (= page :settings) (and (:local? model) (not= :ready (:status authorization))))
       [settings-view model]

       (or (= :authorization-required (:connection model))
           (not= :ready (:status authorization)))
       [authorization-view (assoc authorization :locale locale
                                    :copy-status (:authorization-copy-status model)
                                    :sign-in (:sign-in model)
                                    :on-action on-action)]

       :else
       [:<>
        (when notice [notice-view (assoc notice
                                          :update (:update model)
                                          :locale locale
                                          :on-action on-action)])
        [status-view model]
        [directories-view model]
        [system-note locale]])]]])

(def shell-id ::shell)
(rf/reg-view* shell-id {:doc "My Agent Runner desktop shell."} render-shell)
(def shell-view (rf/view shell-id))
