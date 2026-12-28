(ns com.zihao.my-agent-web.rf2.ui.chat-shell
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.ui.details.view :as details-view]
   [com.zihao.my-agent-web.rf2.ui.chat-link :as chat-link]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.view :as error-dialog-view]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.interaction :as learning-interaction]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.view :as learning-view]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.event :as subthread-inspector-event]
   [com.zihao.my-agent-web.rf2.ui.thread-reference :as thread-reference]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.view :as subthread-inspector-view]))

(defn integrations
  [{:keys [active-thread-id active-thread workdirs conversation-node learning-waiting? overlays? locale]}
   dispatch anchor preview-actions]
  (let [t (i18n/translator locale)
        learning-dispatch (learning-interaction/thread-dispatch dispatch active-thread-id)]
    {:t t
     :details details-view/panel
     :plan-history [learning-view/plan-history-panel {:thread-id active-thread-id}]
     :question [learning-view/question-panel {:embedded? true :thread-id active-thread-id}]
     :plan-overlay [learning-view/plan-overlay-panel {:thread-id active-thread-id}]
     :on-dock-wheel #(learning-interaction/relay-wheel-at-boundary! @conversation-node learning-dispatch %)
     :overlays (when (not= false overlays?)
                 [:<> [error-dialog-view/panel] [subthread-inspector-view/panel]])
     :conversation-options
     {:t t
      :known-message? i18n/known-message?
      :item-renderer #(learning-view/conversation-item (assoc % :thread-id active-thread-id))
      :scroll-node-ref #(reset! conversation-node %)
      :on-scroll (when learning-waiting? #(learning-interaction/conversation-scrolled! learning-dispatch %))
      :on-inspect-subthread #(dispatch [subthread-inspector-event/open-id %])
      :resolve-link-action (chat-link/resolver active-thread workdirs preview-actions)
      :on-open-thread #(dispatch [thread-reference/open-by-handle-id %])
      :locale locale
      :on-jump-to-message #(dispatch [thread-reference/jump-to-message-id active-thread-id %])
      :anchor-row-id (when (= (:thread-id anchor) active-thread-id) (:row-id anchor))
      :prefer-group? (:prefer-group? anchor)
      :on-anchor-consumed #(dispatch [thread-reference/consume-anchor-id])}}))
