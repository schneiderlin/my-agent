(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.canvas
  (:require
   ["d3-force" :refer [forceCollide forceLink forceManyBody forceSimulation forceX forceY]]
   ["d3-selection" :refer [select]]
   ["d3-zoom" :refer [zoom zoomIdentity]]
   [reagent.core :as r]))

(def ^:private two-pi (* 2 js/Math.PI))
(def ^:private click-slop 4)
(defn- string-hash
  [value]
  (reduce (fn [hash char]
            (bit-or 0 (+ (* 31 hash) (.charCodeAt char 0))))
          2166136261
          (map str value)))

(defn- seeded-position
  [id index total]
  (let [hash (js/Math.abs (string-hash id))
        angle (+ (* two-pi (/ index (max total 1)))
                 (* 0.28 (/ (mod hash 101) 101)))
        ring (+ 72 (* 27 (mod hash 5)))]
    {:x (* ring (js/Math.cos angle))
     :y (* ring (js/Math.sin angle))}))

(defn- canvas-point
  [canvas event]
  (let [rect (.getBoundingClientRect canvas)]
    {:x (- (.-clientX event) (.-left rect))
     :y (- (.-clientY event) (.-top rect))}))

(defn- world-point
  [transform {:keys [x y]}]
  {:x (/ (- x (.-x transform)) (.-k transform))
   :y (/ (- y (.-y transform)) (.-k transform))})

