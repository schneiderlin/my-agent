(ns com.zihao.my-agent-web.rf2.ui.learning-machine.view
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as event]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.interaction :as interaction]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as model]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [com.zihao.re-frame-component.interface :as rf-component]
   [re-frame.core :as rf]
   [reagent.core :as r]))

(def question-panel-id ::question-panel)
(def plan-workspace-panel-id ::plan-workspace-panel)
(def plan-status-panel-id ::plan-status-panel)
(def plan-history-panel-id ::plan-history-panel)
(def plan-overlay-panel-id ::plan-overlay-panel)

(defn- render-markdown [tree paragraph]
  (ds/with-markdown
   (fn [presentation render _]
     (render tree (cond-> presentation paragraph (assoc :markdown-paragraph paragraph))))))

(defn- markdown
  "Render product Markdown through the shared client projection. Returns nil for
   blank input so a caller can keep its own plain-text fallback."
  ([source]
   (markdown nil source))
  ([paragraph source]
   (when (and (string? source) (not (str/blank? source)))
     (when-let [tree (chat-surface/markdown-tree source)]
       (render-markdown tree paragraph)))))

(def stem-presentation
  "The question stem keeps the document's serif voice but closes its own
   paragraph rhythm, so the heading sits inside the worksheet's section gap."
  (sx/attrs :learningStemParagraph))

(def option-presentation
  "An option label is one line of answer text, not conversation prose: its
   paragraph carries no trailing margin."
  (sx/attrs :learningOptionParagraph))

(defn- question-teaser
  [prompt]
  (-> (or prompt "")
      (str/replace #"[*_`#]" "")
      (str/replace #"\s+" " ")
      str/trim))

(defn- status-label
  [status]
  (case status
    :pending "等待作答"
    :answering "回答草稿"
    :submitting "正在提交"
    :error "需要补充"
    :submitted "已提交"
    "等待作答"))

(defn- option-letter
  [index]
  (let [letters "ABCDEFGHIJKLMNOPQRSTUVWXYZ"]
    (if (< index (count letters))
      (subs letters index (inc index))
      "·")))

(defn- option-control
  [dispatch group-name kind read-only? embedded? index
   {:keys [id label label-hiccup supporting selected? answer-kind]}]
  (let [input-type (if (= "multiple-choice" kind) "checkbox" "radio")
        unknown-answer? (= :unknown answer-kind)]
    [:label
     (sx/merge-attrs
      {;; Keep the invisible input in this row so focusing it cannot scroll the conversation sheet.
       :style {:position "relative"}
       :data-option-id (str id)
       :data-answer-kind (name (or answer-kind :selection))
       :data-selected (str selected?)
       :data-read-only (str read-only?)}
      :learningOption
      (when embedded? :learningOptionEmbedded)
      (when unknown-answer? :learningOptionUnknown)
      (when selected? :learningOptionSelected)
      (when read-only? :learningOptionReadOnly))
     [:input
      (sx/merge-attrs
       {:type input-type
        :name group-name
        :checked selected?
        :disabled read-only?
        :data-action (if unknown-answer?
                       model/choose-unknown-action
                       model/select-option-action)
        :on-change #(dispatch (if unknown-answer?
                                [event/choose-unknown-id]
                                [event/select-option-id id]))}
       :learningOptionInput)]
     [:span
      (sx/merge-attrs
       {}
       :learningOptionLetter
       (when selected? :learningOptionLetterSelected))
      (if unknown-answer? "?" (option-letter index))]
     [:div (sx/attrs :learningOptionCopy)
      (or (when label-hiccup
            (render-markdown label-hiccup option-presentation))
          (markdown option-presentation label)
          [:strong label])
      (when supporting [:span supporting])]]))

(defn- confidence-scale
  "The answer's calibration: one value on a short radiogroup, so arrow keys,
   roving focus and the accessible group name come from the shared element
   instead of three independent toggle buttons."
  [dispatch control-id read-only? embedded? value levels]
  [rf-component/segmented-control
   {:id control-id
    :value value
    ;; The element reports the item's value as a string; confidence levels are
    ;; numeric ids (`model/select-confidence` refuses anything but an int).
    :parse-value #(let [parsed (js/parseInt % 10)]
                    (when-not (js/isNaN parsed) parsed))
    :read-only? read-only?
    :on-change #(dispatch [event/select-confidence-id %])
    :attrs (sx/merge-attrs
            {:data-action model/select-confidence-action
             :data-confidence-value (str value)}
            :learningConfidenceScale
            (when embedded? :learningConfidenceScaleEmbedded))
    :item-attrs (sx/merge-attrs
                 {}
                 :learningConfidenceItem
                 (when embedded? :learningConfidenceItemEmbedded))
    :items (mapv (fn [{:keys [id label]}]
                   {:value id
                    :label label
                    :attrs {:data-confidence (str id)}})
                 levels)}])

