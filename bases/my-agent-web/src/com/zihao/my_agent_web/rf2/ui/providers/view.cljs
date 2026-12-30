(ns com.zihao.my-agent-web.rf2.ui.providers.view
  (:require
   [clojure.string :as str]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.sub :as chatgpt-account-sub]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.view :as chatgpt-account]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.providers.custom-view :as custom-view]
   [com.zihao.my-agent-web.rf2.ui.providers.custom-model :as custom-model]
   [com.zihao.my-agent-web.rf2.ui.providers.event :as event]
   [com.zihao.my-agent-web.rf2.ui.providers.go-view :as go-view]
   [com.zihao.my-agent-web.rf2.ui.providers.model :as model]
   [com.zihao.my-agent-web.rf2.ui.providers.native-form :as native-form]
   [com.zihao.my-agent-web.rf2.ui.providers.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [reagent.core :as r]
   [re-frame.views]))

(defn- masked-key
  [suffix]
  (str "•••• •••• •••• " (or suffix "••••")))

(defn- provider-state-label
  [t {:keys [kind state key-suffix] :as item}]
  (case kind
    (:account :subscription)
    (case state
      :signed_in (t :common/connected)
      :signed_out (t :providers/not-connected)
      :device_authorization_pending (t :providers/finish-sign-in)
      :reauth_required (t :providers/sign-in-again)
      :error (t :common/unavailable)
      (t :common/checking))

    :custom
    (t :providers/model-count (:model-count item))

    :api-key
    (if (= :configured state)
      (str "•••• " (or key-suffix "••••"))
      (t :providers/not-configured))

    (t :common/unavailable)))

