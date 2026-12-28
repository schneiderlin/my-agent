(ns com.zihao.my-agent-web.rf2.ui.design-system
  (:require
   ["react" :as react]
   [com.zihao.design-system.interface.controls :as primitives]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as settings]
   [com.zihao.my-agent-classic-ui.interface :as classic]
   [com.zihao.my-agent-graphite-ui.interface :as graphite]
   [com.zihao.my-agent-minimal-ui.interface :as minimal]
   [reagent.core :as r]))

(def design-systems settings/design-systems)

;; A nested Playbook preview can choose a different UI from the account.
(defonce ^:private theme-context (react/createContext {:design-system :classic}))

(defn- scoped [render]
  (react/createElement (.-Consumer theme-context) nil
                       (fn [scope] (r/as-element (render scope)))))

(defn theme
  ([child] (theme nil child))
  ([{:keys [design-system selections] :as scope} child]
   (if design-system
     (let [root (case design-system
                  :minimal [minimal/theme-root selections child]
                  :graphite [primitives/theme-root (graphite/theme-attrs) child]
                  [primitives/theme-root (classic/theme-attrs) child])]
       (react/createElement (.-Provider theme-context) #js {:value scope}
                            (r/as-element root)))
     (scoped (fn [parent] [theme parent child])))))

(defn- select-view [classic-view graphite-view minimal-view]
  (fn [props]
    (scoped (fn [{:keys [design-system]}]
              [(case design-system :minimal minimal-view :graphite graphite-view classic-view) props]))))

(def desktop-shell (select-view classic/desktop-shell graphite/desktop-shell minimal/desktop-shell))

(defn with-workspace-layout [render]
  (scoped (fn [{:keys [design-system]}]
            (render (case design-system
                      :minimal minimal/workspace-layout
                      :graphite graphite/workspace-layout
                      classic/workspace-layout)))))

(def mobile-shell (select-view classic/mobile-shell graphite/mobile-shell minimal/mobile-shell))
(def thread-details (select-view classic/thread-details graphite/thread-details minimal/thread-details))
(def thread-list (select-view classic/thread-list graphite/thread-list minimal/thread-list))
(def new-thread (select-view classic/new-thread graphite/new-thread minimal/new-thread))
(def composer (select-view classic/composer graphite/composer minimal/composer))
(def thread-title (select-view classic/thread-title graphite/thread-title minimal/thread-title))
(defn thread-attention [t attention]
  (scoped (fn [{:keys [design-system]}]
            ((case design-system
               :minimal minimal/thread-attention
               :graphite graphite/thread-attention
               classic/thread-attention)
             false {:status-active (t :thread/status-active)
                    :status-waiting-user (t :thread/status-waiting-user)
                    :status-unread (t :thread/status-unread)
                    :status-failed (t :thread/status-failed)} attention))))

(def thread-selector (select-view classic/thread-selector graphite/thread-selector minimal/thread-selector))
(def conversation (select-view classic/conversation graphite/conversation minimal/conversation))
(def conversation-render (select-view classic/conversation-render graphite/conversation-render minimal/conversation-render))

(defn with-markdown [render]
  (scoped (fn [{:keys [design-system]}]
            (case design-system
              :minimal (render (minimal/markdown-presentation) minimal/markdown-hiccup minimal/markdown-link)
              :graphite (render (graphite/markdown-presentation) graphite/markdown-hiccup graphite/markdown-link)
              (render (classic/markdown-presentation) classic/markdown-hiccup classic/markdown-link)))))

(def combobox (select-view classic/combobox graphite/combobox minimal/combobox))
(def settings-select (select-view classic/settings-select graphite/settings-select minimal/settings-select))
(def preference-switch (select-view classic/preference-switch graphite/preference-switch minimal/preference-switch))
(def command-panel (select-view classic/command-panel graphite/command-panel minimal/command-panel))
(def shortcut-field (select-view classic/shortcut-field graphite/shortcut-field minimal/shortcut-field))
(def profile-selector (select-view classic/profile-selector graphite/profile-selector minimal/profile-selector))
(def conversation-settings (select-view classic/conversation-settings graphite/conversation-settings minimal/conversation-settings))
(def general-panel (select-view classic/general-panel graphite/general-panel minimal/general-panel))
(def account-panel (select-view classic/account-panel graphite/account-panel minimal/account-panel))
(defn appearance-panel [props]
  (scoped (fn [{:keys [design-system selections on-variant]}]
            [(case design-system
               :minimal minimal/appearance-panel
               :graphite graphite/appearance-panel
               classic/appearance-panel)
             (assoc props :selections selections :on-variant on-variant)])))

(defn button
  [{:keys [label variant size disabled? loading? on-click] :as options}]
  [primitives/button
   {:label label
    :variant variant
    :size size
    :disabled? disabled?
    :loading? loading?
    :on-click on-click
    :attrs (dissoc options :label :variant :size :disabled? :loading? :on-click)}])

(def tabs primitives/tabs)

(def settings-shell (select-view classic/settings-shell graphite/settings-shell minimal/settings-shell))
(def current-machine (select-view classic/current-machine graphite/current-machine minimal/current-machine))
(def notification (select-view classic/notification graphite/notification minimal/notification))
(def admin (select-view classic/admin graphite/admin minimal/admin))
(def admin-threads (select-view classic/admin-threads graphite/admin-threads minimal/admin-threads))
(def admin-thread-index (select-view classic/admin-thread-index graphite/admin-thread-index minimal/admin-thread-index))
(def settings-preview (select-view classic/settings-preview graphite/settings-preview minimal/settings-preview))
