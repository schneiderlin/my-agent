(ns com.zihao.my-agent-graphite-ui.desktop.view
  (:require [com.zihao.my-agent-graphite-ui.composer.view :as composer]
            [com.zihao.my-agent-graphite-ui.conversation.view :as conversation]
            [com.zihao.my-agent-graphite-ui.desktop.rail :as rail]
            [com.zihao.my-agent-graphite-ui.icons :as icons]
            [com.zihao.my-agent-graphite-ui.shell-style :as sx]
            [com.zihao.my-agent-graphite-ui.thread-title.view :as title]))

(def workspace-layout
  {:knowledge-graph {:opening-size {:ratio 0.55 :min-px 480 :max-px 960 :min-remaining-px 400}
                     :breakpoints {:small-below 600 :icon-below 160}}
   :detail {:opening-size {:ratio 0.25 :min-px 240 :max-px 400}
            :breakpoints {:small-below 280 :icon-below 96}}})

(defn- attr-value
  [value]
  (cond
    (keyword? value) (name value)
    (nil? value) ""
    :else (str value)))

(defn- conversation-sheet
  [{:keys [active-thread-id running? workspace-override workspace t context learning-plan? learning-waiting?
           learning-question-collapsed? learning? runner-offline? roadmap extract-control plan-status
           plan-history question plan-overlay conversation-options on-dock-wheel]}]
  (let [override? (some? workspace-override)
        workspace? (some? workspace)
        conversation-options (cond-> conversation-options context (assoc :context context))]
    [:main (sx/merge-attrs (cond-> {:data-region "conversation-sheet"}
                             workspace? (assoc :style {:height "100%"})) :chatSheet)
     (if override?
       workspace-override
       [:<>
        [:header (sx/attrs :sheetMasthead)
         [title/panel {:t t :context context}]
         roadmap
         (when learning?
           [:div (sx/attrs :learningMastheadActions)
            extract-control
            plan-status])]
        [:div (sx/merge-attrs
               {:data-learning-waiting (str (boolean learning-waiting?))}
               :chatBody
               (when learning-waiting? :chatBodyLearningWaiting)
               (when learning-question-collapsed? :chatBodyLearningCollapsed))
         (when (and running? (not learning-waiting?))
           [:div (sx/merge-attrs
                  {:role "status" :aria-live "polite"}
                  :runningStatus
                  (when runner-offline? :runningStatusWaiting))
            (t (if runner-offline?
                 :thread/waiting-for-runner
                 :thread/agent-working))])
         (when learning-plan?
           plan-history)
         [:div (sx/merge-attrs
                {:data-region "conversation-scroll-region"}
                :conversation
                (when learning-waiting? :conversationLearningWaiting)
                (when learning-question-collapsed? :conversationLearningCollapsed))
          [conversation/panel conversation-options]]
         (when active-thread-id
           (if learning-waiting?
             [:div (sx/merge-attrs
                    {:data-region "learning-question-dock"
                     :data-collapsed (str (boolean learning-question-collapsed?))
                     :on-wheel on-dock-wheel}
                    :learningQuestionDock
                    (when learning-question-collapsed? :learningQuestionDockCollapsed))
              question]
             [composer/panel {:t t :context context :on-open-thread (:on-open-thread conversation-options)}]))]
        plan-overlay])]))

(defn render
  [{:keys [state ws-status active-thread-id thread-count details-open? embedded?
           workspace-override workspace rail thread-list details t overlays
           on-focus-details on-close-details on-open-details] :as props}]
  (let [details-available? (and (some? active-thread-id) (nil? workspace-override))
        show-details? (and details-available? details-open?)
        workspace? (some? workspace)
        detail
        (fn [{:keys [display-mode panel-id]}]
          (let [icon? (= :icon display-mode)]
            [:aside (sx/merge-attrs
                     {:data-region "details-drawer"
                      :data-state "open"
                      :data-display-mode (name (or display-mode :default))
                      :style (when workspace? {:height "100%"})}
                     :detailsDrawer)
             [:header (sx/merge-attrs {:style (when icon? {:justify-content "center" :padding-inline 0})} :drawerHeader)
              [:button
               (sx/merge-attrs
                {:type "button"
                 :title (when icon? (t :details/open))
                 :aria-label (t (if icon? :details/open :details/close))
                 :data-action (if icon? "desktop/focus-details" "desktop/close-details")
                 :on-click #(if icon? (on-focus-details panel-id) (on-close-details))}
                :iconButton :iconButtonHover)
               (icons/icon (if icon? :settings :x) {:size 16})]]
             [:div (sx/merge-attrs {:style (when icon? {:display "none"})} :drawerBody)
              [details {:compact? (= :small display-mode)}]]]))
        details-tab
        [:button
         (sx/merge-attrs
          {:type "button"
           :aria-label (t :details/open)
           :data-action "desktop/open-details"
           :on-click (fn [e]
                       (on-open-details (when workspace?
                                          (some-> e .-currentTarget .-parentElement .getBoundingClientRect .-width))))}
          :detailsTab)
         (icons/icon :settings {:size 16})
         [:span (sx/attrs :verticalLabel) (t :details/title)]]
        detail-in-workspace? (and workspace? details-open?)
        show-tab? (and details-available? (not (if workspace? detail-in-workspace? show-details?)))]
    [:main
     (sx/merge-attrs
      {:data-app "my-agent-web-rf2" :class "my-agent-web-scope" :data-layout-mode "desktop"
       :data-state (attr-value state) :data-status (attr-value ws-status)
       :data-details-open (str (boolean (if workspace? detail-in-workspace? show-details?)))}
      :appRoot (when embedded? :appRootEmbedded))
     [:div (sx/merge-attrs {} :frame (when embedded? :frameEmbedded))
      [:section
       (sx/merge-attrs {:data-region "chat-shell" :data-state (attr-value state)
                        :data-count (or thread-count 0)
                        :style {"--my-agent-rail-width" (str (:width rail) "px")}}
                       :ledger)
       thread-list
       [rail/resize-handle rail]
       [:section
        (sx/merge-attrs {:data-region "conversation-workspace" :data-active-thread-id (or active-thread-id "")
                         :data-details-available (str details-available?)}
                        :workspace
                        (when show-tab? :workspaceDetailsAvailable)
                        (when (and (not workspace?) show-details?) :workspaceDrawerOpen))
        (if workspace?
          (workspace conversation-sheet detail)
          (conversation-sheet props))
        (when (and (not workspace?) show-details?) (detail nil))
        (when show-tab? details-tab)]]]
     overlays]))
