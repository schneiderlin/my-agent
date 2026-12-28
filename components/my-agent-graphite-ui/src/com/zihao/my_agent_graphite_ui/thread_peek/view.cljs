(ns com.zihao.my-agent-graphite-ui.thread-peek.view
  "One Thread peek shared by every surface that names a Thread.

   The card is a registered view so a selector row and a conversation's sender
   chip render the same card. The lifecycle around it — show, delayed hide,
   re-anchor to whatever is hovered now, dismissal through the shared stack — is
   shared too: the two copies of this timing that used to exist are exactly how
   one drifted from the other.

   A caller owns the `hover*` atom and drives it through `open!` /
   `schedule-close!` / `cancel-close!` / `close!`, then mounts `layer`, which
   renders the card the atom points at. Nothing here reads app-db, so a surface
   keeps owning its own data and passes a row snapshot in."
  (:require [clojure.string :as str]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.my-agent-graphite-ui.shared-attrs :as sx]
            [com.zihao.my-agent-graphite-ui.thread-peek.placement :as placement]
            [com.zihao.my-agent-graphite-ui.timestamp :as timestamp]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def hide-delay-ms
  "How long the card survives the pointer leaving its anchor, so crossing the gap
   between anchor and card does not close it."
  160)

(def default-copy
  {:model-label "Model"
   :agent-label "Agent"
   :runner-label "Runner"
   :folder-label "Folder"
   :worktree-label "Worktree"
   :preview-timing #(str "Created " %1 " · Updated " %2)
   :tags "Tags"
   :tags-empty "No tags yet"
   :edit-tags "Edit tags"
   :done-tags "Done"})

;; ---------------------------------------------------------------------------
;; Lifecycle. The atom is the caller's; these are the only writers.

(defn state
  "One surface's peek state: `{:preview row-snapshot :element anchor :timer id}`.

  Create it once per mounted surface — in `r/with-let`, not in the render `let`
  — and keep it: an atom built during a render is a card that closes the moment
  anything re-renders, which looks like hover being broken rather than like a
  lifecycle mistake. It is a `reagent.core/atom` because the layer reads it
  during render, and only that schedules the card to appear."
  []
  (r/atom nil))

(defn- cancel-timer! [{:keys [timer] :as hover}]
  (when timer (js/clearTimeout timer))
  hover)

(defn close!
  "Hide the card. The DOM binding is released by the layer itself."
  [hover*]
  (swap! hover* #(some-> % cancel-timer! (dissoc :timer :preview :element)))
  nil)

(defn open!
  "Show `preview` anchored to `element`.

   Opening while open swaps the snapshot and re-anchors the mounted card, which
   is what makes hovering a second row (or a second chip) feel like the same
   card moving rather than a new one appearing."
  [hover* preview element]
  (swap! hover* #(-> (or % {})
                     cancel-timer!
                     (assoc :preview preview :element element)
                     (dissoc :timer)))
  nil)

