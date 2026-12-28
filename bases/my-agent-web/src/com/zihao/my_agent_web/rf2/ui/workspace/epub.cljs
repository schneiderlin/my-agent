(ns com.zihao.my-agent-web.rf2.ui.workspace.epub
  (:require ["./epub_engine.js" :as engine]
            [com.zihao.design-system.interface.controls :as ds]
            [com.zihao.my-agent-web.rf2.ui.workspace.epub-model :as model]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def ^:private font-key "my-agent.epub.font-size")

(defn- stored [key]
  (try (.getItem js/localStorage key) (catch :default _ nil)))

(defn- save! [key value]
  (try (.setItem js/localStorage key value) (catch :default _ nil)))

(defn- read-json [key]
  (try (js->clj (js/JSON.parse (stored key)) :keywordize-keys true) (catch :default _ nil)))

(defn restore-event [] [::restore-font (model/font-size (read-json font-key))])

(rf/reg-sub ::font-size (fn [db _] (get-in db [:ui :epub :font-size] model/default-font-size)))
(rf/reg-event ::restore-font (fn [{:keys [db]} [_ size]] {:db (assoc-in db [:ui :epub :font-size] size)}))
(rf/reg-fx ::save-font (fn [_ size] (save! font-key (str size))))
(rf/reg-event ::adjust-font
 (fn [{:keys [db]} [_ action]]
   (let [size (model/adjust-font (get-in db [:ui :epub :font-size] model/default-font-size) action)]
     {:db (assoc-in db [:ui :epub :font-size] size) :fx [[::save-font size]]})))

(def ^:private locations-path [:ui :epub :locations])

(defn forget-location [db view-id]
  (update-in db locations-path dissoc view-id))

(rf/reg-sub ::location
 (fn [db [_ view-id book-id]]
   (let [location (get-in db (conj locations-path view-id))]
     (when (= book-id (:book-id location)) location))))

(rf/reg-event ::navigate
 (fn [{:keys [db]} [_ view-id book-id location]]
   (let [path (conj locations-path view-id)]
     {:db (if (= :epub (get-in db [:ui :desktop :workspace :layout :views view-id :type]))
            (assoc-in db path (assoc location :book-id book-id
                                     :request (inc (get-in db (conj path :request) 0))))
            db)})))

(def ^:private chapter-styles
  {"h1" {:font-size "1.85em" :line-height 1.17 :margin "1.35em 0 0.55em"}
   "h2" {:font-size "1.5em" :line-height 1.24 :margin "1.5em 0 0.55em"}
   "h3" {:font-size "1.22em" :line-height 1.3 :margin "1.5em 0 0.45em"}
   "h4" {:font-size "1.08em" :line-height 1.35 :margin "1.3em 0 0.4em"}
   "h5" {:font-size "1em" :margin "1.2em 0 0.35em"}
   "h6" {:font-size "0.93em" :margin "1.2em 0 0.35em"}
   "aside" {:margin "1.5em 0" :padding "0.6em 1em" :border "1px solid var(--web-ui-color-border)"}
   "pre" {:white-space "pre-wrap"}
   "figcaption" {:font-size "0.88em" :line-height 1.45}})

(def ^:private semantic-styles
  {"heading-line" {:display "block"}
   "subtitle" {:font-size "1.05em" :font-style "italic" :margin "0 0 0.8em"}
   "subheading" {:font-weight 700 :margin "1.2em 0 0.35em"}
   "notes" {:border-top "1px solid var(--web-ui-color-border)" :margin-top "2em" :padding-top "0.7em" :font-size "0.9em"}
   "note" {:font-size "0.9em"}
   "numbered-notes" {:list-style "none" :padding-inline-start 0}})

(defn- chapter-node [on-jump i node]
  (if (string? node)
    node
    (let [{:keys [tag block fragment src alt width height children kind target]} node
          style (merge (chapter-styles tag) (semantic-styles kind))]
      (with-meta
        (into [(if target :button (keyword tag))
               (cond-> {:data-epub-block block :data-epub-fragment fragment :data-epub-kind kind :style style}
                 src (assoc :src src :alt alt :width width :height height :draggable false
                            :style {:display "block" :max-width "100%" :height "auto" :margin "0.8em auto"})
                 target (assoc :type "button" :on-click #(on-jump (assoc target :focus? true))
                               :style {:background "none" :border 0 :padding 0 :font "inherit" :color "inherit"
                                       :text-decoration "underline" :text-underline-offset "0.16em"
                                       :cursor "pointer" :text-align "start"})
                 (and fragment (not target)) (assoc :tab-index -1))]
              (map-indexed (partial chapter-node on-jump) children))
        {:key i}))))

(defn- matching-node [scroller attr value]
  (when value
    (some #(when (= value (.getAttribute % attr)) %)
          (array-seq (.querySelectorAll scroller (str "[" attr "]"))))))

(defn- top-block [scroller]
  (let [top (.-top (.getBoundingClientRect scroller))]
    (some (fn [el]
            (let [rect (.getBoundingClientRect el)]
              (when (> (.-bottom rect) (+ top 1))
                [el (- (.-top rect) top)])))
          (array-seq (.querySelectorAll scroller "[data-epub-block]")))))

(defn- scroll-to! [scroller node offset]
  (if node
    (set! (.-scrollTop scroller) (+ (.-scrollTop scroller)
                                   (- (.-top (.getBoundingClientRect node))
                                      (.-top (.getBoundingClientRect scroller)) offset)))
    (set! (.-scrollTop scroller) 0)))

(defn- chapter-view [props]
  (r/with-let [node* (volatile! nil)
               set-node! #(vreset! node* %)
               rendered* (volatile! nil)
               layout! (fn [this]
                         (let [[_ {:keys [font-size location on-position]}] (r/argv this)
                               node @node*
                               previous @rendered*
                               jump? (not= location (:location previous))
                               resize? (not= font-size (:font-size previous))
                               [block offset] (when (and resize? (not jump?)) (top-block node))]
                           (when resize?
                             (set! (.. node -style -fontSize) (str font-size "px")))
                           (cond
                             jump? (let [target (or (matching-node node "data-epub-fragment" (:fragment location))
                                                    (matching-node node "data-epub-block" (:block location)))]
                                     (when (or target (not (:focus? location)) (nil? previous))
                                       (when (and target (:focus? location)) (.focus target #js {:preventScroll true}))
                                       (scroll-to! node target (if (:focus? location) 12 0))))
                             block (scroll-to! node block (max offset (- 1 (.-height (.getBoundingClientRect block))))))
                           (vreset! rendered* {:location location :font-size font-size})
                           (when jump?
                             (on-position (some-> (top-block node) first (.getAttribute "data-epub-block"))))))
               component (r/create-class
                          {:display-name "EpubChapter"
                           :component-did-mount layout!
                           :component-did-update (fn [this _] (layout! this))
                           :reagent-render
                           (fn [{:keys [tree on-position on-jump]}]
                             [:div {:ref set-node! :data-epub-page true :tab-index 0
                                    :on-scroll (fn [event]
                                                 (on-position (some-> (top-block (.-currentTarget event)) first
                                                                      (.getAttribute "data-epub-block"))))
                                    :style {:flex "1 1 0" :min-height 0 :overflow "auto" :overflow-anchor "none"}}
                              (into [:article {:style {:max-width "68ch" :margin "0 auto"
                                                      :padding "20px clamp(14px, 4%, 32px) 45vh"
                                                      :font-family "Georgia, 'Songti SC', serif"
                                                      :line-height 1.65 :overflow-wrap "anywhere"}}]
                                    (map-indexed (partial chapter-node on-jump) tree))])})]
    [component props]))

(defn reader-panel
  [{:keys [title t status toc total location tree font-size on-position on-jump on-recent]}]
  (let [chapter (:chapter location)
        section (when (and chapter total) (str (inc chapter) " / " total))
        selected (model/toc-index toc location)
        ready? (= "ready" status)]
    [:section {:data-region "workspace-epub" :data-state status :aria-label title
               :style {:height "100%" :display "flex" :flex-direction "column" :min-width 0
                       :background "var(--web-ui-color-surface)"}}
     [:div {:style {:display "flex" :gap "8px" :align-items "center" :padding "8px 12px"
                    :border-bottom "1px solid var(--web-ui-color-border)"}}
      (when on-recent
        [ds/button {:label (t :epub/recent) :variant :ghost
                    :attrs {:data-action "epub/show-recent"} :on-click on-recent}])
      [:select {:aria-label (t :epub/contents) :value (if (some? selected) (str selected) "") :disabled (empty? toc)
                :style {:width "100%" :min-width 0 :min-height "30px" :border "1px solid var(--web-ui-color-border)"
                        :font "inherit" :color "inherit" :background "var(--web-ui-color-surface)"}
                :on-change #(on-jump (select-keys (nth toc (js/Number (.. % -target -value))) [:chapter :fragment]))}
       [:option {:value "" :disabled true} (or section (t :epub/contents))]
       (for [[i {:keys [label depth]}] (map-indexed vector toc)]
         ^{:key i} [:option {:value (str i)} (str (apply str (repeat depth "  ")) label)])]]
     (if ready?
       [chapter-view {:tree tree :location location :font-size font-size :on-position on-position :on-jump on-jump}]
       [:div {:style {:flex 1}}
        [:p {:role (if (= "error" status) "alert" "status") :style {:margin "16px"}}
         (t (if (= "error" status) :epub/render-error :epub/loading))]])
     [:footer {:style {:display "flex" :align-items "center" :justify-content "space-between"
                       :flex-wrap "wrap" :gap "4px" :padding "8px 12px"
                       :border-top "1px solid var(--web-ui-color-border)"}}
      [ds/button {:label (t :epub/previous) :variant :ghost :disabled? (or (nil? section) (zero? chapter))
                  :attrs {:data-action "epub-prev"} :on-click #(on-jump {:chapter (dec chapter)})}]
      (when section [:output {:style {:font-variant-numeric "tabular-nums"}} section])
      [ds/button {:label (t :epub/next) :variant :ghost :disabled? (or (nil? section) (= (inc chapter) total))
                  :attrs {:data-action "epub-next"} :on-click #(on-jump {:chapter (inc chapter)})}]]]))

(defn- reader-instance [{:keys [book t font-size location on-jump on-opened on-recent]}]
  (r/with-let [{:keys [book-id data-base64]} book
               info* (r/atom nil)
               loaded* (r/atom nil)
               storage-key (str "my-agent.epub.position.v2/" book-id)
               saved* (volatile! nil)
               handle* (volatile! nil)
               alive? (volatile! true)
               requested* (volatile! nil)
               remember! (fn [chapter block]
                           (let [position {:chapter chapter :block block}]
                             (when (not= @saved* position)
                               (vreset! saved* position)
                               (save! storage-key (js/JSON.stringify (clj->js position))))))
               load! (fn [{:keys [chapter legacy request]}]
                       (let [token [chapter request]
                             current? #(and @alive? (= token @requested*))]
                         (vreset! requested* token)
                         (-> (js/Promise.resolve nil)
                             (.then (fn [] (when (current?) ((aget @handle* "chapter") chapter legacy))))
                             (.then (fn [data]
                                      (when (current?)
                                        (let [{:keys [tree legacyFragment]} (js->clj data :keywordize-keys true)]
                                          (reset! loaded* {:token token :status "ready" :tree (model/index-chapter tree)
                                                           :legacy-fragment legacyFragment})))))
                             (.catch (fn [_] (when (current?) (reset! loaded* {:token token :status "error"})))))))
               _ (-> (js/Promise.resolve nil)
                     (.then (fn []
                              (when @alive?
                                (let [handle (engine/openBook data-base64)]
                                  (vreset! handle* handle)
                                  (aget handle "info")))))
                     (.then (fn [info]
                              (when @alive?
                                (let [{:keys [toc chapters]} (js->clj info :keywordize-keys true)
                                      total (count chapters)
                                      saved (read-json storage-key)
                                      legacy (when-not saved (stored (str "my-agent.epub.cfi.v1/" book-id)))
                                      chapter (or (:chapter saved) (when legacy ((aget @handle* "legacyChapter") legacy)) 0)]
                                  (when (zero? total) (throw (js/Error. "Empty EPUB")))
                                  (reset! info* {:toc toc :total total})
                                  (when on-opened (on-opened))
                                  (when-not location
                                    (on-jump (if (and (integer? chapter) (<= 0 chapter) (< chapter total))
                                               (merge saved {:chapter chapter :legacy legacy})
                                               {:chapter 0})))))))
                     (.catch (fn [_] (when @alive? (reset! info* {:status "error"})))))]
    (let [{:keys [total] :as info} @info*
          {:keys [chapter legacy request]} location
          {:keys [token status tree legacy-fragment]} @loaded*]
      (when (and total (some? chapter)
                 (or (not= chapter (first @requested*))
                     (and (= token @requested*) (= "error" status) (not= request (second token)))))
        (load! location))
      (let [status (or (:status info) (when (and token (= token @requested*)) status) "loading")]
        [reader-panel (assoc info :title (:title book) :t t :font-size font-size :status status :tree tree
                             :location (cond-> location (and legacy legacy-fragment) (assoc :fragment legacy-fragment))
                             :on-position (partial remember! chapter) :on-jump on-jump :on-recent on-recent)]))
    (finally
      (vreset! alive? false)
      (when-let [handle @handle*] ((aget handle "dispose"))))))

(rf/reg-view ^{:rf/id ::reader} reader [{:keys [book t view-id on-opened on-recent]}]
  (let [book-id (:book-id book)]
    [reader-instance {:book book :t t :font-size @(subscribe [::font-size])
                      :on-opened on-opened :on-recent on-recent
                      :location @(subscribe [::location view-id book-id])
                      :on-jump #(dispatch [::navigate view-id book-id %])}]))

(def view (rf/view ::reader))
