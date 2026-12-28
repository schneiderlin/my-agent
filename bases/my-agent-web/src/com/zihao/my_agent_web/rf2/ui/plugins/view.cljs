(ns com.zihao.my-agent-web.rf2.ui.plugins.view
  (:require [com.zihao.design-system.interface.controls :as controls]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.plugins.event :as event]
            [com.zihao.my-agent-web.rf2.ui.plugins.model :as model]
            [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as picker]
            [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(defn- runner-message [status error]
  (case status
    :offline :plugins/offline
    :loading :plugins/loading-runner
    :error (case error
             :runner_upgrade_required :plugins/upgrade
             :runner_offline :plugins/offline
             :plugins/runner-error)
    nil))

(defn- plugin-row [t runner status {:keys [id name description version] :as plugin} dispatch]
  (let [state (model/install-state runner status plugin)]
    [:div (sx/attrs :settingsPreferenceRow)
     [:div (sx/attrs :settingsPreferenceCopy)
      [:h3 (sx/attrs :settingsPreferenceTitle) name]
      [:p (sx/attrs :settingsPreferenceDescription) description]
      [:span (sx/attrs :settingsPreferenceDescription)
       (if (= :different-version state) (str (t :plugins/installed) " · v" (get (:installed status) id))
           (str "v" version))]]
     (case state
       :installed [:span {:role "status"} (t :plugins/installed)]
       :unsupported [:span (sx/attrs :settingsPreferenceDescription) (t :plugins/unsupported)]
       :different-version nil
       [ds/button {:label (t (if (= :installing state) :plugins/installing :plugins/install))
                   :variant :secondary :disabled? (not= :install state)
                   :loading? (= :installing state)
                   :on-click #(dispatch [event/install-id id])}])]))

(defn- plugin-list [t plugins runner status dispatch]
  (r/with-let [query (r/atom "")]
    (let [matches (model/search-plugins t plugins @query)]
      [:section (sx/attrs :settingsSection)
       [:div (sx/merge-attrs {} :settingsSectionHeading :settingsTitleRow :settingsTitleRowResponsive)
        [:h2 (sx/attrs :settingsSectionTitle) (t :plugins/official)]
        [controls/text-field {:id "plugin-search" :type "search" :value @query
                              :placeholder (t :plugins/search)
                              :input-attrs {:aria-label (t :plugins/search)}
                              :on-change #(reset! query (.. % -target -value))}]]
       (if (seq matches)
         (for [plugin matches]
           ^{:key (:id plugin)} [plugin-row t runner status plugin dispatch])
         [:p (sx/merge-attrs {:role "status"} :settingsSectionDescription) (t :plugins/no-results)])])))

(defn render [t {:keys [catalogue selected-id by-runner]} runners dispatch]
  (let [runner (picker/selected-runner runners selected-id)
        status (get by-runner selected-id)
        runner-state (model/runner-state runner status)
        message (runner-message runner-state (:error status))]
    [:section {:data-settings-section "plugins"}
     [:header (sx/attrs :settingsSectionHeader)
      [:div
       [:h2 (sx/attrs :settingsTitle) (t :settings/plugins)]
       [:p (sx/attrs :settingsIntro) (t :plugins/intro)]]]
     (case (:status catalogue)
       :ready
       (if (empty? (:plugins catalogue))
         [:p (sx/merge-attrs {:role "status"} :settingsSectionDescription) (t :plugins/empty)]
         [:<>
          [:section (sx/attrs :settingsSection)
           (if (seq runners)
             [ds/settings-select {:id "plugin-runner" :label (t :plugins/runner) :show-label? true
                                  :value (or (:id runner) "")
                                  :options (into [{:value "" :label (t :plugins/choose-runner) :disabled? true}]
                                                 (map (fn [{:keys [id display-name online?]}]
                                                        {:value id :label (str (or display-name id)
                                                                               (when-not online? (str " · " (t :plugins/offline-label))))}))
                                                 runners)
                                  :on-select #(dispatch [event/select-id %])}]
             [:p (sx/attrs :settingsSectionDescription) (t :plugins/no-runners)])
           (when (and (seq runners) message)
             [:p (sx/merge-attrs {:role "status"} :settingsStatus) (t message)])
           (when (= :error runner-state)
             [ds/button {:label (t :plugins/retry) :variant :secondary
                         :on-click #(dispatch [event/select-id selected-id])}])
           (when (and (= :ready runner-state) (:error status))
             [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
              (t (case (:error status)
                   :runner_offline :plugins/offline
                   :runner_upgrade_required :plugins/upgrade
                   :plugin_platform_unsupported :plugins/unsupported
                   :plugin_install_conflict :plugins/conflict
                   :plugin_install_busy :plugins/busy
                   :plugins/install-error))])]
          [plugin-list t (:plugins catalogue) runner status dispatch]])
       :error [:div (sx/attrs :settingsSection)
               [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError) (t :plugins/catalogue-error)]
               [ds/button {:label (t :plugins/retry) :variant :secondary
                           :on-click #(dispatch [event/load-id])}]]
       [:p (sx/merge-attrs {:role "status"} :settingsSectionDescription) (t :plugins/loading)])]))

(rf/reg-sub
 ::state
 (fn [db _] [(get-in db model/path) (model/runners db)]))

(rf/reg-view*
 ::panel
 (fn [_]
   (let [[state runners] @(rf/subscribe [::state])]
     [render (i18n/translator @(rf/subscribe (i18n/locale-query))) state runners
      (:dispatch (rf/capture-frame))])))

(def panel (rf/view ::panel))
