(ns com.zihao.my-agent-graphite-ui.admin.view
  (:require
   [clojure.string :as str]
   [com.zihao.my-agent-graphite-ui.controls :as ds]
   [com.zihao.my-agent-graphite-ui.shell-style :as sx]
   [com.zihao.re-frame-component.interface :as rf-component]
   [reagent.core :as r]))

(defn- provider-row
  [t user-id {:keys [row-id label configured] :as status} save-provider!]
  (r/with-let [pending?* (r/atom false)
               error?* (r/atom false)]
    (let [save! (fn [action form]
                  (reset! pending?* true)
                  (reset! error?* false)
                  (-> (save-provider! user-id status action form)
                      (.then #(when form (.reset form)))
                      (.catch #(reset! error?* true))
                      (.finally #(reset! pending?* false))))]
      [:div (sx/merge-attrs
             {:data-provider row-id
              :data-state (if configured "configured" "unconfigured")}
             :adminProviderRow)
       [:span (sx/attrs :adminProviderIdentity)
        [:strong label]
        [:span (t (if configured :admin/key-configured :admin/key-missing))]]
       [:form (sx/merge-attrs
               {:on-submit (fn [event]
                             (.preventDefault event)
                             (when-not @pending?*
                               (save! :save (.-currentTarget event))))}
               :adminProviderActions)
        [:input (sx/merge-attrs
                 {:type "password"
                  :name "api-key"
                  :required true
                  :disabled @pending?*
                  :aria-label (t :admin/key-for label)
                  :auto-complete "new-password"}
                 :field
                 :adminProviderInput)]
        [ds/button {:label (t :common/save)
                    :type "submit"
                    :variant :primary
                    :size :md
                    :data-action "admin/save-provider-key"
                    :loading? @pending?*}]
        (when configured
          [ds/button {:label (t :common/remove)
                      :variant :danger
                      :size :md
                      :data-action "admin/remove-provider-key"
                      :disabled? @pending?*
                      :on-click #(save! :remove (.-form (.-currentTarget %)))}])]
       (when @error?*
         [:span (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
          (t :common/save-failed)])])))

(defn- account-row
  [{:keys [t icon save-active! save-account-label! save-provider!]} account expanded?]
  (r/with-let [pending?* (r/atom false)
               error?* (r/atom false)
               label-draft* (r/atom (or (:admin-label account) ""))
               label-pending?* (r/atom false)
               label-error?* (r/atom false)]
    (let [set-active! (fn [active]
                        (reset! pending?* true)
                        (reset! error?* false)
                        (-> (save-active! (:user-id account) active)
                            (.catch #(reset! error?* true))
                            (.finally #(reset! pending?* false))))
          save-label! (fn []
                        (reset! label-pending?* true)
                        (reset! label-error?* false)
                        (-> (save-account-label! (:user-id account) @label-draft*)
                            (.then #(reset! label-draft* (or % "")))
                            (.catch #(reset! label-error?* true))
                            (.finally #(reset! label-pending?* false))))]
      [:li (sx/merge-attrs
            {:data-account-id (:user-id account)
             :data-state (name (:account-state account))}
            :adminAccountItem)
       [rf-component/disclosure
        {:default-open? (boolean expanded?)
         :attrs (sx/attrs :adminAccountDisclosure)
         :button-attrs (sx/attrs :adminAccountSummary)
         :trigger-children
         (list
           [:span (sx/attrs :adminAccountIcon)
            (icon :user {:size 16})]
           [:span (sx/attrs :adminAccountIdentity)
            [:strong (sx/attrs :adminAccountIdentityValue)
             (if (str/blank? (:admin-label account))
               (:identity-value account)
               (:admin-label account))]
            [:span
             (if (str/blank? (:admin-label account))
               (if (= "email" (:identity-type account))
                 (t :admin/email-account)
                 (t :admin/github-account))
               (:identity-value account))]]
           [:span (sx/merge-attrs
                   {:data-status (if (:active account) "active" "disabled")}
                   :adminStatusPill
                   (if (:active account) :adminStatusPillActive :adminStatusPillDisabled))
            (if (:active account) (t :admin/active) (t :admin/disabled))]
           (when (:admin account)
             [:span (sx/attrs :adminRolePill) (t :admin/role)])
           [:span (sx/attrs :adminDisclosureAction)
            (t :admin/manage-account)
            (rf-component/disclosure-chevron (sx/attrs :disclosureGlyph))])
         :panel-children
         (list
          [:div (sx/attrs :adminAccountBody)
          [:div (sx/attrs :adminLabelSection)
           [:div
            [:h3 (sx/attrs :adminSubheading) (t :admin/account-label)]
            [:p (sx/attrs :settingsSectionDescription)
             (t :admin/account-label-description)]]
           [:div (sx/attrs :adminLabelActions)
            [rf-component/ime-safe-input
             (sx/merge-attrs
              {:type "text"
               :value @label-draft*
               :max-length 80
               :disabled @label-pending?*
               :aria-label (t :admin/account-label-for (:identity-value account))
               :placeholder (t :admin/account-label-placeholder)
               :on-value #(reset! label-draft* %)}
              :field)]
            [ds/button {:label (t :common/save)
                        :variant :primary
                        :size :md
                        :data-action "admin/save-account-label"
                        :disabled? @label-pending?*
                        :loading? @label-pending?*
                        :on-click save-label!}]]]
          (when @label-error?*
            [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
             (t :admin/account-label-save-failed)])
          [:div (sx/merge-attrs {} :adminAccountControls :adminAccountControlsSeparated)
           [:div
            [:h3 (sx/attrs :adminSubheading) (t :admin/accounts)]
            [:p (sx/attrs :settingsSectionDescription)
             (t :admin/accounts-description)]]
           [:div (sx/attrs :adminAccountPrimaryActions)
            [:a (sx/merge-attrs
                 (:threads-link account)
                 :adminViewThreadsLink)
             (icon :eye {:size 15})
             (t :admin/view-threads)]
            [ds/button {:label (if (:active account) (t :admin/disable) (t :admin/enable))
                        :variant (when (:active account) :danger)
                        :size :md
                        :data-action "admin/toggle-account"
                        :disabled? @pending?*
                        :loading? @pending?*
                        :on-click #(set-active! (not (:active account)))}]]]
          (when @error?*
            [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
             (t :common/save-failed)])
          [:section (sx/attrs :settingsSection)
           [:h3 (sx/attrs :adminSubheading) (t :admin/provider-keys)]
           [:div (sx/attrs :adminProviderList)
            (for [status (:providers account)]
              ^{:key (:row-id status)}
              [provider-row t (:user-id account) status save-provider!])]]])}]])))

(defn render
  [{:keys [accounts state t icon create-account! filter-accounts reload! home-link index-link
           initial-search expanded-account-id] :as props}]
  (let [actions (select-keys props [:t :icon :save-active! :save-account-label! :save-provider!])]
    (r/with-let [identity-type* (r/atom "email")
                 identity-value* (r/atom "")
                 search* (r/atom (or initial-search ""))
                 pending?* (r/atom false)
                 error?* (r/atom false)]
      (let [filtered-accounts (filter-accounts accounts @search*)
            create! (fn []
                      (reset! pending?* true)
                      (reset! error?* false)
                      (-> (create-account! @identity-type* @identity-value*)
                          (.then #(reset! identity-value* ""))
                          (.catch #(reset! error?* true))
                          (.finally #(reset! pending?* false))))]
        [:div (sx/merge-attrs
               {:class "my-agent-web-scope" :data-page "admin" :data-state (name state)}
               :accountPage)
         [:header (sx/attrs :accountMasthead)
          [:a (sx/merge-attrs home-link :accountBrand)
           [:strong "My Agent"]
           [:span (str "/ " (t :admin/title))]]
          [:span (sx/attrs :accountStatusMark) (t :admin/role)]
          [:a (sx/merge-attrs home-link :accountBackLink)
           (icon :arrow-left {:size 14})
           (t :nav/threads)]]
         [:main (sx/merge-attrs {} :accountCanvas :adminCanvas)
          [:article (sx/merge-attrs {:data-region "admin-accounts"} :accountLedger :adminLedger)
           [:header (sx/merge-attrs {} :accountHeading :adminHeading)
            [:div (sx/attrs :adminHeadingRow)
             [:h1 (sx/merge-attrs {} :accountTitle :adminTitle) (t :admin/title)]
             [:a (sx/merge-attrs index-link :adminViewThreadsLink)
              (icon :eye {:size 15})
              (t :admin-threads/open)]]
            [:p (sx/attrs :accountIntro) (t :admin/intro)]]
           (case state
             :loading
             [:section (sx/attrs :settingsSection) [:p (t :common/loading)]]

             :forbidden
             [:section (sx/attrs :settingsSection)
              [:p {:role "alert"} (t :admin/forbidden)]]

             :error
             [:section (sx/attrs :settingsSection)
              [:p {:role "alert"} (t :admin/load-failed)]
              [ds/button {:label (t :common/try-again) :on-click reload!}]]

             [:<>
              [:section (sx/attrs :adminSection)
               [:div (sx/attrs :adminCreateLayout)
                [:div (sx/attrs :adminSectionLead)
                 [:h2 (sx/attrs :settingsSectionTitle) (t :admin/add-account)]
                 [:p (sx/attrs :settingsSectionDescription) (t :admin/add-account-description)]]
                [:div (sx/attrs :adminCreateForm)
                 [:select (sx/merge-attrs
                           {:value @identity-type*
                            :data-action "admin/select-identity-type"
                            :on-change #(reset! identity-type* (.. % -target -value))}
                           :field)
                  [:option {:value "email"} (t :admin/email-account)]
                  [:option {:value "github"} (t :admin/github-account)]]
                 [rf-component/ime-safe-input
                  (sx/merge-attrs
                   {:type (if (= "email" @identity-type*) "email" "text")
                    :value @identity-value*
                    :data-action "admin/set-identity-value"
                    :placeholder (if (= "email" @identity-type*)
                                   "person@example.com"
                                   "12345678")
                    :on-value #(reset! identity-value* %)}
                   :field)]
                [ds/button {:label (t :admin/add-account)
                            :variant :primary
                            :data-action "admin/create-account"
                            :loading? @pending?*
                            :disabled? (or @pending?* (str/blank? @identity-value*))
                            :on-click create!}]]]
               (when @error?*
                 [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
                  (t :admin/create-failed)])]
              [:section (sx/attrs :adminSection)
               [:div (sx/attrs :adminAccountsHeading)
                [:div (sx/attrs :adminSectionLead)
                 [:h2 (sx/attrs :settingsSectionTitle) (t :admin/accounts)]
                 [:p (sx/attrs :settingsSectionDescription) (t :admin/accounts-description)]]
                [:label (sx/attrs :adminSearch)
                 [:span (sx/attrs :adminSearchLabel) (t :admin/search-accounts)]
                 [:span (sx/attrs :adminSearchField)
                  [:span (sx/attrs :adminSearchIcon)
                   (icon :search {:size 15})]
                  [rf-component/ime-safe-input
                   (sx/merge-attrs
                    {:type "search"
                     :value @search*
                     :data-action "admin/search-accounts"
                     :placeholder (t :admin/search-placeholder)
                     :on-value #(reset! search* %)}
                    :field :adminSearchInput)]]]]
               [:div (sx/attrs :adminResultsMeta)
                (t :admin/account-count (count filtered-accounts))]
               (if (seq accounts)
                 (if (seq filtered-accounts)
                   [:ul (sx/attrs :adminAccountList)
                    (for [account filtered-accounts]
                      ^{:key (:user-id account)}
                      [account-row actions account
                       (= expanded-account-id (:user-id account))])]
                   [:p (sx/attrs :adminSearchEmpty) (t :admin/no-search-results)])
                 [:p (sx/attrs :settingsEmptyState) (t :admin/no-accounts)])]])]]]))))
