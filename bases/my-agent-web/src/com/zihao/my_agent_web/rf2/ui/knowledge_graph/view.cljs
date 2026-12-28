(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.view
  (:require
   [clojure.string :as str]
   [com.zihao.design-system.interface.controls :as controls]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.canvas :as graph-canvas]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.model :as model]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.re-frame-component.interface :as component]
   [reagent.core :as r]))

(defn- icon
  ([kind]
   (icon kind nil))
  ([kind recipe]
   (let [attrs (cond-> {:view-box "0 0 24 24" :aria-hidden true}
                 recipe (merge (sx/attrs recipe)))]
  (case kind
    :search
    [:svg attrs
     [:circle {:cx 11 :cy 11 :r 6.5}]
     [:path {:d "m16 16 4 4"}]]

    :chains
    [:svg attrs
     [:path {:d "M8.5 8.5 6.8 10.2a4 4 0 0 0 5.7 5.7l1.7-1.7"}]
     [:path {:d "m15.5 15.5 1.7-1.7a4 4 0 0 0-5.7-5.7L9.8 9.8"}]]

    :settings
    [:svg attrs
     [:path {:d "M12 8.4a3.6 3.6 0 1 0 0 7.2 3.6 3.6 0 0 0 0-7.2Z"}]
     [:path {:d "M19 13.2v-2.4l-2-.6a7 7 0 0 0-.6-1.4l1-1.8-1.7-1.7-1.8 1a7 7 0 0 0-1.4-.6L12 3.8H9.6L9 5.7a7 7 0 0 0-1.4.6l-1.8-1L4.1 7l1 1.8a7 7 0 0 0-.6 1.4l-2 .6v2.4l2 .6a7 7 0 0 0 .6 1.4l-1 1.8 1.7 1.7 1.8-1a7 7 0 0 0 1.4.6l.6 1.9H12l.6-1.9a7 7 0 0 0 1.4-.6l1.8 1 1.7-1.7-1-1.8a7 7 0 0 0 .6-1.4l1.9-.6Z"}]]

    :extractions
    [:svg attrs
     [:path {:d "M5 6.5h14M5 12h14M5 17.5h9"}]
     [:circle {:cx 3 :cy 6.5 :r 0.8}]
     [:circle {:cx 3 :cy 12 :r 0.8}]
     [:circle {:cx 3 :cy 17.5 :r 0.8}]]

    :arrow-left
    [:svg attrs
     [:path {:d "m14.5 5-7 7 7 7M8 12h11"}]]

    :close
    [:svg attrs
     [:path {:d "m6 6 12 12M18 6 6 18"}]]

    :source
    [:svg attrs
     [:path {:d "M7 3.5h7l3 3V20H7z"}]
     [:path {:d "M14 3.5V7h3M9.5 11h5M9.5 14.5h5"}]]

    nil))))

(defn- load-settings
  []
  (try
    (if-let [stored (.getItem js/localStorage model/settings-storage-key)]
      (model/sanitize-settings
       (js->clj (js/JSON.parse stored) :keywordize-keys true))
      model/default-settings)
    (catch :default _
      model/default-settings)))

(defn- persist-settings!
  [settings]
  (try
    (.setItem js/localStorage
              model/settings-storage-key
              (js/JSON.stringify (clj->js settings)))
    (catch :default _ nil)))

(defn- panel-button
  [{:keys [kind label active? on-click]}]
  [controls/button
   {:variant (if active? :primary :ghost)
    :attrs {:data-panel (name kind) :aria-label label :title label :aria-pressed (boolean active?)}
    :on-click on-click
    :content [:<> [icon kind :knowledgeGraphToolbarButtonIcon]
              [:span (sx/attrs :knowledgeGraphToolbarButtonLabel) label]]}])

(defn- panel-header [title description close!]
  [:header (sx/attrs :knowledgeGraphPanelHeader)
   [:div
    [:h2 (sx/attrs :knowledgeGraphPanelTitle) title]
    (when description [:p (sx/attrs :knowledgeGraphPanelDescription) description])]
   [controls/icon-button {:label (str "Close " title) :on-click close!
                          :content [icon :close :knowledgeGraphIconButtonIcon]}]])

