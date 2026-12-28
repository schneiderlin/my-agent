(ns com.zihao.my-agent-minimal-ui.mobile.view
  (:require [com.zihao.my-agent-minimal-ui.composer.view :as composer]
            [com.zihao.my-agent-minimal-ui.conversation.view :as conversation]
            [com.zihao.my-agent-minimal-ui.icons :as icons]
            [com.zihao.my-agent-minimal-ui.shell-style :as sx]))

(defn- bool-attr
  [value]
  (str (boolean value)))

(defn- attr-value
  [value]
  (cond
    (keyword? value) (name value)
    (nil? value) ""
    :else (str value)))

(defn- mobile-thread-topbar
  "Mobile thread top bar with back and details actions."
  [{:keys [thread-title bot-avatar details-enabled? learning-plan? roadmap plan-status on-back on-open-details]}]
  [:header (sx/merge-attrs
            {:data-region "mobile-thread-topbar"}
            :mobileTopbar)
   [:button
    (sx/merge-attrs
     {:type "button"
      :aria-label "Back to threads"
      :title "Back to threads"
      :data-action "mobile/back-to-threads"
      :on-click on-back}
     :mobileIconButton)
    (icons/icon :chevron-left {:size 20})]
   [:div (sx/attrs :mobileTopbarTitle)
    [:div (sx/attrs :mobileKicker) "Reading folio"]
    [:h1 (sx/attrs :mobileTopbarHeading)
     (when bot-avatar [:img {:src bot-avatar :width 22 :height 22 :alt ""
                             :style {:border-radius "50%" :vertical-align "middle" :margin-right "6px"}}])
     (or thread-title "Untitled thread")]]
   roadmap
   (when learning-plan?
     plan-status)
   [:button
    (sx/merge-attrs
     {:type "button"
      :aria-label "Open thread details"
      :title "Open thread details"
      :disabled (not details-enabled?)
      :data-action "mobile/open-details"
      :on-click on-open-details}
     :mobileIconButton)
    (icons/icon :settings {:size 18})]])

(defn- mobile-details-drawer
  "Mobile thread details drawer with backdrop and close actions."
  [{:keys [active-thread-id details-open? details on-close-details]}]
  (when (and details-open? active-thread-id)
    [:div (sx/merge-attrs
           {:data-region "mobile-details-drawer"}
           :mobileDetailsLayer)
     [:button
      (sx/merge-attrs
       {:type "button"
        :aria-label "Close thread details"
        :data-action "mobile/close-details"
        :on-click on-close-details}
       :mobileDetailsBackdrop)]
     [:aside (sx/merge-attrs
              {:role "dialog"
               :aria-modal "true"}
              :mobileDetailsDrawer)
      [:div (sx/attrs :mobileDetailsHeader)
       [:button
        (sx/merge-attrs
         {:type "button"
          :aria-label "Close thread details"
          :title "Close thread details"
          :data-action "mobile/close-details"
          :on-click on-close-details}
         :mobileIconButton)
        (icons/icon :x {:size 18})]]
      [:div (sx/attrs :mobileDetailsBody)
       [details {}]]]]))

(defn- mobile-thread-chat
  "Mobile conversation sheet with the composer and details drawer."
  [{:keys [active-thread-id learning-plan? learning-waiting? learning-question-collapsed?
           conversation-options t question on-dock-wheel plan-history plan-overlay] :as render-model}]
  [:section (sx/merge-attrs
             {:data-region "mobile-thread-chat"
              :data-active-thread-id (attr-value active-thread-id)
              :data-state (if active-thread-id "ready" "empty")}
             :mobileChat)
   [mobile-thread-topbar render-model]
   [:main (sx/merge-attrs
           {:data-region "mobile-thread-chat-body"
            :data-learning-waiting (str (boolean learning-waiting?))}
           :mobileChatBody
           (when learning-waiting? :chatBodyLearningWaiting)
           (when learning-question-collapsed? :chatBodyLearningCollapsed))
    (when learning-plan?
      plan-history)
    [:div (sx/merge-attrs
           {:data-region "conversation-scroll-region"}
           :mobileConversation
           (when learning-waiting? :conversationLearningWaiting)
           (when learning-question-collapsed? :conversationLearningCollapsed))
     [conversation/panel (assoc conversation-options :mobile? true)]]
    (if learning-waiting?
      [:div (sx/merge-attrs
             {:data-region "learning-question-dock"
              :data-collapsed (str (boolean learning-question-collapsed?))
              :on-wheel on-dock-wheel}
             :learningQuestionDock
             (when learning-question-collapsed? :learningQuestionDockCollapsed))
       question]
      [:div (sx/attrs :mobileComposer)
       [composer/panel {:t t :on-open-thread (:on-open-thread conversation-options)}]])]
   plan-overlay
   [mobile-details-drawer render-model]])

(defn render
  "My Agent Web RF2 mobile chat shell."
  [{:keys [active-thread-id thread-view? details-open? overlays thread-list embedded?]
    :as render-model}]
  [:div (sx/merge-attrs
         {:class "my-agent-web-scope"
          :data-app "my-agent-web-rf2"
          :data-layout-mode "mobile"
          :data-mobile-thread-view (bool-attr (and thread-view? active-thread-id))
          :data-mobile-details-open (bool-attr details-open?)}
         :mobileAppRoot
         (when embedded? :mobileAppRootEmbedded))
   [:main (sx/merge-attrs
           {:data-mobile-thread-view (bool-attr (and thread-view? active-thread-id))}
           :mobileMain)
    (if (and thread-view? active-thread-id)
      [mobile-thread-chat render-model]
      thread-list)]
   overlays])
