(ns com.zihao.my-agent-web.rf2.ui.settings.view
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.agent-config.view :as agent-config]
   [com.zihao.my-agent-web.rf2.ui.agents.view :as agents]
   [com.zihao.my-agent-web.rf2.ui.appearance.view :as appearance]
   [com.zihao.my-agent-web.rf2.ui.command-panel :as command-panel]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.knowledge.view :as knowledge]
   [com.zihao.my-agent-runner-state.interface :as runner-state]
   [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native-host]
   [com.zihao.my-agent-web.rf2.ui.plugins.view :as plugins]
   [com.zihao.my-agent-web.rf2.ui.providers.view :as providers]
   [com.zihao.my-agent-web.rf2.ui.settings.event :as event]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as model]
   [com.zihao.my-agent-web.rf2.ui.settings.sub :as sub]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [reagent.core :as r]))

(defn- sign-out!
  []
  (-> (chat-surface/post-json! "/auth/logout" {})
      (.then (fn [_] (.assign js/window.location "/")))))

(defn settings-panel [model actions t]
  [ds/conversation-settings (assoc (merge model actions) :t t)])

(defn general-panel [{:keys [dispatch] :as model} locale t]
  [ds/general-panel
   (assoc model
          :locale locale :t t :options (i18n/locale-options)
          :shortcut [command-panel/settings]
          :on-locale #(when dispatch (dispatch (i18n/set-locale-event %)))
          :on-enter-to-send #(when dispatch (dispatch [event/update-preference-id :enter-to-send? %]))
          :on-auto-thread-title #(when dispatch (dispatch [event/update-preference-id :auto-thread-title? %])))])

(defn account-panel [t]
  [ds/account-panel {:t t :on-sign-out sign-out!}])

(defn- invoke-native!
  ([action]
   (invoke-native! action nil))
  ([action payload]
   (-> (native-host/command! action payload)
       (.catch #(js/console.error "Native Runner action failed" %)))))

(defn notification-section
  [t settings set-enabled!]
  (r/with-let [pending?* (r/atom false)
               error?* (r/atom false)]
    [ds/notification
     (assoc (model/notification-preference settings)
            :t t :pending? @pending?* :error? @error?*
            :on-change (fn [enabled]
                         (reset! pending?* true)
                         (reset! error?* false)
                         (-> (set-enabled! enabled)
                             (.catch (fn [_] (reset! error?* true)))
                             (.finally #(reset! pending?* false)))))]))

(defn- portal-setting [t preview?]
  (r/with-let [url "/api/desktop/portal"
               state (r/atom {:pending? true})
               request! (fn [enabled]
                          (swap! state assoc :pending? true :error? false)
                          (-> (cond
                                preview? (js/Promise.resolve {:enabled (true? enabled)})
                                (nil? enabled) (chat-surface/get-json! url)
                                :else (chat-surface/post-json! url {:enabled enabled}))
                              (.then (fn [response]
                                       (if (boolean? (:enabled response))
                                         (reset! state {:enabled (:enabled response)})
                                         (reset! state {:error? true}))))
                              (.catch #(swap! state assoc :pending? false :error? true))))
               _ (request! nil)]
    (let [{:keys [enabled pending? error?]} @state]
      [:div {:data-setting-target "portal" :aria-busy pending?}
       [ds/preference-switch {:id "desktop-portal" :title (t :machine/portal)
                              :description (t :machine/portal-description)
                              :checked? (true? enabled) :disabled? (or pending? (nil? enabled))
                              :attrs {:data-action "desktop/set-portal"} :on-change request!}]
       (when error? [:p {:role "alert"} (t :machine/portal-error)])])))

(defn current-machine-panel
  [t {:keys [settings connection account update] :as native-host}]
  [ds/current-machine
   {:t t
    :machine native-host
    :just-connected? (runner-state/just-connected? native-host)
    :account-busy? (or (= :saving (:status settings))
                       (contains? #{:switching :confirming-sign-out :signing-out} (:status account)))
    :portal (when (:local? native-host) [portal-setting t (:portal-preview? native-host)])
    :notification [notification-section t settings
                   #(native-host/command! :set-notifications-enabled {:enabled %})]
    :actions {:reconnect #(invoke-native! (if (= :upgrade-required connection) :update-runner "authorize"))
              :authorize #(invoke-native! :authorize)
              :select-identity #(invoke-native! :select-identity {:server %1 :user-id %2})
              :add-account #(invoke-native! :add-account {:server (:server-url settings)})
              :switch-account #(invoke-native! :switch-account)
              :request-account-sign-out #(invoke-native! :request-account-sign-out)
              :cancel-account-sign-out #(invoke-native! :cancel-account-sign-out)
              :confirm-account-sign-out #(invoke-native! :confirm-account-sign-out)
              :remove-directory #(invoke-native! :directory-menu {:directory-id %})
              :add-directory #(invoke-native! :add-directory)
              :save-server-url #(invoke-native! :save-server-url {:server-url %})
              :set-diagnostic-logging #(invoke-native! :set-diagnostic-logging {:mode (keyword %)})
              :open-logs #(invoke-native! :open-logs)
              :open-runner-settings #(invoke-native! :open-runner-settings)
              :download-update #(invoke-native! :download-update)
              :cancel-download #(invoke-native! :cancel-download)
              :install-update #(invoke-native! :install-update)
              :check-for-updates #(invoke-native! :check-for-updates)
              :discard-update #(invoke-native! :discard-update)
              :open-notes #(invoke-native! :open-external-url {:url (:notes-url update)})}}])

(defn settings-shell
  [{:keys [sections native-host dispatch focus-target on-search-destination knowledge]
    :as render-model} section-id locale]
  (let [selected-id (model/selected-section sections section-id)
        t (i18n/translator locale)
        target (when (= selected-id section-id) focus-target)
        waiting? (and (= :settings/knowledge selected-id) (not (:slots knowledge)))]
    [ds/settings-shell
     {:t t :icon icons/icon
      :sections sections :selected-id selected-id
      :machine-available? (:available? native-host)
      :link-attrs route-event/link-attrs
      :close-attrs (route-event/link-attrs "/")
      :items (model/search-items sections t)
      :target target
      :focus-ready? (or (not waiting?) (:error knowledge))
      :status (when waiting?
                (t (if (:error knowledge) :settings/knowledge-load-error :settings/knowledge-loading)))
      :on-search (fn [href refocus!]
                   (let [{:keys [settings-section-id query]} (route/route-state href)]
                     (cond
                       (and (= section-id settings-section-id) (= target (:focus query))) (refocus!)
                       on-search-destination (on-search-destination href)
                       dispatch (dispatch [route-event/navigate-id href]))))
      :content
       (case selected-id
         :settings/agent [agent-config/settings-panel]
         :settings/agents [agents/panel]
         :settings/plugins [plugins/panel]
         :settings/general [general-panel render-model locale t]
         :settings/knowledge
         (when-let [slots (:slots knowledge)]
           ^{:key (:request-id knowledge)}
           [knowledge/settings-panel (:models knowledge) slots t (:knowledge-import? render-model)])
         :settings/providers [providers/settings-panel]
         :settings/current-machine [current-machine-panel t native-host]
         :settings/appearance [appearance/settings-panel render-model
                               #(dispatch [event/update-preference-id :design-system %]) t]
         :settings/account [account-panel t]
         nil)}]))

(def panel-id ::panel)

(rf/reg-view*
 panel-id
 {:doc "Unified settings workspace with capability-selected sections."}
 (fn [_]
   (let [{:keys [settings-section-id query]} @(rf/subscribe [route-event/route-id])]
     (settings-shell (assoc @(rf/subscribe [sub/render-model-id])
                            :dispatch (:dispatch (rf/capture-frame))
                            :focus-target (:focus query))
                     settings-section-id
                     @(rf/subscribe (i18n/locale-query))))))

(def panel (rf/view panel-id))
