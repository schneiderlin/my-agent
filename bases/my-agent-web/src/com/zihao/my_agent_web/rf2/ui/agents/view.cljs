(ns com.zihao.my-agent-web.rf2.ui.agents.view
  (:require [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.agents.event :as event]
            [com.zihao.my-agent-web.rf2.ui.agents.model :as model]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
            [re-frame.core :as rf]))

(defn- agent-row [t dispatch {:keys [id name builtin]} default? confirming? disabled?]
  [:li (sx/merge-attrs {:data-agent-id id :data-builtin (str (boolean builtin))}
                       :settingsDirectoryRow)
   [:span (sx/attrs :settingsDirectoryCopy)
    [:strong name]
    [:span (t (cond (and default? builtin) :agents/built-in-default
                    builtin :agents/built-in
                    :else :agents/custom))]]
   [:div (sx/attrs :providerActions)
    (if confirming?
      [:<>
       [:span {:role "status"} (t :agents/delete-confirm name)]
       [ds/button {:label (t :agents/delete) :variant :danger :disabled? disabled?
                   :data-action "agents/confirm-delete" :on-click #(dispatch [event/delete-id id])}]
       [ds/button {:label (t :common/cancel) :disabled? disabled?
                   :data-action "agents/cancel-delete" :on-click #(dispatch [event/cancel-delete-id])}]]
      [:<>
       [ds/button {:label (t (if builtin :agents/view :common/edit)) :disabled? disabled?
                   :data-action (if builtin "agents/view" "agents/edit")
                   :on-click #(dispatch [event/edit-id (if builtin :inspect :edit) id])}]
       (if builtin
         [ds/button {:label (t :agents/copy) :disabled? disabled?
                     :data-action "agents/copy" :on-click #(dispatch [event/edit-id :copy id])}]
         [ds/button {:label (t :agents/delete) :variant :danger :disabled? disabled?
                     :data-action "agents/delete" :on-click #(dispatch [event/delete-id id])}])])]])

(defn- tool-fields [t tools selected disabled?]
  [:fieldset (sx/merge-attrs {:disabled disabled?} :effortField)
   [:legend (sx/attrs :fieldLegend) (t :agents/tools)]
   (if (seq tools)
     [:ul (sx/attrs :settingsDirectoryList)
      (for [{:keys [id description]} tools]
        ^{:key id}
        [:li
         [:label (sx/attrs :settingsDirectoryRow)
          [:span (sx/attrs :settingsDirectoryCopy) [:strong id] [:span description]]
          [:input {:type "checkbox" :name "tool" :value id :default-checked (contains? selected id)}]]])]
     [:p (sx/attrs :fieldHint) (t :agents/no-tools)])])

(defn- editor [t dispatch {:keys [mode id source-id prompt tool-ids] agent-name :name} tools disabled? pending?]
  (let [inspect? (= :inspect mode)
        copy? (= :copy mode)
        selected (set tool-ids)]
    [:form (sx/merge-attrs
            {:data-agent-editor (name mode)
             :aria-busy (boolean pending?)
             :on-submit (fn [e]
                          (.preventDefault e)
                          (when-not (or inspect? disabled?)
                            (let [values (js/FormData. (.-currentTarget e))]
                              (dispatch [event/save-id {:name (.get values "name")
                                                        :prompt (.get values "prompt")
                                                        :tool-ids (vec (array-seq (.getAll values "tool")))}]))))}
            :customProviderModelEditor)
     [:h3 (sx/attrs :settingsSectionTitle)
      (t (case mode :new :agents/new :copy :agents/copy :edit :agents/edit :agents/view))]
     (when (and copy? (= "learn-teach" source-id))
       [:p (sx/attrs :fieldHint) (t :agents/learning-copy-note)])
     (when (and inspect? (= "learn-teach" id))
       [:p (sx/attrs :fieldHint) (t :agents/learning-built-in-note)])
     [:label (sx/attrs :customProviderField)
      [:span (sx/attrs :customProviderFieldLabel) (t :agents/name)]
      [:input (sx/merge-attrs {:type "text" :name "name" :required true :read-only inspect?
                              :max-length model/name-limit
                              :disabled disabled? :auto-focus (not inspect?)
                              :default-value (if copy? (t :agents/copy-name agent-name) agent-name)}
                             :field)]]
     [:label (sx/attrs :customProviderField)
      [:span (sx/attrs :customProviderFieldLabel) (t :agents/prompt)]
      [:textarea (sx/merge-attrs {:name "prompt" :rows 7 :required true :read-only inspect?
                                 :max-length model/prompt-limit
                                 :disabled disabled? :default-value prompt}
                                :field)]]
     [tool-fields t (if inspect? (filterv #(contains? selected (:id %)) tools) tools)
      selected (or inspect? disabled?)]
     [:div (sx/attrs :providerActions)
      (when-not inspect?
        [ds/button {:label (t (if pending? :common/saving :common/save)) :variant :primary
                    :type "submit" :data-action "agents/save" :disabled? disabled?}])
      [ds/button {:label (t (if inspect? :common/close :common/cancel))
                  :data-action "agents/close-editor" :disabled? pending?
                  :on-click #(dispatch [event/edit-id nil])}]]]))

(defn render [t {:keys [status agents tools default-agent-id]} {:keys [draft pending error notice confirm-delete]} dispatch]
  (let [loading? (contains? #{nil :loading} status)
        disabled? (or (some? pending) (not= :success status))
        edit-gone? (and (= :edit (:mode draft)) (= :success status)
                        (not (some #(= (:id draft) (:id %)) agents)))]
    [:section {:data-settings-section "agents" :data-state (name (or status :loading)) :aria-busy loading?}
     [:header (sx/attrs :settingsSectionHeader)
      [:div (sx/merge-attrs {} :settingsTitleRow :settingsTitleRowResponsive)
       [:div
        [:h2 (sx/attrs :settingsTitle) (t :settings/agents)]
        [:p (sx/attrs :settingsIntro) (t :agents/intro)]]
       [ds/button {:label (t :agents/new) :variant :primary :data-action "agents/new"
                   :disabled? (or disabled? (some? draft) (some? confirm-delete))
                   :on-click #(dispatch [event/edit-id :new])}]]]
     (when (or error edit-gone?)
       [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError)
        (case error
          :agents/name-too-long (t error model/name-limit)
          :agents/prompt-too-long (t error model/prompt-limit)
          (t (or error :agents/gone)))])
     (when (or notice (and pending (not draft)))
       [:p (sx/merge-attrs {:role "status"} :settingsStatus)
        (t (if pending :agents/deleting notice))])
     (when draft
       ^{:key [(:mode draft) (:id draft) (:source-id draft)]}
       [editor t dispatch draft tools (or disabled? edit-gone?) (some? pending)])
     [:section (sx/attrs :settingsSection)
      (case status
        :success (when (empty? agents)
                   [:p (sx/attrs :settingsEmptyState) (t :agents/empty)])
        :error [:div
                [:p (sx/merge-attrs {:role "alert"} :settingsStatus :settingsStatusError) (t :agents/load-failed)]
                [ds/button {:label (t :common/try-again) :data-action "agents/retry"
                            :on-click #(dispatch [event/load-id])}]]
        [:p (sx/merge-attrs {:role "status"} :settingsStatus) (t :agents/loading)])
      (when (seq agents)
        [:ul (sx/attrs :settingsDirectoryList)
         (for [{:keys [id] :as agent} agents]
           ^{:key id}
           [agent-row t dispatch agent (= id default-agent-id) (= id confirm-delete)
            (or disabled? (some? draft) (and confirm-delete (not= id confirm-delete)))])])]]))

(def directory-id ::directory)
(def editor-id ::editor)
(def panel-id ::panel)

(rf/reg-sub directory-id (fn [db _] (get-in db model/directory-path)))
(rf/reg-sub editor-id (fn [db _] (get-in db model/editor-path)))

(rf/reg-view*
 panel-id
 (fn [_]
   (render (i18n/translator @(rf/subscribe (i18n/locale-query)))
           @(rf/subscribe [directory-id]) @(rf/subscribe [editor-id])
           (:dispatch (rf/capture-frame)))))

(def panel (rf/view panel-id))