(defn schedule-close!
  "Hide after `hide-delay-ms`, unless something keeps the card alive first."
  [hover*]
  (swap! hover* (fn [hover]
                  (when hover
                    (cancel-timer! hover)
                    (assoc hover :timer (js/setTimeout #(close! hover*) hide-delay-ms)))))
  nil)

(defn cancel-close!
  "Keep the card, because the pointer is back on the anchor or on the card."
  [hover*]
  (swap! hover* (fn [hover] (when hover (-> hover cancel-timer! (dissoc :timer)))))
  nil)

;; ---------------------------------------------------------------------------
;; The card.

(defn- timing [copy {:keys [created-at updated-at]}]
  ((:preview-timing copy) (or (timestamp/display created-at) "—")
                          (or (timestamp/display updated-at) "—")))

(defn- tags-view
  "Read-only membership, for a caller that has no tag editor to offer."
  [tag-list copy]
  [:div (sx/attrs "graphite-chat__tag-list" :threadTagList)
   (if (seq tag-list)
     (for [tag tag-list]
       ^{:key (:id tag)}
       [:span (sx/merge-ui-attrs
               {:data-tag-id (:id tag) :data-color (:color tag)}
               (sx/attrs "graphite-chat__tag-chip" :threadTag))
        [:span (sx/attrs "graphite-chat__tag-chip-label" :threadTagLabel) (:name tag)]])
     [:span (sx/attrs "graphite-chat__tag-empty" :threadTagEmpty) (:tags-empty copy)])])

(defn- card
  "One peek card with labels and optional tag controls supplied by the host."
  [{:keys [thread-id title state metadata tags tags-supported? tags-node
           bind! cancel-hide! schedule-hide! copy]}]
  (let [copy (merge default-copy copy)
        rows (cond-> [[(:model-label copy) (:model metadata)]
                      [(:agent-label copy) (:agent metadata)]
                      [(:runner-label copy) (:runner metadata)]
                      [(:folder-label copy) (:folder metadata)]]
               (:bot metadata) (conj ["Bot" (:bot metadata)])
               (:worktree metadata) (conj [(:worktree-label copy) (:worktree metadata)]))]
    [:aside (sx/merge-ui-attrs
             ;; The card carries controls, so it is a dialog for the pointer
             ;; rather than a passive tooltip.
             {:role (if tags-supported? "dialog" "tooltip")
              :aria-label (when tags-supported? (:tags copy))
              :data-region "thread-preview"
              :data-thread-id thread-id
              :on-pointer-enter cancel-hide!
              :on-pointer-leave schedule-hide!
              ;; The layer binds placement and dismissal here; the card never
              ;; computes its own geometry and never installs its own listeners.
              :ref bind!}
             (sx/attrs "graphite-chat__thread-preview" :threadPreview))
     [:div (sx/attrs "graphite-chat__thread-preview-header" :threadPreviewHeader)
      [:strong (sx/attrs "graphite-chat__thread-preview-title" :threadPreviewTitle)
       (or title (:untitled-thread copy) "Untitled thread")]
      [:span (sx/merge-ui-attrs
              {:data-state (str/lower-case (str state))}
              (sx/attrs "graphite-chat__thread-preview-state" :threadPreviewState))
       state]]
     [:p (sx/attrs "graphite-chat__thread-preview-timing" :threadPreviewTiming)
      (timing copy metadata)]
     [:div (sx/attrs "graphite-chat__thread-preview-divider" :threadPreviewDivider)]
     [:dl (sx/attrs "graphite-chat__thread-preview-grid" :threadPreviewGrid)
      (for [[label value] rows]
        ^{:key label}
        [:<>
         [:dt (sx/attrs "graphite-chat__thread-preview-label" :threadPreviewLabel) label]
         [:dd (sx/merge-ui-attrs (sx/attrs "graphite-chat__thread-preview-value" :threadPreviewValue)
                                 {:title (when (string? value) value)})
          (or value "—")]])]
     ;; A caller with no editor still shows membership; only the editor's own
     ;; region belongs to a surface that supports one.
     (when (or tags-supported? (seq tags) tags-node)
       [:div (sx/attrs "graphite-chat__thread-preview-tags" :threadPreviewTags)
        (or tags-node
            [:<>
             [:div (sx/attrs "graphite-chat__tag-region-header" :threadTagRegionHeader)
              [:span (sx/attrs "graphite-chat__tag-region-title" :threadTagRegionTitle) (:tags copy)]]
             (tags-view tags copy)])])]))

(def card-id ::card)

(rf/reg-view* card-id
              {:doc "One Thread's peek card: title, state, timing, frozen selection and tags."}
              card)

(def card-view (rf/view card-id))

;; ---------------------------------------------------------------------------
;; The layer: one mounted card, re-anchored after every render.

(defn- position-options
  "Placement options for one card, read again on every check so the card follows
   its anchor while the page scrolls, the window resizes, or the card's own
   content changes height."
  [anchor card-element]
  (if (nil? anchor)
    {:side "right" :align "start"
     :sideOffset placement/gap :collisionPadding placement/margin}
    (let [rect (.getBoundingClientRect anchor)
          card-height (max (.-offsetHeight card-element) (.-scrollHeight card-element))
          viewport-height (or (some-> js/window .-visualViewport .-height)
                              (.-innerHeight js/window))
          {:keys [align max-height]} (placement/preview-placement
                                      {:row {:top (.-top rect) :bottom (.-bottom rect)}
                                       :viewport-height viewport-height
                                       :card-height card-height})
          style (.-style card-element)
          height (if max-height (str max-height "px") "")]
      (when (not= height (.-maxHeight style))
        (set! (.-maxHeight style) height))
      {:side "right"
       :align align
       :sideOffset placement/gap
       :collisionPadding placement/margin})))

(defn layer
  "Mounts the peek card for `hover*`, or nothing while it is closed.

  Parameters:
  - `hover*` — the caller's `state` atom
  - `card-props` — optional; everything the card needs besides the snapshot, as
    a function of that snapshot, so a caller can merge live data (a pinned
    card's tags). Defaults to the snapshot itself, which is what a caller with
    no live data to merge passes.
  - `on-dismiss` — what Escape and an outside press call; the caller decides
    whether dismissing also closes an editor it hosts
  - `copy` — labels

  The card itself is `card-view`, so a surface can render its Playbook state
  without mounting a layer."
  [{:keys [hover* card-props on-dismiss copy]
    :or {card-props identity}}]
  (let [hover @hover*]
    (r/with-let [binding* (atom nil)
                 bind! (fn [card-element]
                         (when-let [stop (:stop @binding*)]
                           (stop)
                           (reset! binding* nil))
                         (when (and card-element (:element @hover*))
                           ;; `:topLayer` because the card is anchored to a row or
                           ;; a chip inside one pane and has to paint over the
                           ;; sibling pane. A fixed element with `z-index: auto`
                           ;; loses to any positioned sibling later in tree order
                           ;; (measured: the conversation column covered it whole),
                           ;; and it also escapes the ancestors that clip.
                           (let [layer (component/anchor-bind-layer!
                                        card-element {:onDismiss on-dismiss
                                                      :topLayer true})
                                 anchored (component/anchor-position!
                                           #(:element @hover*)
                                           card-element
                                           #(position-options (:element @hover*) card-element))]
                             (reset! binding* {:place (:place anchored)
                                               :stop (fn unbind! []
                                                       ((:stop anchored))
                                                       ((:stop layer)))}))))]
      (when (:preview hover)
        ;; The card outlives one anchor, so it is re-placed after every render
        ;; instead of once on mount.
        (r/after-render (fn [] (when-let [place (:place @binding*)] (place))))
        [card-view (merge (card-props (:preview hover))
                          {:copy copy
                           :bind! bind!
                           :cancel-hide! #(cancel-close! hover*)
                           :schedule-hide! #(schedule-close! hover*)})])
      (finally
        (when-let [stop (:stop @binding*)]
          (stop)
          (reset! binding* nil))))))

(defn host
  "One Thread peek card, for a surface that names Threads outside the Thread
       list — a conversation's sender chips, a Playbook scene.

       Returns: `{:on-enter (fn [snapshot element])`, `:on-leave (fn [])`,
       `:on-dismiss (fn [])`, `:layer (fn [opts] -> hiccup)`}`. Mount `:layer`
       inside the surface's root and give its chips `:on-enter` / `:on-leave`; the
       snapshot is the one `thread-selector`'s rows pass, so both surfaces show
       the same card."
  []
  (let [hover* (state)]
    {:on-enter (fn [snapshot element]
                 (cancel-close! hover*)
                 (open! hover* snapshot element))
     :on-leave (fn [] (schedule-close! hover*))
     :on-dismiss (fn [] (close! hover*))
     :layer (fn [opts] [layer (assoc opts :hover* hover*)])}))
