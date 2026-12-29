(ns com.zihao.my-agent-web.rf2.ui.command-panel
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.agent-rf2-chat-surface.session.sub :as session-sub]
            [com.zihao.my-agent-web.rf2.ui.design-system :as design-system]
            [com.zihao.my-agent-web.rf2.ui.global-search :as global]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.route-event :as route]
            [com.zihao.my-agent-web.rf2.sub :as sub]
            [com.zihao.my-agent-web.rf2.ui.command-panel.search :as search]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace :as workspace]
            [com.zihao.my-agent-web.rf2.ui.native-host.sub :as native]
            [com.zihao.my-agent-web.rf2.ui.thread-reference :as thread-reference]
            [com.zihao.my-agent-web.rf2.ui.workspace.changes :as changes]
            [com.zihao.my-agent-web.rf2.ui.workspace.git :as git]
            [com.zihao.my-agent-web.rf2.ui.workspace.git-model :as git-model]
            [com.zihao.my-agent-web.rf2.ui.workspace.epub :as epub]
            [com.zihao.re-frame-component.ui.shortcut :as shortcut]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def default-shortcut "mod+k")
(def ^:private storage-key "my-agent.command-panel.shortcut")

(defn read-shortcut []
  (try (.getItem js/localStorage storage-key) (catch :default _ nil)))

(rf/reg-sub ::shortcut (fn [db _] (get-in db [:ui :command-panel :shortcut] default-shortcut)))
(rf/reg-sub ::threads :<- [::session-sub/presentation []] (fn [db _] (:threads db)))
(rf/reg-sub ::sessions (fn [db _] (:sessions (session/data db session/index-key))))

(rf/reg-event ::restore (fn [{:keys [db]} [_ value]]
                          {:db (assoc-in db [:ui :command-panel :shortcut] (or value default-shortcut))}))
(rf/reg-fx ::persist (fn [_ value]
                       (try (.setItem js/localStorage storage-key value) (catch :default _ nil))))
(rf/reg-event ::set-shortcut (fn [{:keys [db]} [_ value]]
                               {:db (assoc-in db [:ui :command-panel :shortcut] value)
                                :fx [[::persist value]]}))