(defn- node-map
  [nodes]
  (into {} (map (juxt #(.-id %) identity) (array-seq nodes))))

(defn- topic-layout [clusters portrait?]
  ;; Give each source a patch of space, independently of individual node positions.
  (let [cols (max 1 (js/Math.round (js/Math.sqrt (* 1.75 (count clusters)))))
        rows (js/Math.ceil (/ (count clusters) cols))
        step (+ 115 (* 25 (js/Math.sqrt (reduce max 0 (map #(count (:members %)) clusters)))))]
    (mapv (fn [i {:keys [members] :as cluster}]
            (let [row (quot i cols)
                  width (min cols (- (count clusters) (* row cols)))
                  x (* step (+ (- (mod i cols) (/ (dec width) 2)) (* 0.15 (js/Math.sin (* 2 row)))))
                  y (* step (+ (- row (/ (dec rows) 2)) (* 0.22 (js/Math.sin (* 3.8 i)))))]
              (assoc cluster :x (if portrait? y x) :y (if portrait? x y)
                     :radius (max 85 (* 15 (js/Math.sqrt (count members))))
                     :color (str "hsl(" (mod (+ 258 (* 137 i)) 360) " 56% 65%)"))))
          (range) clusters)))

(defn- inference-depths
  [node-ids edges]
  (let [ids (set node-ids)
        start (zipmap node-ids (repeat 0))]
    (loop [depths start
           iteration 0]
      (if (>= iteration (count node-ids))
        depths
        (let [next-depths
              (reduce (fn [result {:keys [from to]}]
                        (if (and (contains? ids from) (contains? ids to))
                          (update result to max (inc (get depths from 0)))
                          result))
                      depths
                      edges)]
          (if (= depths next-depths)
            depths
            (recur next-depths (inc iteration))))))))

(defn- cluster-force [by-id topics strength]
  (let [groups (mapv #(update % :members (fn [ids] (into [] (keep by-id) ids))) topics)]
    (fn [alpha]
      (doseq [{:keys [members radius]} groups :when (seq members)]
        (let [cx (/ (reduce + (map #(.-x %) members)) (count members))
              cy (/ (reduce + (map #(.-y %) members)) (count members))]
          (doseq [node members :when (nil? (.-fx node))]
            (let [dx (- cx (.-x node)) dy (- cy (.-y node))
                  d (js/Math.hypot dx dy)]
              (when (> d radius)
                (let [pull (* alpha strength 2.27 (- 1 (/ radius d)))]
                  (set! (.-vx node) (+ (.-vx node) (* dx pull)))
                  (set! (.-vy node) (+ (.-vy node) (* dy pull))))))))))))

(defn- depth-force
  [nodes logical-edges joints {:keys [depth-anchor depth-strength depth-spacing
                               base-ring-radius]}]
  (let [node-by-id (node-map nodes)
        real-node-ids (->> (array-seq nodes)
                           (map #(.-id %))
                           (remove joints)
                           vec)
        depths (inference-depths real-node-ids logical-edges)
        max-depth (reduce max 0 (vals depths))]
    (fn [alpha]
      (when-not (= :off depth-anchor)
        (let [pull (* depth-strength alpha 0.16)]
          (doseq [[id depth] depths]
            (when-let [node (get node-by-id id)]
              (case depth-anchor
                :vertical
                (let [target-y (* (- max-depth depth) depth-spacing)]
                  (set! (.-vy node) (+ (or (.-vy node) 0)
                                       (* (- target-y (.-y node)) pull))))

                :radial
                (let [radius (+ base-ring-radius (* depth depth-spacing))
                      angle (js/Math.atan2 (.-y node) (.-x node))
                      target-x (* radius (js/Math.cos angle))
                      target-y (* radius (js/Math.sin angle))]
                  (set! (.-vx node) (+ (or (.-vx node) 0)
                                       (* (- target-x (.-x node)) pull)))
                  (set! (.-vy node) (+ (or (.-vy node) 0)
                                       (* (- target-y (.-y node)) pull))))
                nil))))))))

(defn- sync-canvas-size!
  [{:keys [canvas ctx]}]
  (let [width (max 1 (.-clientWidth canvas))
        height (max 1 (.-clientHeight canvas))
        dpr (or (.-devicePixelRatio js/window) 1)
        bitmap-width (js/Math.round (* width dpr))
        bitmap-height (js/Math.round (* height dpr))]
    (when (or (not= (.-width canvas) bitmap-width)
              (not= (.-height canvas) bitmap-height))
      (set! (.-width canvas) bitmap-width)
      (set! (.-height canvas) bitmap-height))
    (.setTransform ctx dpr 0 0 dpr 0 0)
    {:width width :height height :dpr dpr}))

(defn- graph-bounds
  [nodes]
  (when (seq nodes)
    (reduce (fn [{:keys [min-x min-y max-x max-y]} node]
              {:min-x (min min-x (.-x node))
               :min-y (min min-y (.-y node))
               :max-x (max max-x (.-x node))
               :max-y (max max-y (.-y node))})
            {:min-x js/Number.POSITIVE_INFINITY
             :min-y js/Number.POSITIVE_INFINITY
             :max-x js/Number.NEGATIVE_INFINITY
             :max-y js/Number.NEGATIVE_INFINITY}
            nodes)))

(defn- fit-transform
  [nodes width height]
  (if-let [{:keys [min-x min-y max-x max-y]} (graph-bounds nodes)]
    (let [scale (min 3 (/ (* width 0.82) (max 1 (- max-x min-x)))
                       (/ (* height 0.78) (max 1 (- max-y min-y))))]
      {:k scale
       :x (/ (- width (* scale (+ min-x max-x))) 2)
       :y (/ (- height (* scale (+ min-y max-y))) 2)})
    {:k 1 :x (/ width 2) :y (/ height 2)}))

(defn- visible-node? [visible-ids id]
  (or (nil? visible-ids) (contains? visible-ids id)))

(defn- draw-regions! [{:keys [ctx mask glow topics by-id settings transform*]} visible-ids width height]
  (let [{:keys [enabled? padding opacity]} (:regions settings)
        tr @transform* k (.-k tr)]
    (when (and enabled? (seq topics))
      ;; Union each topic's dots and internal links before softening the silhouette.
      (let [ink (.getContext mask "2d")
            scale (min 0.4 (/ 0.32 k))
            margin (js/Math.ceil (* 3 padding scale))
            w (+ (* 2 margin) (js/Math.ceil (* width (/ scale k))))
            h (+ (* 2 margin) (js/Math.ceil (* height (/ scale k))))]
        (when (not= w (.-width mask)) (set! (.-width mask) w))
        (when (not= h (.-height mask)) (set! (.-height mask) h))
        (.resetTransform ink)
        (.clearRect ink 0 0 w h)
        (.translate ink margin margin)
        (.scale ink scale scale)
        (.translate ink (/ (.-x tr) k) (/ (.-y tr) k))
        (set! (.-lineCap ink) "round")
        (set! (.-lineWidth ink) (* 2 padding))
        (doseq [{:keys [members color edges]} topics]
          (set! (.-strokeStyle ink) color)
          (.beginPath ink)
          (doseq [id members :when (visible-node? visible-ids id)
                  :let [n (by-id id)] :when n]
            (.moveTo ink (.-x n) (.-y n))
            (.lineTo ink (.-x n) (.-y n)))
          (doseq [{:keys [from to]} edges
                  :when (and (visible-node? visible-ids from) (visible-node? visible-ids to))]
            (.moveTo ink (.-x (by-id from)) (.-y (by-id from)))
            (.lineTo ink (.-x (by-id to)) (.-y (by-id to))))
          (.stroke ink))
        ;; Blur at mask resolution, independent of the display's pixel ratio.
        (when (not= w (.-width glow)) (set! (.-width glow) w))
        (when (not= h (.-height glow)) (set! (.-height glow) h))
        (let [soft (.getContext glow "2d")]
          (.clearRect soft 0 0 w h)
          (set! (.-filter soft) (str "blur(" (* padding scale) "px)"))
          (.drawImage soft mask 0 0))
        (.save ctx)
        (set! (.-globalAlpha ctx) opacity)
        (.drawImage ctx glow (* (- margin) (/ k scale)) (* (- margin) (/ k scale))
                    (* w (/ k scale)) (* h (/ k scale)))
        (.restore ctx)))))

(defn- arrow!
  [ctx from to from-radius to-radius arrow-size headless?]
  (let [dx (- (.-x to) (.-x from))
        dy (- (.-y to) (.-y from))
        distance (js/Math.hypot dx dy)]
    (when (> distance (+ from-radius to-radius 0.1))
      (let [ux (/ dx distance)
            uy (/ dy distance)
            start-x (+ (.-x from) (* ux from-radius))
            start-y (+ (.-y from) (* uy from-radius))
            tip-x (- (.-x to) (* ux to-radius))
            tip-y (- (.-y to) (* uy to-radius))
            shaft-x (if headless? tip-x (- tip-x (* ux arrow-size)))
            shaft-y (if headless? tip-y (- tip-y (* uy arrow-size)))]
        (.beginPath ctx)
        (.moveTo ctx start-x start-y)
        (.lineTo ctx shaft-x shaft-y)
        (.stroke ctx)
        (when-not headless?
          (let [wing (* arrow-size 0.56)
                base-x (- tip-x (* ux arrow-size))
                base-y (- tip-y (* uy arrow-size))]
            (.beginPath ctx)
            (.moveTo ctx tip-x tip-y)
            (.lineTo ctx (+ base-x (* (- uy) wing))
                     (+ base-y (* ux wing)))
            (.lineTo ctx (+ base-x (* uy wing))
                     (+ base-y (* (- ux) wing)))
            (.closePath ctx)
            (.fill ctx)))))))

(defn- truncate-label
  [ctx label max-width]
  (if (<= (.-width (.measureText ctx label)) max-width)
    label
    (loop [candidate label]
      (if (or (<= (count candidate) 1)
              (<= (.-width (.measureText ctx (str candidate "…"))) max-width))
        (str candidate "…")
        (recur (subs candidate 0 (dec (count candidate))))))))

(defn- canvas-theme [canvas]
  (let [style (js/getComputedStyle canvas)
        token #(.trim (.getPropertyValue style (str "--web-ui-color-" %)))]
    {:font (.-fontFamily style) :text (.-color style) :edge (token "text-muted")
     :caption (js/parseFloat (.getPropertyValue style "--web-ui-type-caption-size"))
     :surface (token "surface") :node (.-color style)}))

(defn- reserve-label! [boxes x y width height]
  (let [end (+ x width)
        top (- y (* 0.6 height))
        bottom (+ y (* 0.6 height))]
    (when-not (.some boxes (fn [box]
                             (and (< x (.-end box)) (> end (.-x box))
                                  (< top (.-bottom box)) (> bottom (.-top box)))))
      (.push boxes #js {:x x :end end :top top :bottom bottom}))))

(defn- draw-cluster-labels! [ctx snapshot by-id settings visible-ids transform width height theme boxes]
  (let [{:keys [labels? label-size]} (:regions settings)
        k (.-k transform)
        font-size (/ (* label-size (if (< width 540) 0.78 1)) k)
        left (.invertX transform 10)
        right (.invertX transform (- width 10))
        gap (+ font-size (/ 6 k))]
    (when labels?
      (.save ctx)
      (set! (.-font ctx) (str "650 " font-size "px " (:font theme)))
      (set! (.-textBaseline ctx) "middle")
      (set! (.-fillStyle ctx) (:text theme))
      (set! (.-strokeStyle ctx) (:surface theme))
      (set! (.-lineWidth ctx) (/ 3 k))
      (doseq [[id node] by-id :when (visible-node? visible-ids id)]
        (let [r (/ (+ (:node-size settings) 3) k)]
          (.push boxes #js {:x (- (.-x node) r) :end (+ (.-x node) r)
                            :top (- (.-y node) r) :bottom (+ (.-y node) r)})))
      (doseq [{:keys [label members]} (:clusters snapshot) :when (seq label)
              :let [points (keep by-id (filter #(visible-node? visible-ids %) members))]
              :when (seq points)]
        (let [{:keys [min-x max-x min-y max-y]} (graph-bounds points)
              text (truncate-label ctx label (min (/ 360 k) (* 0.44 (- right left))))
              w (.-width (.measureText ctx text))
              x (max left (min (- right w) (/ (- (+ min-x max-x) w) 2)))
              candidates (mapcat (fn [n] [(- min-y (* n gap)) (+ max-y (* n gap))]) (range 1 5))]
          (when (and (< left max-x) (< min-x right))
            (when-let [y (some #(when (and (<= label-size (.applyY transform %) (- height label-size))
                                           (reserve-label! boxes x % w font-size)) %) candidates)]
              (.strokeText ctx text x y)
              (.fillText ctx text x y)))))
      (.restore ctx))))

(defn- draw!
  [{:keys [ctx snapshot nodes settings transform* hover-id* selected-id theme
           joints] :as renderer}]
  (let [{:keys [width height dpr]} (sync-canvas-size! renderer)
        transform @transform*
        node-by-id (:by-id renderer)
        visible-ids (when-let [matches (:visible-ids renderer)] (into matches joints))
        k (.-k transform)
        node-radius (/ (* (:node-size settings) (max 0.55 (min 1.25 (js/Math.sqrt k)))) k)
        active (or @hover-id* selected-id)
        near (when active (get (:neighbors renderer) active))
        boxes #js []]
    (.save ctx)
    (.setTransform ctx dpr 0 0 dpr 0 0)
    (.clearRect ctx 0 0 width height)
    (draw-regions! renderer visible-ids width height)
    (.translate ctx (.-x transform) (.-y transform))
    (.scale ctx k k)

    (set! (.-strokeStyle ctx) (:edge theme))
    (set! (.-fillStyle ctx) (:edge theme))
    (doseq [{:keys [from to]} (:edges snapshot)
            :when (and (visible-node? visible-ids from)
                       (visible-node? visible-ids to))]
      (when-let [a (get node-by-id from)]
        (when-let [b (get node-by-id to)]
          (let [hot? (or (= active from) (= active to))]
            (set! (.-globalAlpha ctx) (cond hot? 1 active 0.24 :else 0.66))
            (set! (.-lineWidth ctx) (/ (* (:edge-width settings) (if hot? 1.3 0.55)) k)))
          (arrow! ctx a b
                  (if (joints from) 0 node-radius)
                  (if (joints to) 0 node-radius)
                  (/ (:arrowhead-size settings) k)
                  (joints to)))))

    (set! (.-globalAlpha ctx) 1)
    (doseq [node (array-seq nodes)
            :let [id (.-id node) hot? (or (= id active) (contains? near id))]
            :when (and (visible-node? visible-ids id)
                       (not (joints id)))]
      (set! (.-fillStyle ctx) (:node theme))
      (when (= id active)
        (.beginPath ctx)
        (.arc ctx (.-x node) (.-y node) (+ node-radius (/ 4 k)) 0 two-pi)
        (set! (.-lineWidth ctx) (/ 1 k))
        (set! (.-strokeStyle ctx) (:node theme))
        (set! (.-globalAlpha ctx) 1)
        (.stroke ctx))
      (set! (.-globalAlpha ctx) (if (and active (not hot?)) 0.45 1))
      (.beginPath ctx)
      (.arc ctx (.-x node) (.-y node) (if hot? (+ node-radius (/ 1.4 k)) node-radius) 0 two-pi)
      (.fill ctx))
    (set! (.-globalAlpha ctx) 1)

    (when-let [node (get node-by-id @hover-id*)]
      (when (visible-node? visible-ids (.-id node))
        (.save ctx)
        (.setTransform ctx dpr 0 0 dpr 0 0)
        (set! (.-font ctx) (str "500 " (:caption theme) "px " (:font theme)))
        (set! (.-textBaseline ctx) "middle")
        (set! (.-textAlign ctx) "left")
        (let [x (.applyX transform (.-x node))
              y (.applyY transform (.-y node))
              text (truncate-label ctx (.-label node) (- width 28))
              w (+ 16 (.-width (.measureText ctx text)))
              h (+ 10 (:caption theme))
              start (max 6 (min (- width w 6) (- x (/ w 2))))
              gap (+ (* node-radius k) 6)
              top (if (< y (+ h gap 4)) (+ y gap) (- y gap h))]
          (set! (.-fillStyle ctx) (:text theme))
          (.beginPath ctx)
          (.roundRect ctx start top w h 5)
          (.fill ctx)
          (set! (.-fillStyle ctx) (:surface theme))
          (.fillText ctx text (+ start 8) (+ top (/ h 2)))
          (reserve-label! boxes (.invertX transform start) (.invertY transform (+ top (/ h 2)))
                          (/ w k) (/ h k)))
        (.restore ctx)))

    (draw-cluster-labels! ctx snapshot node-by-id settings visible-ids transform width height theme boxes)
    (.restore ctx)))

(defn- mark-dirty!
  [renderer]
  (when (compare-and-set! (:frame-id* renderer) nil :scheduled)
    (reset! (:frame-id* renderer)
            (js/requestAnimationFrame
             (fn [_]
               (reset! (:frame-id* renderer) nil)
               (when-not @(:destroyed?* renderer)
                 (draw! renderer)))))))

(defn- update-physics!
  [{:keys [simulation settings nodes snapshot joints by-id topics membership] :as renderer}]
  (let [{:keys [node-repulsion edge-attraction edge-length central-pull
                cluster-pull friction] :as physics} (:physics settings)
        links (into-array (for [{:keys [from to]} (:edges snapshot)
                                :let [bridge? (not= (:id (membership from)) (:id (membership to)))]]
                            #js {:source (by-id from) :target (by-id to)
                                 :length (* edge-length (if bridge? 5.375 0.625)
                                            (if (or (joints from) (joints to)) 0.55 1))
                                 :pull (* edge-attraction (if bridge? 0.025 0.48))}))
        link-force (-> (forceLink links) (.distance #(.-length %)) (.strength #(.-pull %)))
        anchor (fn [axis] (fn [node] (axis (membership (.-id node)) 0)))
        pull (* central-pull 0.2)]
    (.force simulation "link" link-force)
    (.force simulation "charge" (-> (forceManyBody) (.strength (/ node-repulsion 22)) (.distanceMax 185)))
    (.force simulation "collision" (forceCollide 6))
    (.force simulation "x" (.strength (forceX (anchor :x)) pull))
    (.force simulation "y" (.strength (forceY (anchor :y)) pull))
    (.force simulation "cluster" (cluster-force by-id topics cluster-pull))
    (.force simulation "depth" (when-not (= :off (:depth-anchor physics))
                                 (depth-force nodes (:logical-edges snapshot) joints physics)))
    (.velocityDecay simulation friction)
    (.alpha simulation 1)
    (.restart simulation)
    (mark-dirty! renderer)))

(defn- nearest-node
  [{:keys [nodes transform* visible-ids joints]} screen-pos]
  (let [transform @transform*
        world (world-point transform screen-pos)
        radius (/ 12 (.-k transform))]
    (reduce (fn [best node]
              (let [id (.-id node)]
                (if (or (joints id)
                        (not (visible-node? visible-ids id)))
                  best
                  (let [distance (js/Math.hypot (- (:x world) (.-x node))
                                                (- (:y world) (.-y node)))]
                    (if (and (<= distance radius)
                             (or (nil? best) (< distance (:distance best))))
                      {:node node :distance distance}
                      best)))))
            nil
            (array-seq nodes))))

(defn- install-pointer-handlers!
  [renderer*]
  (let [{:keys [canvas simulation transform* hover-id* drag*]} @renderer*
        current-renderer #(deref renderer*)
        select-node! (fn [node-id]
                       (when-let [on-select (:on-select (current-renderer))]
                         (on-select node-id)))
        mark-current-dirty! #(mark-dirty! (current-renderer))
        nearest-current-node #(nearest-node (current-renderer) %)
        move!
        (fn [event]
          (let [screen-pos (canvas-point canvas event)]
            (if-let [{:keys [node pointer-id start moved?]} @drag*]
              (when (= pointer-id (.-pointerId event))
                (let [world (world-point @transform* screen-pos)
                      moved? (or moved?
                                 (> (js/Math.hypot (- (:x screen-pos) (:x start))
                                                   (- (:y screen-pos) (:y start)))
                                    click-slop))]
                  (swap! drag* assoc :moved? moved?)
                  (when moved?
                    (set! (.-fx node) (:x world))
                    (set! (.-fy node) (:y world))
                    (reset! (:user-view?* (current-renderer)) true)
                    (reset! hover-id* (.-id node))
                    (.alphaTarget simulation 0.3)
                    (.restart simulation))))
              (let [hit (nearest-current-node screen-pos)
                    id (some-> hit :node .-id)]
                (when (not= id @hover-id*)
                  (reset! hover-id* id)
                  (set! (.. canvas -style -cursor) (if id "pointer" "grab"))
                  (mark-current-dirty!))))))
        down!
        (fn [event]
          (when (and (= 0 (.-button event)) (nil? @drag*))
            (let [screen-pos (canvas-point canvas event)]
              (when-let [node (:node (nearest-current-node screen-pos))]
                (.preventDefault event)
                (.stopPropagation event)
                (.stopImmediatePropagation event)
                (.setPointerCapture canvas (.-pointerId event))
                (reset! drag* {:node node
                               :pointer-id (.-pointerId event)
                               :start screen-pos
                               :moved? false})))))
        up!
        (fn [event]
          (when-let [{:keys [node pointer-id moved?]} @drag*]
            (when (= pointer-id (.-pointerId event))
              (when (.hasPointerCapture canvas pointer-id)
                (.releasePointerCapture canvas pointer-id))
              (set! (.-fx node) nil)
              (set! (.-fy node) nil)
              (when moved?
                (when-let [{:keys [x y radius]} (get (:membership (current-renderer)) (.-id node))]
                  (when (> (js/Math.hypot (- (.-x node) x) (- (.-y node) y)) radius)
                    (.alpha simulation (max 0.3 (.alpha simulation))))))
              (.alphaTarget simulation 0)
              (reset! drag* nil)
              (reset! hover-id* nil)
              (mark-current-dirty!)
              (when (and (not moved?) (= "pointerup" (.-type event)))
                (select-node! (.-id node))))))
        leave!
        (fn [_]
          (when-not @drag*
            (reset! hover-id* nil)
            (set! (.. canvas -style -cursor) "grab")
            (mark-current-dirty!)))
        stage-click!
        (fn [event]
          (when (and (= (.-target event) canvas)
                     (nil? (:node (nearest-current-node (canvas-point canvas event)))))
            (select-node! nil)))]
    (.addEventListener canvas "pointermove" move!)
    (.addEventListener canvas "pointerdown" down! true)
    (.addEventListener canvas "pointerup" up!)
    (.addEventListener canvas "pointercancel" up!)
    (.addEventListener canvas "pointerleave" leave!)
    (.addEventListener canvas "click" stage-click!)
    {:move move! :down down! :up up! :leave leave! :click stage-click!}))

(defn- fit!
  [{:keys [canvas nodes zoom-behavior transform*] :as renderer}]
  (let [{:keys [width height]} (sync-canvas-size! renderer)
        {:keys [k x y]} (fit-transform (array-seq nodes) width height)
        transform (-> zoomIdentity (.translate x y) (.scale k))]
    (reset! transform* transform)
    (.call (select canvas) (.-transform zoom-behavior) transform)
    (mark-dirty! renderer)))

(defn- create-renderer!
  [renderer* canvas {:keys [snapshot settings visible-ids selected-id on-select]}]
  (let [ctx (.getContext canvas "2d")
        total (count (:nodes snapshot))
        topics (topic-layout (:clusters snapshot) (< (.-clientWidth canvas) (.-clientHeight canvas)))
        membership (into {} (for [topic topics id (:members topic)] [id topic]))
        internal (group-by (fn [{:keys [from to]}]
                             (let [a (:id (membership from))]
                               (when (= a (:id (membership to))) a))) (:edges snapshot))
        neighbors (reduce (fn [m {:keys [from to]}]
                            (-> m (update from (fnil conj #{}) to) (update to (fnil conj #{}) from)))
                          {} (:logical-edges snapshot))
        nodes (clj->js
               (map-indexed
                (fn [index {:keys [id name]}]
                  (let [topic (membership id)
                        {:keys [x y]} (seeded-position id index total)]
                    {:id id :label name :x (+ (:x topic 0) x) :y (+ (:y topic 0) y)}))
                (:nodes snapshot)))
        transform* (atom zoomIdentity)
        user-view?* (atom false)
        size* (atom [(.-clientWidth canvas) (.-clientHeight canvas)])
        frame-id* (atom nil)
        hover-id* (atom nil)
        drag* (atom nil)
        destroyed?* (atom false)
        simulation (-> (forceSimulation nodes) (.alphaDecay 0.05) (.alphaMin 0.005))
        zoom-behavior
        (-> (zoom)
            (.scaleExtent #js [0.05 24])
            (.filter (fn [event]
                       (and (or (= "wheel" (.-type event)) (not (.-ctrlKey event)))
                            (nil? @drag*))))
            (.on "zoom"
                 (fn [event]
                   (when (.-sourceEvent event) (reset! user-view?* true) (reset! hover-id* nil))
                   (reset! transform* (.-transform event))
                   (when-let [renderer @renderer*]
                     (mark-dirty! renderer)))))
        renderer {:canvas canvas
                  :mask (.createElement js/document "canvas")
                  :glow (.createElement js/document "canvas")
                  :user-view?* user-view?*
                  :membership membership
                  :neighbors neighbors
                  :by-id (node-map nodes)
                  :topics (mapv #(assoc % :edges (internal (:id %))) topics)
                  :theme (canvas-theme canvas)
                  :ctx ctx
                  :snapshot snapshot
                  :settings settings
                  :visible-ids visible-ids
                  :selected-id selected-id
                  :on-select on-select
                  :nodes nodes
                  :simulation simulation
                  :zoom-behavior zoom-behavior
                  :transform* transform*
                  :frame-id* frame-id*
                  :hover-id* hover-id*
                  :drag* drag*
                  :destroyed?* destroyed?*
                  :joints (set (map :id (:imp-links snapshot)))}]
    (reset! renderer* renderer)
    (swap! renderer* assoc :pointer-handlers (install-pointer-handlers! renderer*))
    (.call (select canvas) zoom-behavior)
    (.on (select canvas) "dblclick.zoom" nil)
    (set! (.. canvas -style -cursor) "grab")
    (.on simulation "tick"
         (fn []
           (when-let [renderer @renderer*]
             (mark-dirty! renderer))))
    (.on simulation "end"
         (fn []
           (when-let [renderer @renderer*]
             (when-not @user-view?* (fit! renderer))
             (mark-dirty! renderer))))
    (let [resize-observer
          (js/ResizeObserver.
           (fn [_]
             (when-let [renderer @renderer*]
               (let [w (.-clientWidth canvas) h (.-clientHeight canvas)
                     [old-w old-h] @size*]
                 (when (and (pos? w) (pos? h))
                   (reset! size* [w h])
                   (if @user-view?*
                     ;; Translate in screen pixels so the same graph point stays centered.
                     (.call (select canvas) (.-transform zoom-behavior)
                            (.translate @transform* (/ (- w old-w) 2 (.-k @transform*))
                                                   (/ (- h old-h) 2 (.-k @transform*))))
                     (fit! renderer)))))))]
      (.observe resize-observer canvas)
      (swap! renderer* assoc :resize-observer resize-observer)
      (let [renderer @renderer*]
        (update-physics! renderer)
        ;; Prewarm the deterministic layout before the first fit so disconnected
        ;; clusters do not drift outside the viewport while the simulation settles.
        (.alphaTarget simulation 0.3)
        (.tick simulation 100)
        (.alphaTarget simulation 0)
        (.tick simulation 80)
        (js/requestAnimationFrame
         (fn [_]
           (when-let [renderer @renderer*]
             (fit! renderer)
             (mark-dirty! renderer))))
        renderer))))

(defn- update-renderer!
  [renderer {:keys [settings visible-ids selected-id on-select]}]
  (let [settings-changed? (not= (:physics settings) (get-in renderer [:settings :physics]))
        renderer (assoc renderer
                        :theme (canvas-theme (:canvas renderer))
                        :settings settings
                        :visible-ids visible-ids
                        :selected-id selected-id
                        :on-select on-select)]
    (when settings-changed?
      (update-physics! renderer))
    (mark-dirty! renderer)
    renderer))

(defn- destroy-renderer!
  [{:keys [canvas simulation resize-observer frame-id*
           destroyed?* pointer-handlers]}]
  (reset! destroyed?* true)
  (.stop simulation)
  (.disconnect resize-observer)
  (.on (select canvas) ".zoom" nil)
  (when-let [frame-id @frame-id*]
    (when (number? frame-id)
      (js/cancelAnimationFrame frame-id)))
  (.removeEventListener canvas "pointermove" (:move pointer-handlers))
  (.removeEventListener canvas "pointerdown" (:down pointer-handlers) true)
  (.removeEventListener canvas "pointerup" (:up pointer-handlers))
  (.removeEventListener canvas "pointercancel" (:up pointer-handlers))
  (.removeEventListener canvas "pointerleave" (:leave pointer-handlers))
  (.removeEventListener canvas "click" (:click pointer-handlers))
  (set! (.. canvas -style -cursor) ""))

(defn graph-canvas
  [_props]
  (let [renderer* (atom nil)
        canvas* (atom nil)]
    (r/create-class
     {:display-name "KnowledgeGraphCanvas"
      :component-did-mount
      (fn [component]
        (when-let [canvas @canvas*]
          (create-renderer! renderer* canvas (r/props component))))
      :component-did-update
      (fn [component _]
        (when-let [renderer @renderer*]
          (let [props (r/props component)]
            (if (= (:snapshot renderer) (:snapshot props))
              (reset! renderer* (update-renderer! renderer props))
              (do
                (destroy-renderer! renderer)
                (create-renderer! renderer* @canvas* props))))))
      :component-will-unmount
      (fn [_]
        (when-let [renderer @renderer*]
          (destroy-renderer! renderer)))
      :reagent-render
      (fn [{:keys [snapshot]}]
        [:canvas {:data-knowledge-graph-canvas true
                  :ref #(reset! canvas* %)
                  :aria-label "Interactive knowledge graph"
                  :role "img"
                  :style {:display "block"
                          :height "100%"
                          :touch-action "none"
                          :width "100%"}
                  :data-empty (str (empty? (:nodes snapshot)))}])})))
