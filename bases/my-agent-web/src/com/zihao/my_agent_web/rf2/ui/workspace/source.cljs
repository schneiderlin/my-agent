(ns com.zihao.my-agent-web.rf2.ui.workspace.source
  (:require [clojure.string :as str]
            [com.zihao.my-agent-web.rf2.ui.workspace.git-model :as model]
            [com.zihao.re-frame-component.interface.controls :as control]
            [reagent.core :as r]))

(def ^:private languages
  {"java" "java" "cljs" "clojure" "cljc" "clojure" "clj" "clojure" "edn" "clojure"
   "js" "javascript" "jsx" "javascript" "mjs" "javascript" "ts" "typescript" "tsx" "tsx"})

(defonce ^:private pending (atom {}))
(defonce ^:private worker
  (delay
    (try
      (doto (js/Worker. "/syntax/worker.js" #js {:type "module"})
        (.addEventListener "message"
                           (fn [event]
                             (let [data (.-data event) id (aget data "id")]
                               (when-let [deliver (get @pending id)]
                                 (swap! pending dissoc id)
                                 (deliver (js->clj (aget data "rows")))))))
        (.addEventListener "error" #(reset! pending {})))
      (catch :default _ nil))))

(defn- paint [text spans]
  (loop [pos 0 result [:code] [[start end kind] & more] spans]
    (if start
      (recur end (conj result (subs text pos start) [:span {:data-token kind} (subs text start end)]) more)
      (conj result (subs text pos)))))

(defn- highlight! [lang lines tokens side]
  (when (and lang (every? #(<= (count %) 1500) lines) @worker)
    (let [id (str (random-uuid)) start (js/performance.now)]
      (swap! pending assoc id
             (fn [spans]
               (when spans
                 (swap! tokens assoc side spans)
                 (.clearMeasures js/performance "git:highlight")
                 (.measure js/performance "git:highlight" #js {:start start}))))
      (js/requestAnimationFrame
       #(when (contains? @pending id)
          (.postMessage @worker #js {:id id :lang lang :text (str/join "\n" lines)})))
      id)))

(defn- gutter [n open! label]
  (if (and n open!)
    [control/button {:class "workspace-change-number" :title (str label ": " n)
                     :aria-label (str label ": " n) :on-click #(open! n)} n]
    [:span.workspace-change-number {:aria-hidden true} n]))

(defn- visible-lines [rows {:keys [lang old! new! t selected]}]
  (r/with-let [tokens (r/atom {})
               lines (fn [col] (mapv #(if (nth % col) (nth % 3) "") rows))
               jobs [(when (some #(= :delete (first %)) rows) (highlight! lang (lines 1) tokens :old))
                     (highlight! lang (lines 2) tokens :new)]]
    (into [:<>]
          (map-indexed
           (fn [i [kind old new text]]
             ^{:key i}
             [:span {:data-diff-line (name kind) :data-row (or new old)
                     :data-selected (when (and new (= selected new)) true)}
              (when-not (= kind :source) (gutter old old! (t :git/old-source)))
              (gutter new new! (t :git/new-source))
              (case kind :add "+" :delete "-" :context " " "")
              (paint text (get-in @tokens [(if (= kind :delete) :old :new) i]))])) rows)
    (finally
      (doseq [id jobs :when (contains? @pending id)]
        (swap! pending dissoc id)
        (.postMessage @worker #js {:cancel id})))))

(def ^:private chunk-size 48)

(defn- line-group [rows opts]
  (r/with-let [visible (r/atom false)
               observer (js/IntersectionObserver.
                         #(reset! visible (.-isIntersecting (last (array-seq %))))
                         #js {:rootMargin "640px 0px" :scrollMargin "640px 0px"})
               observe! #(when % (.observe observer %))]
    [:span.source-chunk {:ref observe! :style {:height (str (count rows) "lh")}}
     (when @visible [visible-lines rows opts])]
    (finally (.disconnect observer))))

(defn code-view [rows {:keys [path definition! t] :as opts}]
  (let [opts (assoc opts :lang (languages (last (str/split path #"\."))))
        binding (when (and definition! (re-find #"\.(clj[cs]?|java)$" path))
                  (control/text-location-binding
                   "[data-row] > code"
                   (fn [el index split?]
                     (let [row (.-parentElement el) text (.-textContent el)
                           at (if (and (pos? index) (not (re-find #"[\w$?!-]" (.charAt text index)))) (dec index) index)]
                       (definition! (= "delete" (.getAttribute row "data-diff-line"))
                                    (js/Number (.getAttribute row "data-row")) (inc at) split?)))))]
    (into [:pre.workspace-change-patch.source-code (merge {:tab-index 0} (when binding {:title (t :git/definition)}) binding)]
          (map-indexed (fn [i group] ^{:key i} [line-group (vec group) opts]))
          (partition-all chunk-size rows))))

(defn offset [root]
  (when-let [el (some-> @root (.querySelector ".git-list"))]
    {:top (.-scrollTop el) :left (.-scrollLeft el)}))

(defn origin [root request]
  (assoc (offset root) :path (:path request) :side (:source-side request)))

(defn history-buttons [{:keys [navigation command! id t]} root]
  (for [[direction label arrow] [[:back :git/back "←"] [:forward :git/forward "→"]]
        :when (seq (direction navigation))]
    ^{:key direction}
    [control/button {:title (t label) :aria-label (t label) :data-travel (name direction)
                     :on-click #(command! {:op :source-travel :from id :direction direction :offset (offset root)})} arrow]))

(defn cancel! [state load!]
  (when-let [{:keys [query status]} @state]
    (reset! state nil)
    (when (= "loading" status) (load! (assoc query :cancel true)))))

(defn lookup! [state {:keys [load! command! id snapshot]} root request line column split?]
  (let [q (assoc request :line line :column column :job (str (random-uuid)))
        open! (fn [{:keys [path line blob handle]}]
                (reset! state nil)
                (command! {:op :open-source :from id :snapshot snapshot :line line :split? split?
                           :offset (origin root request) :request (assoc request :path path :expected-blob blob :handle handle)}))]
    (reset! state {:query q :status "loading"})
    (-> (load! q)
        (.then (fn [{:keys [status targets] :as result}]
                 (when (= q (:query @state))
                   (if (= status "resolved") (open! (first targets))
                       (reset! state (assoc result :query q :open! open!))))))
        (.catch #(when (= q (:query @state)) (reset! state {:query q :status "unavailable"}))))))

(defn feedback [state {:keys [t load!]}]
  (when-let [{:keys [targets status open!]} @state]
    [:div.git-definition {:role "status" :data-definition status}
     [:div.git-bar
      [:span (t (case status "loading" :git/analyzing "candidates" :git/candidates "denied" :git/denied
                      "stale" :git/stale-source "unresolved" :git/unresolved :git/unavailable))]
      [control/button {:on-click #(cancel! state load!) :aria-label (t :git/dismiss)} "×"]]
     (for [{:keys [path line signature variant handle] :as target} targets]
       ^{:key handle} [control/button {:on-click #(open! target)}
                       [:code signature] [:small variant] [:code (str path ":" line)]])]))

(defn- document [text {:keys [line jump-id path visible? restore definition!] :as props}]
  (r/with-let [rows (into [] (map-indexed (fn [i s] [:source nil (inc i) s])) (str/split-lines text))
               node (atom nil) remember! #(reset! node %) handled (atom nil)]
    (when (and visible? (not= jump-id @handled))
      (reset! handled jump-id)
      (r/after-render
       (fn []
         (when-let [el @node]
           (let [height (js/parseFloat (.-lineHeight (js/getComputedStyle (.-firstElementChild el))))]
             (.focus (.-firstElementChild el) #js {:preventScroll true})
             (set! (.-scrollLeft el) (or (:left restore) 0))
             (set! (.-scrollTop el) (or (:top restore) (- (* (dec line) height) (* 0.35 (.-clientHeight el))))))))))
    [:div.git-list.source-document {:ref remember!}
     [code-view rows {:path path :t (:t props) :definition! definition! :selected line}]]))

(defn reader [{:keys [t load! request id preview? command! line] :as props}]
  (r/with-let [result (r/atom nil) state (r/atom nil) root (atom nil)
               _ (-> (load! request) (.then #(reset! result %)) (.catch #(reset! result :error)))]
    (when-not (:visible? props) (cancel! state load!))
    (let [{:keys [text binary? stale-source? too-large?]} @result
          {:keys [path]} request
          lookup (when (:definitions? request)
                   (fn [_ n col split?] (lookup! state props root request n col split?)))]
      [:section.git-panel {:data-region "source-reader" :ref #(reset! root %)}
       [:div.git-bar
        (history-buttons props root)
        [:code.git-truncate {:title path} (model/basename path)]
        [:code (model/source-label request) ":" line]
        (when preview? [control/button {:on-click #(command! {:op :keep-open :view-id id})} (t :git/keep)])]
       [feedback state props]
       (if (some? text) [document text (assoc props :path path :definition! lookup)]
           [:p.git-note {:role "status"}
            (t (cond (nil? @result) :changes/loading
                     (= :error @result) :changes/error
                     binary? :git/binary
                     too-large? :changes/too-large
                     (or stale-source? (:stale-worktree? @result) (= "stale" (:status @result))) :git/stale-source
                     :else :changes/unavailable))])])
    (finally (cancel! state load!))))
