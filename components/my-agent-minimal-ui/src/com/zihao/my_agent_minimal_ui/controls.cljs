(ns com.zihao.my-agent-minimal-ui.controls
  (:require [com.zihao.my-agent-minimal-ui.shell-style :as sx]
            [com.zihao.my-agent-minimal-ui.shared-attrs :refer [recipe-attrs]]
            [com.zihao.design-system.interface.controls :as primitives]
            [com.zihao.re-frame-component.interface :as behavior]
            [com.zihao.re-frame-component.interface.controls :as c]
            [com.zihao.re-frame-component.ui.shortcut :as shortcut]
            [reagent.core :as r]))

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

(defn- public-attrs
  "Keep semantic/behavioral attributes public without exposing styling hooks."
  [attrs]
  (dissoc attrs :class :className :style))

(defn preference-switch
  "A labeled boolean preference: one row, one switch, one description.

  The switch itself comes from the shared `re-frame-component` switch, so this
  function owns the settings-row layout and the two painted parts, nothing about
  how a press, Space, focus or form participation works.

  Parameters:
  - `options` — row options:
    - `:id` — element id of the switch; the title labels it and the description
      is wired through `aria-describedby`.
    - `:title` — short name of the setting; keep it the same in both states.
    - `:description` — optional explanation, typically the copy for the current
      value.
    - `:checked?` — whether the switch is on.
    - `:disabled?` — optional; blocks presses and focus.
    - `:on-change` — function of the next boolean.
    - `:attrs` — optional data attributes for the switch element.

  Returns: hiccup for the row."
  [{:keys [id title description checked? disabled? on-change attrs]}]
  [:label (assoc (recipe-attrs :settingsPreferenceRow) :for id)
   [:span (recipe-attrs :settingsPreferenceCopy)
    [:strong (recipe-attrs :settingsPreferenceTitle) title]
    (when description
      [:span (assoc (recipe-attrs :settingsPreferenceDescription) :id (str id "-description"))
       description])]
   [behavior/switch {:id id
                     :checked? checked?
                     :disabled? disabled?
                     :on-change on-change
                     :attrs (merge (recipe-attrs :settingsSwitchTrack)
                                   (public-attrs attrs)
                                   (when description {:aria-describedby (str id "-description")}))
                     :thumb-attrs (recipe-attrs :settingsSwitchThumb)}]])

(defn settings-command
  [{:keys [items label empty-label on-select]}]
  [behavior/command
   {:items items :on-select on-select :empty-label empty-label
    :attrs (recipe-attrs :settingsSearch)
    :part-attrs {:content (recipe-attrs :settingsPickerPopup :settingsSearchResults)
                 :list (recipe-attrs :settingsPickerList)
                 :item (recipe-attrs :settingsPickerItem)
                 :empty (recipe-attrs :settingsPickerEmpty)
                 :description (recipe-attrs :settingsPickerDescription)}
    :input-attrs (merge (recipe-attrs :settingsPickerInput)
                        {:aria-label label :placeholder label :data-action "settings/search"})}])

(defn command-panel [{:keys [label placeholder items item-icon command-label thread-label
                             filter-items empty-label on-select on-close on-query on-expand]}]
  [behavior/popup-frame
   [:div (recipe-attrs :dialogBody)
    [behavior/command
     {:items items :filter-items filter-items :show-idle? true :on-select on-select :empty-label empty-label
      :on-query on-query :on-expand on-expand
      :groups [{:id :command :label command-label :hint ">"} {:id :thread :label thread-label}]
      :item-group :kind :item-icon item-icon
      :attrs {:filter "contains"}
      :input-attrs (merge (recipe-attrs :settingsPickerInput)
                          {:aria-label placeholder :placeholder placeholder
                           :ref (fn [node] (when node (.focus node)) nil)})
      :part-attrs {:list (recipe-attrs :settingsPickerList)
                   :item (recipe-attrs :settingsPickerItem)
                   :empty (recipe-attrs :settingsPickerEmpty)}}]]
   :on-dismiss on-close
   :overlay-attrs (merge (recipe-attrs :dialogOverlay)
                         {:on-click (fn [e] (when (= (.-target e) (.-currentTarget e)) (on-close e)))})
   :panel-attrs (merge (recipe-attrs :dialogPanel) {:aria-label label :data-region "command-panel"})])

