(ns com.zihao.my-agent-web.rf2.ui.trajectory.view
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.rf2.ui.trajectory.event :as event]
   [com.zihao.my-agent-web.rf2.ui.trajectory.model :as model]
   [com.zihao.my-agent-web.rf2.ui.trajectory.sub :as sub]
   [re-frame.views]))

(defn- focus-adjacent-segment!
  [keyboard-event]
  (let [current (.-currentTarget keyboard-event)
        key (.-key keyboard-event)
        next-node (case key
                    "ArrowLeft" (.-previousElementSibling current)
                    "ArrowRight" (.-nextElementSibling current)
                    nil)]
    (when next-node
      (.preventDefault keyboard-event)
      (.focus next-node))))

(defn- segment-variant
  [tone]
  (case tone
    :user :trajectorySegmentUser
    :assistant :trajectorySegmentAssistant
    :tool :trajectorySegmentTool
    :error :trajectorySegmentError
    :trajectorySegmentRuntime))

(rf/reg-view segment-button
  "Clickable trajectory segment."
  [segment selected-segment-id]
  (let [selected? (= selected-segment-id (:id segment))]
    [:button
     (sx/merge-attrs
      {:type "button"
       :title (:label segment)
       :aria-label (:label segment)
       :aria-pressed (str selected?)
       :aria-disabled (str (not (:locatable? segment)))
       :disabled (not (:locatable? segment))
       :data-action model/select-segment-action
       :data-segment-id (:id segment)
       ;; The conversation row this segment stands for, by the item identity the
       ;; shared surface paints as `data-item-id`.
       :data-item-id (or (:anchor-id segment) "")
       :data-item-type (name (:item-type segment))
       :data-step-id (or (:step-id segment) "")
       :data-state (cond
                     (:running? segment) "running"
                     selected? "selected"
                     :else "idle")
       :on-key-down focus-adjacent-segment!
       :on-click #(dispatch [event/select-segment-id segment])}
      :trajectorySegment
      (segment-variant (:tone segment))
      (when selected? :trajectorySegmentSelected)
      (when (:running? segment) :trajectorySegmentRunning))]))

(defn- trajectory-lane-label
  [{:keys [id label segments]}]
  [:div (sx/merge-attrs {:data-lane-label (name id)} :trajectoryLaneLabel)
   [:span label]
   [:span (sx/attrs :trajectoryLaneCount) (count segments)]])

(defn- trajectory-rail
  [{:keys [id label slots]} selected-segment-id]
  [:div (sx/merge-attrs
         {:aria-label (str label " trajectory")
          :data-lane (name id)}
         :trajectoryRail)
   (doall
    (map-indexed
     (fn [idx segment]
       (if segment
         ^{:key (:id segment)}
         [segment-button segment selected-segment-id]
         ^{:key (str (name id) ":slot:" idx)}
         [:span (sx/merge-attrs {:aria-hidden "true"} :trajectorySegmentSlot)]))
     slots))])

(rf/reg-view ^{:rf/id ::panel} render
  "Conversation trajectory navigation."
  [{:keys [expanded? empty? segment-count selected-segment-id lanes counts]}]
  [:section
   (sx/merge-attrs
    {:data-region "conversation-trajectory"
     :data-state (cond empty? "empty" expanded? "expanded" :else "collapsed")}
    :trajectory)
   [:header (sx/attrs :trajectoryHeader)
    [:div (sx/attrs :trajectoryHeading)
     [:strong "Trajectory"]
     [:span (sx/attrs :trajectorySummary) (str segment-count " events")]]
    [:div (sx/attrs :trajectoryLegend)
     (for [[tone label] [[:user "User"]
                         [:assistant "LLM"]
                         [:tool "Tool"]
                         [:runtime "Runtime"]
                         [:error "Error"]]]
       ^{:key tone}
       [:span (sx/attrs :trajectoryLegendItem)
        [:i (sx/merge-attrs
             {:aria-hidden "true"}
             :trajectoryLegendSwatch
             (segment-variant tone))]
        (str label " " (get counts tone 0))])]
    [:button
     (sx/merge-attrs
      {:type "button"
       :aria-expanded (str expanded?)
       :data-action model/toggle-action
       :on-click #(dispatch [event/toggle-id])}
      :trajectoryToggle)
     (if expanded? "Hide" "Show")]]
   (when (and expanded? (not empty?))
     [:div (sx/attrs :trajectoryLanes)
      [:div (sx/attrs :trajectoryLaneLabels)
       (doall
        (for [lane lanes]
          ^{:key (:id lane)}
          [trajectory-lane-label lane]))]
      [:div (sx/attrs :trajectoryTrackViewport)
       [:div (sx/attrs :trajectoryTracks)
        (doall
         (for [lane lanes]
           ^{:key (:id lane)}
           [trajectory-rail lane selected-segment-id]))]]])])

(rf/reg-view
 ^{:rf/id :com.zihao.my-agent-web.rf2.ui.trajectory.view/panel-adapter}
 panel-adapter
 [_]
 (let [render-model @(subscribe [sub/render-model-id])]
   [render render-model]))

(defn panel
  []
  [panel-adapter nil])