(defn- answer-field
  "One written answer field. Free recall, the open question and the optional
   reasoning share it, so the label, the measure and the keyboard contract are
   defined once."
  [dispatch {:keys [label field action event-id value placeholder read-only?
                    embedded? submit-shortcut]}]
  [:label (sx/attrs :learningThinking)
   [:span
    (sx/merge-attrs {} :learningLegend (when embedded? :learningLegendEmbedded))
    label]
   [rf-component/ime-safe-textarea
    (sx/merge-attrs
     {:value (or value "")
      :read-only read-only?
      :data-action action
      :data-field field
      :placeholder placeholder
      :on-value #(dispatch [event-id %])
      :on-key-down (interaction/submit-handler
                    dispatch {:read-only? read-only? :submit-shortcut submit-shortcut})}
     :learningThinkingInput
     (when embedded? :learningThinkingInputEmbedded))]])

(defn- review-row
  [label content]
  [:div (sx/attrs :learningReviewRow)
   [:span (sx/attrs :learningReviewLabel) label]
   [:div (sx/attrs :learningReviewValue) content]])

(defn- answer-review
  "The submitted answer, read back as the record of what was answered."
  [{:keys [options confidence-levels submitted-answer]}]
  (let [{:keys [selected-option-ids free-text other-text dont-know thinking confidence]}
        submitted-answer
        selected (set selected-option-ids)
        chosen (keep-indexed (fn [index option]
                               (when (contains? selected (:id option))
                                 [index option]))
                             options)
        written (not-empty (str/trim (or free-text other-text "")))
        reasoning (not-empty (str/trim (or thinking "")))
        confidence-label (some (fn [level] (when (= (:id level) confidence) (:label level)))
                               confidence-levels)
        answer (cond
                 dont-know
                 [:span "这一切从「我不知道」开始，等导师给线索"]

                 (seq chosen)
                 (into [:<>]
                       (for [[index option] chosen]
                         ^{:key (:id option)}
                         [:span (sx/attrs :learningReviewChoice)
                          [:span (sx/attrs :learningReviewChoiceLetter)
                           (option-letter index)]
                          [:span (:label option)]]))

                 written [:span written]
                 :else [:span "—"])]
    [:div
     (sx/merge-attrs
      {:data-learning-review "answer"
       :data-submitted-answer-kind (if dont-know "unknown" "selection")}
      :learningReview)
     (review-row "你的答案" answer)
     (when confidence-label
       (review-row "把握" confidence-label))
     (when reasoning
       (review-row "思路" reasoning))]))

