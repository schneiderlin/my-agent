(ns com.zihao.my-agent-web.rf2.ui.admin-threads.view
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as model]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.chat-link :as chat-link]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.ui.icons :as icons]))

(rf/reg-view render
  "Read-only administrator thread inspection, scoped to the inspected account."
  [{:keys [session-user-id return-to] :as state}]
  (let [inspect! (fn [thread-id]
                   (dispatch [route-event/navigate-id
                              (route/with-query
                               (route/admin-threads-path session-user-id thread-id)
                               {:return-to return-to})]))]
    [ds/admin-threads
     (assoc (select-keys state [:status :account :session-user-id :active-thread-id :threads])
            :icon icons/icon
            :back-link (route-event/link-attrs (or return-to "/admin"))
            :selector-props {:root-path model/state-path
                             :create-enabled? false
                             :actions-enabled? false
                             :select-via-callback? true
                             :on-thread-select inspect!}
            :conversation-props {:root-path model/state-path
                                 :read-only? true
                                 :on-inspect-subthread #(inspect! (:thread-id %))
                                 :resolve-link-action (chat-link/resolver nil nil)
                                 :t (i18n/translator :en)
                                 :known-message? i18n/known-message?})]))

(def panel-id ::panel)

(rf/reg-view*
 panel-id
 (fn []
   [ds/theme [render @(rf/subscribe [sub/render-model-id])]]))

(def panel (rf/view panel-id))
