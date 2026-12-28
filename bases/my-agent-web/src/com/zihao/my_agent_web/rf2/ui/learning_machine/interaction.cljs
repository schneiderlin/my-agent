(ns com.zihao.my-agent-web.rf2.ui.learning-machine.interaction
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as event]))

(defonce ^:private scroll-tops (js/WeakMap.))
(defonce ^:private boundary-wheel-intents (js/WeakMap.))

(defn thread-dispatch
  "Bind learning events to the conversation that rendered the control."
  [dispatch thread-id]
  (if thread-id
    #(dispatch (conj % thread-id))
    dispatch))

(def ^:private collapse-preview-threshold-px 120)
(def ^:private collapsed-dock-height-px 50)
(def ^:private collapse-preview-idle-ms 120)
(def ^:private collapse-preview-return-ms 180)

(defn- wheel-delta-px
  [node dom-event]
  (let [delta (.-deltaY dom-event)]
    (case (.-deltaMode dom-event)
      1 (* delta 16)
      2 (* delta (.-clientHeight node))
      delta)))

(defn- set-preview-height!
  [dock height transition]
  (let [style (.-style dock)
        height (str height "px")]
    (set! (.-transition style) transition)
    (set! (.-height style) height)
    (set! (.-maxHeight style) height)
    (set! (.-flexBasis style) height)))

(defn- clear-preview-height!
  [dock]
  (let [style (.-style dock)]
    (set! (.-transition style) "")
    (set! (.-height style) "")
    (set! (.-maxHeight style) "")
    (set! (.-flexBasis style) "")))

(defn- cancel-preview-return!
  [preview]
  (when-let [timer (:return-timer preview)]
    (js/clearTimeout timer)))

(defn- begin-preview-return!
  [dock {:keys [start-height] :as preview}]
  (cancel-preview-return! preview)
  (set-preview-height!
   dock start-height
   (str "height " collapse-preview-return-ms "ms ease-out, "
        "max-height " collapse-preview-return-ms "ms ease-out, "
        "flex-basis " collapse-preview-return-ms "ms ease-out"))
  (.set boundary-wheel-intents dock
        (assoc preview
               :return-timer
               (js/setTimeout
                (fn []
                  (clear-preview-height! dock)
                  (.delete boundary-wheel-intents dock))
                collapse-preview-return-ms))))

(defn- schedule-preview-return!
  [dock preview]
  (cancel-preview-return! preview)
  (.set boundary-wheel-intents dock
        (assoc preview
               :return-timer
               (js/setTimeout
                #(begin-preview-return! dock preview)
                collapse-preview-idle-ms))))

(defn- preview-collapse!
  [dock dispatch delta]
  (let [previous (.get boundary-wheel-intents dock)
        start-height (or (:start-height previous)
                         (.-height (.getBoundingClientRect dock)))
        progress (min collapse-preview-threshold-px
                      (+ (:progress previous 0) (js/Math.abs delta)))
        ratio (/ progress collapse-preview-threshold-px)
        height (- start-height
                  (* ratio (- start-height collapsed-dock-height-px)))
        preview {:start-height start-height :progress progress}]
    (cancel-preview-return! previous)
    (set-preview-height! dock height "none")
    (if (= progress collapse-preview-threshold-px)
      (do
        (.delete boundary-wheel-intents dock)
        (dispatch [event/collapse-question-id])
        (js/setTimeout #(clear-preview-height! dock) 0))
      (schedule-preview-return! dock preview))))

(defn relay-wheel-at-boundary!
  [conversation-node dispatch dom-event]
  (when conversation-node
    (let [dock (.-currentTarget dom-event)
          delta (wheel-delta-px dock dom-event)
          collapsed? (= "true" (.getAttribute dock "data-collapsed"))
          preview (.get boundary-wheel-intents dock)
          dock-distance-from-bottom (- (.-scrollHeight dock)
                                       (.-scrollTop dock)
                                       (.-clientHeight dock))
          dock-can-scroll? (if (neg? delta)
                             (pos? (.-scrollTop dock))
                             (pos? dock-distance-from-bottom))]
      (cond
        (and (not collapsed?)
             (neg? delta)
             (or preview (not dock-can-scroll?)))
        (do
          (.preventDefault dom-event)
          (preview-collapse! dock dispatch delta))

        (and (not (zero? delta)) (not dock-can-scroll?))
        (do
          (.preventDefault dom-event)
          (set! (.-scrollTop conversation-node)
                (max 0 (+ (.-scrollTop conversation-node) delta))))

        :else
        (when preview
          (.preventDefault dom-event)
          (begin-preview-return! dock preview))))))

(defn conversation-scrolled!
  [dispatch dom-event]
  (let [node (.-currentTarget dom-event)
        scroll-top (.-scrollTop node)
        previous-scroll-top (.get scroll-tops node)
        distance (- (.-scrollHeight node)
                    scroll-top
                    (.-clientHeight node))
        direction (cond
                    (nil? previous-scroll-top) (when (pos? distance) :up)
                    (< scroll-top previous-scroll-top) :up
                    (> scroll-top previous-scroll-top) :down
                    :else nil)]
    (.set scroll-tops node scroll-top)
    (dispatch [event/conversation-scrolled-id
               {:direction direction
                :distance-from-bottom distance}])))

(defn submit-handler
  "The answer-submit keystroke for one part of the question surface.

  The gesture comes from the shared send rule (`chat-surface/keydown-submits?`),
  so the dock and the message composer cannot drift apart. `:submit-shortcut` is
  the account's gesture; without it the handler keeps only Ctrl/Cmd+Enter, which
  is what the question surface as a whole wants.

  Parameters:
  - `dispatch` — dispatch function of the owning view.
  - `opts` — `:read-only?` for a submitted question; `:submit-shortcut` to let
    the answer fields follow the account preference (only they pass it, so Enter
    on an option or a button keeps its own meaning).

  Returns: a keydown handler."
  [dispatch {:keys [read-only? submit-shortcut]}]
  (fn [dom-event]
    (when (and (not read-only?)
               (chat-surface/keydown-submits?
                (or submit-shortcut chat-surface/modifier-enter-shortcut)
                dom-event))
      (.preventDefault dom-event)
      (dispatch [event/submit-id]))))
