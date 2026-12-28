(ns com.zihao.design-system.interface.controls
  "Web controls shared by My Agent and Workflow Studio."
  (:require [com.zihao.design-system.interface.stylex :refer [recipe-attrs]]
            [com.zihao.re-frame-component.interface :as behavior]))

(defn- merge-attrs
  [base extra]
  (merge-with
   (fn [left right]
     (if (and (string? left) (string? right))
       (str left " " right)
       right))
   (or base {})
   (or extra {})))

(defn- public-attrs
  "Keep semantic/behavioral attributes public without exposing styling hooks."
  [attrs]
  (dissoc attrs :class :className :style))

(defn theme-root
  "Scope the caller's resolved theme attributes to child."
  [attrs child]
  [:div (merge-attrs (recipe-attrs :themeRoot)
                     (assoc-in attrs [:style :display] "contents"))
   child])

(defn button
  [{:keys [label content variant size disabled? loading? on-click attrs]}]
  (let [variant (or variant :secondary)
        size (or size :sm)]
    [:button
     (merge-attrs
      (recipe-attrs :button
                    (case variant
                      :primary :buttonPrimary
                      :danger :buttonDanger
                      :ghost :buttonGhost
                      :buttonSecondary)
                    (if (= size :md) :buttonMd :buttonSm))
      (merge {:type "button"
              :disabled (boolean (or disabled? loading?))
              :aria-busy (boolean loading?)
              :data-variant (name variant)
              :data-size (name size)
              :data-state (cond loading? "loading" disabled? "disabled" :else "ready")}
             (public-attrs attrs)
             (when on-click {:on-click on-click})))
     (or content label)]))

(defn icon-button
  [{:keys [label content disabled? on-click attrs]}]
  [:button
   (merge-attrs
    (recipe-attrs :iconButton)
    (merge {:type "button"
            :aria-label label
            :title label
            :disabled (boolean disabled?)}
           (public-attrs attrs)
           (when on-click {:on-click on-click})))
   content])