(defn- slider-control
  [{:keys [label value min max step display-value disabled? on-change]}]
  [:label (sx/merge-attrs
           {:data-control label
            :data-disabled (str (boolean disabled?))}
           :knowledgeGraphControl
           (when disabled? :knowledgeGraphControlDisabled))
   [:span (sx/attrs :knowledgeGraphControlHeader)
    [:span label]
    [:output (sx/attrs :knowledgeGraphControlOutput) (or display-value value)]]
   [component/slider (sx/merge-attrs
                      {:min min :max max :step step :value value :aria-label label
                       :disabled disabled? :on-value on-change}
                      :knowledgeGraphRange)]])

(defn- section-heading
  [label]
  [:h3 (sx/attrs :knowledgeGraphSettingsHeading) label])

(defn- settings-panel
  [settings* close!]
  (let [{:keys [node-size edge-width arrowhead-size regions physics]} @settings*
        update! (fn [path value]
                  (let [next-settings (model/sanitize-settings
                                       (assoc-in @settings* path value))]
                    (reset! settings* next-settings)
                    (persist-settings! next-settings)))
        depth-off? (= :off (:depth-anchor physics))]
    [:aside (sx/attrs :knowledgeGraphPanel)
     [panel-header "Display & physics" "Node positions reset when you reload." close!]
     [:div (sx/attrs :knowledgeGraphSettingsBody)
      [slider-control {:label "Node size" :value node-size :min 1 :max 6 :step 0.5
                       :on-change #(update! [:node-size] %)}]
      [slider-control {:label "Edge width" :value edge-width :min 0.5 :max 4 :step 0.5
                       :on-change #(update! [:edge-width] %)}]
      [slider-control {:label "Arrowhead size" :value arrowhead-size :min 1 :max 8 :step 0.5
                       :on-change #(update! [:arrowhead-size] %)}]

      [section-heading "Regions"]
      [ds/preference-switch {:id "graph-regions" :title "Background colors" :checked? (:enabled? regions)
                             :on-change #(update! [:regions :enabled?] %)}]
      [slider-control {:label "Region padding" :value (:padding regions) :min 8 :max 96 :step 4
                       :disabled? (not (:enabled? regions))
                       :on-change #(update! [:regions :padding] %)}]
      [slider-control {:label "Region opacity" :value (:opacity regions) :min 0.05 :max 0.5 :step 0.05
                       :disabled? (not (:enabled? regions))
                       :on-change #(update! [:regions :opacity] %)}]
      [ds/preference-switch {:id "graph-labels" :title "Cluster labels" :checked? (:labels? regions)
                             :on-change #(update! [:regions :labels?] %)}]
      [slider-control {:label "Cluster label size" :value (:label-size regions)
                       :min 10 :max 24 :step 1
                       :disabled? (not (:labels? regions))
                       :on-change #(update! [:regions :label-size] %)}]

      [section-heading "Physics"]
      [slider-control {:label "Node repulsion" :value (- (:node-repulsion physics))
                       :display-value (:node-repulsion physics)
                       :min 120 :max 480 :step 20
                       :on-change #(update! [:physics :node-repulsion] (- %))}]
      [slider-control {:label "Edge attraction" :value (:edge-attraction physics)
                       :min 0.2 :max 4 :step 0.2
                       :on-change #(update! [:physics :edge-attraction] %)}]
      [slider-control {:label "Edge length" :value (:edge-length physics)
                       :min 20 :max 100 :step 5
                       :on-change #(update! [:physics :edge-length] %)}]
      [slider-control {:label "Central pull" :value (:central-pull physics)
                       :min 0.02 :max 0.3 :step 0.01
                       :on-change #(update! [:physics :central-pull] %)}]
      [slider-control {:label "Cluster pull" :value (:cluster-pull physics)
                       :min 0 :max 0.4 :step 0.01
                       :on-change #(update! [:physics :cluster-pull] %)}]
      [slider-control {:label "Friction" :value (:friction physics)
                       :min 0.1 :max 0.8 :step 0.05
                       :on-change #(update! [:physics :friction] %)}]
      [controls/native-select {:label "Depth anchor" :value (name (:depth-anchor physics))
                               :options [{:value "off" :label "Off"}
                                         {:value "vertical" :label "Vertical"}
                                         {:value "radial" :label "Radial"}]
                               :on-change #(update! [:physics :depth-anchor] (keyword (.. % -target -value)))}]
      [slider-control {:label "Depth strength" :value (:depth-strength physics)
                       :min 0.1 :max 2 :step 0.1 :disabled? depth-off?
                       :on-change #(update! [:physics :depth-strength] %)}]
      [slider-control {:label "Depth spacing" :value (:depth-spacing physics)
                       :min 30 :max 140 :step 5 :disabled? depth-off?
                       :on-change #(update! [:physics :depth-spacing] %)}]
      [slider-control {:label "Base ring radius" :value (:base-ring-radius physics)
                       :min 80 :max 400 :step 20
                       :disabled? (not= :radial (:depth-anchor physics))
                       :on-change #(update! [:physics :base-ring-radius] %)}]]
     [:footer (sx/attrs :knowledgeGraphPanelFooter)
      [ds/button {:label "Restore defaults"
                  :on-click (fn []
                              (reset! settings* model/default-settings)
                              (persist-settings! model/default-settings))}]]]))

(defn- chain-name
  [nodes node-id]
  (or (:name (model/node-by-id nodes node-id)) node-id))

(defn- chains-panel
  [snapshot close!]
  [:aside (sx/attrs :knowledgeGraphPanel)
   [panel-header "Inference chains" (str (count (:chains snapshot)) " stored arguments") close!]
   [:div (sx/attrs :knowledgeGraphChainList)
    (for [{:keys [id premises conclusion]} (:chains snapshot)]
      ^{:key id}
      [:article (sx/attrs :knowledgeGraphChain)
       [:div (sx/attrs :knowledgeGraphChainPremises)
        (str/join " + " (map #(chain-name (:propositions snapshot) %) premises))]
       [:strong (sx/attrs :knowledgeGraphChainArrow)
        [:span {:aria-label "therefore"} "→"]
        [:span (chain-name (:propositions snapshot) conclusion)]]])]])

(defn- detail-panel
  [node close! on-open-source t]
  [:aside (sx/attrs :knowledgeGraphPanel [:knowledgeGraphDetailPanel])
   [:header (sx/attrs :knowledgeGraphPanelHeader)
    [:h2 (sx/attrs :knowledgeGraphPanelTitle) (:name node)]
    [controls/icon-button {:label (t :common/close) :on-click close!
                           :content [icon :close :knowledgeGraphIconButtonIcon]}]]
   [:div (sx/attrs :knowledgeGraphDetailBody)
    [:p (sx/attrs :knowledgeGraphStatement) (:statement node)]
    (when (seq (:aliases node))
      [:section (sx/attrs :knowledgeGraphDetailSection)
       [:h3 (sx/attrs :knowledgeGraphDetailHeading) (t :knowledge/aliases)]
       [:ul (sx/attrs :knowledgeGraphAliases)
        (for [alias (:aliases node)]
          ^{:key alias} [:li alias])]])
    (when (seq (:sources node))
      [:section (sx/attrs :knowledgeGraphDetailSection)
       [:h3 (sx/attrs :knowledgeGraphDetailHeading) (t :knowledge/sources)]
       (for [{:keys [id label target]} (:sources node)]
         ^{:key (str id ":" (:row-id target))}
         [:div (sx/attrs :knowledgeGraphSource)
          [icon :source :knowledgeGraphSourceIcon]
          [:span label]
          (when target
            (let [action (t (if (:row-id target) :knowledge/open-message :knowledge/open-thread))]
              [ds/button {:label action :aria-label (str action ": " label)
                          :data-action "knowledge-graph/open-source"
                          :on-click #(on-open-source target)}]))])])]])

(defn- phase-label
  [phase]
  (case phase :extract "Extract" :audit "Audit" :merge "Merge"))

(defn- extraction-pipeline
  [run]
  [:ol (sx/attrs :knowledgeGraphExtractionPipeline)
   (for [phase model/extraction-phases]
     (let [state (model/phase-state run phase)]
       ^{:key phase}
       [:li (sx/merge-attrs
             {:data-phase (name phase) :data-state (name state)}
             :knowledgeGraphExtractionPhase
             (case state
               :active :knowledgeGraphExtractionPhaseActive
               :complete :knowledgeGraphExtractionPhaseComplete
               nil))
        [:span (sx/attrs :knowledgeGraphExtractionPhaseMark)]
        [:span (phase-label phase)]]))])

(defn- elapsed-time [started-at]
  (r/with-let [now (r/atom (js/Date.now))
               timer (js/setInterval #(reset! now (js/Date.now)) 1000)]
    [:span (model/format-duration (model/elapsed-ms started-at @now))]
    (finally (js/clearInterval timer))))

(defn- run-metadata
  [run]
  (let [{:keys [model turns]} (model/stage-summary run)]
    [:div (sx/attrs :knowledgeGraphExtractionMeta)
     (when-let [{:keys [index of]} (:batch run)]
       [:span (str "Batch " index " / " of)])
     (when (= "queued" (:phase run)) [:span "Queued"])
     (when (pos? (or turns 0))
       [:span (str turns (if (= 1 turns) " turn completed" " turns completed"))])
     (when (pos? (or (:tool-requests run) 0))
       [:span (str (:tool-requests run) (if (= 1 (:tool-requests run)) " tool request" " tool requests"))])
     (when model [:span model])
     [elapsed-time (:started-at run)]]))

(defn- active-extraction
  [run on-cancel]
  [:article (sx/attrs :knowledgeGraphExtractionActive)
   [:div (sx/attrs :knowledgeGraphExtractionRow)
    [:div
     [:strong (or (get-in run [:source :label]) (get-in run [:source :id]))]
     [:span (sx/attrs :knowledgeGraphExtractionKind) (get-in run [:source :kind])]]
    [controls/badge {:tone :info} "Active"]]
   [extraction-pipeline run]
   [run-metadata run]
   [ds/button {:label "Cancel" :size :sm
               :data-action "knowledge-graph/cancel-extraction"
               :on-click #(on-cancel (get-in run [:source :id]))}]])

(defn- failed-extraction
  [{:keys [retryable] :as item} on-retry]
  (let [source (:source item)]
    [:article (sx/attrs :knowledgeGraphExtractionHistoryItem)
     [:div (sx/attrs :knowledgeGraphExtractionRow)
      [:div
       [:strong (or (:label source) (:id source))]
       [:span (sx/attrs :knowledgeGraphExtractionKind) (:kind source)]]
      [controls/badge {:attrs {:data-status "failed"} :tone :danger} "Failed"]]
     [:div (sx/attrs :knowledgeGraphExtractionMeta)
      [:span (model/format-duration (model/elapsed-ms (:started-at item) (:ended-at item)))]]
     (when (:error item)
       [:p (sx/attrs :knowledgeGraphExtractionError) (:error item)])
     (when retryable
       [ds/button {:label "Retry" :size :sm
                   :data-action "knowledge-graph/retry-extraction"
                   :on-click #(on-retry (:id item))}])]))

(defn extractions-panel
  [{:keys [runs failures loading? error]} close! on-cancel on-retry]
  [:aside (sx/attrs :knowledgeGraphPanel)
   [panel-header "Extractions" nil close!]
   [:div (sx/attrs :knowledgeGraphExtractionsBody)
    (when error [:p (sx/merge-attrs {:role "alert"} :knowledgeGraphExtractionError) error])
    (when (and loading? (not error))
      [:p (sx/attrs :knowledgeGraphPanelDescription) "Loading extractions…"])
    (when (seq runs)
      [:section (sx/attrs :knowledgeGraphExtractionSection)
       [:h3 (sx/attrs :knowledgeGraphExtractionHeading) "Active"]
       (for [run runs]
         ^{:key (:id run)} [active-extraction run on-cancel])])
    (when (seq failures)
      [:section (sx/attrs :knowledgeGraphExtractionSection)
       [:h3 (sx/attrs :knowledgeGraphExtractionHeading) "Needs attention"]
       (for [item failures]
         ^{:key (:id item)} [failed-extraction item on-retry])])
    (when (and (not loading?) (not error) (empty? runs) (empty? failures))
      [:p (sx/attrs :knowledgeGraphPanelDescription) "No active or failed extractions."])]])

(defn- empty-state
  []
  [:div (sx/attrs :knowledgeGraphEmpty)
   [:div (sx/attrs :knowledgeGraphEmptyMark)
    [:span (sx/attrs :knowledgeGraphEmptyLine)]
    [:span (sx/merge-attrs {} :knowledgeGraphEmptyLine :knowledgeGraphEmptyLineB)]
    [:span (sx/merge-attrs {} :knowledgeGraphEmptyNode :knowledgeGraphEmptyNodeA)]
    [:span (sx/merge-attrs {} :knowledgeGraphEmptyNode :knowledgeGraphEmptyNodeB)]
    [:span (sx/merge-attrs {} :knowledgeGraphEmptyNode :knowledgeGraphEmptyNodeC)]]
   [:h2 (sx/attrs :knowledgeGraphEmptyTitle) "Your knowledge graph is empty"]
   [:p (sx/attrs :knowledgeGraphEmptyCopy)
    "Extract a learning Thread to begin building connections."]])

(defn workspace
  [{:keys [snapshot mobile? embedded? display-mode initial-panel active-count activity-panel
           initial-node-id on-open-source locale]
    :or {active-count 0 locale :en}}]
  (r/with-let [settings* (r/atom (load-settings))
               query* (r/atom "")
               selected-id* (r/atom initial-node-id)
               panel* (r/atom (or initial-panel
                                  (when (pos? active-count) :extractions)))
               active-observed?* (atom (pos? active-count))
               extraction-dismissed?* (atom false)]
    (let [_ (when (model/should-auto-open-extractions?
                   @active-observed?* @extraction-dismissed?* active-count)
              (reset! active-observed?* true)
              (reset! panel* :extractions))
          visible-ids (model/matching-node-ids (:propositions snapshot) @query*)
          selected-node (model/selected-node-model snapshot @selected-id*)
          active-panel (if selected-node :details @panel*)
          close-panel! #(do (when (= :extractions @panel*)
                              (reset! extraction-dismissed?* true))
                            (reset! panel* nil)
                            (reset! selected-id* nil))]
      [ds/theme
       [:section
        (sx/merge-attrs
         {:data-knowledge-graph-workspace true
          :data-embedded-mode (when embedded? (name display-mode))
          :style (when embedded? {:height "100%" :grid-template-columns "minmax(0, 1fr)"})
          :data-mobile (str (boolean mobile?))
          :data-active-extraction-count active-count
          :data-panel (some-> active-panel name)}
         :knowledgeGraphWorkspace)
        [:header (sx/merge-attrs {:style (when embedded? {:min-height 0 :padding "8px"})} :knowledgeGraphMasthead)
         (when-not embedded?
         [:div (sx/attrs :knowledgeGraphTitleBlock)
          [:a (sx/merge-attrs
               (merge (route-event/link-attrs "/")
                      {:data-action "navigation/back-to-threads"
                       :aria-label "Back to My Agent"})
               :knowledgeGraphBackLink)
           [icon :arrow-left :knowledgeGraphBackIcon]
           [:strong "My Agent"]]
          [:h1 (sx/attrs :knowledgeGraphTitle) "Knowledge graph"]
          [:span (sx/attrs :knowledgeGraphTitleMeta)
           (str (count (:propositions snapshot)) " propositions · "
                (count (:chains snapshot)) " chains")]])
         [:div (sx/merge-attrs {:style (when embedded? {:width "100%" :flex-wrap "wrap" :gap 6})} :knowledgeGraphToolbar)
          [:label (sx/attrs :knowledgeGraphSearch)
           [icon :search :knowledgeGraphSearchIcon]
           [component/ime-safe-input (sx/merge-attrs
                    {:type "search"
                     :value @query*
                     :placeholder "Find a proposition"
                     :aria-label "Find a proposition"
                     :on-value #(reset! query* %)}
                    :knowledgeGraphSearchInput)]
           (when (seq @query*)
             [:span (sx/attrs :knowledgeGraphSearchCount)
              (count visible-ids)])]
          [panel-button {:kind :chains
                         :label "Chains"
                         :active? (= :chains active-panel)
                         :on-click #(do (reset! selected-id* nil)
                                        (swap! panel* (fn [panel]
                                                        (when-not (= panel :chains)
                                                          :chains))))}]
          [panel-button {:kind :extractions
                         :label "Extractions"
                         :active? (= :extractions active-panel)
                         :on-click #(do (reset! selected-id* nil)
                                        (if (= :extractions @panel*)
                                          (do (reset! extraction-dismissed?* true)
                                              (reset! panel* nil))
                                          (reset! panel* :extractions)))}]
          [panel-button {:kind :settings
                         :label "Display"
                         :active? (= :settings active-panel)
                         :on-click #(do (reset! selected-id* nil)
                                        (swap! panel* (fn [panel]
                                                        (when-not (= panel :settings)
                                                          :settings))))}]]]
        [:div (sx/attrs :knowledgeGraphStage)
         (if (empty? (:nodes snapshot))
           [empty-state]
           [graph-canvas/graph-canvas
            {:snapshot snapshot
             :settings @settings*
             :visible-ids visible-ids
             :selected-id @selected-id*
             :on-select #(do (reset! selected-id* %)
                             (when % (reset! panel* nil)))}])
         (case active-panel
           :settings [settings-panel settings* close-panel!]
           :chains [chains-panel snapshot close-panel!]
           :extractions (when activity-panel [activity-panel close-panel!])
           :details [detail-panel selected-node close-panel! on-open-source (i18n/translator locale)]
           nil)]]])))
