(ns com.zihao.my-agent-classic-ui.agent-drawer.view
  (:require
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.interface :as chat]
   [com.zihao.agent-rf2-chat-surface.interface.drawer :as event]
   [com.zihao.my-agent-classic-ui.chat-surface.view :as chat-surface-view]
   [com.zihao.my-agent-classic-ui.thread-selector.view :as thread-selector-view]
   [re-frame.views]
   [reagent.core :as r]))

(def id ::panel)

(defn- dom-id
  [prefix context]
  (str prefix "-" (hash (:root-path context))))

(defn- status-label
  [status]
  (case status
    :open "Connected"
    :connecting "Connecting"
    :error "Unavailable"
    "Offline"))

(defn- dialog-component
  [{:keys [launcher-id]}]
  (let [dialog* (atom nil)]
    (r/create-class
     {:display-name "AgentDrawerDialog"
      :component-did-mount
      (fn [_]
        (when-let [dialog @dialog*]
          (.add (.-classList js/document.body) "agent-drawer-open")
          (when-not (.-open dialog)
            (.showModal dialog))))
      :component-will-unmount
      (fn [_]
        (.remove (.-classList js/document.body) "agent-drawer-open")
        (js/requestAnimationFrame
         (fn []
           (when-let [launcher (.getElementById js/document launcher-id)]
             (.focus launcher)))))
      :reagent-render
      (fn [{:keys [dialog-id dialog-label on-close panel]}]
        [:dialog.agent-drawer__dialog
         {:id dialog-id
          :ref #(reset! dialog* %)
          :aria-label dialog-label
          :on-cancel (fn [dom-event]
                       (.preventDefault dom-event)
                       (on-close))
          :on-click (fn [dom-event]
                      (when (= (.-target dom-event) (.-currentTarget dom-event))
                        (on-close)))}
         panel])})))

(defn render
  [{:keys [open? shell context-content thread-selector chat eyebrow title
           dialog-label launcher-label on-retry dispatch root-path]
    :or {title "Agent"
         dialog-label "Agent"
         launcher-label "Agent"}}]
  (let [context (chat/scope-context root-path)
        dialog-id (dom-id "agent-drawer" context)
        launcher-id (dom-id "agent-drawer-launcher" context)
        connection-status (:ws-status shell)
        connection-error (get-in shell [:command-error :error :message])
        close! #(dispatch (chat/scoped-event event/close-id context))
        panel [:aside.agent-drawer__panel
               {:aria-label dialog-label}
               [:header.agent-drawer__header
                [:div.agent-drawer__header-copy
                 (when eyebrow
                   [:p.agent-drawer__eyebrow eyebrow])
                 [:h2.agent-drawer__heading title]]
                [:div.agent-drawer__header-actions
                 [:span.agent-drawer__status
                  {:role "status" :data-status (name connection-status)}
                  [:i.agent-drawer__status-dot {:aria-hidden true}]
                  (status-label connection-status)]
                 [:button.agent-drawer__close
                  {:type "button" :aria-label "Close Agent" :on-click close!}
                  "×"]]]
               (when (#{:error :unknown} connection-status)
                 [:div.agent-drawer__unavailable {:role "status"}
                  [:div.agent-drawer__unavailable-copy
                   [:strong "Agent companion is unavailable"]
                   (when connection-error [:small connection-error])]
                  (when on-retry
                    [:button.agent-drawer__retry
                     {:type "button" :on-click on-retry}
                     "Retry"])])
               context-content
               [:div.agent-drawer__workspace
                [:section.agent-drawer__threads
                 [thread-selector-view/panel
                  (merge {:root-path root-path} thread-selector)]]
                [:section.agent-drawer__chat
                 [chat-surface-view/panel
                  (merge shell chat {:root-path root-path})]]]]]
    [:<>
     [:button.agent-drawer__launcher
      {:id launcher-id
       :type "button"
       :hidden open?
       :aria-label "Open Agent"
       :aria-controls dialog-id
       :aria-expanded open?
       :data-state (if open? "open" "closed")
       :on-click #(dispatch (chat/scoped-event event/open-id context))}
      [:span {:aria-hidden true} "✦"]
      [:span.agent-drawer__launcher-label launcher-label]]
     (when open?
       [dialog-component
        {:dialog-id dialog-id
         :dialog-label dialog-label
         :launcher-id launcher-id
         :on-close close!
         :panel panel}])]))

(rf/reg-view* id {:doc "Shared default Agent companion drawer."} render)

(def view (rf/view id))
(def panel-adapter-id ::panel-adapter)

(defn- render-panel
  [opts]
  (let [context (chat/scope-context (:root-path opts))
        state @(rf/subscribe [chat/app-db-id context])
        shell @(rf/subscribe [chat/shell-id context])
        dispatch (:dispatch (rf/capture-frame))]
    [view (merge opts context
                 {:open? (event/open? state)
                  :shell shell
                  :dispatch dispatch})]))

(rf/reg-view* panel-adapter-id {:doc "Frame-aware shared Agent drawer adapter."} render-panel)
(def panel-adapter-view (rf/view panel-adapter-id))

(defn panel
  ([] (panel nil))
  ([opts]
   [panel-adapter-view opts]))