(defn avatar-cropper
  "The trigger receives a file chooser callback. Only confirmed crops reach on-change."
  [{:keys [label hint reset-label cancel-label confirm-label zoom-in-label zoom-out-label] :as options}]
  [behavior/avatar-cropper
   (assoc options
          :dialog-attrs (assoc (recipe-attrs :dialogPanel) :style {:padding 0 :width "min(420px, 92vw)"})
          :render-dialog
          (fn [{:keys [preview zoom max-zoom zoom! reset! cancel! confirm!]}]
            [:<>
             [:div (recipe-attrs :dialogHeader)
              [:h3 (recipe-attrs :dialogTitle) label]
              [button {:variant :ghost :label reset-label :on-click reset!}]]
             [:div (recipe-attrs :dialogBody)
              preview
              [:span (recipe-attrs :fieldHint) hint]
              [:div {:style {:display "flex" :align-items "center" :justify-content "space-evenly"}}
               [button {:label "−" :attrs {:aria-label zoom-out-label} :disabled? (<= zoom 1)
                        :on-click #(zoom! (/ zoom 1.25))}]
               [:output (str (js/Math.round (* 100 zoom)) "%")]
               [button {:label "+" :attrs {:aria-label zoom-in-label} :disabled? (>= zoom max-zoom)
                        :on-click #(zoom! (* zoom 1.25))}]]]
             [:div (recipe-attrs :dialogFooter)
              [button {:label cancel-label :on-click cancel!}]
              [button {:label confirm-label :variant :primary :on-click confirm!}]]]))])

(defn text-field
  [{:keys [id label hint error type value placeholder disabled? on-change
           attrs input-attrs]
    :or {type "text"}}]
  [:label (merge-attrs (recipe-attrs :fieldGroup) (public-attrs attrs))
   (when label
     [:span (recipe-attrs :fieldLabel) label])
   [:input
    (merge-attrs
     (recipe-attrs :fieldControl (when error :fieldControlInvalid))
     (merge {:id id
             :type type
             :value (or value "")
             :placeholder placeholder
             :disabled (boolean disabled?)
             :aria-invalid (boolean error)
             :aria-describedby (when (or hint error) (str id "-message"))}
            (public-attrs input-attrs)
            (when on-change {:on-change on-change})))]
   (when (or error hint)
     [:span {:id (str id "-message")
             :class (:class (recipe-attrs (if error :fieldError :fieldHint)))}
      (or error hint)])])

(defn textarea-field
  [{:keys [id label hint error value placeholder disabled? rows code? on-change
           attrs textarea-attrs]}]
  [:label (merge-attrs (recipe-attrs :fieldGroup) (public-attrs attrs))
   (when label
     [:span (recipe-attrs :fieldLabel) label])
   [:textarea
    (merge-attrs
     (recipe-attrs :fieldControl :textArea
                   (when code? :textAreaCode)
                   (when error :fieldControlInvalid))
     (merge {:id id
             :value (or value "")
             :placeholder placeholder
             :rows (or rows 5)
             :disabled (boolean disabled?)
             :aria-invalid (boolean error)
             :aria-describedby (when (or hint error) (str id "-message"))}
            (public-attrs textarea-attrs)
            (when on-change {:on-change on-change})))]
   (when (or error hint)
     [:span {:id (str id "-message")
             :class (:class (recipe-attrs (if error :fieldError :fieldHint)))}
      (or error hint)])])

(defn tabs
  [{:keys [selected-id items on-select attrs]}]
  [:div
   (merge-attrs
    (recipe-attrs :tabs)
    (merge {:role "tablist"} (public-attrs attrs)))
   (for [{:keys [id label disabled? attrs]} items]
     (let [selected? (= selected-id id)]
       ^{:key (str id)}
       [:button
        (merge-attrs
         (recipe-attrs :tab (when selected? :tabSelected))
         (merge {:type "button"
                 :role "tab"
                 :aria-selected selected?
                 :tab-index (if selected? 0 -1)
                 :disabled (boolean disabled?)
                 :data-tab-id (name id)}
                (public-attrs attrs)
                (when (and on-select (not disabled?))
                  {:on-click #(on-select id)})))
        label]))])

(defn native-select
  [{:keys [id label hint error value options disabled? on-change attrs select-attrs]}]
  [:label (merge-attrs (recipe-attrs :fieldGroup) (public-attrs attrs))
   (when label
     [:span (recipe-attrs :fieldLabel) label])
   [:select
    (merge-attrs
     (recipe-attrs :fieldControl :nativeSelect (when error :fieldControlInvalid))
     (merge {:id id
             :value (or value "")
             :disabled (boolean disabled?)
             :aria-invalid (boolean error)
             :aria-describedby (when (or hint error) (str id "-message"))}
            (public-attrs select-attrs)
            (when on-change {:on-change on-change})))
    (for [{:keys [id value label disabled?]} options]
      ^{:key (str (or id value))}
      [:option {:value (or value id)
                :disabled (boolean disabled?)}
       label])]
   (when (or error hint)
     [:span {:id (str id "-message")
             :class (:class (recipe-attrs (if error :fieldError :fieldHint)))}
      (or error hint)])])

(defn badge
  [{:keys [tone attrs] :or {tone :neutral}} content]
  [:span
   (merge-attrs
    (recipe-attrs :badge
                  (case tone
                    :success :badgeSuccess
                    :warning :badgeWarning
                    :danger :badgeDanger
                    :info :badgeInfo
                    :review :badgeReview
                    :badgeNeutral))
    (merge {:data-tone (name tone)} (public-attrs attrs)))
   content])

(defn notice
  [{:keys [tone title attrs] :or {tone :neutral}} content]
  [:div
   (merge-attrs
    (recipe-attrs :notice
                  (case tone
                    :success :noticeSuccess
                    :warning :noticeWarning
                    :danger :noticeDanger
                    :info :noticeInfo
                    nil))
    (merge {:role (when (= tone :danger) "alert")
            :data-tone (name tone)}
           (public-attrs attrs)))
   (when title [:strong (recipe-attrs :noticeTitle) title])
   content])

(defn dialog
  [{:keys [title title-id close-label close-content on-close body footer
           overlay-attrs panel-attrs]}]
  (behavior/popup-frame
   (list
    [:header (recipe-attrs :dialogHeader)
     [:h3 (merge {:id title-id} (recipe-attrs :dialogTitle)) title]
     (when on-close
       [icon-button {:label close-label
                     :content close-content
                     :on-click on-close}])]
    [:div (recipe-attrs :dialogBody) body]
    (when footer [:footer (recipe-attrs :dialogFooter) footer]))
   :on-dismiss on-close
   :overlay-attrs (merge-attrs (recipe-attrs :dialogOverlay)
                               (public-attrs overlay-attrs))
   :panel-attrs (merge-attrs (recipe-attrs :dialogPanel)
                             (merge {:aria-labelledby title-id}
                                    (public-attrs panel-attrs)))))