(defn combobox
  [{:keys [id label show-label? compact? placeholder items value disabled?
           default-open? empty-label on-select attrs variant show-trigger?]}]
  (let [;; An empty application value can be a real option (e.g. All folders).
        encode #(when (some? %) (str "item:" %))
        filter? (= variant :filter)
        trigger? (or filter? show-trigger?)]
    [:div (recipe-attrs :fieldGroup (when filter? :filterComboboxWidth))
     (when show-label?
       [:label (merge (recipe-attrs :fieldLabel) {:for (str id "-input")}) label])
     [behavior/combobox
      {:attrs {:id id}
       :items (mapv #(update % :value encode) items)
       :value (encode value) :disabled? disabled? :default-open? default-open?
       :on-select (when on-select #(on-select (subs % 5)))
       :empty-label empty-label
       :icon (when trigger?
               [:svg {:width 14 :height 14 :viewBox "0 0 16 16" :aria-hidden true
                      :fill "none" :stroke "currentColor" :stroke-width 1.5}
                [:path {:d "m4 6 4 4 4-4"}]])
       :part-attrs {:control (when trigger? (recipe-attrs :filterComboboxControl))
                    :trigger (when trigger? (merge (recipe-attrs :filterComboboxTrigger) {:aria-label label}))
                    :description (when filter? (recipe-attrs :settingsPickerDescription :filterComboboxDescription))
                    :content (recipe-attrs :settingsPickerPopup :settingsSelectPopup)
                    :list (recipe-attrs :settingsPickerList)
                    :item (recipe-attrs :settingsPickerItem :settingsSelectItem (when filter? :filterComboboxItem))
                    :empty (recipe-attrs :settingsPickerEmpty)}
       :input-attrs (merge (if filter?
                             (recipe-attrs :field :filterComboboxInput)
                             (recipe-attrs :settingsPickerInput
                                           (when compact? :settingsModelInput)
                                           (when trigger? :filterComboboxInput)))
                           {:aria-label label :placeholder placeholder}
                           (public-attrs attrs))}]]))

(defn settings-select
  [{:keys [id label show-label? value options disabled? on-select trigger-attrs]}]
  [:div (recipe-attrs :fieldGroup (when show-label? :settingsLabeledSelect))
   (when show-label?
     [:span (recipe-attrs :fieldLabel) label])
   [behavior/select
    {:items options :value value :disabled? disabled? :on-select on-select
     :trigger-attrs (merge (recipe-attrs :settingsPickerInput :settingsSelectTrigger)
                           {:id id :aria-label label} (public-attrs trigger-attrs))
     :part-attrs {:content (recipe-attrs :settingsPickerPopup :settingsSelectPopup)
                  :list (recipe-attrs :settingsPickerList)
                  :item (recipe-attrs :settingsPickerItem :settingsSelectItem)}
     :icon [:svg {:width 14 :height 14 :viewBox "0 0 16 16" :aria-hidden true
                  :fill "none" :stroke "currentColor" :stroke-width 1.5}
            [:path {:d "m4 6 4 4 4-4"}]]}]])

(defn form-select [{:keys [field label default-value options]}]
  (r/with-let [draft (r/atom nil)]
    (let [current (or @draft default-value)
          value (if (some #(= current (:value %)) options) current (:value (first options)))]
      [:<>
       [settings-select {:label label :show-label? true :options options
                         :value value :disabled? (empty? options)
                         :on-select #(reset! draft %)}]
       [c/input {:type "hidden" :name (name field) :value (or value "")}]])))

(defn shortcut-field [{:keys [value on-save t default-shortcut]}]
  (r/with-let [draft* (r/atom nil)
               restore-focus? (volatile! false)
               trigger-ref (fn [node]
                             (when (and node @restore-focus?)
                               (vreset! restore-focus? false)
                               (.focus node))
                             nil)
               capture-ref (fn [node] (when node (.focus node)) nil)
               stop! (fn []
                       (vreset! restore-focus? true)
                       (reset! draft* nil))]
    (let [{:keys [candidate invalid?] :as draft} @draft*
          recording? (some? draft)
          save! (fn [] (on-save candidate) (stop!))]
      [:div (sx/merge-attrs {:data-region "shortcut-setting"} :settingsPreferenceRow :appearanceSelectRow)
       [:span (sx/attrs :settingsPreferenceCopy)
        [:strong (sx/attrs :settingsPreferenceTitle) (t :command/shortcut)]
        [:span (sx/merge-attrs {:role "status"} :settingsPreferenceDescription)
         (t (if invalid? :command/invalid-shortcut :command/shortcut-help))]]
       (if recording?
         [:div (sx/merge-attrs
                {:data-recording "true"
                 :on-key-down (fn [e]
                                (when (and (= "Escape" (.-key e)) (not (.-isComposing e)))
                                  (.preventDefault e)
                                  (.stopPropagation e)
                                  (stop!)))}
                :settingsHeaderActions)
          [:div (sx/merge-attrs
                 {:data-action "shortcut/capture" :tab-index -1 :ref capture-ref
                  :on-key-down (fn [e]
                                 (let [key (.-key e)]
                                   (when-not (or (#{"Tab" "Escape"} key) (.-isComposing e))
                                     (.preventDefault e)
                                     (.stopPropagation e)
                                     (when-not (or (.-repeat e) (#{"Alt" "Shift" "Control" "Meta"} key))
                                       (if (and (= "Enter" key) (not (or (.-metaKey e) (.-ctrlKey e)
                                                                         (.-altKey e) (.-shiftKey e))))
                                         (when candidate (save!))
                                         (let [binding (shortcut/record-key e)]
                                           (reset! draft* {:candidate binding :invalid? (nil? binding)})))))))}
                 :settingsPreferenceDescription)
           [:span {:role "status"}
            (if candidate [:kbd (shortcut/format-shortcut candidate)] (t :command/press-shortcut))]]
          (when candidate
            [primitives/button {:label (t :common/save) :variant :primary :attrs {:data-action "shortcut/save"}
                                :on-click save!}])
          [primitives/button {:label (t :common/cancel) :variant :ghost :attrs {:data-action "shortcut/cancel"}
                              :on-click stop!}]]
         [:div (sx/attrs :settingsHeaderActions)
          [primitives/button {:label (shortcut/format-shortcut value)
                              :attrs {:data-action "shortcut/record" :title (t :command/record) :ref trigger-ref}
                              :on-click #(reset! draft* {})}]
          (when (not= default-shortcut value)
            [primitives/button {:label (t :command/reset) :on-click #(on-save default-shortcut)}])])])))

(defn profile-selector [{:keys [value on-change options]}]
  [settings-select {:id "new-thread-execution-profile" :label "Execution" :show-label? true
                    :trigger-attrs {:data-action "thread-list/set-new-thread-execution-profile"}
                    :value value :options options :on-select on-change}])
