(ns com.zihao.agent-rf2-chat-surface.markdown
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.markdown-copy :as copy]
            [com.zihao.agent-rf2-chat-surface.ui.thread-open :as thread-open]
            [com.zihao.re-frame-component.interface.controls :as controls]
            [reagent.core :as r]
            [com.zihao.markdown-rendering.interface :as markdown]))

(defn- copy-control [node source icon t toggle]
  (r/with-let [open? (r/atom false)
               state (r/atom nil)
               timer (atom nil)
               trigger (atom nil)]
    (let [table? (= :table (first node))
          label (fn [k fallback] (if t (t k) fallback))
          title (case @state
                  :ok (label :thread/copied "Copied")
                  :failed (label :conversation/copy-failed "Copy failed")
                  (if table? (label :conversation/copy-table "Copy table")
                      (label :conversation/copy-code "Copy code")))
          close! #(do (reset! open? false) (some-> @trigger .focus))
          report! (fn [s]
                    (js/clearTimeout @timer)
                    (reset! state s)
                    (reset! timer (js/setTimeout #(reset! state nil) 1800)))
          write! (fn [s]
                   (close!)
                   (if-let [clipboard (.-clipboard js/navigator)]
                     (-> (.writeText clipboard s)
                         (.then #(report! :ok))
                         (.catch #(report! :failed)))
                     (report! :failed)))]
      [:div.md-copy-control
       {:on-blur #(when-not (.contains (.-currentTarget %) (.-relatedTarget %))
                    (reset! open? false))
        :on-key-down #(when (and @open? (= "Escape" (.-key %)))
                        (.stopPropagation %) (close!))}
       toggle
       [:button.md-copy-trigger
        (cond-> {:type "button" :ref #(reset! trigger %) :aria-label title :title title
                 :on-click #(if table? (swap! open? not) (write! (copy/text node)))}
          table? (assoc :aria-expanded @open?))
        (icon (if (= :ok @state) :check :copy) {:size 15})]
       (when @open?
         [:div.md-copy-options
          [:button {:type "button" :on-click #(write! (copy/csv node))} "CSV"]
          [:button {:type "button" :on-click #(write! source)} "Markdown"]])
       [:span {:role "status"} (when (= :failed @state) title)]])
    (finally (js/clearTimeout @timer))))

(defn- diagram-block [node rendered icon t]
  (r/with-let [height (r/atom nil)
               source? (r/atom false)
               channel (js/MessageChannel.)
               port (.-port1 channel)
               load! (fn [event]
                       (set! (.-onmessage port)
                             (fn [e] (reset! height (.-data e))))
                       (.postMessage (.. event -currentTarget -contentWindow)
                                     (copy/text node) "*" #js [(.-port2 channel)]))]
    (let [ready? (pos? (or @height 0))
          show? (and ready? (not @source?))]
      [:div.md-copy-block {:data-kind "pre" :data-diagram (when ready? (if show? "diagram" "source"))}
       (when-not show? rendered)
       (when-not (= 0 @height)
         [:iframe.md-diagram {:src "/mermaid.html" :sandbox "allow-scripts" :loading "lazy"
                              :title "Mermaid" :tab-index -1 :on-load load!
                              :aria-hidden (not show?) :style {:height (or @height 1)}}])
       [copy-control node nil icon t
        (when ready?
          (controls/button {:data-action "toggle-mermaid" :on-click #(swap! source? not)}
                           (if show?
                             (if t (t :conversation/show-source) "Source")
                             (if t (t :conversation/show-diagram) "Diagram"))))]])
    (finally (.close port))))

(defn copyable-block [icon t node rendered]
  (cond
    (and (= :pre (first node)) (:fence-start (meta node))
         (= "language-mermaid" (str/lower-case (get-in node [1 1 :class])))
         (<= 1 (count (get-in node [1 2])) 50000))
    ^{:key (str (:fence-start (meta node)) ":" (get-in node [1 2]))}
    [diagram-block node rendered icon t]

    (or (= :pre (first node)) (:source (meta node)))
    [:div.md-copy-block {:data-kind (name (first node))}
     rendered [copy-control node (:source (meta node)) icon t nil]]
    :else rendered))

(defn project [item]
  (if (and (contains? #{:assistant :user} (:type item)) (string? (:content item)))
    (assoc item :content-hiccup (markdown/parse (:content item)))
    item))

(def ^:private graphemes (delay (when (exists? js/Intl.Segmenter) (js/Intl.Segmenter.))))
(def ^:private initial-opacity 0.69)

(defn- readable? [element scroll]
  ;; Only animate when the lightest frame still gives 4.5:1 contrast on the
  ;; conversation surface. Unknown or translucent colors keep their full ink.
  (letfn [(rgb [color]
            (when-let [parts (re-matches #"rgb\((\d+), (\d+), (\d+)\)" color)]
              (mapv js/Number (rest parts))))
          (light [channels]
            (reduce + 0.05
                    (map (fn [channel weight]
                           (let [v (/ channel 255)]
                             (* weight (if (<= v 0.04045) (/ v 12.92)
                                           (js/Math.pow (/ (+ v 0.055) 1.055) 2.4)))))
                         channels [0.2126 0.7152 0.0722])))]
    (let [fg (rgb (.-color (js/getComputedStyle element)))
          bg (rgb (.-backgroundColor (js/getComputedStyle scroll)))]
      (when (and fg bg)
        (let [ink (light (map #(+ %2 (* initial-opacity (- %1 %2))) fg bg))
              paper (light bg)]
          (>= (max ink paper) (* 4.5 (min ink paper))))))))

(defn- deepen! [^js element]
  (when (and element (.-animate element) (not (.-hidden js/document))
             (not (.-matches (js/matchMedia "(prefers-reduced-motion: reduce), (forced-colors: active), (prefers-contrast: more)"))))
    (when-let [scroll (.closest element ".chat-scroll")]
      (when (readable? element scroll)
        (dotimes [i 2]
          (.animate ^js (aget (.-children element) i)
                    #js [#js {:opacity initial-opacity} #js {:opacity 1}]
                    #js {:duration 120 :delay (* 30 i) :fill "backwards" :easing "ease-out"}))))))

(defn streaming-body [source body]
  ;; Track the last *committed* source for this mounted reply. A remount (e.g.
  ;; switching threads) starts at full opacity, as does any Markdown rewrite.
  (r/with-let [previous (volatile! source)]
    (let [body (assoc-in body [1 :ref] (fn [node] (when node (vreset! previous source)) nil))
          paragraph (peek body)
          text (when (and (vector? paragraph) (= :p (first paragraph))) (peek paragraph))
          added (- (count source) (count @previous))]
      (if (and (>= added 24) (string? text) (>= (count text) 24)
               (str/starts-with? source @previous) (str/ends-with? source text) @graphemes)
        (let [n (count text)
              part (/ (min added n) 3)
              segments (.segment ^js @graphemes text)
              a (.-index (.containing segments (js/Math.floor (- n (* 2 part)))))
              b (.-index (.containing segments (js/Math.floor (- n part))))]
          (conj (pop body)
                (conj (pop paragraph) (subs text 0 a)
                      [:span {:key (count source) :ref deepen!}
                       [:span (subs text a b)] [:span (subs text b)]])))
        body))))

(defn user-references
  "Decorate references in prose only. Code, links and unknown handles stay literal."
  [body {:keys [thread-peeks on-open-thread on-thread-peek on-thread-peek-leave]}]
  (letfn [(decorate [node]
            (cond
              (and (string? node) (str/includes? node "[Thread: "))
              (into [:<>]
                    (map-indexed
                     (fn [i part]
                       (let [[_ handle] (re-matches #"\[Thread: ([^\s\]]+)\]" part)]
                         (if-let [snapshot (get thread-peeks handle)]
                           [:span.tool-thread-ref
                            {:key i
                             :on-pointer-enter (when on-thread-peek #(on-thread-peek snapshot (.-currentTarget %)))
                             :on-pointer-leave (when on-thread-peek-leave (fn [_] (on-thread-peek-leave)))}
                            (thread-open/reference {:thread handle :title (:title snapshot)}
                                                   {:thread handle} on-open-thread)]
                           part))))
                    (str/split node #"(\[Thread: [^\s\]]+\])"))

              (and (vector? node) (keyword? (first node))
                   (not (#{:code :pre :a :button} (first node))))
              (mapv decorate node)

              :else node))]
    (decorate body)))
