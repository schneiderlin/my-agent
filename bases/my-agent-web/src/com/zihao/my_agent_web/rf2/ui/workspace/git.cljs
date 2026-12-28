(ns com.zihao.my-agent-web.rf2.ui.workspace.git
  (:require [clojure.string :as str]
            [com.zihao.my-agent-web.rf2.ui.workspace.changes :as changes]
            [com.zihao.my-agent-web.rf2.ui.workspace.git-model :as model]
            [com.zihao.my-agent-web.rf2.ui.workspace.source :as source]
            [com.zihao.re-frame-component.interface :as rfc]
            [com.zihao.re-frame-component.interface.controls :as control]
            [reagent.core :as r]))

(defn- message [t result]
  (when-let [key (cond
                   (nil? result) :changes/loading
                   (= :error result) :changes/error
                   (:missing-worktree? result) :changes/worktree-missing
                   (:stale-worktree? result) :changes/worktree-stale
                   (:too-large? result) :changes/too-large
                   (:invalid-revision? result) :git/invalid
                   (or (:missing? result) (not (:available? result))) :changes/unavailable)]
    [:p.git-note {:role "status"} (t key)]))

(defn- fetch! [load! query result]
  (-> (load! query) (.then #(reset! result %)) (.catch #(reset! result :error))))

(defn- picker [label value items select!]
  [control/native-select {:aria-label label :title (str label ": " value) :value (or value "")
                          :items items :on-select select!}])

(defn- filter-box [label query]
  [rfc/ime-safe-input {:type "search" :aria-label label :placeholder label
                       :value @query :on-value #(reset! query %)}])

(defn- matches? [query text]
  (str/includes? (str/lower-case text) (str/lower-case (str/trim query))))

(defn- stats [files]
  (when (some :added files)
    [:span.git-stats
     [:span.git-add "+" (reduce + (keep :added files))]
     [:span.git-delete "−" (reduce + (keep :deleted files))]]))

(defn- file-list [{:keys [t load! command!]} query cached]
  (r/with-let [result (or cached (r/atom nil)) search (r/atom "") active (r/atom nil)
               snapshot (when (= "uncommitted" (:range query)) (str (random-uuid)))
               _ (when-not cached (fetch! load! query result))]
    (let [{:keys [files revisions scope empty-base?]} @result
          [a b] revisions
          ;; Freeze both endpoints before a push or another commit can move a ref.
          request (cond-> (assoc query :scope scope :source-reader? (:source-reader? @result)
                                 :definitions? (:definitions? @result))
                    b (assoc :range "compare" :tip b :base (if empty-base? "empty-tree" a) :ancestor? false))
          open! (fn [path keep?]
                  (reset! active path)
                  (command! {:op :open-diff :request request :path path :keep? keep?
                             :title (if path (model/basename path) (str (t :git/all) " · " (model/basename scope)))
                             :files files :snapshot snapshot}))]
      (or (message t @result)
          (if (empty? files)
            [:p.git-note (t (case (:range query) "unpushed" :changes/empty-unpushed
                                   "uncommitted" :changes/empty :changes/empty-title))]
            [:section.git-files
             [:div.git-bar
              (when a [:code {:title (str a " → " b)} (model/short-id a) " → " (model/short-id b)])
              [:strong (count files) " " (t :git/file-count)] [stats files]
              [control/button {:class "git-primary" :data-action "git/all" :on-click #(open! nil false)} (t :git/all)]]
             [:div.git-bar [filter-box (t :git/files) search]]
             [:div.git-list
              (let [visible (filter #(matches? @search (:path %)) files)]
                (if (seq visible)
                  (for [{:keys [path status] :as file} visible]
                    ^{:key path}
                    [control/button {:class "git-row" :title path :data-path path :aria-pressed (= @active path)
                                     :on-click #(when (< (.-detail %) 2) (open! path (.-shiftKey %)))
                                     :on-double-click #(open! path true)}
                     [:code.git-status status]
                     [:span.git-truncate (model/basename path) " "
                      [:small (subs path 0 (- (count path) (count (model/basename path))))]]
                     [stats [file]]])
                  [:p.git-note (t :git/no-matches)]))]])))))

(defn- rails [{:keys [lane edges]} width]
  (let [x #(+ 9 (* 13 %))
        color #(nth ["#397aca" "#a059a1" "#228473" "#b16a2b"] (mod % 4))]
    [:svg {:width width :height 46 :aria-hidden true :style {:flex "none"}}
     (for [[from to] edges]
       ^{:key (str from ":" to)}
       [:path {:d (str "M" (x from) " 0 V23 C" (x from) " 37 " (x to) " 30 " (x to) " 46")
               :stroke (color (max from to)) :stroke-width 1.8 :fill "none"}])
     [:circle {:cx (x lane) :cy 23 :r 5 :fill (color lane) :stroke "var(--web-ui-color-surface)" :stroke-width 1.5}]]))

(defn- graph [t {:keys [commits refs head more?]} selection select! more! local]
  (r/with-let [search (r/atom "")]
    (let [labels (group-by :sha refs)
          pending (model/unpushed-ids commits (:revisions @(:unpushed local)))
          rows (model/graph-rows commits)
          width (+ 20 (* 13 (reduce max 0 (mapcat #(cons (:lane %) (mapcat identity (:edges %))) rows))))]
      [:section.git-history
       [:div.git-bar [filter-box (t :git/search) search]
        [control/button {:data-action "git/compare" :aria-pressed (boolean (:comparing? selection))
                         :disabled (empty? commits)
                         :on-click #(select! {:tip (or (:tip selection) (:sha (first commits)))
                                              :comparing? (not (:comparing? selection))})} (t :git/compare)]]
       [:div.git-list
        (when (str/blank? @search)
          (for [[id label] [[:uncommitted :changes/uncommitted] [:unpushed :changes/unpushed]]
                :let [result @(get local id)]]
            ^{:key id}
            [control/button {:class "git-row git-local" :data-range (name id)
                             :aria-pressed (= id (:local selection))
                             :on-click #(select! {:local id})}
             [:span.git-marker {:aria-hidden true} (if (= id :uncommitted) "○" "↑")]
             [:span.git-truncate (t label)]
             (when-let [files (:files result)] [:small (count files) " " (t :git/file-count)])]))
        (for [{:keys [sha title author date] :as row} rows
              :let [names (str/join " · " (map #(model/ref-label (:ref %)) (labels sha)))
                    desc (str (when (= head sha) "HEAD · ") (when (seq names) (str names " · ")) author " · " date)]
              :when (matches? @search (str sha " " title " " desc))]
          ^{:key sha}
          [control/button {:class "git-row git-commit" :data-commit sha :title (str title "\n" desc)
                           :aria-pressed (= sha (:tip selection))
                           :on-click #(select! (if (and (.-shiftKey %) (:tip selection))
                                                {:base (:tip selection) :tip sha :comparing? true}
                                                {:tip sha}))}
           (when (str/blank? @search) [rails row width])
           [:span.git-truncate title [:small.git-truncate desc]]
           (when (pending sha) [:small.git-pending (t :changes/unpushed)])
           [:code (model/short-id sha)]])
        (when more? [control/button {:on-click more!} (t :git/more)])]])))

(defn- comparisons [t items {:keys [base tip ancestor?] :as selection} select!]
  [:div.git-compare
   [picker (t :git/base) base (into [{:value "" :label (t :git/parent)}] items)
    #(select! (assoc selection :base (not-empty %) :ancestor? (str/starts-with? % "refs/")))]
   [:span "→"]
   [picker (t :git/tip) tip items #(select! (assoc selection :tip %))]
   (when base
     [picker (t :git/compare) (if ancestor? "ancestor" "direct")
      [{:value "direct" :label (t :git/direct)} {:value "ancestor" :label (t :git/ancestor)}]
      #(select! (assoc selection :ancestor? (= % "ancestor")))])])

(defn- review [{:keys [t git-target load!] :as props} history selected start! more!]
  (r/with-let [local {:uncommitted (r/atom nil) :unpushed (r/atom nil)}
               _ (doseq [[id result] local] (fetch! load! (assoc git-target :range (name id)) result))]
    (let [refs (into [{:value "HEAD" :label "HEAD"}]
                     (map (fn [{:keys [ref]}] {:value ref :label (str (when (str/starts-with? ref "refs/tags/") "Tag · ")
                                                                    (model/ref-label ref))})) (:refs history))
          items (into refs (map (fn [{:keys [sha title]}] {:value sha :label (str (model/short-id sha) "  " title)}))
                      (:commits history))
          selection (or @selected (if-let [sha (:sha (first (:commits history)))] {:tip sha} {:local :uncommitted}))
          id (:local selection)
          query (if id (assoc git-target :range (name id))
                    (merge git-target {:range "compare"} (select-keys selection [:base :tip :ancestor?])))]
      [:<>
       [:div.git-bar [picker (t :git/history) (or (:start history) "HEAD") refs start!]
        [:small.git-truncate (model/ref-label (:branch history))]]
       [graph t history selection #(reset! selected %) more! local]
       (when (:comparing? selection) [comparisons t items selection #(reset! selected %)])
       ^{:key (pr-str query)} [file-list props query (get local id)]])))

(defn title [target]
  (str "Git Graph"
       (when-let [path (or (:tree target) (:workdir target))] (str " · " (model/basename path)))))

(defn panel [{:keys [id t load! git-target directories command! uncommitted?] :as props}]
  (r/with-let [history (r/atom nil) revision (atom 0)
               selected (r/atom (when uncommitted? {:local :uncommitted}))
               load-history! (fn [start append?]
                               (let [token (swap! revision inc)
                                     old (when append? (:commits @history))
                                     done! (fn [result]
                                             (when (= token @revision)
                                               (reset! history (if (= :error result) result
                                                                 (cond-> (assoc result :start start)
                                                                   old (update :commits #(into old %)))))))]
                                 (when-not append? (reset! history nil))
                                 (-> (load! (assoc git-target :range "history" :offset (count old)
                                                   :start (or (:sha (first old)) start)))
                                     (.then done!) (.catch (fn [_] (done! :error))))))
               _ (when (:workdir git-target) (load-history! nil false))]
    (let [{:keys [tree workdir]} git-target
          switch! (fn [target] (command! {:op :git-context :view-id id :git-target target :title (title target)}))
          options (fn [paths] (mapv #(hash-map :value % :label (model/basename %)) (distinct (remove nil? paths))))]
      [:section.git-panel {:data-region "git-graph"}
       [:div.git-bar
        [picker (t :git/repo) workdir (into [{:value "" :label (t :git/repo) :disabled? true}]
                                              (options (cons workdir directories)))
         #(switch! (-> git-target (assoc :workdir %) (dissoc :tree)))]
        (when workdir
          [picker (t :git/tree) (or tree (:scope @history) workdir)
           (options (concat [tree (:scope @history) workdir] (:trees @history)))
           #(switch! (assoc git-target :tree %))])
        (when workdir [control/button {:on-click #(load-history! (:start @history) false)} (t :changes/refresh)])]
       (if-not workdir [:p.git-note (t :git/choose)]
         (or (message t @history)
             [review props @history selected #(do (reset! selected nil) (load-history! % false))
              #(load-history! (:start @history) true)]))])))

(defn- patch-body [t result query open!]
  (or (message t result)
      (into [:div]
            (for [[side old new label] [[:comparison "base" "tip"] [:unpushed "base" "tip"]
                                        [:staged "head" "index" :changes/staged]
                                        [:unstaged "index" "worktree" :changes/unstaged]]
                  :let [patch (get result side)] :when patch
                  :let [[_ a b] (re-find #"(?m)^index ([0-9a-f]+)\.\.([0-9a-f]+)" (or (:patch patch) ""))
                        jump (fn [version oid]
                               (when (and (:source-reader? query) (or (:tip query) oid))
                                 #(open! (assoc query :source-side version :expected-blob oid) %)))]]
              [:section {:data-old old :data-new new} (when label [:strong (t label)])
               [changes/patch-view patch t
                {:path (:path query) :old! (jump old a) :new! (jump new b)
                 :definition! (when (:definitions? query)
                                (fn [deleted? line column split?]
                                  (open! (assoc query :source-side (if deleted? old new)
                                                :expected-blob (if deleted? a b)) line column split?)))}]]))))

(defn- batch-loader [load! request]
  (let [queue (atom [])
        flush! (fn []
                 (let [jobs @queue]
                   (reset! queue [])
                   (doseq [batch (partition-all 4 jobs)]
                     (-> (load! (assoc request :paths (mapv first batch)))
                         (.then (fn [response]
                                  (doseq [[i [_ resolve]] (map-indexed vector batch)]
                                    (resolve (get (:patches response) i response)))))
                         (.catch (fn [_] (doseq [[_ resolve] batch] (resolve :error))))))))]
    (if-not (:source-reader? request) load!
      (fn [{:keys [path]}]
        (js/Promise. (fn [resolve _]
                       (when (empty? @queue) (js/setTimeout flush! 0))
                       (swap! queue conj [path resolve])))))))

(defn- lazy-patch [t load! query open!]
  (r/with-let [result (r/atom nil)
               observer (js/IntersectionObserver.
                         (fn [entries watcher]
                           (when (some #(.-isIntersecting %) entries)
                             (.disconnect watcher)
                             (fetch! load! query result)))
                         #js {:rootMargin "180px"})
               observe! #(when % (.observe observer %))]
    [:div.git-patch {:ref observe!} [patch-body t @result query open!]]
    (finally (.disconnect observer))))

(defn- file-offset [file]
  (- (.-top (.getBoundingClientRect file))
     (.-top (.getBoundingClientRect (.-parentElement file)))))

(defn- diff-file [t load! request closed {:keys [path] :as file} open!]
  (r/with-let [node (atom nil)]
    [rfc/disclosure
     {:attrs {:class "workspace-change-file" :data-file path :data-motion "disclosure"}
      :on-ref #(reset! node %)
      :open? (not (contains? @closed path))
      :on-open-change
      (fn [open?]
        (let [list (.-parentElement @node)
              offset (file-offset @node)
              pinned? (and (not open?) (< offset -1))]
          (.removeAttribute list "data-bulk")
          (.toggleAttribute @node "data-instant" pinned?)
          ;; A pinned button stands in for code already above the viewport.
          ;; Remove that distance before collapse so the next file takes its place.
          (when pinned?
            (set! (.-scrollTop list) (+ (.-scrollTop list) offset
                                        (if (.-nextElementSibling @node)
                                          (.-offsetHeight (.-firstElementChild @node)) 0))))
          (swap! closed (if open? disj conj) path)
          true))
      :button-attrs {:class "workspace-change-trigger" :title path}
      :trigger-children [(rfc/disclosure-chevron {:style {:transform (when-not (contains? @closed path) "rotate(90deg)")}})
                         [:span.git-truncate path] [stats [file]]]
      :panel-children [[lazy-patch t load! (assoc request :path path) open!]]}]))

(defn diff [{:keys [t command! id preview? request files load! jump jump-id visible? snapshot restore] :as props}]
  (r/with-let [closed (r/atom #{}) handled (atom nil) root (atom nil) set-root! #(reset! root %)
               state (r/atom nil)
               load-patch! (batch-loader load! request)
               open! (fn [q n & [column split?]]
                       (if column (source/lookup! state props root q n column split?)
                           (command! {:op :open-source :from id :request q :line n :snapshot snapshot
                                      :offset (source/origin root q)})))]
    (when-not visible? (source/cancel! state load!))
    (when (and visible? restore (not= jump-id @handled))
      (reset! handled jump-id)
      (r/after-render #(when-let [list (some-> @root (.querySelector ".git-list"))]
                         (set! (.-scrollTop list) (:top restore))
                         (let [file (some (fn [el] (when (= (:path restore) (.-file (.-dataset el))) el))
                                          (array-seq (.querySelectorAll list "[data-file]")))
                               selector (str "[data-old='" (:side restore) "'] pre,[data-new='" (:side restore) "'] pre")]
                           (some-> (or (some-> file (.querySelector selector)) (.querySelector list "pre"))
                                   (.focus #js {:preventScroll true}))))))
    (when (and visible? jump-id (not= jump-id @handled))
      (reset! handled jump-id)
      (r/after-render
       (fn []
         (swap! closed disj jump)
         (when-let [node @root]
           (when-let [file (some #(when (= jump (.getAttribute % "data-file")) %)
                                 (array-seq (.querySelectorAll node "[data-file]")))]
             (let [list (.-parentElement file)]
               (set! (.-scrollTop list) (+ (.-scrollTop list) (file-offset file)))))))))
    [:section.git-panel {:data-region "git-diff" :ref set-root!}
     [:div.git-bar
      (source/history-buttons props root)
      [:code.git-truncate {:title (:scope request)} (model/basename (:scope request))]
      (if-let [tip (:tip request)]
        [:code (or (model/short-id (:base request)) (t :git/parent)) " → " (model/short-id tip)]
        [:small (t (if (= "unpushed" (:range request)) :changes/unpushed :changes/uncommitted))])
      [stats files]
      (when preview? [control/button {:on-click #(command! {:op :keep-open :view-id id})} (t :git/keep)])
      (when (> (count files) 1)
        [control/button {:on-click #(do (.setAttribute (.querySelector @root ".git-list") "data-bulk" "")
                                        (reset! closed (if (seq @closed) #{} (set (map :path files)))))}
         (t (if (seq @closed) :git/expand :git/fold))])]
     [source/feedback state props]
     [:div.git-list
      (for [{:keys [path] :as file} files]
        ^{:key path} [diff-file t load-patch! request closed file open!])]]
    (finally (source/cancel! state load!))))

(defn renderers [t directories load! command!]
  (let [timed! (fn [query]
                 (let [start (js/performance.now)
                       metric (str "git:" (cond (:source-side query) "source" (:paths query) "patches"
                                                 (:path query) "patch" :else (:range query)))]
                   (-> (load! query)
                       (.finally #(do (.clearMeasures js/performance metric)
                                      (.measure js/performance metric #js {:start start}))))))
        props {:t t :directories directories :load! timed! :command! command!}
        render (fn [record] ^{:key (pr-str [(:git-target record) (:open-id record)])} [panel (merge props record)])]
    {:git-graph render
     :source-reader (fn [record] ^{:key (:id record)} [source/reader (merge props record)])
     :git-diff (fn [record] ^{:key (:snapshot record)} [diff (merge props record)])}))
