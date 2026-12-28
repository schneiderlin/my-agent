(ns com.zihao.my-agent-graphite-ui.annotation
  "Inline review affordances. Session owns saved data; DOM geometry stays here."
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface.conversation-runtime :as runtime]
            [com.zihao.my-agent-graphite-ui.shared-attrs :as sx]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [reagent.core :as r]))

(defn- selection [root]
  (let [sel (.getSelection js/window)]
    (when (and (pos? (.-rangeCount sel)) (not (.-isCollapsed sel)))
      (let [range (.getRangeAt sel 0)]
        (when (and (.contains root (.-startContainer range))
                   (.contains root (.-endContainer range)))
          (let [prefix (.createRange js/document)
                quote (.toString range)]
            (.selectNodeContents prefix root)
            (.setEnd prefix (.-startContainer range) (.-startOffset range))
            (let [start (count (.toString prefix))]
              (when-not (str/blank? quote)
                {:start start :end (+ start (count quote)) :quote quote}))))))))

(defn- anchor-range [root {:keys [start end quote]}]
  (let [text (.-textContent root)]
    (when (and (<= 0 start end (count text)) (= quote (subs text start end)))
      (let [walker (.createTreeWalker js/document root 4)
            range (.createRange js/document)]
        (loop [node (.nextNode walker) offset 0 started? false]
          (when node
            (let [limit (+ offset (.-length node))
                  start-now? (and (not started?) (< start limit))]
              (when start-now? (.setStart range node (- start offset)))
              (if (and (or started? start-now?) (<= end limit))
                (do (.setEnd range node (- end offset)) range)
                (recur (.nextNode walker) limit (or started? start-now?))))))))))

