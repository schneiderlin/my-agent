(ns com.zihao.my-agent-web.rf2.ui.learning-machine.scenes
  (:require
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as event]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.fixtures :as fixtures]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.view :as view]
   [com.zihao.my-agent-web.rf2.ui.mobile.model :as mobile-model]
   [com.zihao.my-agent-web.rf2.ui.mobile.view :as mobile-view]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.rf2.sub :as shell-sub]
   [com.zihao.my-agent-web.rf2.view :as shell-view]
   [reagent.core :as r]
   [re-frame.core :as rf]
   [com.zihao.re-frame-playbook.interface :as pb]))

(def shell-panel-id ::production-shell)
(def initialize-shell-id ::initialize-shell)

(rf/reg-event
 initialize-shell-id
 (fn [_ [_ state]] {:db state}))

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.learning-machine.scenes/production-shell}
 production-shell
 [{:keys [preview-theme]}]
 (r/with-let [conversation-node (atom nil)]
  (let [db @(subscribe [shell-sub/app-db-id])
       shell @(subscribe [shell-sub/shell-id])]
   [:div
    (sx/merge-attrs
     {:data-region "learning-production-shell-scene"}
     :learningShellPlaybookFrame)
    [ds/theme preview-theme
     (if (= :mobile (:layout-mode shell))
      [mobile-view/view (assoc (mobile-model/build-render-model db)
                               :conversation-node conversation-node
                               :overlays? false
                               :embedded? true)]
      [shell-view/view (assoc shell
                              :conversation-node conversation-node
                              :embedded? true
                              :locale :zh
                              :details-open? false
                              :overlays? false
                              :rail-width 296)])]])))

(def question-scenes
  (pb/module-scenes
   {:app-ns "my-agent-web"
    :module-id :learning-question
    :component view/question-panel-id
    :title "Learning question"
    :scope :component
    :tags #{:learning-machine :question}
    :states [[:single-pending {}
              {:initial-events [[event/initialize-id fixtures/single-pending]]}]
             [:multiple-selected {}
              {:initial-events [[event/initialize-id fixtures/multiple-selected]]}]
             [:confidence-thinking {}
              {:initial-events [[event/initialize-id fixtures/confidence-thinking]]}]
             [:unknown {}
              {:initial-events [[event/initialize-id fixtures/unknown-answer]]}]
             [:validation-error {}
              {:initial-events [[event/initialize-id fixtures/validation-error]]}]
             [:submitted-read-only {}
              {:initial-events [[event/initialize-id fixtures/submitted]]}]
             ;; A free-recall question: a written answer instead of choices,
             ;; plus the optional reasoning box the tutor reads to judge it.
             [:free-recall {}
              {:initial-events [[event/initialize-id fixtures/free-recall]]}]
             ;; The tool call never asked for reasoning; the surface offers it.
             [:reasoning-not-requested {}
              {:initial-events [[event/initialize-id fixtures/reasoning-not-requested]]}]]}))

(def plan-workspace-scenes
  (pb/module-scenes
   {:app-ns "my-agent-web"
    :module-id :learning-plan-workspace
    :component view/plan-workspace-panel-id
    :title "Learning plan workspace overlay"
    :scope :page
    :tags #{:learning-machine :plan :overlay :responsive}
    :states [[:teach-closed {}
              {:initial-events [[event/initialize-id fixtures/teach-in-progress]]}]
             [:plan-open {}
              {:initial-events [[event/initialize-id
                                 (assoc fixtures/awaiting-confirmation
                                        :plan-overlay-open? true)]]}]
             [:teach-open {}
              {:initial-events [[event/initialize-id
                                 (assoc fixtures/teach-in-progress
                                        :plan-overlay-open? true)]]}]]}))

(def shell-scenes
  (pb/module-scenes
   {:app-ns "my-agent-web"
    :module-id :learning-production-shell
    :component shell-panel-id
    :title "Learning production shell"
    :scope :page
    :tags #{:learning-machine :production-shell}
    :states
    [[:probe-question {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state fixtures/single-pending :desktop)]]}]
     [:plan-awaiting-confirmation {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state fixtures/awaiting-confirmation :desktop)]]}]
     [:plan-awaiting-confirmation-open {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state
          (assoc fixtures/awaiting-confirmation :plan-overlay-open? true)
          :desktop)]]}]
     [:teach-plan-question {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state fixtures/teach-with-question :desktop)]]}]
     [:teach-plan-question-open {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state
          (assoc fixtures/teach-with-question :plan-overlay-open? true)
          :desktop)]]}]
     [:probe-question-mobile {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state fixtures/single-pending :mobile)]]}]
     [:plan-awaiting-confirmation-mobile {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state fixtures/awaiting-confirmation :mobile)]]}]
     [:plan-awaiting-confirmation-mobile-open {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state
          (assoc fixtures/awaiting-confirmation :plan-overlay-open? true)
          :mobile)]]}]
     [:teach-plan-question-mobile {}
      {:initial-events
       [[initialize-shell-id
         (fixtures/production-shell-state fixtures/teach-with-question :mobile)]]}]]}))

(def roadmap-scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :learning-roadmap :component shell-panel-id
    :title "Learning roadmap" :scope :page :tags #{:learning :roadmap :responsive}
    :states [[:desktop {} {:initial-events [[initialize-shell-id (fixtures/roadmap-shell-state :desktop true)]]}]
             [:mobile {} {:initial-events [[initialize-shell-id (fixtures/roadmap-shell-state :mobile true)]]}]
             [:question-only {} {:initial-events [[initialize-shell-id (fixtures/roadmap-shell-state :desktop false)]]}]]}))

(def scenes (vec (concat question-scenes plan-workspace-scenes shell-scenes roadmap-scenes)))