(defn- provider-form
  [t {:keys [provider configured key-suffix]}
   {:keys [editing? pending? error]}
   {:keys [on-edit-provider-key on-save-provider-key on-remove-provider-key
           on-cancel-provider-key]}]
  [:section (sx/merge-attrs
             {:data-provider provider
              :data-state (cond editing? "editing"
                                configured "configured"
                                :else "unconfigured")}
             :providerSection
             :providerSectionFocused)
   [:div (sx/attrs :providerSummary)
    [:div
     [:h2 (sx/attrs :providerName) (model/provider-label provider)]
     (if configured
       [:p (sx/attrs :providerCredential)
        [:span (sx/attrs :providerCredentialLabel) (t :providers/api-key)]
        [:code {:aria-label (if key-suffix
                              (t :providers/api-key-ending key-suffix)
                              (t :providers/api-key-configured))}
         (masked-key key-suffix)]]
       [:p (sx/attrs :providerEmpty) (t :providers/no-api-key)])]
    (when (and configured (not editing?))
      [:div (sx/attrs :providerActions)
       [ds/button {:label (t :providers/replace-key)
                   :data-action "replace-provider-key"
                   :disabled? pending?
                   :on-click #(on-edit-provider-key provider)}]
       [ds/button {:label (t :providers/remove-key)
                   :variant :danger
                   :data-action "remove-provider-key"
                   :disabled? pending?
                   :on-click #(on-remove-provider-key provider)}]])]
   (when editing?
     [:form (sx/merge-attrs
             {:on-submit (fn [submit-event]
                           (.preventDefault submit-event)
                           (on-save-provider-key
                            provider
                            (:api-key (native-form/values submit-event))))}
             :providerEditor)
      [:label (sx/merge-attrs {:for (str "provider-key-" provider)} :label)
       [:span (if configured
                (t :providers/replacement-key)
                (t :providers/api-key))]
       [:input (sx/merge-attrs
                {:id (str "provider-key-" provider)
                 :name "api-key"
                 :type "password"
                 :auto-complete "new-password"
                 :default-value ""
                 :required true
                 :disabled pending?}
                :field)]]
      [:div (sx/attrs :providerActions)
       [ds/button {:label (t :providers/save-key)
                   :variant :primary
                   :type "submit"
                   :data-action "save-provider-key"
                   :loading? pending?
                   :disabled? pending?}]
       (when configured
         [ds/button {:label (t :common/cancel)
                     :data-action "cancel-provider-key"
                     :disabled? pending?
                     :on-click #(on-cancel-provider-key provider)}])]])
   (when error
     [:p (sx/merge-attrs {:role "alert"} :providerError)
      (t :providers/save-failed)])])

(defn- provider-row
  [t item selected? select-provider!]
  [:button
   (sx/merge-attrs
    {:type "button"
     :data-provider (:id item)
     :data-selected selected?
     :aria-pressed selected?
     :on-click #(select-provider! (:id item))}
    :providerNavRow
    (when selected? :providerNavRowSelected))
   [:span (sx/attrs :providerNavMark)
    (icons/icon (if (#{:account :subscription} (:kind item)) :user :sliders-horizontal)
                {:size 15})]
   [:span (sx/attrs :providerNavCopy)
    [:strong (:label item)]
    [:span (provider-state-label t item)]]
   (icons/icon :chevron-right {:size 15})])

(defn- subscription-detail [t {:keys [id label email connected models]} busy? send!]
  (r/with-let [editing (r/atom nil)]
    [:section (sx/merge-attrs {:data-provider "chatgpt-plan"} :customProviderDetail)
     [:div (sx/attrs :providerSummary)
      [:div [:h2 (sx/attrs :providerName) (str "ChatGPT · " label)]
       [:p (sx/attrs :providerCredential) [:span email] [:span (t (if connected :common/connected :providers/not-connected))]]]
      [ds/button {:label (t :providers/rename) :disabled? busy? :on-click #(reset! editing :name)}]]
     (when (= :name @editing)
       [:form {:on-submit (fn [e]
                            (.preventDefault e)
                            (send! {:op "rename" :id id :label (:label (native-form/values e))})
                            (reset! editing nil))}
        [:input (sx/merge-attrs {:name "label" :required true :max-length 64 :aria-label (t :providers/rename)
                                 :default-value label} :field)]
        [:div (sx/attrs :providerActions)
         [ds/button {:type "submit" :label (t :common/save) :disabled? busy?}]
         [ds/button {:label (t :common/cancel) :type "button" :on-click #(reset! editing nil)}]]])
     (when connected
       [:section (sx/attrs :customProviderModels)
        [:div (sx/attrs :customProviderSectionHeading)
         [:h3 (sx/attrs :customProviderSubtitle) (t :providers/model-count (count models))]
         [ds/button {:label (t :providers/refresh-models) :disabled? busy? :on-click #(send! {:op "refresh" :id id})}]]
        [:ul (sx/attrs :customProviderModelList)
         (for [m models]
           ^{:key (:id m)} [:li (sx/attrs :customProviderModelRow)
                            [:div (sx/attrs :customProviderModelIdentity) [:strong (:name m)] [:code (:remote-model m)]]])]])
     (when (= :disconnect @editing) [:p (sx/attrs :fieldHint) (t :providers/disconnect-warning)])
     [:div (sx/attrs :providerActions)
      (if connected
        [:<>
         [:a {:href "https://chatgpt.com/settings/usage" :target "_blank" :rel "noopener noreferrer"} (t :providers/usage)]
         (when (= :disconnect @editing)
           [ds/button {:label (t :common/cancel) :on-click #(reset! editing nil)}])
         [ds/button {:variant :danger :disabled? busy?
                     :label (t (if (= :disconnect @editing) :providers/confirm-disconnect :providers/disconnect))
                     :on-click #(if (= :disconnect @editing)
                                  (do (reset! editing nil) (send! {:op "sign-out" :id id}))
                                  (reset! editing :disconnect))}]]
        [ds/button {:disabled? busy? :label (t :providers/sign-in-again) :on-click #(send! {:op "authorize" :id id})}])]]))

(defn- add-service [t add-custom! send! busy?]
  (r/with-let [open? (r/atom false)]
    (if-not @open?
      [ds/button {:label (t :providers/add-service) :data-action "providers/add" :on-click #(reset! open? true)}]
      [:div (sx/attrs :customProviderField)
       [:p (sx/attrs :fieldHint) (t :providers/plan-intro)]
       [ds/button {:variant :primary :label "Continue with ChatGPT" :data-oai-siwc-button ""
                   :disabled? busy? :on-click #(do (reset! open? false) (send! {:op "authorize"}))}]
       [ds/button {:label (t :providers/add-custom) :data-action "custom-provider/add"
                   :on-click #(do (reset! open? false) (add-custom!))}]
       [ds/button {:label (t :common/cancel) :on-click #(reset! open? false)}]])))

(defn- content
  [t {:keys [chatgpt model-status selected-provider select-provider!
             add-custom-provider! provider-editor model-editor
             delete-pending? detail-error
             confirm-provider confirm-model preview? locale
             on-edit-provider on-save-provider on-cancel-provider
             on-edit-model on-save-model on-cancel-model
             on-change-draft
             on-delete-provider on-delete-model
             on-edit-provider-key on-save-provider-key on-remove-provider-key
             on-cancel-provider-key] :as props} settings?]
  (let [items (model/provider-items chatgpt model-status)
        {:keys [pending error] :as plan} (:chatgpt model-status)
        send! (:subscription! props)
        busy? (boolean (or pending (:subscription-ticket props)))
        selected (some #(when (= selected-provider (:id %)) %) items)]
    [:div (sx/merge-attrs {} :providersWorkspace
                          (when settings? :providersWorkspaceSettings))
     [:nav (sx/merge-attrs {:aria-label (t :providers/aria-label)} :providersList)
      [:div (sx/attrs :customProviderNavAction)
       (if plan
         [add-service t add-custom-provider! send! busy?]
         [ds/button {:label (t :providers/add-custom)
                     :data-action "custom-provider/add"
                     :on-click add-custom-provider!}])]
      (when busy?
        [:div (sx/merge-attrs {:role "status"} :providersListMessage)
         (if (#{"authorize" "status"} (:subscription-op props))
           [:<> [:p (t :providers/browser-pending)]
            [ds/button {:label (t :common/cancel) :disabled? (not pending) :on-click #(send! {:op "cancel"})}]]
           (t :common/loading))])
      (when (and error (not busy?))
        [:p (sx/merge-attrs {:role "alert"} :providersListMessage :providerError)
         (t (case (name error)
              "revocation-unconfirmed" :providers/revoke-failed
              "scope-required" :providers/scope-required
              "invalid-label" :providers/invalid-label
              "no-models" :providers/empty-catalog
              :providers/plan-error))])
      (for [item items]
        ^{:key (:id item)}
        [provider-row t item (= (:id item) selected-provider) select-provider!])
      (cond
        (:error model-status)
        [:p (sx/merge-attrs {:role "alert"} :providersListMessage)
         (t :providers/load-failed)]

        (or (= :loading (:status props)) (nil? model-status))
        [:p (sx/merge-attrs {:role "status"} :providersListMessage)
         (t :providers/loading)])]
     [:section (sx/merge-attrs (when preview? {:inert true}) :providersDetail)
      (cond
        (nil? selected)
        [:div (sx/attrs :providersEmpty)
         (icons/icon :sliders-horizontal {:size 22})
         [:strong (t :providers/choose)]
         [:p (t :providers/choose-description)]]

        (= :subscription (:kind selected))
        ^{:key (:id selected)} [subscription-detail t (:account selected) busy? send!]

        (= :account (:kind selected))
        [chatgpt-account/provider-settings (assoc chatgpt :locale (or locale :zh))]

        (and (= :custom (:kind selected))
             (not-any? #(= (:protocol selected) (:value %)) custom-model/protocols))
        [:div (sx/attrs :providersEmpty)
         [:p {:role "alert"} (t :common/unavailable)]
         [:code (:protocol selected)]]

        (= :custom (:kind selected))
        ^{:key (:id selected)}
        [custom-view/render
         t
         {:provider selected
          :provider-editor provider-editor
          :model-editor model-editor
          :delete-pending? delete-pending?
          :detail-error detail-error
          :confirm-provider confirm-provider
          :confirm-model confirm-model
          :preview? preview?
          :missionary? (:missionary? model-status)
          :on-edit-provider #(on-edit-provider selected)
          :on-save-provider on-save-provider
          :on-cancel-provider on-cancel-provider
          :on-add-model #(on-edit-model selected nil)
          :on-edit-model #(on-edit-model selected %)
          :on-change-draft on-change-draft
          :on-save-model on-save-model
          :on-cancel-model on-cancel-model
          :on-delete-provider #(on-delete-provider (:id selected))
          :on-delete-model #(on-delete-model (:id selected) (:id %))}]

        :else
        (let [key-editor (model/key-editor props selected)
              key-form ^{:key (:id selected)}
                       [provider-form t selected key-editor
                        {:on-edit-provider-key on-edit-provider-key
                         :on-save-provider-key on-save-provider-key
                         :on-remove-provider-key on-remove-provider-key
                         :on-cancel-provider-key on-cancel-provider-key}]]
          (if (:go-models? selected)
            ^{:key (:id selected)} [go-view/render t selected key-form (:pending? key-editor) props]
            key-form)))]]))

(defn settings-content
  [{:keys [locale] :as props}]
  (let [t (i18n/translator (or locale :zh))]
    [:section {:data-settings-section "providers"
               :data-selected-provider (:selected-provider props)}
     [:header (sx/attrs :settingsSectionHeader)
      [:h1 (sx/attrs :settingsTitle) (t :providers/title)]
      [:p (sx/attrs :settingsIntro) (t :providers/intro)]]
     [content t props true]]))

(defn render
  [{:keys [locale] :as props}]
  (let [t (i18n/translator (or locale :zh))
        selected-provider (:selected-provider props)]
    [:div (sx/merge-attrs
           {:class "my-agent-web-scope"
            :data-app "my-agent-web-rf2"
            :data-page "providers"
            :data-selected-provider selected-provider}
           :accountPage)
     [:header (sx/attrs :accountMasthead)
      [:a (sx/merge-attrs (merge (route-event/link-attrs "/")
                                 {:data-action model/back-to-threads-action})
                          :accountBrand)
       [:strong "My Agent"]
       [:span (str "/ " (t :providers/nav))]]
      [:span (sx/attrs :accountStatusMark) (t :providers/status)]
      [:a (sx/merge-attrs (merge (route-event/link-attrs "/")
                                 {:data-action model/back-to-threads-action})
                          :accountBackLink)
       (icons/icon :arrow-left {:size 14})
       (t :nav/threads)]]
     [:main (sx/attrs :accountCanvas)
      [:article (sx/merge-attrs {:data-region "providers-ledger"} :accountLedger)
       [:header (sx/attrs :accountHeading)
        [:h1 (sx/attrs :accountTitle) (t :providers/title)]
        [:p (sx/attrs :accountIntro)
         (t :providers/intro)]]
       [content t props false]]]]))

(defn- no-op
  [& _]
  nil)

(defn- preview-props
  [{:keys [chatgpt model-status selected-provider start-editing? start-model-editor?
           model-draft]
    :as props}]
  (let [selected-provider (or selected-provider "chatgpt")
        selected (some #(when (= selected-provider (:id %)) %)
                       (model/provider-items chatgpt model-status))]
    (merge props
           {:selected-provider selected-provider
            :select-provider! no-op
            :add-custom-provider! no-op
            :key-editors {}
            :provider-editor (when (and start-editing? (= :custom (:kind selected)))
                               {:provider-id (:id selected)
                                :draft (custom-model/provider-draft selected)})
            :model-editor (when start-model-editor?
                            (cond
                              (:go-models? selected) {:go? true :provider-id (:catalog-id selected)}
                              (= :custom (:kind selected))
                              {:provider-id (:id selected)
                               :draft (or model-draft (custom-model/model-draft (:id selected) nil))}))
            :on-change-draft no-op
            :missionary? true
            :on-edit-provider no-op
            :on-save-provider no-op
            :on-cancel-provider no-op
            :on-edit-model no-op
            :on-save-model no-op
            :on-cancel-model no-op
            :on-delete-provider no-op
            :on-delete-model no-op
            :on-edit-provider-key no-op
            :on-save-provider-key no-op
            :on-remove-provider-key no-op
            :on-cancel-provider-key no-op})))

(defn interactive-page
  [props]
  [render (preview-props props)])

(defn interactive-settings
  [props]
  [settings-content (preview-props props)])

(defn- runtime-props
  []
  (let [{:keys [dispatch]} (rf/capture-frame)]
    (merge @(rf/subscribe [sub/render-model-id])
         {:chatgpt @(rf/subscribe [chatgpt-account-sub/render-model-id])
          :subscription! #(dispatch [::event/subscription %])
          :locale @(rf/subscribe (i18n/locale-query))
          :select-provider! #(dispatch [event/select-provider-id %])
          :add-custom-provider! #(dispatch [event/add-provider-id])
          :on-edit-provider #(dispatch [event/edit-provider-id %])
          :on-save-provider (fn [draft api-key]
                              (event/cache-provider-secret! api-key)
                              (dispatch [event/save-provider-id draft]))
          :on-cancel-provider #(dispatch [event/cancel-provider-id])
          :on-edit-model #(dispatch [event/edit-model-id %1 %2])
          :on-change-draft #(dispatch [event/assoc-model-draft-id %1 %2])
          :on-save-model #(dispatch [event/save-model-id %])
          :on-cancel-model #(dispatch [event/cancel-model-id])
          :on-delete-provider #(dispatch [event/delete-provider-id %])
          :on-delete-model #(dispatch [event/delete-model-id %1 %2])
          :on-edit-provider-key #(dispatch [event/edit-provider-key-id %])
          :on-save-provider-key
          (fn [provider-id api-key]
            (when-not (str/blank? api-key)
              (event/cache-builtin-secret! provider-id api-key)
              (dispatch [event/save-provider-key-id provider-id false])))
          :on-remove-provider-key
          #(dispatch [event/save-provider-key-id % true])
          :on-cancel-provider-key
          #(dispatch [event/cancel-provider-key-id %])})))

(def page-id ::page)

(rf/reg-view*
 page-id
 {:doc "Model provider account and custom endpoint configuration."}
 (fn []
   (render (runtime-props))))

(def panel (rf/view page-id))

(def settings-id ::settings)

(rf/reg-view*
 settings-id
 {:doc "Provider configuration content for the settings workspace."}
 (fn []
   (settings-content (runtime-props))))

(def settings-panel (rf/view settings-id))
