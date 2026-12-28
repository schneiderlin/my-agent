(ns com.zihao.my-agent-web.rf2.ui.chatgpt-account.view
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.event :as event]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.model :as model]
   [com.zihao.my-agent-web.rf2.ui.design-system :as design-system]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.ui.icons :as icons]))

(defn- state-name
  [state]
  (if (keyword? state) (name state) (str state)))

(defn- action-button
  [{:keys [label action on-click variant pending?]}]
  [design-system/button
   {:label label
    :variant (or variant :secondary)
    :disabled? (boolean pending?)
    :loading? (boolean pending?)
    :data-action action
    :on-click on-click}])

(defn- loading-state
  [{:keys [t]}]
  [:div (sx/merge-attrs {:role "status" :aria-live "polite"} :accountNotice)
   [:span (sx/attrs :accountPulse)]
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :account/checking-title)]
    [:p (t :account/checking-description)]]])

(rf/reg-view error-state
  "ChatGPT account load-error state with retry."
  [{:keys [error t]}]
  [:div (sx/merge-attrs {:role "alert"} :accountNotice :accountNoticeError)
   (icons/icon :alert-triangle {:size 20})
   [:div (sx/attrs :accountNoticeText)
    [:strong (t :account/load-failed)]
    [:p (or (:message error) (t :account/retry-status))]
    [action-button {:label (t :common/try-again)
                    :action model/retry-action
                    :on-click #(dispatch [event/retry-status-id])
                    :variant :primary}] ]])

(rf/reg-view signed-out-state
  "ChatGPT account signed-out state with device-login start."
  [{:keys [command-pending t]}]
  [:div (sx/attrs :accountStateSection)
   [:div (sx/attrs :accountStateLead)
    (icons/icon :lock {:size 22})
    [:div
     [:h3 (sx/attrs :accountStateTitle) (t :account/connect-title)]
     [:p (sx/attrs :accountStateCopy) (t :account/connect-description)]]]
   [action-button {:label (t :account/start-device-login)
                   :action model/start-login-action
                   :on-click #(dispatch [event/start-device-login-id])
                   :variant :primary
                   :pending? (= "codex-auth/start-device-login" command-pending)}]])

(defn- expiration-text
  [{:keys [expires-at expires-in-seconds t]}]
  (cond
    expires-at (t :account/code-expires-at expires-at)
    expires-in-seconds (t :account/code-expires-in expires-in-seconds)
    :else (t :account/code-expires)))

