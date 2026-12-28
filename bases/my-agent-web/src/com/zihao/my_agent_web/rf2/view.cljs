(ns com.zihao.my-agent-web.rf2.view
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.chat-shell :as chat-shell]
   [com.zihao.my-agent-web.rf2.ui.desktop.event :as desktop-event]
   [com.zihao.my-agent-web.rf2.ui.desktop.model :as desktop-model]
   [com.zihao.my-agent-web.rf2.ui.desktop.sub :as desktop-sub]
   [com.zihao.my-agent-web.rf2.ui.desktop.workspace :as desktop-workspace]
   [com.zihao.my-agent-web.rf2.ui.knowledge.view :as knowledge]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.view :as learning-view]
   [com.zihao.my-agent-web.rf2.ui.mobile.view :as mobile-view]
   [com.zihao.my-agent-web.rf2.ui.native-host.sub :as native-sub]
   [com.zihao.my-agent-web.rf2.ui.spaces.view :as spaces]
   [com.zihao.my-agent-web.rf2.ui.thread-reference :as thread-reference]
   [com.zihao.my-agent-web.rf2.ui.thread-list.view :as thread-list-view]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.workspace.changes :as changes]
   [re-frame.core :as rf]
   [re-frame.views]
   [reagent.core :as r]))

(def id ::shell)

(rf/reg-view conversation-slot
  [{:keys [sheet thread-id visible? locale preview-actions details-open? on-open-details]}]
  (r/with-let [node (atom nil)]
    (let [shell (assoc @(subscribe [sub/shell-id thread-id]) :locale locale :conversation-node node)
          anchor @(subscribe [thread-reference/pending-anchor-id])
          context {:root-path [] :thread-id thread-id}]
      (sheet (merge shell (chat-shell/integrations shell dispatch anchor preview-actions)
                    {:workspace true :context context
                     :bot-avatar @(subscribe [::spaces/private-avatar thread-id])
                     :details-open? details-open? :on-open-details on-open-details
                     :roadmap [learning-view/roadmap-panel context]
                     :plan-status [learning-view/plan-status-panel context]
                     :extract-control (when (and visible? (:knowledge-extraction? shell))
                                        [knowledge/extract-control {:thread-id thread-id :locale locale}])})))))

(rf/reg-view render-desktop
  [{:keys [workspace-override workspace-layout rail-width on-thread-select locale knowledge-extraction?
           active-thread-id active-thread workdirs details-open?] :as shell}]
  (let [native-state @(subscribe [native-sub/state-id])
        workspace? (nil? workspace-override)
        t (i18n/translator locale)
        preview-actions (when (and workspace? (:workspace-markdown-preview? native-state))
                          (desktop-workspace/preview-actions dispatch t (:workspace-epub-preview? native-state) workspace-layout))
        anchor @(subscribe [thread-reference/pending-anchor-id])
        command! #(dispatch [desktop-workspace/command-id %])
        open-thread! (when workspace? #(dispatch [connection/select-id %1 %2]))
        show-detail? (if workspace? @(subscribe [::desktop-workspace/details-open?]) details-open?)
        open-detail! (fn [width]
                       (if workspace?
                         (command! {:op :show-view :view-id :detail
                                    :workspace-width width :opening-size (get-in workspace-layout [:detail :opening-size])})
                         (dispatch [desktop-event/open-details-id])))]
    [ds/desktop-shell
     (merge shell (chat-shell/integrations shell dispatch anchor preview-actions)
            {:thread-list [thread-list-view/panel
                           {:on-thread-select on-thread-select
                            :on-thread-open open-thread!
                            :on-open-graph (when workspace?
                                             #(command! {:op :open-graph
                                                         :workspace-width (desktop-workspace/workspace-width)
                                                         :opening-size (get-in workspace-layout [:knowledge-graph :opening-size])}))}]
             :rail {:width (or rail-width desktop-model/rail-width-default)
                    :minimum desktop-model/rail-width-min
                    :maximum desktop-model/rail-width-max
                    :step desktop-model/rail-width-step
                    :default-width desktop-model/rail-width-default
                    :clamp-width desktop-model/clamp-rail-width
                    :on-change #(dispatch [desktop-event/set-rail-width-id %])}
             :roadmap [learning-view/roadmap-panel {}]
             :extract-control (when knowledge-extraction?
                                ^{:key active-thread-id}
                                [knowledge/extract-control {:thread-id active-thread-id :locale locale}])
             :plan-status [learning-view/plan-status-panel]
             :details-open? show-detail?
             :on-focus-details #(command! {:op :focus :node-id %})
             :on-close-details #(if workspace?
                                  (command! {:op :hide-view :view-id :detail})
                                  (dispatch [desktop-event/close-details-id]))
             :on-open-details open-detail!
             :workspace (when workspace?
                          (fn [conversation detail]
                            [desktop-workspace/workspace
                             {:conversation (fn [thread-id visible?]
                                              ^{:key thread-id}
                                              [conversation-slot {:sheet conversation :thread-id thread-id :locale locale :visible? visible?
                                                                  :preview-actions preview-actions :details-open? show-detail?
                                                                  :on-open-details open-detail!}])
                              :detail detail :on-thread-open open-thread!
                              :graph-panel (:graph-panel shell)
                              :workspace-layout workspace-layout
                              :preview-actions preview-actions
                              :changes-target (changes/target {:layout-mode :desktop :active-thread active-thread
                                                               :active-thread-id active-thread-id :workdirs workdirs}
                                                              native-state)
                              :t t}]))})]))

(rf/reg-view ^{:rf/id ::shell} render
  "My Agent Web RF2 chat shell."
  [{:keys [layout-mode workspace-override] :as shell}]
  (if (= :mobile layout-mode)
    (or workspace-override [mobile-view/panel])
    (ds/with-workspace-layout #(vector render-desktop (assoc shell :workspace-layout %)))))

(def view (rf/view id))

(rf/reg-view ^{:rf/id ::panel} panel
  "Chat shell frame: subscribes the shell, locale and desktop layout state."
  [options]
  (r/with-let [conversation-node (atom nil)]
    (let [shell @(subscribe [sub/shell-id])
          locale @(subscribe (i18n/locale-query))
          details-open? @(subscribe [desktop-sub/details-open-id])
          rail-width @(subscribe [desktop-sub/rail-width-id])]
      [view (merge (assoc shell
                          :locale locale
                          :details-open? details-open?
                          :rail-width rail-width
                          :conversation-node conversation-node)
                   options)])))
