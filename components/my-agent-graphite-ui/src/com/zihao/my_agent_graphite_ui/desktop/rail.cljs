(ns com.zihao.my-agent-graphite-ui.desktop.rail
  "Draggable desktop thread rail.

   The handle is a direct child of the ledger grid, so it reads and previews the
   rail width through its parent element: `--my-agent-rail-width` is the single
   value the grid's first column and the handle's own `left` both consume. While
   the pointer is down the handle writes that custom property directly (one
   style write per move, no re-frame churn) and commits the final width to
   app-db on release."
  (:require
   [com.zihao.my-agent-graphite-ui.shell-style :as sx]
   [reagent.core :as r]))

(def ^:private rail-width-var "--my-agent-rail-width")

;; The handle must stay a direct child of the ledger grid: that grid owns the
;; rail column and inherits the width custom property the handle previews.
(defn- ledger-of
  [handle]
  (.-parentElement handle))

(defn- preview-width!
  [ledger width]
  (when ledger
    (.setProperty (.-style ledger) rail-width-var (str width "px"))))

(defn- width-at-pointer
  "Rail width for a pointer position. The ledger grid starts inside its own left
   border, so offset the measured left edge by that border width."
  [ledger client-x clamp-width]
  (let [rect (.getBoundingClientRect ledger)]
    (clamp-width (- client-x (+ (.-left rect) (.-clientLeft ledger))))))

(defn- stop-drag!
  [drag*]
  (reset! drag* nil)
  (set! (.-cursor (.-style js/document.documentElement)) ""))

(defn- keyboard-width
  [width key {:keys [step minimum maximum]}]
  (case key
    "ArrowLeft" (- width step)
    "ArrowRight" (+ width step)
    "Home" minimum
    "End" maximum
    nil))

(defn resize-handle
  "Drag handle that resizes the desktop thread rail."
  [{:keys [width minimum maximum default-width clamp-width on-change] :as rail}]
  (r/with-let [drag* (atom nil)]
    [:div
     (sx/merge-attrs
      {:role "separator"
       :tab-index 0
       :aria-label "Resize thread list"
       :aria-orientation "vertical"
       :aria-valuemin minimum
       :aria-valuemax maximum
       :aria-valuenow width
       :title "Drag to resize · double-click to reset"
       :data-action "desktop/set-rail-width"
       :data-region "thread-rail-resize-handle"
       :on-pointer-down
       (fn [event]
         (when (= 0 (.-button event))
           (let [handle (.-currentTarget event)]
             (.preventDefault event)
             (.setPointerCapture handle (.-pointerId event))
             (reset! drag* {:pointer-id (.-pointerId event)
                            :ledger (ledger-of handle)
                            :dragged-width nil})
             (set! (.-cursor (.-style js/document.documentElement)) "col-resize"))))
       :on-pointer-move
       (fn [event]
         (when-let [{:keys [pointer-id ledger]} @drag*]
           (when (= pointer-id (.-pointerId event))
             (let [next-width (width-at-pointer ledger (.-clientX event) clamp-width)]
               (.preventDefault event)
               (preview-width! ledger next-width)
               (swap! drag* assoc :dragged-width next-width)))))
       :on-pointer-up
       (fn [event]
         (when-let [{:keys [pointer-id dragged-width]} @drag*]
           (when (= pointer-id (.-pointerId event))
             (stop-drag! drag*)
             (when dragged-width
               (on-change dragged-width)))))
       :on-pointer-cancel
       (fn [event]
         (when @drag*
           (stop-drag! drag*)
           ;; A cancelled drag falls back to the committed width.
           (preview-width! (ledger-of (.-currentTarget event)) width)))
       :on-double-click
       (fn [_event]
         (on-change default-width))
       :on-key-down
       (fn [event]
         (when-let [next-width (keyboard-width width (.-key event) rail)]
           (.preventDefault event)
           (on-change next-width)))}
      :railResizeHandle)]))
