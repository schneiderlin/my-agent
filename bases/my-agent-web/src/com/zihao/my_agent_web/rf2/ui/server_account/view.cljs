(ns com.zihao.my-agent-web.rf2.ui.server-account.view
  "The server sign-in gate: a props-driven sign-in page plus the wrapper that
   decides whether the app or the gate renders."
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.ui.server-account.event :as event]
   [com.zihao.my-agent-web.rf2.ui.server-account.model :as model]
   [com.zihao.my-agent-web.rf2.ui.server-account.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [re-frame.core :as rf]
   [reagent.core :as r]))

(defn- github-login-url
  [return-to]
  (str "/auth/github/begin?return_to=" (js/encodeURIComponent (or return-to "/"))))

(defn- status-message-key
  [{:keys [status]}]
  (case status
    :signed-out :login/intro
    (:unavailable :error) :login/server-unavailable
    :login/connecting))

(rf/reg-view native-sign-in-body
  "Native (runner device-code) sign-in body."
  [{:keys [sign-in]} t]
  [:div (sx/attrs :accountAuthSection)
   [:p (sx/attrs :accountAuthCopy) (t :login/native-description)]
   (when-let [user-code (:user-code sign-in)]
     [:div (sx/merge-attrs
            {:data-region "native-sign-in-code"
             :role "status"}
            :accountAuthCode)
      [:span (sx/attrs :accountAuthCodeLabel)
       (t :login/one-time-code)]
      [:code (sx/attrs :accountAuthCodeValue) user-code]
      [:span (sx/attrs :accountAuthCodeHint)
       (t :login/confirm-matching-code)]])
   [:button
    (sx/merge-attrs
     {:type "button"
      :data-action "native/sign-in"
      :disabled (:busy? sign-in)
      :on-click #(dispatch [event/native-sign-in-id])}
     :accountPrimaryButton)
    (t (:label-key sign-in))]
   [:button
    (sx/merge-attrs
     {:type "button"
      :data-action "native/switch-account"
      :on-click #(dispatch [event/native-switch-account-id])}
     :accountSecondaryButton)
    (t :login/switch-runner-account)]
   (when-let [message (or (:error-key sign-in) (:message sign-in))]
     [:p (sx/merge-attrs
          {:role (if (:error? sign-in) "alert" "status")
           :aria-live "polite"}
          (if (:error? sign-in) :accountAuthError :accountAuthStatus))
      (if (:error-key sign-in) (t (:error-key sign-in)) message)])])

(rf/reg-view email-sign-in-form
  "Email magic-link sign-in form."
  [{:keys [email email-status]} t on-email-submit]
  [:form {:data-region "email-magic-link"
          :on-submit (fn [dom-event]
                       (.preventDefault dom-event)
                       (let [form (js/FormData. (.-currentTarget dom-event))]
                         (on-email-submit (or (.get form "email") ""))))}
   [:div (sx/attrs :accountAuthSection)
    [:label (sx/attrs :accountEmailLabel)
     (t :login/email-label)
     [:input (sx/merge-attrs
              {:type "email"
               :name "email"
               :required true
               :auto-complete "email"
               :placeholder "name@example.com"
               :default-value (or email "")
               :disabled (= :sending email-status)}
              :accountEmailInput)]]
    [:button
     (sx/merge-attrs
      {:type "submit"
       :data-action "email/request-link"
       :disabled (= :sending email-status)}
      :accountPrimaryButton)
     (if (= :sending email-status)
       (t :login/sending-link)
       (t :login/send-link))]
    (case email-status
      :sent [:p (sx/merge-attrs {:role "status" :aria-live "polite"} :accountAuthStatus)
             (t :login/link-sent)]
      :invalid [:p (sx/merge-attrs {:role "alert"} :accountAuthError)
                (t :login/link-invalid)]
      :error [:p (sx/merge-attrs {:role "alert" :aria-live "polite"} :accountAuthError)
              (t :login/send-failed)]
      nil)]])

(rf/reg-view gate-view
  "Sign-in page. Data and intent come in as props so Playbook scenes can drive
   every state without a server session."
  [{:keys [status native-host? auth-methods return-to show-icp?] :as gate-model}
   t on-email-submit]
  (let [github? (:github auth-methods)
        email? (:email auth-methods)]
    [:main (sx/merge-attrs {:class "my-agent-web-scope" :data-page "server-sign-in"} :accountPage)
     [:div (sx/attrs :accountCanvas)
      [:article (sx/merge-attrs {:data-region "server-sign-in"} :accountLedger)
       [:header (sx/attrs :accountHeading)
        [:h1 (sx/attrs :accountTitle) "My Agent"]
        [:p (sx/attrs :accountIntro)
         (t (status-message-key gate-model))]]
       (when (= :signed-out status)
         [:div (sx/attrs :accountSignInBody)
          (if native-host?
            [native-sign-in-body gate-model t]
            [:<>
             (when email?
               [email-sign-in-form gate-model t on-email-submit])
             (when (and email? github?)
               [:div (sx/attrs :accountAuthDivider)
                [:span (t :login/or)]])
             (when github?
               [:a (sx/merge-attrs {:href (github-login-url return-to)
                                    :data-action "github/sign-in"}
                                   :accountSecondaryButton)
                (t :login/github)])
             (when (and (not github?) (not email?))
               [:p (sx/merge-attrs {:role "alert"} :accountAuthError)
                (t :login/no-methods)])])])]]
     (when (and show-icp? (= :signed-out status) (not native-host?))
       [:footer {:style {:padding "var(--web-ui-space-3)"
                         :text-align "center"
                         :font-size "var(--web-ui-type-caption-size)"
                         :color "var(--web-ui-color-text-muted)"}}
        [:a {:href "https://beian.miit.gov.cn/"
             :style {:color "inherit" :text-decoration "underline"}}
         "粤ICP备2026189818号"]])]))

(rf/reg-view ^{:rf/id ::gate} gate
  "Server sign-in gate shown while the browser session is not authenticated."
  [_props]
  (let [gate-model @(subscribe [sub/gate-model-id])
        t (i18n/translator @(subscribe (i18n/locale-query)))]
    (r/with-let [route-location {:pathname (.-pathname js/location)
                                 :search (.-search js/location)}
                 return-to (model/return-to route-location)
                 show-icp? (contains? #{"my-agent.chat" "localhost" "127.0.0.1"}
                                      (.-hostname js/location))
                 _ (dispatch [event/initialize-id route-location])]
      [gate-view (assoc gate-model :return-to return-to :show-icp? show-icp?)
       t
       (fn [email]
         (dispatch [event/request-email-link-id email return-to]))])))

(rf/reg-view local-session-recovery
  "Request a fresh single-use handoff once per expired session."
  []
  (r/with-let [_ (dispatch [event/native-sign-in-id])]
    [:main {:role "status"} "My Agent…"]))

(rf/reg-view ^{:rf/id ::session-gate} session-gate
  "Renders the child only for an authenticated server session; otherwise the gate."
  [child]
  (let [{:keys [gated? local? status]} @(subscribe [sub/gate-model-id])]
    (cond
      (and local? (= :signed-out status)) [local-session-recovery]
      gated? [gate]
      :else child)))
