(ns com.zihao.my-agent-minimal-ui.thread-list.view
  (:require
   [com.zihao.my-agent-minimal-ui.controls :refer [button combobox]]
   [com.zihao.my-agent-minimal-ui.shell-style :as sx]
   [com.zihao.my-agent-minimal-ui.thread-selector.view :as thread-selector]
   [com.zihao.re-frame-component.interface :as rf-component]))

(defn- reasoning-effort-field
  [t {:keys [efforts selected-effort effort-action on-effort]}]
  (when (seq efforts)
    [:fieldset (sx/attrs :effortField)
     [:legend (sx/attrs :fieldLegend) (t :thread/reasoning-effort)]
     [:div (sx/attrs :effortOptions)
      (doall
       (for [{:keys [effort label]} efforts
             :let [selected? (= effort selected-effort)]]
         ^{:key effort}
         [:button
          (sx/merge-attrs
           {:type "button"
            :role "radio"
            :aria-checked (str selected?)
            :data-action effort-action
            :data-effort effort
            :data-selected (str selected?)
            :on-click #(on-effort effort)}
           :effortOption
           (when selected? :effortOptionSelected))
          label]))]
     [:p (sx/attrs :fieldHint) (t :thread/reasoning-effort-fixed)]]))

(defn- agent-field [t {:keys [agent on-retry-agents]}]
  (let [{:keys [status stale? locked? hint value items disabled? action on-select]} agent]
    [:<>
     [combobox
      {:id "rf2-new-thread-agent"
       :label (t :thread/agent-label)
       :show-label? true
       :show-trigger? true
       :items items
       :value value
       :placeholder (t :thread/filter-agents)
       :empty-label (t :thread/no-agents-match)
       :disabled? disabled?
       :attrs (cond-> {:data-action action}
                stale? (assoc :aria-invalid true :aria-describedby "rf2-new-thread-agent-error"))
       :on-select on-select}]
     (when hint
       [:p (sx/merge-attrs {:data-field "runtime-agent-hint"} :fieldHint) hint])
     (when stale?
       [:p (sx/merge-attrs {:id "rf2-new-thread-agent-error" :role "alert"} :error)
        (t :thread/agent-unavailable)])
     (case status
       :error [:div
               [:p (sx/merge-attrs {:role "alert"} :error) (t :agents/load-failed)]
               [button {:label (t :common/try-again) :on-click on-retry-agents}]]
       :success (when (and (empty? items) (not stale?))
                  [:p (sx/attrs :fieldHint) (t :thread/no-agents-available)])
       (when (and disabled? (not locked?))
         [:p (sx/merge-attrs {:role "status"} :fieldHint) (t :agents/loading)]))]))

(defn- folder-status-line [t {:keys [status offline?]}]
  (cond
    (= :syncing status)
    [:p (sx/merge-attrs {:role "status" :aria-live "polite" :data-folder-status "syncing"} :fieldHint)
     (t :folder/syncing)]

    (= :timeout status)
    [:p (sx/merge-attrs {:role "status" :aria-live "polite" :data-folder-status "timeout"} :fieldHint)
     (t :folder/sync-timeout)]

    (= :error status)
    [:p (sx/merge-attrs {:role "alert" :data-folder-status "error"} :error)
     (t :folder/picker-failed)]

    offline?
    [:p (sx/merge-attrs {:role "status" :data-folder-status "offline"} :fieldHint)
     (t :folder/local-runner-offline)]))

(defn- folder-field
  [t {:keys [new-thread-modal workdir-items has-workdirs? workdir-action on-workdir
             no-workdirs? local-folder-picker add-local-folder-action on-add-local-folder
             add-action on-add]}]
  (let [workdir-id (:workdir-id new-thread-modal)
        {:keys [available? offline? has-selected-runner? status disabled?]} local-folder-picker
        picking? (= :picking status)
        syncing? (= :syncing status)]
    (if no-workdirs?
      [:div (sx/merge-attrs {:data-region "new-thread-folder"
                             :data-folder-state (cond
                                                  syncing? "syncing"
                                                  picking? "picking"
                                                  (= :timeout status) "timeout"
                                                  (and available? offline?) "local-offline"
                                                  available? "local-empty"
                                                  has-selected-runner? "remote-empty"
                                                  :else "no-online-runner")}
                            :fieldGroup)
       [:span (sx/attrs :fieldLabel) (t :folder/label)]
       [:div (sx/attrs :folderEmptyState)
        (cond
          syncing?
          [:p (sx/merge-attrs {:role "status" :aria-live "polite" :data-folder-status "syncing"} :folderEmptyCopy)
           (t :folder/syncing)]

          (= :timeout status)
          [:<>
           [:p (sx/merge-attrs {:role "status" :aria-live "polite" :data-folder-status "timeout"} :folderEmptyCopy)
            (t :folder/sync-timeout)]
           (when on-add-local-folder
             [button {:label (t :folder/choose)
                      :variant :secondary
                      :size :sm
                      :data-action add-local-folder-action
                      :on-click on-add-local-folder}])]

          available?
          [:<>
           [:p (sx/attrs :folderEmptyCopy)
            (t (if offline? :folder/local-runner-offline :folder/none-available-local))]
           [button {:label (t (if picking? :folder/choosing :folder/choose))
                    :variant :primary
                    :size :sm
                    :disabled? (boolean disabled?)
                    :loading? picking?
                    :data-action add-local-folder-action
                    :on-click on-add-local-folder}]
           (when (= :error status)
             [:p (sx/merge-attrs {:role "alert" :data-folder-status "error"} :error)
              (t :folder/picker-failed)])]

          :else
          [:p (sx/attrs :folderEmptyCopy)
           (t (if has-selected-runner? :folder/none-available-remote :folder/no-online-runner))])]]
      [:div (sx/merge-attrs {:data-region "new-thread-folder"
                             :data-folder-state (cond
                                                  syncing? "syncing"
                                                  picking? "picking"
                                                  (= :timeout status) "timeout"
                                                  (= :error status) "error"
                                                  :else "ready")}
                            :fieldGroup)
       [:div (sx/attrs :fieldHeaderRow)
        [:label (sx/merge-attrs {:for "rf2-new-thread-workdir-input"} :fieldLabel) (t :folder/label)]
        (when (and has-workdirs? available?)
          [:button
           (sx/merge-attrs
            {:type "button"
             :disabled (boolean disabled?)
             :aria-busy (or picking? syncing?)
             :data-action add-local-folder-action
             :data-state (cond picking? "picking" syncing? "syncing" disabled? "disabled" :else "ready")
             :on-click on-add-local-folder}
            :fieldHeaderAction)
           (t (if picking? :folder/choosing :folder/add-inline))])]
       [combobox
        {:id "rf2-new-thread-workdir"
         :label (t :folder/label)
         :show-label? false
         :items workdir-items
         :value (or workdir-id "")
         :placeholder (t :folder/none-selected)
         :attrs {:data-action workdir-action}
         :on-select on-workdir}]
       (when (and available? (or status offline?))
         (folder-status-line t local-folder-picker))
       (when on-add
         [:button (sx/merge-attrs {:type "button" :data-action add-action :on-click on-add}
                                  :linkButton)
          (t :folder/new)])])))

(defn new-thread
  [{:keys [t icon runner-picker profile-selector
           new-thread-modal model-items runners runner-picker-open?
           show-runner? show-model? show-presets? show-runtime-models? show-profile?
           preset-resource create-disabled? create-error close-action on-close
           on-runner model-action on-model on-retry-presets on-preset on-profile
           runtime-model-action on-runtime-model runtime-efforts selected-runtime-effort
           runtime-effort-action on-runtime-effort
           create-action on-create] :as props}]
  (let [{:keys [model-id runner-id]} new-thread-modal]
    (rf-component/popup-frame
     (list
      [:header (sx/attrs :modalHeader)
       [:h3#rf2-new-thread-modal-title (sx/attrs :modalTitle) (t :thread/new-title)]
       [:button
        (sx/merge-attrs
         {:type "button"
          :aria-label (t :common/close)
          :data-action close-action
          :on-click on-close}
         :iconButton :iconButtonHover)
        (icon :x {:size 14})]]
      [:div (sx/attrs :modalBody)
       (when-let [picker (:runtime-picker props)] [combobox picker])
       (when-let [picker (:identity-picker props)] [combobox picker])
       [agent-field t props]
       (when-let [picker (:environment-picker props)] [combobox picker])
       (when show-runner?
         [runner-picker
          {:id "rf2-new-thread-runner"
           :label (t :agent/runner)
           :runners runners
           :selected-id runner-id
           :default-open? runner-picker-open?
           :on-select on-runner
           :t t}])
       (when show-model?
         [:<>
          [combobox
           {:id "rf2-new-thread-model"
            :label (t :thread/model-label)
            :show-label? true
            :items model-items
            :value (or model-id "")
            :placeholder (t :thread/filter-models)
            :empty-label (t :thread/no-models-match)
            :attrs {:data-action model-action}
            :on-select on-model}]
          (reasoning-effort-field t props)])
       (when show-presets?
         (let [{:keys [presets error]} preset-resource]
           (cond
             error [:div (sx/attrs :fieldHint)
                    [:span {:role "alert"} error]
                    [:button {:type "button" :on-click on-retry-presets} "↻"]]
             (seq presets) [combobox
                            {:id "rf2-new-thread-agent-preset"
                             :label (t :thread/dsh-preset)
                             :show-label? true
                             :items (mapv (fn [{:keys [id name]}] {:value id :label (or name id)}) presets)
                             :value (:preset-id new-thread-modal)
                             :on-select on-preset}]
             (some? presets) [:p (sx/attrs :fieldHint) (t :thread/dsh-presets-empty)]
             :else [:p (sx/merge-attrs {:role "status"} :fieldHint) (t :agents/loading)])))
       (when show-runtime-models?
         (let [{:keys [models error]} preset-resource]
           (cond
             error [:div (sx/attrs :fieldHint)
                    [:span {:role "alert"} error]
                    [:button {:type "button" :on-click on-retry-presets} "↻"]]
             (seq models) [:<>
                           [combobox
                            {:id "rf2-new-thread-agy-model"
                             :label (t :thread/model-label)
                             :show-label? true
                             :items (mapv (fn [{:keys [id name]}]
                                            {:value id :label (or name id) :keywords [id]})
                                          models)
                             :value (or (:runtime-model new-thread-modal) "")
                             :placeholder (t :thread/filter-models)
                             :empty-label (t :thread/no-models-match)
                             :attrs {:data-action runtime-model-action}
                             :on-select on-runtime-model}]
                           (reasoning-effort-field t {:efforts runtime-efforts
                                                      :selected-effort selected-runtime-effort
                                                      :effort-action runtime-effort-action
                                                      :on-effort on-runtime-effort})]
             (some? models) [:p (sx/attrs :fieldHint) (t :thread/agy-models-empty)]
             :else [:p (sx/merge-attrs {:role "status"} :fieldHint) (t :agents/loading)])))
       (when show-profile?
         [profile-selector
          {:value (:execution-profile new-thread-modal)
           :on-change on-profile}])
       (when (:show-workdir? props)
         [folder-field t props])
       (when create-error
         [:div (sx/merge-attrs {:role "alert"} :error) create-error])]
      [:footer (sx/attrs :modalFooter)
       [button
        {:label (t :common/cancel)
         :data-action close-action
         :on-click on-close}]
       [button
        {:label (t :thread/create)
         :variant :primary
         :disabled? create-disabled?
         :data-action create-action
         :on-click on-create}]])
     :overlay-attrs (sx/merge-attrs {:data-modal "new-thread"
                                     :data-state "open"}
                                    :modalOverlay)
     :on-dismiss on-close
     :panel-attrs (sx/merge-attrs {:aria-labelledby "rf2-new-thread-modal-title"
                                   :data-modal "new-thread"
                                   :data-state "open"}
                                  :modal))))

(defn- add-workdir
  [{:keys [t icon add-workdir-modal close-action on-close path-action on-path
           name-action on-name create-action on-create]}]
  (let [{:keys [path name error]} add-workdir-modal]
    (rf-component/popup-frame
     (list
      [:header (sx/attrs :modalHeader)
       [:h3#rf2-add-workdir-modal-title (sx/attrs :modalTitle) (t :folder/add)]
       [:button
        (sx/merge-attrs
         {:type "button"
          :aria-label (t :common/close)
          :data-action close-action
          :on-click on-close}
         :iconButton :iconButtonHover)
        (icon :x {:size 14})]]
      [:div (sx/attrs :modalBody)
       [:label (sx/merge-attrs {:for "rf2-add-workdir-path"} :label)
        [:span (t :folder/path)]
        [:input#rf2-add-workdir-path
         (sx/merge-attrs
          {:type "text"
           :value (or path "")
           :data-action path-action
           :on-change #(on-path (.. % -target -value))}
          :field)]]
       [:label (sx/merge-attrs {:for "rf2-add-workdir-name"} :label)
        [:span (t :folder/name)]
        [:input#rf2-add-workdir-name
         (sx/merge-attrs
          {:type "text"
           :value (or name "")
           :data-action name-action
           :on-change #(on-name (.. % -target -value))}
          :field)]]
       (when error
         [:div (sx/merge-attrs {:data-state "error"} :error)
          (if (keyword? error) (t error) error)])]
      [:footer (sx/attrs :modalFooter)
       [button
        {:label (t :common/cancel)
         :data-action close-action
         :on-click on-close}]
       [button
        {:label (t :folder/add)
         :variant :primary
         :data-action create-action
         :on-click on-create}]])
     :overlay-attrs (sx/merge-attrs {:data-modal "add-workdir"
                                     :data-state "open"}
                                    :modalOverlay)
     :on-dismiss on-close
     :panel-attrs (sx/merge-attrs {:aria-labelledby "rf2-add-workdir-modal-title"
                                   :data-modal "add-workdir"
                                   :data-state "open"}
                                  :modal))))

(defn- nav-link [icon attrs route-id mark title]
  [:a
   (sx/merge-attrs
    (assoc attrs :data-action (str "navigation/open-" route-id) :data-route-id route-id)
    :accountNavLink)
   (icon mark {:size 16})
   title])

(defn panel
  [{:keys [t icon mobile? selector on-thread-open navigation knowledge-graph-link admin-link settings-link
           new-thread-props add-workdir-props]}]
  [:<>
   [:div (sx/merge-attrs {:data-region "thread-list-surface"}
                         (if mobile? :mobileListPage :threadIndex))
    ((or navigation identity)
     [thread-selector/panel
      (assoc selector :workdir-filter-component combobox
             :on-thread-open (when-not mobile? on-thread-open)
             :thread-preview-enabled? (not mobile?)
             :show-row-meta? false
             :group-create-on-hover? (not mobile?)
             :row-actions-on-hover? (not mobile?))])
    (when (or knowledge-graph-link admin-link settings-link)
      [:nav (sx/attrs :accountNav)
       (rf-component/disclosure
        {:attrs (sx/attrs :accountNavDisclosure)
         :button-attrs (sx/merge-attrs {:data-action "navigation/toggle-more"} :accountNavToggle)
         :trigger-children [(rf-component/disclosure-chevron (sx/attrs :disclosureGlyph)) (t :nav/more)]
         :panel-children
         [[:div (sx/attrs :accountNavItems)
           (when knowledge-graph-link
             [nav-link icon knowledge-graph-link "knowledge-graph" :share-2 (t :nav/knowledge-graph)])
           (when admin-link [nav-link icon admin-link "admin" :user (t :nav/admin)])
           (when settings-link [nav-link icon settings-link "settings" :settings (t :nav/settings)])]]})])]
   (when new-thread-props [new-thread new-thread-props])
   (when add-workdir-props [add-workdir add-workdir-props])])
