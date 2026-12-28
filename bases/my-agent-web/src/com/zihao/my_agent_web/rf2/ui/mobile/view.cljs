(ns com.zihao.my-agent-web.rf2.ui.mobile.view
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.ui.chat-shell :as chat-shell]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.view :as learning-view]
   [com.zihao.my-agent-web.rf2.ui.mobile.event :as event]
   [com.zihao.my-agent-web.rf2.ui.mobile.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.spaces.view :as spaces]
   [com.zihao.my-agent-web.rf2.ui.thread-reference :as thread-reference]
   [com.zihao.my-agent-web.rf2.ui.thread-list.view :as thread-list-view]
   [re-frame.core :as rf]
   [re-frame.views]
   [reagent.core :as r]))

(def id ::shell)

(rf/reg-view ^{:rf/id ::shell} render
  [shell]
  (let [anchor @(subscribe [thread-reference/pending-anchor-id])]
    [ds/mobile-shell
     (merge shell (chat-shell/integrations shell dispatch anchor nil)
            {:bot-avatar @(subscribe [::spaces/private-avatar (:active-thread-id shell)])
             :thread-list [thread-list-view/panel
                           {:mobile? true :on-thread-select #(dispatch [event/open-thread-requested-id %])}]
             :roadmap [learning-view/roadmap-panel {:compact? true}]
             :plan-status [learning-view/plan-status-panel {:compact? true}]
             :on-back #(dispatch [event/back-to-threads-id])
             :on-open-details #(dispatch [event/open-details-id])
             :on-close-details #(dispatch [event/close-details-id])})]))

(def view (rf/view id))

(rf/reg-view ^{:rf/id ::panel} panel
  "Mobile chat shell bound to the shell and locale subscriptions."
  [_props]
  (r/with-let [conversation-node (atom nil)]
    (let [render-model @(subscribe [sub/render-model-id])
          locale @(subscribe (i18n/locale-query))]
      [view (assoc render-model
                   :locale locale
                   :conversation-node conversation-node)])))