(rf/reg-view ^{:rf/id ::settings} settings [_]
  (let [value @(subscribe [::shortcut])
        t (i18n/translator @(subscribe (i18n/locale-query)))]
    [design-system/shortcut-field {:default-shortcut default-shortcut :value value :t t
                                    :on-save #(dispatch [::set-shortcut %])}]))

(defn- workspace-commands [split? router-memory? search?]
  (cond-> []
    search? (conj {:value "search:all" :label-id :search/title})
    router-memory? (conj {:value "router-memory" :label-id :command/open-router-memory})
    split? (conj {:value "conversation-tab" :label-id :command/conversation-tab}
                 {:value "conversation-right" :label-id :command/conversation-right}
                 {:value "conversation-down" :label-id :command/conversation-down}
                 {:value "right" :label-id :command/split-right}
                 {:value "bottom" :label-id :command/split-down})))

(def ^:private reading-font-items
  [{:value "epub-font-increase" :action :increase :label-id :epub/font-increase}
   {:value "epub-font-decrease" :action :decrease :label-id :epub/font-decrease}
   {:value "epub-font-reset" :action :reset :label-id :epub/font-reset}])

(defn- search-items [locale commands threads]
  (:items (search/build-search-items
           {:locale locale :threads (vec threads)
            :commands (mapv (fn [{:keys [label-id suffix] :as command}]
                              (-> command
                                  (dissoc :label-id :suffix)
                                  (assoc :names {:zh (str (i18n/tr :zh label-id) suffix)
                                                 :en (str (i18n/tr :en label-id) suffix)})))
                            commands)})))

(defn- search-results [items raw-query]
  (:results (search/match-search-items
             (assoc (search/parse-query {:raw-query raw-query}) :items items))))

(defn- quick-items [t rows]
  (conj (mapv (fn [i row]
                {:kind :thread :value (str "search:" i) :index i
                 :icon (keyword (:type row)) :icon-label (t (keyword "search" (:type row)))
                 :label (search/excerpt row)})
              (range) rows)
        {:kind :thread :icon :search :value "search:all" :label (t :search/all)}))

(defn- launcher [{:keys [value items t on-select on-open initially-open? account sessions dispatch]}]
  (r/with-let [open? (r/atom initially-open?)
               results (r/atom nil)
               previous* (volatile! nil)
               key* (volatile! value)
               on-open* (volatile! on-open)
               close! (fn [_]
                        (reset! results nil)
                        (reset! open? false)
                        (js/requestAnimationFrame #(when-let [node @previous*] (.focus node))))
               dispose! (shortcut/register! #(deref key*)
                                             (fn [_]
                                               (vreset! previous* (.-activeElement js/document))
                                               (when-let [open! @on-open*] (open!))
                                               (reset! open? true))
                                             #js {:allowInInput true
                                                  :when (fn [] (not (or @open? (.querySelector js/document "[data-recording=true]"))))})]
    (vreset! key* value)
    (vreset! on-open* on-open)
    (when @open?
      (let [{:keys [options rows status]} @results
            query (:query options)
            expand! (fn [q]
                      (when (= :all (:scope (search/parse-query {:raw-query q})))
                        (close! nil)
                        (dispatch [::workspace/open-search account q (t :search/title) (str "search:" (random-uuid))])))
            entries (cond
                      (not (seq query)) items
                      (= :loading status) []
                      :else (quick-items t rows))]
         [design-system/command-panel
          {:label (t :command/title) :placeholder (t :command/search) :item-icon global/result-icon
           :command-label (t :command/group-commands)
           :thread-label (if (seq query) (t (case status :loading :search/loading :unavailable :search/unavailable
                                                   (if (seq rows) :search/title :command/empty))) (t :command/group-threads))
           :empty-label (t :command/empty) :items entries :on-close close!
           :on-query (when account (fn [raw]
                                     (let [{:keys [scope term]} (search/parse-query {:raw-query raw})]
                                       (if (and (= :all scope) (seq term))
                                         (global/query! results {:query term :mode "quick" :limit 10})
                                         (reset! results nil)))))
           :on-expand (when account expand!)
           :filter-items (if (seq query) (fn [xs _] xs) search-results)
           :on-select (fn [id]
                        (cond
                          (and account (= id "search:all")) (expand! (or query ""))
                          (seq query) (when-let [i (:index (some #(when (= id (:value %)) %) entries))]
                                        (let [{:keys [type space id row] :as hit} (rows i)]
                                          (if (and (= "thread" type) (not space) (contains? sessions id))
                                            (dispatch [thread-reference/open-by-id
                                                       {:thread-id id :row-id row :new-tab? true}])
                                            (global/open! dispatch workspace/command-id account t @results hit)))
                                        (close! nil))
                          :else (do (close! nil) (on-select id))))}]))
    (finally (reset! results nil) (dispose!))))

(rf/reg-view ^{:rf/id ::panel} panel [{:keys [settings? workspace-layout]}]
  (r/with-let [eligible* (r/atom nil)
               probe* (volatile! 0)]
    (let [locale @(subscribe (i18n/locale-query))
          t (i18n/translator locale)
          native-state @(subscribe [native/state-id])
          split? (not settings?)
          account (when split? @(subscribe [::global/account]))
          saved? (and split? @(subscribe [::workspace/saved-layout?]))
          {:keys [active-thread-id active-thread] :as shell} (when split? @(subscribe [sub/shell-id]))
          reading? (and split? @(subscribe [::workspace/reading?]))
          router-memory? (and split? (:router-memory-preview? native-state)
                              (= "router" (:agent-id active-thread)))
          target (when split? (changes/target shell native-state))
          git? (and split? (:workspace-git? native-state) (:runner-id native-state))
          eligible? (and target (= target (:target @eligible*)))
          suffix (when-let [scope (:scope @eligible*)] (str " · " (git-model/basename scope)))
          commands (cond->> (workspace-commands split? router-memory? (some? account))
                     (and split? active-thread-id) (into [{:value "clear-conversation" :label-id :command/clear-conversation}])
                     split? (into [{:value "save-layout" :label-id :command/save-layout}])
                     (and split? (:workspace-music? native-state)) (into [{:value "music" :label-id :music/title}])
                     saved? (into [{:value "restore-layout" :label-id :command/restore-layout}])
                     git? (into [{:value "git-browse" :label-id :git/browse}])
                     (and eligible? git?) (into [{:value "git-graph" :label-id :git/open :suffix suffix}
                                                 {:value "changes" :label-id :git/changes :suffix suffix}])
                     (and eligible? (not git?)) (into [{:value "changes" :label-id :command/changes}])
                     reading? (into reading-font-items))
          items (search-items locale commands @(subscribe [::threads]))]
      [:div {:data-region "command-panel-host"}
       ^{:key account} [launcher {:value @(subscribe [::shortcut]) :items items :t t :dispatch dispatch :account account
                  :sessions (when account @(subscribe [::sessions]))
                  :on-open (fn []
                             (reset! eligible* nil)
                             (let [probe (vswap! probe* inc)]
                               (when target
                                 (-> (changes/request! (cond-> (assoc target :probe? true) git? (assoc :range "context")))
                                     (.then #(when (and (= probe @probe*) (:available? %))
                                               (reset! eligible* {:target target :scope (:scope %)})))
                                     (.catch (fn [_] nil))))))
                  :on-select (fn [value]
                               (cond
                                 (= value "save-layout") (dispatch [::workspace/save-layout])
                                 (= value "conversation-tab") (dispatch [::workspace/new-conversation {:new-tab? true}])
                                 (= value "conversation-right") (dispatch [::workspace/new-conversation {:edge :right}])
                                 (= value "conversation-down") (dispatch [::workspace/new-conversation {:edge :bottom}])
                                 (= value "clear-conversation") (dispatch [::workspace/new-conversation nil])
                                 (= value "restore-layout") (dispatch [::workspace/restore-layout])
                                 (= value "music") (dispatch [::workspace/open-music (workspace/workspace-width)
                                                              (get-in workspace-layout [:music :opening-size])])
                                 (= value "router-memory")
                                 (when router-memory?
                                   (workspace/open-router-memory! dispatch t
                                                                  (get-in workspace-layout [:markdown :opening-size])
                                                                  {:thread-id active-thread-id
                                                                   :runner-id (:runner-id active-thread)}))
                                 (and git? (#{"changes" "git-graph" "git-browse"} value))
                                 (let [id (str "git:" (random-uuid))
                                       binding (if (= value "git-browse")
                                                 {:runner-id (:runner-id native-state)}
                                                 (assoc (select-keys target [:runner-id :workdir]) :tree (:scope @eligible*)))]
                                   (dispatch [workspace/command-id
                                              {:op :open-git :view-id id
                                               :workspace-width (workspace/workspace-width)
                                               :opening-size (get-in workspace-layout [:changes :opening-size])
                                               :record {:type :git-graph :git-target binding :closable? true
                                                        :open-id id :uncommitted? (= value "changes")
                                                        :title (git/title binding)}}]))
                                 (= value "changes")
                                 (when eligible?
                                   (dispatch [workspace/command-id
                                              {:op :open-tab :edge :right :view-id :changes
                                               :workspace-width (workspace/workspace-width)
                                               :opening-size (get-in workspace-layout [:changes :opening-size])
                                               :record {:type :changes :title (t :command/changes) :closable? true}}]))
                                 (#{"right" "bottom"} value)
                                 (when split?
                                   (dispatch [workspace/command-id {:op :split-active :edge (keyword value)}]))
                                 :else
                                 (let [{:keys [action thread-id]} (some #(when (= value (:value %)) %) items)]
                                   (cond
                                     action (dispatch [::epub/adjust-font action])
                                     thread-id (do (dispatch [chat/thread-select-id thread-id])
                                                   (when settings? (dispatch [route/navigate-id "/"])))))))}]])))

(rf/reg-view ^{:rf/id ::preview} preview [{:keys [record? router-memory? locale preview-theme search? quick?] :or {locale :en}}]
  (r/with-let [value* (r/atom default-shortcut)]
    (let [t (i18n/translator (if record? :zh locale))]
      [:div {:data-region "command-panel-preview"}
       [design-system/theme preview-theme
        (cond
          quick? [launcher {:value default-shortcut :t t :initially-open? true :on-select identity
                            :items (quick-items t [{:type "thread" :text "Testing recursive functions"}
                                                   {:type "item" :text "Add a base case test"}
                                                   {:type "proposition" :text "Recursion needs a stopping condition"}
                                                   {:type "concept" :text "Recursion"}
                                                   {:type "post" :text "Notes from the study group"}])}]
          search? [global/tab {:fixture? true :t t :state (r/atom {:options {:query "recursion"} :status :ready :selected 0
                                           :rows [{:type "thread" :id "t" :field "body" :text "Open recursion in C++" :ranges [[5 14]]}
                                                  {:type "proposition" :id "p" :field "alias" :text "Recursion schemes" :ranges [[0 9]]
                                                   :preview {:type "proposition" :title "Structural recursion"
                                                             :fields [{:field "statement" :text "Each call works on a smaller part of the input.\nThe empty list is the base case."}
                                                                      {:field "alias" :text "Recursion schemes"}
                                                                      {:field "derivation" :premises [{:id "i" :label "Inductive data"}]
                                                                       :conclusion {:id "p" :label "Structural recursion"}}
                                                                      {:field "derivation" :premises [{:id "p" :label "Structural recursion"}
                                                                                                     {:id "l" :label "Lists"}]
                                                                       :conclusion {:id "f" :label "List folds"}}]}}]})}]
          record?
          [design-system/shortcut-field {:default-shortcut default-shortcut :value @value* :t t :on-save #(reset! value* %)}]
          :else
          [launcher {:value default-shortcut :t t :initially-open? true :on-select identity
                     :items (search-items locale
                                          (into [{:value "music" :label-id :music/title}]
                                                (workspace-commands true router-memory? true))
                                          [{:id "1" :title "Workspace keyboard navigation"}
                                           {:id "2" :title "Music discussion"}])}])]])))
