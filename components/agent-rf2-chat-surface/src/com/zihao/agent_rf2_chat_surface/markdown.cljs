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
