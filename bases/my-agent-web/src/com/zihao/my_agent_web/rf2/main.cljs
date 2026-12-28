(ns com.zihao.my-agent-web.rf2.main
  (:require
   [com.zihao.my-agent-web.rf2.event :as event]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.notification-event :as notification-event]
   [com.zihao.my-agent-web.rf2.playbook :as playbook]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.runtime.shell :as shell]
   [com.zihao.my-agent-web.rf2.runtime.web-update :as web-update]
   [com.zihao.my-agent-web.rf2.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.view :as admin-thread-index-view]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.view :as admin-threads-view]
   [com.zihao.my-agent-web.rf2.ui.admin.view :as admin-view]
   [com.zihao.my-agent-web.rf2.ui.appearance.variants :as variants]
   [com.zihao.my-agent-web.rf2.ui.appearance.view :as appearance-view]
   [com.zihao.my-agent-web.rf2.ui.command-panel :as command-panel]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.desktop.event :as desktop-event]
   [com.zihao.my-agent-web.rf2.ui.desktop.workspace :as desktop-workspace]
   [com.zihao.my-agent-web.rf2.ui.items.view :as items]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.runtime :as knowledge-graph-runtime]
   [com.zihao.my-agent-web.rf2.ui.mobile.event :as mobile-event]
   [com.zihao.my-agent-web.rf2.ui.server-account.view :as server-account]
   [com.zihao.my-agent-web.rf2.ui.settings.view :as settings-view]
   [com.zihao.my-agent-web.rf2.ui.spaces.view :as spaces]
   [com.zihao.my-agent-web.rf2.ui.thread-attention.event :as thread-attention-event]
   [com.zihao.my-agent-web.rf2.ui.workspace.epub :as epub]
   [com.zihao.my-agent-web.rf2.view :as view]
   [com.zihao.re-frame-playbook.interface :as pb]
   [com.zihao.re-frame-runtime.interface :as re-frame-runtime]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [reagent.dom.client :as rdom]))

(defonce root* (atom nil))

(defn root-node
  []
  (.getElementById js/document "app"))

(rf/reg-sub ::search-only? (fn [db _] (contains? (get-in db [:rf2/host :capabilities]) :search-only)))

(rf/reg-view ^{:rf/id ::app} app
  "Route-selected page rendered under the server sign-in gate."
  [_props]
  (let [page-id @(subscribe [route-event/page-id])
        mobile? (= :mobile (:layout-mode @(subscribe [sub/shell-id])))]
    [server-account/session-gate
     (if @(subscribe [::search-only?])
       (let [t (i18n/translator @(subscribe (i18n/locale-query)))]
         (ds/with-workspace-layout
           (fn [layout]
             [:div {:data-region "conversation-workspace" :style {:height "100dvh" :width "100%"}}
              [desktop-workspace/workspace {:workspace-layout layout :t t :search-only? true}]
              [command-panel/panel {:workspace-layout layout}]])))
       (case page-id
       (:pages/providers :pages/agent-config :pages/settings)
       [:<> [view/panel
        {:workspace-override
         [settings-view/panel]
         :on-thread-select
         (fn [_thread-id]
           (dispatch [route-event/navigate-id "/"]))}]
        (when-not mobile? [command-panel/panel {:settings? true}])]
       :pages/admin [admin-view/panel]
       :pages/admin-thread-index [admin-thread-index-view/panel]
       :pages/admin-threads [admin-threads-view/panel]
       [:<> (cond
              (and mobile? (= :pages/knowledge-graph page-id)) [knowledge-graph-runtime/panel {:mobile? true}]
              (and mobile? (= :pages/items page-id)) [items/panel {:page @(subscribe [::items/page]) :mobile? true}]
              (and mobile? (= :pages/spaces page-id) (not @(subscribe [::spaces/private?])))
              [spaces/panel {:mobile? true :query @(subscribe [::spaces/query])}]
              :else [view/panel nil])
        (when-not mobile?
          (ds/with-workspace-layout (fn [layout] [command-panel/panel {:workspace-layout layout}])))]))]))

(defn- initial-events
  []
  [[event/initialize-id]
   ;; initialize-id replaces app-db, so locale and route initialize afterwards.
   (i18n/initialize-event)
   [route-event/initialize-id (str (.-pathname js/window.location)
                                   (.-search js/window.location))]
   [mobile-event/set-layout-mode-id (shell/layout-mode)]
   ;; A background tab is not reading anything, so visibility is seeded before
   ;; the authenticated session loads Thread attention.
   [thread-attention-event/set-hidden-id (boolean (.-hidden js/document))]
   [desktop-event/restore-rail-width-id
    (desktop-event/read-persisted-rail-width)]
   [::command-panel/restore (command-panel/read-shortcut)]
   (variants/restore-event)
   (epub/restore-event)
   (desktop-workspace/restore-event)
   ;; Installs the browser listeners and the transport connection. Its reply
   ;; handlers dispatch through the frame handle captured at install time.
   [shell/install-id]])

(defn mount-app!
  []
  (if-let [node (root-node)]
    (let [root (or @root*
                   (reset! root* (rdom/create-root node)))]
      (.render root
               (r/as-element
                [rf/frame-root
                 {:id :rf/default
                  :initial-events (initial-events)
                  ;; App-shell runtimes are frame-owned: the frame's own
                  ;; teardown event removes every listener and the connection.
                  :on-destroy [shell/teardown-id]}
                 [appearance-view/themed-panel {:content [:<> [app] (when web-update/version [web-update/notice {}])]}]]))
      {:ok? true})
    (throw (js/Error. "RF2 mount node #app was not found"))))

(defn ^:dev/after-load ^:export main
  []
  (i18n/register!)
  (re-frame-runtime/init!)
  (notification-event/install-permission-asking!)
  (if (pb/playbook-hash? (pb/current-hash))
    (let [audit? (= "1" (.get (js/URLSearchParams. (.-search js/location)) "playbook-audit"))
          scenes (if audit?
                   (r/reaction (into @playbook/scenes* (playbook/audit-scenes @playbook/scenes*)))
                   playbook/scenes*)]
      (pb/mount! (root-node) {:scenes scenes}))
    (mount-app!)))