(defn- boxes
  "The passage's line boxes, in the coordinates of the block around the text."
  [origin body entry]
  (when-let [range (anchor-range body entry)]
    (->> (array-seq (.getClientRects range))
         (filter #(pos? (.-width %)))
         (mapv (fn [box]
                 {:position "absolute" :left (- (.-left box) (.-left origin))
                  :top (- (.-top box) (.-top origin))
                  :width (.-width box) :height (.-height box)})))))

(defn marker-center
  "Where a marker centres: the end of the passage's last line, on that line's
   middle, held inside the block that holds the text.

   Everything a marker paints is centred on this point — at rest a faint glyph,
   on hover the whole control — so the point, not the painted box, is what has to
   stay inside the block. A passage that ends at the block's edge pulls its marker
   back over its own last characters rather than pushing the control out of the
   text; the box may then overhang by a few pixels, which is cheaper than an icon
   in the next column."
  [line-boxes block-width]
  (when-let [line (last line-boxes)]
    (let [half-glyph 8
          end (+ (:left line) (:width line))
          x (if (pos? (or block-width 0))
              (max half-glyph (min (- block-width half-glyph) (+ end half-glyph)))
              (+ end half-glyph))]
      {:left x :top (+ (:top line) (/ (:height line) 2))})))

(defn- mutate! [{:keys [dispatch context thread-id]} editor method entry]
  (when-not (:saving? @editor)
    (swap! editor assoc :saving? true :error nil)
    (-> (runtime/mutate-note! dispatch context thread-id method entry)
        (.then (fn [_] (reset! editor nil)))
        (.catch (fn [error] (swap! editor assoc :error (.-message error) :saving? false))))))

(defn- editor-position [anchor form]
  (let [marker (.getBoundingClientRect anchor)
        pane (some-> anchor (.closest ".chat-scroll") .getBoundingClientRect)
        viewport (.-visualViewport js/window)
        margin 12
        gap 6
        top (max (or (some-> viewport .-offsetTop) 0) (or (some-> pane .-top) 0))
        bottom (min (or (some-> pane .-bottom) js/Infinity)
                    (if viewport (+ (.-offsetTop viewport) (.-height viewport)) (.-innerHeight js/window)))
        left (+ margin (max 0 (or (some-> pane .-left) 0)))
        right (- (min (.-innerWidth js/window) (or (some-> pane .-right) js/Infinity)) margin)
        style (.-style form)
        width (str (max 0 (- right left)) "px")
        _ (when (not= width (.-maxWidth style)) (set! (.-maxWidth style) width))
        rtl? (= "rtl" (.-direction (js/getComputedStyle anchor)))
        start (if rtl? (- (.-right marker) (.-offsetWidth form)) (.-left marker))
        clamped (max left (min start (- right (.-offsetWidth form))))
        ;; A marker hangs on the passage's last line, so the panel belongs
        ;; directly under that line: nothing sits between the two, and the
        ;; passage stays readable while the note is typed. Above the marker
        ;; means over the passage's tail, so it is the fallback for a marker
        ;; near the pane's bottom, not the preference.
        above (- (.-top marker) top margin gap)
        below (- bottom (.-bottom marker) margin gap)
        content (.querySelector form ".graphite-chat__annotation-content")
        chrome (- (.-offsetHeight form) (.-clientHeight content))
        height (+ chrome (.-scrollHeight content))
        above? (and (> height below) (>= above below))
        cap (str "min(65dvh, 24rem, " (max (inc chrome) (js/Math.floor (if above? above below))) "px)")]
    (when (not= cap (.-maxHeight style))
      (set! (.-maxHeight style) cap))
    {:side (if above? "top" "bottom") :align "start"
     :alignOffset (* (if rtl? -1 1) (- clamped start))
     :sideOffset gap :collisionPadding margin}))

(defn- save!
  "Writes one comment back.

  A blank comment is not a save, so Enter on an empty field keeps its native
  meaning; `mutate!` owns the in-flight guard."
  [options editor entry comment]
  (when-not (str/blank? comment)
    (mutate! options editor :put (assoc entry :comment comment
                                        :edit? (some? (:comment entry))))))

(defn- editor-view [options editor entry]
  (r/with-let [placement (atom nil)
               bind! (fn [form]
                       (when-let [stop (:stop @placement)] (stop))
                       (reset! placement
                               (when-let [anchor (and form (:anchor @editor))]
                                 (component/anchor-position!
                                  anchor form
                                  #(editor-position anchor form))))
                       (when-let [input (some-> form (.querySelector "textarea"))]
                         (.focus input #js {:preventScroll true})))]
    (let [{:keys [saving? error]} @editor
          t (:annotation-t options)
          label (fn [k fallback] (if t (t k) fallback))]
      [:form (merge (sx/attrs "graphite-chat__annotation-popover" :folioAnnotationPopover)
                    {:ref bind!
                     :aria-label (label :annotation/view "View annotation")
                     :on-submit (fn [e]
                                  (.preventDefault e)
                                  (save! options editor entry
                                         (.get (js/FormData. (.-currentTarget e)) "comment")))})
       [:div (sx/attrs "graphite-chat__annotation-content" :folioAnnotationContent)
        (if (:sent? entry)
          [:p {:style {:margin 0 :white-space "pre-wrap"}} (:comment entry)]
          [:textarea (merge (sx/attrs "graphite-chat__annotation-input" :folioAnnotationInput)
                            {:name "comment" :aria-label (label :annotation/comment "Comment") :default-value (:comment entry)
                             :required true :max-length 4000 :disabled saving? :rows 3
                           ;; The composer's send gesture, in a plain textarea: the
                           ;; account preference decides whether Enter or
                           ;; Ctrl/Cmd+Enter saves, and Shift+Enter always starts a
                           ;; new line.
                             :on-key-down (fn [e]
                                            (let [^js field (.-currentTarget e)
                                                  comment (.-value field)]
                                              (when (chat/keydown-submits?
                                                     (:submit-shortcut options) e
                                                     {:blank? (str/blank? comment)})
                                                (.preventDefault e)
                                                (save! options editor entry comment))))})])
        (when error [:p {:role "alert"} (label :annotation/write-failed "Could not update the annotation. Try again.")])]
       [:div (sx/attrs "graphite-chat__annotation-actions" :folioAnnotationActions)
        (when-not (:sent? entry)
          [:<>
           (when (:comment entry)
             [:button (assoc (sx/attrs "graphite-chat__annotation-action" :folioTruncateCancel) :type "button" :disabled saving?
                             :on-click #(mutate! options editor :delete {:id (:id entry)}))
              (label :annotation/delete "Delete")])])
        [:button (assoc (sx/attrs "graphite-chat__annotation-action" :folioTruncateCancel) :type "button" :disabled saving?
                        :on-click #(let [anchor (:anchor @editor)]
                                     (reset! editor nil)
                                     (.focus anchor #js {:preventScroll true})))
         (label :annotation/close "Close")]
        (when-not (:sent? entry)
          [:button (assoc (sx/attrs "graphite-chat__annotation-save" :folioAnnotationSave) :type "submit" :disabled saving?)
           (label :annotation/save "Save")])]])))

(defn- review-icon [add?]
  [:svg {:aria-hidden true :width 14 :height 14 :viewBox "0 0 16 16"
         :fill "none" :stroke "currentColor" :stroke-linejoin "round"}
   [:path {:d "M2.5 3.5h11v7h-6l-3 2.5v-2.5h-2z"}]
   [:path {:d (if add? "M5.5 7h5M8 4.5v5" "M5 6h6M5 8h4")}]])

(defn body
  [{:keys [turn-id round-id writable? notes annotation-t] :as options} content]
  (r/with-let [wrapper (atom nil) text (atom nil) selected (r/atom nil)
               editor (r/atom nil) geometry (r/atom {})
               latest (atom nil) observer (atom nil) frame (atom nil)
               refresh! (fn []
                          (when @frame (js/cancelAnimationFrame @frame))
                          (reset! frame
                                  (js/requestAnimationFrame
                                   (fn []
                                     (reset! frame nil)
                                     (when (and @wrapper @text)
                                       (let [origin (.getBoundingClientRect @wrapper)]
                                         (reset! geometry
                                                 {:width (.-width origin)
                                                  :rects (into {} (map (juxt :id #(boxes origin @text %)))
                                                               @latest)})))))))
               set-wrapper! (fn [el]
                              (when @observer (.disconnect @observer))
                              (reset! wrapper el)
                              (when el
                                (let [o (js/ResizeObserver. refresh!)]
                                  (reset! observer o) (.observe o el) (refresh!))))
               set-text! #(reset! text %)]
    (let [editing (:entry @editor)
          saved (some #(when (= (:id editing) (:id %)) %) notes)
          editing (if (:sent? saved) saved editing)
          entries (cond-> (vec notes)
                    @selected (conj @selected)
                    (and editing (nil? saved)) (conj editing))
          {:keys [width rects]} @geometry
          open! (fn [entry anchor]
                  (reset! selected nil)
                  (reset! editor {:entry entry :anchor anchor}))]
      (when (not= @latest entries) (reset! latest entries) (refresh!))
      [:div {:style {:position "relative"} :ref set-wrapper!}
       [:div {:ref set-text!
              :on-pointer-up (when writable?
                               #(when-not @editor
                                  (reset! selected
                                          (some-> (selection @text)
                                                  (assoc :id (str (random-uuid))
                                                         :turn-id turn-id :round-id round-id)))))}
        content]
       (for [{:keys [id comment] :as entry} entries
             :let [line-boxes (get rects id)
                   center (marker-center line-boxes width)
                   label (if annotation-t
                           (annotation-t (if comment :annotation/view :annotation/add))
                           (if comment "View annotation" "Add annotation"))]
             :when center]
         ^{:key id}
         [:<>
          (when comment
            (map-indexed (fn [i box]
                           ^{:key i} [:span {:aria-hidden true
                                             :style (assoc box :pointer-events "none"
                                                           :background "#eab30838")}]) line-boxes))
          [:button (merge (sx/attrs "graphite-chat__annotation-marker" :folioAnnotationMarker)
                          {:type "button" :data-review-note id
                    ;; Which press this marker stands for: a saved note opens, a
                    ;; selection just made adds. The shared stylesheet keeps the
                    ;; second at full weight, because a fresh selection has no
                    ;; tint yet to say the passage is annotated.
                           :data-review-note-action (if comment "open" "add")
                           :aria-label label :title label
                           :aria-expanded (= id (:id editing))
                           :style {:position "absolute" :z-index 1
                                   :left (:left center) :top (:top center)
                                   :transform "translate(-50%, -50%)"}
                           :on-pointer-down #(.preventDefault %)
                           :on-click #(open! (cond-> entry (not writable?) (assoc :sent? true))
                                             (.-currentTarget %))})
           (review-icon (nil? comment))]])
       (when editing
         ^{:key [(:id editing) (:sent? editing)]}
         [editor-view options editor editing])])
    (finally
      (when @observer (.disconnect @observer))
      (when @frame (js/cancelAnimationFrame @frame)))))

(defn- dock
  "A disclosure under a sent message whose rows jump back to the passage each
   annotation marks.

   Parameters:
   - `opts` — `:title` for the trigger, `:items` (`{:id :quote :comment}`),
     and `:missing-text` for a row whose
     passage is not in the DOM."
  [{:keys [title items missing-text]}]
  (r/with-let [failure (r/atom false)
               open?* (r/atom false)
               node* (atom nil)
               layer (atom nil)
               unbind! (fn []
                         (when-let [stop (:stop @layer)]
                           (stop)
                           (reset! layer nil)))
               bind! (fn []
                       (unbind!)
                       (when-let [node @node*]
                         (reset! layer
                                 (component/anchor-bind-layer!
                                  node {:onDismiss
                                        (fn [reason]
                                          (reset! open?* false)
                                          (unbind!)
                                          (when (= reason "escape-key")
                                            (when-let [trigger (.querySelector node "button")]
                                              (.focus trigger))))}))))
               set-open! (fn [next-open?]
                           (reset! open?* next-open?)
                           (if next-open? (bind!) (unbind!)))]
    (when (seq items)
      [component/disclosure
       {:open? @open?*
        :on-open-change set-open!
        :on-ref (fn [node] (reset! node* node))
        :attrs (sx/attrs "graphite-chat__annotation-dock" :folioConversationAnnotationDock)
        :button-attrs (sx/attrs "graphite-chat__annotation-trigger" :folioAnnotationTrigger)
        :panel-attrs (sx/attrs "graphite-chat__annotation-list" :folioConversationAnnotationList)
          ;; What opens a thing leads it; the right edge stays for actions.
        :trigger-children
        (list
         (component/disclosure-chevron (sx/attrs "graphite-chat__annotation-trigger-glyph" :disclosureGlyph))
         [:svg {:aria-hidden true :width 14 :height 14 :viewBox "0 0 16 16"
                :fill "none" :stroke "currentColor" :stroke-linejoin "round"}
          [:path {:d "M2.5 3.5h11v7h-6l-3 2.5v-2.5h-2zM5 6h6M5 8h4"}]]
         title)
        :panel-children
        (list
         [:ul {:style {:margin 0 :padding 0 :list-style "none"}}
          (for [{:keys [id quote comment]} items]
            ^{:key id}
            [:li [:button (assoc (sx/attrs "graphite-chat__annotation-item" :folioAnnotationItem) :type "button"
                                 :on-click (fn [_e]
                                             (if-let [node (.querySelector js/document
                                                                           (str "[data-review-note='" (js/CSS.escape id) "']"))]
                                               (do (set-open! false)
                                                     ;; The passage is the destination; the
                                                     ;; marker sits on its first line and
                                                     ;; carries its note id, so the marker is
                                                     ;; what lands. Opening it afterwards is
                                                     ;; the press this jump stands for — and
                                                     ;; the editor it opens takes focus
                                                     ;; itself, so the text field is where
                                                     ;; the reader can type.
                                                   (component/land! node)
                                                   (.click node))
                                               (reset! failure true))))
                  [:span (sx/attrs "graphite-chat__annotation-quote" :folioAnnotationQuote) quote]
                  [:span comment]]])]
         (when @failure
           [:p {:role "status"} missing-text]))}])))

(defn sent-dock
  "The dock a sent message carries: the annotations that went with it."
  [t notes]
  [dock {:title (if t
                  (t :annotation/sent-count (count notes))
                  (str "Sent annotations · " (count notes)))
         :items notes
         :missing-text (if t (t :annotation/passage-not-shown)
                           "The passage is not on screen right now.")}])