(rf/reg-view pending-state
  "ChatGPT device-authorization pending state."
  [{:keys [verification-uri user-code command-pending t] :as render-model}]
  [:div (sx/attrs :accountStateSection)
   [:div (sx/attrs :accountStateLead)
    (icons/icon :clock {:size 22})
    [:div
     [:h3 (sx/attrs :accountStateTitle) (t :account/finish-title)]
     [:p (sx/attrs :accountStateCopy) (t :account/finish-description)]]]
   [:div (sx/attrs :accountCodeBlock)
    [:span (sx/attrs :accountFieldLabel) (t :account/device-code)]
    [:div (sx/attrs :accountCodeRow)
     [:code (sx/merge-attrs {:data-field "user-code"} :accountCode)
      (or user-code "—")]
     [:button
      (sx/merge-attrs
       {:type "button"
        :disabled (nil? user-code)
        :aria-label (t :account/copy-device-code)
        :data-action model/copy-code-action
        :on-click #(dispatch [event/copy-user-code-id user-code])}
       :accountIconButton)
      (icons/icon :copy {:size 15})]]
    [:p (sx/merge-attrs {:data-field "expiration"} :accountExpiration)
     (expiration-text render-model)]]
   [:div (sx/attrs :accountActions)
    (when verification-uri
      [:a
       (sx/merge-attrs
        {:href verification-uri
         :target "_blank"
         :rel "noopener noreferrer"
         :data-field "verification-uri"
         :data-action model/open-verification-action}
        :accountPrimaryLink)
       (t :account/open-verification)
       (icons/icon :arrow-right {:size 14})])
    [action-button {:label (t :account/cancel-authorization)
                    :action model/cancel-login-action
                    :on-click #(dispatch [event/cancel-device-login-id])
                    :pending? (= "codex-auth/cancel-device-login" command-pending)}]]])

(rf/reg-view signed-in-state
  "ChatGPT account signed-in state with re-login and logout."
  [{:keys [account-fields command-pending t]}]
  [:div (sx/attrs :accountStateSection)
   [:div (sx/attrs :accountStateLead)
    (icons/icon :check-circle {:size 22})
    [:div
     [:h3 (sx/attrs :accountStateTitle) (t :account/connected-title)]
     [:p (sx/attrs :accountStateCopy) (t :account/connected-description)]]]
   (when (seq account-fields)
     [:dl (sx/attrs :accountMetadata)
      (for [{:keys [id label value]} account-fields]
        ^{:key id}
        [:div (sx/merge-attrs {:data-field (name id)} :accountMetadataRow)
         [:dt (sx/attrs :accountMetadataLabel) label]
         [:dd (sx/attrs :accountMetadataValue) value]])])
   [:div (sx/attrs :accountActions)
    [action-button {:label (t :account/sign-in-again)
                    :action model/relogin-action
                    :on-click #(dispatch [event/start-device-login-id])
                    :pending? (= "codex-auth/start-device-login" command-pending)}]
    [action-button {:label (t :account/sign-out)
                    :action model/logout-action
                    :on-click #(dispatch [event/logout-id])
                    :pending? (= "codex-auth/logout" command-pending)}]]])

(rf/reg-view reauth-state
  "ChatGPT account reauthorization-required state."
  [{:keys [reason command-pending t]}]
  [:div (sx/attrs :accountStateSection)
   [:div (sx/attrs :accountStateLead)
    (icons/icon :alert-triangle {:size 22})
    [:div
     [:h3 (sx/attrs :accountStateTitle) (t :account/reauth-title)]
     [:p (sx/attrs :accountStateCopy)
      (or reason (t :account/reauth-description))]]]
   [action-button {:label (t :account/reauthorize)
                   :action model/relogin-action
                   :on-click #(dispatch [event/start-device-login-id])
                   :variant :primary
                   :pending? (= "codex-auth/start-device-login" command-pending)}]])

(defn- account-state
  [{:keys [state] :as render-model}]
  (case state
    :loading [loading-state render-model]
    :error [error-state render-model]
    :signed_out [signed-out-state render-model]
    :device_authorization_pending [pending-state render-model]
    :signed_in [signed-in-state render-model]
    :reauth_required [reauth-state render-model]
    [error-state render-model]))

(rf/reg-view provider-settings
  "ChatGPT account settings section."
  [{:keys [state command-error locale] :as render-model}]
  (let [t (i18n/translator (or locale :zh))
        render-model (assoc render-model :t t)]
    [:section
   {:data-provider "chatgpt"
    :data-state (state-name state)}
   [:div (sx/attrs :providerSummary)
    [:div
     [:h2 (sx/attrs :providerName) "ChatGPT"]
     [:p (sx/attrs :providerEmpty) (t :account/authorization-description)]]
    [:span (sx/merge-attrs
            {:data-state (state-name state)}
            :accountStatusMark
            :providerStatusMark)
     (case state
       :signed_in (t :common/connected)
       :signed_out (t :providers/not-connected)
       :device_authorization_pending (t :account/pending)
       :reauth_required (t :account/action-required)
       :error (t :common/unavailable)
       (t :common/checking))]]
   [:div (sx/attrs :accountProviderBody)
    [account-state render-model]
    (when command-error
      [:div (sx/merge-attrs {:role "alert" :data-state "command-error"}
                            :accountCommandError)
       (or (:message command-error) (t :account/command-failed))])]
   [:footer (sx/attrs :accountSafety)
    (icons/icon :lock {:size 13})
    [:span (t :account/secrets-hidden)]]]))
