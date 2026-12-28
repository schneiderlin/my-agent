(ns com.zihao.math-rendering.interface
  "Self-hosted MathJax with root-scoped ownership. No host app dependency."
  (:require [goog.object :as gobj]
            [reagent.core :as r]))

(defonce ^:private load-promise (atom nil))
(defonce ^:private queue (atom (js/Promise.resolve nil)))
(defonce ^:private revisions (js/WeakMap.))

(defn- mathjax [] (gobj/get js/window "MathJax"))

(defn ensure-loaded!
  "Loads the vendored MathJax bundle into the page once and returns its start-up promise.

  The first call configures `js/MathJax` for untrusted TeX (no autoload, require, or html packages;
  no menu, speech, braille, or enrichment; SVG output with a local font cache), appends
  `/math-rendering/tex-svg.js`, and memoizes the resulting promise; later calls return the same
  promise.

  Returns: a promise resolving once MathJax has finished loading. A script load error rejects it.

  No parameters."
  []
  (or @load-promise
      (let [promise
            (js/Promise.
             (fn [resolve reject]
               (gobj/set js/window "MathJax"
                         (clj->js
                          {:startup {:typeset false
                                     :ready (fn []
                                              ;; The combined bundle appends its
                                              ;; preloaded packages on load.
                                              (gobj/set (gobj/get (gobj/get (mathjax) "config") "tex")
                                                        "packages" #js ["base" "ams" "newcommand" "noundefined"])
                                              (.defaultReady (gobj/get (mathjax) "startup")))}
                           :loader {:paths {:mathjax "/math-rendering"
                                            :fonts "/math-rendering"}}
                           :tex {:processEscapes true
                                 ;; No autoload/require/html: TeX is untrusted text.
                                 :packages ["base" "ams" "newcommand" "noundefined"]}
                           :output {:fontPath "/math-rendering"}
                           :svg {:fontCache "local"}
                           :options {:enableMenu false :enableSpeech false
                                     :enableBraille false :enableEnrichment false
                                     :menuOptions {:settings {:enrich false :speech false
                                                              :braille false}}}}))
               (let [script (.createElement js/document "script")]
                 (set! (.-id script) "shared-mathjax")
                 (set! (.-src script) "/math-rendering/tex-svg.js")
                 (set! (.-onload script)
                       #(resolve (gobj/getValueByKeys (mathjax) "startup" "promise")))
                 (set! (.-onerror script) reject)
                 (.appendChild (.-head js/document) script))))]
        (reset! load-promise promise)
        promise)))

(defn clear!
  "Reverts one host node to its pre-typeset state and invalidates any in-flight typeset.

  Parameters:
  - `node` — DOM node previously passed to `typeset!`, or nil.

  Returns: nil. Bumping the node's revision means a queued `typeset!` for it is skipped, and
  MathJax's `typesetClear` drops any generated output it already produced."
  [node]
  (when node
    (.set revisions node (inc (or (.get revisions node) 0)))
    (when-let [clear (some-> (mathjax) (gobj/get "typesetClear"))]
      (.call clear (mathjax) (array node)))))

(defn typeset!
  "Typesets the TeX in one host node, serialized behind every earlier request.

  Typesetting waits for `ensure-loaded!`, then runs only if the node is still connected and its
  revision has not changed since this call; a node that lost its connection is cleared instead, and
  a MathJax failure is logged and leaves the original text in place.

  Parameters:
  - `node` — DOM node whose `textContent` holds the TeX source, or nil.

  Returns: the new work queue promise, resolving when this request has been handled (including the
  skipped and failed cases); nil when `node` is nil."
  [node]
  (when node
    (let [revision (inc (or (.get revisions node) 0))]
      (.set revisions node revision)
      (swap! queue
             (fn [previous]
               (-> previous
                   (.then #(ensure-loaded!))
                   (.then (fn []
                            (when (and (.-isConnected node)
                                       (= revision (.get revisions node)))
                              (.typesetClear (mathjax) (array node))
                              (.typesetPromise (mathjax) (array node)))))
                   (.then (fn []
                            (when-not (.-isConnected node)
                              (clear! node))))
                   (.catch (fn [err]
                             ;; Keep the original text when assets/TeX fail.
                             (.warn js/console "MathJax rendering failed" err)))))))))

(defn typeset-root
  "Component class that typesets its rendered subtree whenever it mounts or updates.

  The returned class renders a `:div` carrying the attributes it was called with, and takes its
  children from the call, so it wraps ordinary hiccup. Typesetting runs in `component-did-mount` and
  `component-did-update`, and the subtree is cleared in `component-will-unmount`.

  Parameters:
  - the call's arguments — the signature is variadic (`[& _]`) and every argument is ignored; Reagent
    passes the component's attribute map and the children to the returned class, and only the
    attributes reach the `:div`.

  Returns: Reagent component class, used as `[typeset-root attrs & children]`."
  [& _]
  (let [node (atom nil)]
    (r/create-class
     {:display-name "MathJaxRoot"
      :component-did-mount (fn [_] (typeset! @node))
      :component-did-update (fn [_ _] (typeset! @node))
      :component-will-unmount (fn [_] (clear! @node))
      :reagent-render (fn [attrs & children]
                        (into [:div (assoc attrs :ref #(reset! node %))] children))})))

(defn- tex-island [{:keys [source display?]}]
  (let [node (atom nil)
        text (str (if display? "\\[" "\\(") source (if display? "\\]" "\\)"))]
    (r/create-class
     {:display-name "MathJaxTex"
      :component-did-mount
      (fn [_]
        ;; Reagent owns the empty host; MathJax alone owns its children.
        (set! (.-textContent @node) text)
        (let [host @node]
          (.then (typeset! host)
                 (fn []
                   (when (and (.-isConnected host)
                              (or (.querySelector host "[data-mml-node='merror']")
                                  (not (.querySelector host "svg"))))
                     (clear! host)
                     (set! (.-textContent host) text)
                     (.setAttribute host "data-math-state" "source"))))))
      :component-will-unmount (fn [_] (clear! @node))
      :reagent-render
      (fn [_]
        ;; One host tag for both modes: a display formula can start inside a
        ;; paragraph (authored `$$…$$` mid-sentence), where a `:div` host would
        ;; be invalid nesting. `display: block` gives it the same layout.
        [:span
         {:ref #(reset! node %)
          :data-math (if display? "display" "inline")
          :style (cond-> {:max-width "100%" :min-width 0
                          :overflow-x "auto" :overflow-y "hidden"
                          :display (if display? "block" "inline-block")}
                   (not display?) (assoc :vertical-align "middle"))}])})))

(defn tex
  "Inline or display formula island that MathJax owns.

  A changed source revision replaces only its formula island: the component is keyed by
  `[source display?]`, so editing the TeX remounts just this subtree instead of re-typesetting its
  siblings. Render failures revert the host to the original TeX text and mark it with
  `data-math-state=\"source\"`.

  Parameters:
  - `props` — formula props map:
    - `:source` — required; TeX source text, rendered as `\\(…\\)` when inline and `\\[…\\]`
      when displayed.
    - `:display?` — optional; true lays the formula out as its own block, false or nil as inline
      content. Both modes host on a `:span`, because a display formula may appear inside a
      paragraph.

  Returns: hiccup child of Reagent for the keyed formula island component."
  [{:keys [source display?] :as props}]
  ^{:key [source display?]} [tex-island props])