(defn question-view
  [{:keys [control-id semantic-id turn-id tool-call-id status kind prompt options confidence-levels
           confidence confidence-enabled? free-text-enabled? free-text
           other-text-enabled? other-text thinking unknown-enabled? unknown?
           read-only? validation submitted-answer feedback prompt-hiccup collapsed?
           submit-shortcut]} dispatch embedded?]
  (let [review? (and (= :submitted status) (some? submitted-answer))
        group-name (str "learning-question-answer-" control-id)
        draft-read-only? (and read-only? (not review?))
        written {:label "你的回答"
                 :field (if free-text-enabled? "free-text" "other-text")
                 :action (if free-text-enabled?
                           model/update-free-text-action
                           model/update-other-text-action)
                 :event-id (if free-text-enabled?
                             event/update-free-text-id
                             event/update-other-text-id)
                 :value (if free-text-enabled? free-text other-text)
                 :placeholder "写下你的回答…"
                 :read-only draft-read-only?
                 :embedded? embedded?
                 :submit-shortcut submit-shortcut}]
    [:main
     (sx/merge-attrs
      {:data-learning-surface "learning-question"
       :data-question-id semantic-id
       :data-turn-id turn-id
       :data-tool-call-id tool-call-id
       :data-question-kind kind
       :data-question-status (name status)
       :data-read-only (str read-only?)
       :on-key-down (interaction/submit-handler dispatch {:read-only? read-only?})}
      :learningSurface
      (when embedded? :learningSurfaceEmbedded)
      (when collapsed? :learningSurfaceCollapsed))
     (when collapsed?
       [:button
        (sx/merge-attrs
         {:type "button"
          :data-action "learning-question/expand"
          :on-click #(dispatch [event/expand-question-id])}
         :learningQuestionCollapsedBar)
        [:strong (sx/attrs :learningQuestionCollapsedLabel) "问题"]
        [:span (sx/attrs :learningQuestionCollapsedText) (question-teaser prompt)]
        [:i (sx/attrs :learningQuestionCollapsedAction) "展开"]])
     [:section (sx/merge-attrs {} :learningQuestionSheet
                               (when embedded? :learningQuestionSheetEmbedded)
                               (when collapsed? :learningQuestionSheetCollapsed))
      [:div (sx/merge-attrs {} :learningWorksheet
                            (when embedded? :learningWorksheetEmbedded))
       [:header (sx/merge-attrs {} :learningQuestionHeader
                               (when embedded? :learningQuestionHeaderEmbedded))
        [:div (sx/merge-attrs {} :learningStem :learningStemBody)
         (or (when prompt-hiccup
               (render-markdown prompt-hiccup stem-presentation))
             (markdown stem-presentation prompt)
             [:h1 (sx/merge-attrs {} :learningTitle
                                  (when embedded? :learningTitleEmbedded))
              prompt])]
        [:span
         (sx/merge-attrs
          {:data-semantic-status (name status)}
          :learningStatus
          (when (= :error status) :learningStatusError)
          (when (= :submitted status) :learningStatusSubmitted))
         (status-label status)]]
       (if review?
         [answer-review {:options options
                         :confidence-levels confidence-levels
                         :submitted-answer submitted-answer}]
         [:<>
          (when free-text-enabled?
            [answer-field dispatch written])
          (when other-text-enabled?
            [answer-field dispatch written])
          (when (or (seq options) unknown-enabled?)
            [:fieldset (sx/attrs :learningOptions)
             [:legend
              (sx/merge-attrs {} :learningLegend
                              (when embedded? :learningLegendEmbedded))
              (case kind
                "multiple-choice" "选择所有符合的选项"
                ("free-text" "recall" "explain" "open-question") "或者选择"
                "选择一个最接近的答案")]
             (for [[index option] (map-indexed vector options)]
               ^{:key (:id option)}
               [option-control dispatch group-name kind draft-read-only? embedded? index option])
             (when unknown-enabled?
               [option-control dispatch group-name kind draft-read-only? embedded? (count options)
                {:id :unknown
                 :answer-kind :unknown
                 :label "我不知道"
                 :selected? unknown?}])])
          (when confidence-enabled?
            [:fieldset (sx/attrs :learningConfidenceGroup)
             [:legend
              (sx/merge-attrs {} :learningLegend
                              (when embedded? :learningLegendEmbedded))
              "你的把握"]
             [confidence-scale dispatch
              (str "learning-confidence-" (or control-id semantic-id "question"))
              draft-read-only? embedded? confidence confidence-levels]])
          ;; Reasoning is part of every answer surface, not an optional
          ;; per-question capability: it renders for every kind and the learner
          ;; decides whether to fill it in.
          [answer-field dispatch
           (assoc written
                  :label "你的思路（可选）"
                  :field "thinking"
                  :action model/update-thinking-action
                  :event-id event/update-thinking-id
                  :value thinking
                  :placeholder "记录你作出选择时的依据…")]
          [:footer
           (sx/merge-attrs {} :learningQuestionFooter
                           (when embedded? :learningQuestionFooterEmbedded))
           [:div
            (sx/merge-attrs
             {:role (if validation "alert" "status")
              :aria-live "polite"
              :data-validation-code (:code validation)}
             :learningValidation
             (when validation :learningValidationError))
            (cond
              validation (:message validation)
              draft-read-only? "正在提交…"
              :else nil)]
           [:div (sx/attrs :learningActionGroup)
            [:span (sx/attrs :learningShortcutHint) "⌘↵"]
            [ds/button {:label (if draft-read-only? "正在提交" "提交回答")
                        :variant :primary
                        :disabled? draft-read-only?
                        :data-action model/submit-action
                        :on-click #(dispatch [event/submit-id])}]]]]) 
       (when feedback
         [:aside
          (sx/merge-attrs
           {:data-learning-feedback "answer"
            :data-answer-verdict (:verdict feedback)}
           :learningFeedback)
          [:div (sx/attrs :learningFeedbackAnswer)
           [:strong (if (:reference? feedback) "参考答案" "正确答案")]
           (or (markdown (:correct-answer feedback))
               [:span (:correct-answer feedback)])]
          (when (:explanation feedback)
            [rf-component/disclosure
             {:attrs (sx/attrs :learningFeedbackWhy)
              :button-attrs (sx/attrs :learningFeedbackWhyTrigger)
              :panel-attrs (sx/attrs :learningFeedbackWhyBody)
              :trigger-children (list "为什么"
                                      (rf-component/disclosure-chevron
                                       (sx/attrs :disclosureGlyph)))
              :panel-children (list (or (markdown (:explanation feedback))
                                        [:span (:explanation feedback)]))}])])]]]))

(defn- node-position-label
  [position]
  (case position
    :visited "已访问"
    :current "当前位置"
    :upcoming "尚未进入"
    "计划节点"))

(defn- graph-node
  [{:keys [id title summary position x y width height]}]
  [:article
   (sx/merge-attrs
    {:style {:left (str x "px")
             :top (str y "px")
             :width (str width "px")
             :height (str height "px")}
     :data-plan-node-id (str id)
     :data-trajectory-position (name position)}
    :learningPlanNode
    (case position
      :visited :learningPlanNodeVisited
      :current :learningPlanNodeCurrent
      :upcoming :learningPlanNodeUpcoming
      nil))
   [:span (sx/attrs :learningPlanNodeState) (node-position-label position)]
   [:strong title]
   [:p summary]])

(defn- graph-canvas
  [{:keys [width height nodes edges]}]
  [:div
   (sx/merge-attrs
    {:style {:width (str width "px") :height (str height "px")}}
    :learningGraphCanvas)
   (into
    [:svg
     (sx/merge-attrs
      {:viewBox (str "0 0 " width " " height)
       :width width
       :height height
       :aria-hidden "true"}
      :learningGraphEdges)]
    (for [{:keys [from to path]} edges
          :let [edge-id (str from "--" to)]]
      [:path {:key edge-id
              :d path
              :data-edge-id edge-id
              :data-edge-from (str from)
              :data-edge-to (str to)}]))
   (for [node nodes]
     ^{:key (:id node)} [graph-node node])])

(defn- fit-plan-graph!
  [^js component]
  (when-let [viewport (.-planViewport component)]
    (let [[_ {:keys [width height]}] (r/argv component)
          bounds (.getBoundingClientRect viewport)]
      (r/set-state
       component
       {:transform (model/fit-transform
                    {:viewport-width (.-width bounds)
                     :viewport-height (.-height bounds)
                     :canvas-width width
                     :canvas-height height})
        :ready? true}))))

(defn- zoom-plan-graph!
  [^js component multiplier anchor-x anchor-y]
  (let [{:keys [transform]} (r/state component)]
    (r/set-state component
                 {:transform (model/zoom-transform
                              transform
                              (* (:zoom transform) multiplier)
                              anchor-x anchor-y)})))

(def interactive-plan-graph
  (r/create-class
   {:display-name "learning-plan-interactive-graph"
    :get-initial-state (fn [] {:transform {:x 0 :y 0 :zoom 1}
                               :ready? false})
    :component-did-mount
    (fn [^js component]
      (fit-plan-graph! component)
      (when (exists? js/ResizeObserver)
        (let [observer (js/ResizeObserver. #(fit-plan-graph! component))]
          (.observe observer (.-planViewport component))
          (set! (.-planResizeObserver component) observer))))
    :component-will-unmount
    (fn [^js component]
      (when-let [observer (.-planResizeObserver component)]
        (.disconnect observer)))
    :render
    (fn [^js component]
      (let [[_ graph-model] (r/argv component)
            {:keys [transform ready?]} (r/state component)
            {:keys [x y zoom]} transform
            viewport (.-planViewport component)
            viewport-center (fn []
                              (let [bounds (.getBoundingClientRect viewport)]
                                [(/ (.-width bounds) 2)
                                 (/ (.-height bounds) 2)]))]
        [:div
         (sx/merge-attrs
          {:ref #(set! (.-planViewport component) %)
           :data-plan-viewport "interactive-desktop"
           :data-plan-ready (str ready?)
           :on-wheel
           (fn [dom-event]
             (.preventDefault dom-event)
             (let [bounds (.getBoundingClientRect (.-currentTarget dom-event))
                   anchor-x (- (.-clientX dom-event) (.-left bounds))
                   anchor-y (- (.-clientY dom-event) (.-top bounds))]
               (zoom-plan-graph! component
                                 (if (neg? (.-deltaY dom-event)) 1.12 0.89)
                                 anchor-x anchor-y)))
           :on-pointer-down
           (fn [dom-event]
             (when (= 0 (.-button dom-event))
               (.setPointerCapture (.-currentTarget dom-event) (.-pointerId dom-event))
               (set! (.-planDrag component)
                     {:client-x (.-clientX dom-event)
                      :client-y (.-clientY dom-event)
                      :x x :y y})))
           :on-pointer-move
           (fn [dom-event]
             (when-let [drag (.-planDrag component)]
               (r/set-state
                component
                {:transform (assoc transform
                                   :x (+ (:x drag) (- (.-clientX dom-event) (:client-x drag)))
                                   :y (+ (:y drag) (- (.-clientY dom-event) (:client-y drag))))})))
           :on-pointer-up #(set! (.-planDrag component) nil)
           :on-pointer-cancel #(set! (.-planDrag component) nil)}
          :learningPlanInteractiveViewport)
         [:div
          (sx/merge-attrs
           {:style {:transform (str "translate(" x "px, " y "px) scale(" zoom ")")
                    :opacity 1}}
           :learningPlanInteractiveCanvas)
          [graph-canvas graph-model]]
         [:div (sx/attrs :learningPlanViewportControls)
          [:button
           (sx/merge-attrs
            {:type "button"
             :aria-label "缩小计划图"
             :data-action "learning-plan/zoom-out"
             :on-pointer-down #(.stopPropagation %)
             :on-click (fn [_]
                         (let [[center-x center-y] (viewport-center)]
                           (zoom-plan-graph! component 0.8 center-x center-y)))}
            :learningPlanViewportButton)
           "−"]
          [:button
           (sx/merge-attrs
            {:type "button"
             :aria-label "重置并适应窗口"
             :data-action "learning-plan/reset-fit"
             :on-pointer-down #(.stopPropagation %)
             :on-click #(fit-plan-graph! component)}
            :learningPlanViewportButton :learningPlanViewportFitButton)
           (icons/icon :maximize-2 {:size 14})
           [:span "适应"]]
          [:button
           (sx/merge-attrs
            {:type "button"
             :aria-label "放大学习计划图"
             :data-action "learning-plan/zoom-in"
             :on-pointer-down #(.stopPropagation %)
             :on-click (fn [_]
                         (let [[center-x center-y] (viewport-center)]
                           (zoom-plan-graph! component 1.25 center-x center-y)))}
            :learningPlanViewportButton)
           (icons/icon :plus {:size 14})]]]))}))

(defn- phase-label
  [phase]
  (case phase
    "probe" "Probe"
    "plan" "Plan"
    "teach" "Teach"
    phase))

(defn compact-phase-markers
  [markers]
  [:ol (sx/attrs :learningPlanPhaseMarkers)
   (for [{:keys [id position]} markers]
     ^{:key id}
     [:li
      (sx/merge-attrs
       {:data-phase-id id
        :data-phase-position (name position)}
       :learningPlanPhaseMarker
       (case position
         :visited :learningPlanPhaseMarkerVisited
         :current :learningPlanPhaseMarkerCurrent
         :upcoming :learningPlanPhaseMarkerUpcoming))
      [:i (sx/attrs :learningPlanPhaseMarkerDot)]
      [:span (phase-label id)]])])

(defn plan-status-trigger
  ([plan-access dispatch]
   (plan-status-trigger plan-access dispatch nil))
  ([{:keys [available? phase node-count current-node open?]} dispatch {:keys [compact?]}]
   [:button
    (sx/merge-attrs
     {:type "button"
      :disabled (not available?)
      :aria-label (if available? "打开学习计划" "学习计划将在 Probe 后生成")
      :aria-haspopup "dialog"
      :aria-expanded (str open?)
      :data-action model/open-plan-action
      :data-plan-phase phase
      :on-click #(dispatch [event/open-plan-id])}
     :learningPlanStatusTrigger
     (when compact? :learningPlanStatusTriggerCompact))
    [:span (sx/attrs :learningPlanStatusIdentity)
     [:strong "Plan"]
     [:i (sx/attrs :learningPlanStatusDot)]
     [:span
      (if compact? (sx/attrs :learningPlanStatusDetailCompact) {})
      (if available?
        (str (phase-label phase) " · " node-count " 个节点")
        "Probe 后生成")]]
    (when current-node
      [:span
       (sx/merge-attrs {} :learningPlanStatusCurrent
                       (when compact? :learningPlanStatusCurrentCompact))
       (:title current-node)])]))

(defn plan-history-strip
  [plan-access]
  [:div
   (sx/merge-attrs
    {:data-region "learning-plan-history"
     :aria-label "学习阶段"}
    :learningPlanHistoryStrip)
   [compact-phase-markers (:markers plan-access)]])

(defn- plan-path-list
  [items]
  [:ol
   (sx/merge-attrs
    {:aria-label "学习计划路径"
     :data-plan-viewport "path-list"}
    :learningPlanPathList)
   (for [{:keys [id title depth position]} items]
     ^{:key id}
     [:li
      (sx/merge-attrs
       {:style {:margin-left (str (* depth 18) "px")}
        :data-plan-node-id id
        :data-trajectory-position (name position)}
       :learningPlanPathItem
       (case position
         :visited :learningPlanPathItemVisited
         :current :learningPlanPathItemCurrent
         :upcoming :learningPlanPathItemUpcoming))
      [:i (sx/attrs :learningPlanPathDot)]
      [:span
       [:strong title]
       [:small (node-position-label position)]]])])

(defn- plan-overlay-content
  [{:keys [title summary node-count current-node desktop] :as plan}
   plan-access path-items dispatch]
  [:section
   (sx/merge-attrs
    {:role "dialog"
     :aria-modal "true"
     :aria-label title
     :data-plan-version (:version plan)
     :data-plan-phase (:phase plan)}
    :learningPlanOverlayPanel)
   [:header (sx/attrs :learningPlanOverlayHeader)
    [:div (sx/attrs :learningPlanOverlayTitleBlock)
     [compact-phase-markers (:markers plan-access)]
     [:div
      [:span (sx/attrs :learningPlanOverlayEyebrow)
       (str node-count " 个节点 · " (phase-label (:phase plan)))]
      [:h2 title]
      [:p summary]]]
    (when current-node
      [:div (sx/attrs :learningPlanOverlayCurrent)
       [:span "当前位置"]
       [:strong (:title current-node)]])
    [:button
     (sx/merge-attrs
      {:type "button"
       :aria-label "关闭学习计划"
       :data-plan-close true
       :data-action model/close-plan-action
       :on-click #(dispatch [event/close-plan-id])}
      :learningPlanOverlayClose)
     (icons/icon :x {:size 18})]]
   [:div (sx/attrs :learningPlanOverlayBody)
    [interactive-plan-graph desktop]
    [plan-path-list path-items]]
   [:footer (sx/attrs :learningPlanOverlayFooter)
    [:span "滚轮缩放 · 拖动画布 · 随时关闭后重新打开"]
    [:span "位置状态描述教学进度，不表示掌握程度。"]]])

(def plan-overlay
  (r/create-class
   {:display-name "learning-plan-overlay"
    :component-did-mount
    (fn [^js component]
      (set! (.-planPreviousFocus component) (.-activeElement js/document))
      (js/requestAnimationFrame
       #(when-let [close-button (some-> (.-planRoot component) (.querySelector "[data-plan-close]"))]
          (.focus close-button))))
    :component-will-unmount
    (fn [^js component]
      (when-let [previous-focus (.-planPreviousFocus component)]
        (when (and (.-isConnected previous-focus)
                   (some-> (.-planRoot component) (.contains (.-activeElement js/document))))
          (.focus previous-focus))))
    :render
    (fn [^js component]
      (let [[_ plan plan-access path-items dispatch] (r/argv component)]
        [:div
         (sx/merge-attrs
          {:data-region "learning-plan-overlay"
           :ref #(set! (.-planRoot component) %)
           :on-key-down (fn [dom-event]
                          (when (= "Escape" (.-key dom-event))
                            (.preventDefault dom-event)
                            (.stopPropagation dom-event)
                            (dispatch [event/close-plan-id])))
           :on-click (fn [dom-event]
                       (when (= (.-target dom-event) (.-currentTarget dom-event))
                         (dispatch [event/close-plan-id])))}
          :learningPlanOverlayBackdrop)
         [plan-overlay-content plan plan-access path-items dispatch]]))}))

(defn plan-workspace-view
  [{:keys [plan-workspace plan-access plan-path-items]} dispatch]
  [:main
   (sx/merge-attrs
    {:data-region "learning-plan-workspace"
     :data-overlay-open (str (:open? plan-access))}
    :learningPlanWorkspace)
   [:header (sx/attrs :learningPlanWorkspaceTopbar)
    [:div (sx/attrs :learningPlanWorkspaceBrand)
     [:strong "My Agent"]
     [:span "Learning workspace"]]
    [plan-status-trigger plan-access dispatch]]
   [:section (sx/attrs :learningPlanWorkspaceConversation)
    [:div (sx/attrs :learningPlanHistoryMarker)
     [compact-phase-markers (:markers plan-access)]]
    [:article (sx/attrs :learningPlanWorkspaceMessage)
     [:span "学习助手"]
     [:p "我们已经确认了函数与词法作用域的基础。接下来沿计划进入闭包，再把它连接到回调和私有状态。"]]
    [:article (sx/merge-attrs {} :learningPlanWorkspaceMessage :learningPlanWorkspaceMessageUser)
     [:span "你"]
     [:p "我想先看完整路径，再继续当前节点。"]]]
   [:footer (sx/attrs :learningPlanWorkspaceComposer)
    [:span "在这里继续对话…"]
    [:i "↵"]]
   (when (:open? plan-access)
     [plan-overlay plan-workspace plan-access plan-path-items dispatch])])

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.learning-machine.view/question-panel}
 question-panel
 [{:keys [embedded? thread-id]}]
 (let [render-model @(subscribe [sub/render-model-id thread-id])]
   (when-let [question (:question render-model)]
     [ds/theme [question-view (assoc question :control-id (str "dock-" thread-id))
                (interaction/thread-dispatch dispatch thread-id) embedded?]])))

(rf/reg-view ^{:rf/id ::conversation-question} conversation-question
  [{:keys [id thread-id state]}]
  ;; A roadmap landing can focus the card without giving it a tab stop.
  [:article {:id id :tabindex -1 :class "learning-original-question"}
   [ds/theme [question-view (assoc (model/question-render-model state) :control-id id)
              (interaction/thread-dispatch dispatch thread-id) true]]])

(defn conversation-item [{:keys [item thread-id active-thread-id]}]
  (when (:question-ref item)
    ;; Only the dock owns an open answer. Keep committed answers at their
    ;; original row, and never fall back to a raw-args tool card.
    (let [state (model/session-question item)]
      (if (model/question-read-only? state)
        [conversation-question {:id (:id item) :thread-id (or thread-id active-thread-id) :state state}]
        [:<>]))))

(defn- roadmap-graph [{:keys [width height nodes edges]} marker-id selected select!]
  [:div {:class "learning-roadmap-graph"}
   [:div {:class "learning-roadmap-canvas" :style {:width width :height height}}
    (into [:svg {:width width :height height :aria-hidden true}
           [:defs [:marker {:id marker-id :markerWidth 7 :markerHeight 7
                            :refX 7 :refY 3.5 :orient "auto"}
                   [:path {:d "M0 0 L7 3.5 L0 7" :fill "currentColor"}]]]]
          (for [{:keys [from to path]} edges]
            [:path {:key (pr-str [from to]) :d path :fill "none" :stroke "currentColor"
                    :marker-end (str "url(#" marker-id ")")}]))
    (for [{:keys [id title status focused? x y width height]} nodes]
      ^{:key id}
      [:button {:type "button" :class "learning-roadmap-node"
                :style {:left x :top y :width width :height height}
                :aria-pressed (= selected id) :data-node-status status
                :data-teaching-focus (str (boolean focused?))
                :on-click #(select! id)}
       [:strong title]
       [:span ({"not_started" "未开始" "in_progress" "进行中" "mastered" "已掌握"} status)]
       (when focused? [:span {:class "learning-roadmap-focus"} "当前讲解"])])]])

(defn- roadmap-control [{:keys [desktop mobile focus-node-id]} compact?]
  (r/with-let [dialog (atom nil)
               selected (r/atom nil)
               marker-id (str (gensym "roadmap-arrow-"))]
    (let [graph (if compact? mobile desktop)
          nodes (:nodes graph)
          node (or (some #(when (= @selected (:id %)) %) nodes)
                   (some #(when (= focus-node-id (:id %)) %) nodes)
                   (first nodes))]
      [:div {:class "learning-roadmap-control"}
       [ds/button {:label "学习路线图" :size :sm :data-action "learning-roadmap/open"
                   :aria-haspopup "dialog" :on-click #(.showModal ^js @dialog)}]
       [:dialog {:ref #(reset! dialog %) :class "learning-roadmap-dialog"
                 :aria-label "学习路线图"}
        [:header {:class "learning-roadmap-header"}
         [:div [:h2 "学习路线图"] [:p "只读复习，浏览不会改变当前讲解。"]]
         [ds/button {:label "返回对话" :size :sm :data-action "learning-roadmap/close"
                     :on-click #(.close ^js @dialog)}]]
        (when node
          [roadmap-graph graph marker-id (:id node) #(reset! selected %)])
        [:section {:class "learning-roadmap-review" :aria-live "polite"}
         (if node
           [:<>
            [:h3 (str (:title node) " · 关联题目")]
            (if (seq (:questions node))
              (for [{:keys [id prompt answer]} (:questions node)]
                ^{:key id}
                [:button {:type "button" :class "learning-roadmap-question"
                          :data-action "learning-roadmap/jump"
                          :on-click (fn []
                                      (.close ^js @dialog)
                                      (when-let [target (.getElementById js/document id)]
                                        ;; The roadmap is a modal: it closes, and the
                                        ;; question it named is landed in the
                                        ;; conversation behind it — centred, focused,
                                        ;; flashed and marked with `data-landed`. Its
                                        ;; address is the conversation item's own id,
                                        ;; which the item renderer paints as the
                                        ;; element's `id`.
                                        (rf-component/land! target)))}
                 [:strong prompt]
                 [:span (str "你的回答：" answer)]
                 [:span {:class "learning-roadmap-focus"} "跳到对话原题"]])
              [:p "这个节点还没有关联题目。"])]
           [:p "路线图还没有节点。"])]]])))

(rf/reg-view ^{:rf/id ::roadmap-panel} roadmap-panel
  [{:keys [compact? thread-id]}]
  (when-let [roadmap @(subscribe [sub/roadmap-id thread-id])]
    [ds/theme ^{:key (:thread-id roadmap)} [roadmap-control roadmap compact?]]))

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.learning-machine.view/plan-workspace-panel}
 plan-workspace-panel
 [{:keys [thread-id]}]
 (let [render-model @(subscribe [sub/render-model-id thread-id])]
   [ds/theme [plan-workspace-view render-model (interaction/thread-dispatch dispatch thread-id)]]))

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.learning-machine.view/plan-status-panel}
 plan-status-panel
 [{:keys [compact? thread-id]}]
 (let [plan-access (:plan-access @(subscribe [sub/render-model-id thread-id]))]
   (when (:available? plan-access)
     [ds/theme [plan-status-trigger plan-access (interaction/thread-dispatch dispatch thread-id)
                {:compact? compact?}]])))

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.learning-machine.view/plan-history-panel}
 plan-history-panel
 [{:keys [thread-id]}]
 (let [plan-access (:plan-access @(subscribe [sub/render-model-id thread-id]))]
   (when (:available? plan-access)
     [ds/theme [plan-history-strip plan-access]])))

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.learning-machine.view/plan-overlay-panel}
 plan-overlay-panel
 [{:keys [thread-id]}]
 (let [{:keys [plan-workspace plan-access plan-path-items]}
       @(subscribe [sub/render-model-id thread-id])]
   (when (and (:open? plan-access) plan-workspace)
     [ds/theme ^{:key thread-id} [plan-overlay plan-workspace plan-access plan-path-items
                                  (interaction/thread-dispatch dispatch thread-id)]])))
