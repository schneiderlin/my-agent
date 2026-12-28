(ns com.zihao.my-agent-web.rf2.ui.workspace.scenes
  (:require [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.markdown-rendering.interface :as markdown]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace :as desktop]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as slots]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.workspace.changes :as changes]
            [com.zihao.my-agent-web.rf2.ui.workspace.git :as git]
            [com.zihao.my-agent-web.rf2.ui.workspace.epub :as epub]
            [com.zihao.my-agent-web.rf2.ui.workspace.epub-model :as epub-model]
            [com.zihao.my-agent-web.rf2.ui.workspace.music :as music]
            [com.zihao.re-frame-playbook.interface :as pb]
            [com.zihao.re-frame-workspace.interface :as model]
            [com.zihao.re-frame-workspace.interface.view :as ws]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(defn- panel [id view-id]
  {:kind :panel :id id :tabs [view-id] :selected view-id})

(def ^:private initial-layout
  {:root {:kind :split :id :desktop :axis :x :weights [1 3 1]
          :children [(panel :threads-panel :threads)
                     {:kind :split :id :conversation :axis :y :weights [4 1]
                      :children [(assoc (panel :history-panel :history) :tabs [:history :guide])
                                 (panel :composer-panel :composer)]}
                     (panel :detail-panel :thread-detail)]}
   :views {:threads {:type :threads :title "Thread List"}
           :history {:type :history :title "History"}
           :guide {:type :guide :title "Workspace layout and keyboard shortcuts.md" :closable? true}
           :composer {:type :composer :title "Composer"}
           :thread-detail {:type :thread-detail :title "Thread Detail"}}})

(rf/reg-event ::init
 (fn [{:keys [db]} _]
   {:db (assoc db ::workspace (model/initial-state initial-layout [:thread-detail]))}))

(rf/reg-event ::command
 (fn [{:keys [db]} [_ command]]
   (let [{:keys [state shake-panel-id]} (model/command-result (::workspace db) command)]
     (if shake-panel-id
       {:fx [[::ws/shake-panel ["[data-region=workspace-playbook]" shake-panel-id]]]}
       {:db (assoc db ::workspace state)}))))

(rf/reg-sub ::workspace (fn [db _] (::workspace db)))
(rf/reg-sub ::hidden? :<- [::workspace] (fn [state [_ id]] (model/hidden? state id)))

(defonce ^:private mount-sequence (atom 0))

(rf/reg-view ^{:rf/id ::history} history [_]
  (let [hidden? @(subscribe [::hidden? :thread-detail])]
    (r/with-let [mount (swap! mount-sequence inc)]
      [:section {:data-mount mount :style {:height "100%" :display "flex" :flex-direction "column"}}
       [:div {:style {:padding 8}}
        [:button {:data-action "toggle-detail" :aria-expanded (not hidden?)
                  :on-click #(dispatch [::command {:op :toggle-view :view-id :thread-detail}])}
         (if hidden? "Show Thread Detail" "Hide Thread Detail")]
        [:span {:style {:margin-left 8}} (str "History instance #" mount)]]
       [:div {:data-history-scroll "true" :tab-index 0 :style {:flex "1" :overflow "auto" :padding "0 12px"}}
        (for [i (range 1 101)]
          ^{:key i} [:p (str "Message " i " · Workspace experiment")])]])))

(defn- composer []
  (r/with-let [mount (swap! mount-sequence inc)]
    [:section {:data-mount mount :style {:padding 8}}
     [:label {:style {:display "block"}}
      (str "Composer instance #" mount)
      [:textarea {:name "workspace-draft" :rows 2 :style {:display "block" :width "100%" :box-sizing "border-box"}
                  :default-value "A draft to keep while moving the Composer."}]]]))

(rf/reg-view ^{:rf/id ::detail} detail [_]
  [:section {:style {:padding 8}}
   [:p "Thread: Workspace experiment"]
   [:button {:data-action "hide-detail" :on-click #(dispatch [::command {:op :hide-view :view-id :thread-detail}])}
    "Hide Thread Detail"]])

(def ^:private renderers
  {:threads (fn [_] [:ul [:li "Workspace experiment"] [:li "Docking notes"]])
   :history (fn [record] [(rf/view ::history) record])
   :guide (fn [_] [:p {:style {:padding 12}} "Double-click a title to focus. Press Escape to step out."])
   :composer (fn [_] [composer])
   :thread-detail (fn [record] [(rf/view ::detail) record])})

(def ^:private alternate-slots
  {:topbar (fn [{:keys [tabs handle focus]}] [:<> tabs focus handle])})

(rf/reg-view ^{:rf/id ::workspace-scene} workspace-scene [{:keys [alternate-chrome? split-feedback? theme]}]
  (let [state @(subscribe [::workspace])
        focused (:focused-node-id state)
        conversation-path (model/lineage (get-in state [:layout :root]) :conversation)
        command! (fn [cmd] (dispatch [::command cmd]))]
    [:section {:data-region "workspace-playbook" :style {:padding 8}}
     [:header {:style {:display "flex" :align-items "center" :flex-wrap "wrap" :gap 8 :margin-bottom 8}}
      [:button {:data-action "focus-conversation"
                :disabled (or (not conversation-path) (= :conversation focused))
                :on-click #(command! {:op :focus :node-id :conversation})} "Focus Conversation"]
      [:button {:data-action "step-out" :disabled (nil? focused)
                :on-click #(command! {:op :step-out})} "Step out"]
      (when split-feedback?
        [:<>
         [ds/button {:label "Split Right" :on-click #(command! {:op :split-active :edge :right})}]
         [ds/button {:label "Split Down" :on-click #(command! {:op :split-active :edge :bottom})}]])
      [:span (str "Focus: " (if focused (pr-str focused) "Overview"))]]
     [:div {:style {:height "clamp(360px, 70vh, 740px)"}}
      [ds/theme theme
       [ws/workspace {:state state :renderers renderers :on-command command!
                      :slots (when alternate-chrome? alternate-slots)}]]]]))

(def ^:private docking-scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :workspace :component ::workspace-scene
    :title "Docking Workspace" :scope :page
    :states [[:desktop {} {:initial-events [[::init]]}]
             [:split-feedback {:split-feedback? true} {:initial-events [[::init]]}]
             [:graphite {:theme {:design-system :graphite}}
              {:initial-events [[::init]]}]
             [:alternate-chrome {:alternate-chrome? true} {:initial-events [[::init]]}]]}))

(rf/reg-view ^{:rf/id ::markdown-preview} markdown-preview [{:keys [theme]}]
  [:div {:data-app "my-agent-web-rf2" :style {:height "65vh" :max-width "40rem"}}
   [ds/theme theme
    [desktop/markdown-preview
    (markdown/parse "# Workspace guide\n\n## Commands\n\n- Read a file\n- Open [another guide](./guide.md)\n\n| Purpose | Command |\n| --- | --- |\n| Inspect | `bb devctl status` |\n\n```sh\nbb devctl app my-agent-missionary status\n```\n\n![Diagram](https://example.com/diagram.png)")
     {:workspace-only? true}]]])

(rf/reg-view ^{:rf/id ::changes-preview} changes-preview [{:keys [empty? locale] :or {locale :en}}]
  [:div {:style {:height "65vh" :max-width "44rem"}}
   [ds/theme {}
    [changes/panel
     {:t (i18n/translator locale)
      :unpushed? true
      :load-list! #(js/Promise.resolve {:available? true
                                        :files (when-not empty?
                                                 (if (= % "unpushed")
                                                   [{:path "src/example.clj" :status "M"}]
                                                   [{:path "src/example.clj" :status "MM"}
                                                    {:path "packages/workspace/src/changes/fixtures/ExtremelyLongFileNameWithoutNaturalBreaks.md"
                                                     :status "??"}]))})
      :load-file! (fn [selected path _scope]
                    (js/Promise.resolve
                     (cond
                       (= selected "unpushed")
                       {:available? true :unpushed {:patch "@@ -2,2 +2,2 @@\n (ns example)\n-(def width 32)\n+(def width 40)"}}
                       (= path "src/example.clj")
                       {:available? true :staged {:patch "@@ -2,2 +2,2 @@\n (ns example)\n-(def width 40)\n+(def width 48)"}
                        :unstaged {:patch "@@ -2,2 +2,2 @@\n (ns example)\n-(def width 48)\n+(def width 56)"}}
                       :else {:available? true :unstaged {:patch "@@ -0,0 +1 @@\n+# Working notes"}})))}]]])

(rf/reg-view ^{:rf/id ::epub-preview} epub-preview [{:keys [status font-size]}]
  (r/with-let [location* (r/atom {:chapter 0})
               pages [["The River" "Early that morning we took the path by the river. The water was quiet enough to reflect the trees on the far bank."]
                      ["The Bridge" "The last span of the bridge caught the evening light. From here the town looked no larger than a line on a map."]]]
    (let [{page :chapter :as location} @location*
          [title text] (nth pages page)]
      [:div {:style {:height "65vh" :width "min(100%, 30rem)"}}
       [ds/theme {}
        [epub/reader-panel {:title "A walk by the river.epub" :t (i18n/translator :en)
                            :status status
                            :tree (epub-model/index-chapter
                                   (cond-> [{:tag "h1" :children [title]}]
                                     (zero? page) (conj {:tag "p" :kind "subtitle" :children ["An early walk"]})
                                     true (conj {:tag "p" :children
                                                 (cond-> [text]
                                                   (zero? page) (conj {:tag "sup" :children
                                                                       [{:tag "span" :kind "noteref" :fragment "ref-1"
                                                                         :target {:chapter 0 :fragment "note-1"} :children ["1"]}]}))})
                                     (zero? page) (conj {:tag "section" :kind "notes" :children
                                                         [{:tag "h2" :children ["Notes"]}
                                                          {:tag "p" :children
                                                           [{:tag "span" :kind "backlink" :fragment "note-1"
                                                             :target {:chapter 0 :fragment "ref-1"} :children ["1"]}
                                                            " The footpath follows the old towpath."]}]})))
                            :toc (mapv (fn [i [label]] {:chapter i :label label :depth 0}) (range) pages)
                            :location location :total (count pages)
                            :font-size (or font-size epub-model/default-font-size)
                            :on-position (constantly nil)
                            :on-jump #(reset! location* %)}]]])))

(rf/reg-view ^{:rf/id ::epub-recent-preview} epub-recent-preview [{:keys [empty?]}]
  [:div {:style {:height "65vh" :width "min(100%, 30rem)"}}
   [ds/theme {}
    [desktop/recent-panel {:t (i18n/translator :zh) :on-open (constantly nil)
                           :books (when-not empty?
                                    [["river" {:title "A Walk by the River.epub" :path "/Books/River.epub"}]
                                     ["bridges" {:title "Bridges and Cities.epub" :path "/Books/Bridges.epub"}]])}]]])

(rf/reg-view ^{:rf/id ::music-preview} music-preview [{:keys [status playing? search failed? radio]}]
  [:div {:style {:height "65vh" :width "min(100%, 24rem)"}}
   [ds/theme {}
    [music/panel {:t (i18n/translator (if radio :zh :en)) :audius? true
                  :radio-stations [{:id "radio:swiss-jazz" :title "Radio Swiss Jazz"}
                                   {:id "radio:kexp" :title "KEXP"}]
                  :state (cond-> {:library-status (if (= :empty status) :ready status)}
                           (= :empty status) (assoc :tracks [])
                           (= :ready status) (assoc :tracks [{:id "1" :title "Night Train"
                                                              :artist "Station Quartet" :album "After Hours" :available? true}
                                                             {:id "2" :title "Last Stop" :available? false}])
                           playing? (assoc :playback {:track-id "1" :playing? true
                                                      :position-ms 83500 :duration-ms 208000})
                           search (assoc :source :audius :search search)
                           failed? (assoc :playback {:track-id "audius:Ab123" :title "After the Rain"
                                                     :failed? true :position-ms 0 :duration-ms 0})
                           radio (assoc :source :radio)
                           (#{:playing :paused :error} radio)
                           (assoc :playback {:track-id "radio:swiss-jazz" :title "Radio Swiss Jazz" :live? true
                                             :playing? (= :playing radio) :failed? (= :error radio)}))
                  :on-load identity :on-control identity :on-search identity :on-source identity}]]])

(rf/reg-view ^{:rf/id ::minimal-panes} minimal-panes [_]
  (r/with-let [state (r/atom (model/initial-state
                             {:root {:kind :split :id :panes :axis :x :weights [3 4 4 3]
                                     :children [(panel :player :music) (panel :diff :changes)
                                                (panel :reader :epub) (panel :doc :markdown)]}
                              :views {:music {:type :music :title "Music"}
                                      :changes {:type :changes :title "Changes"}
                                      :epub {:type :epub :title "EPUB"}
                                      :markdown {:type :markdown :title "Markdown"}}} []))]
    [ds/theme {:design-system :minimal}
     [:div {:data-app "my-agent-web-rf2" :style {:height "calc(65vh + 30px)"}}
      [ws/workspace {:state @state :workspace-layout minimal/workspace-layout
                     :on-command #(swap! state model/transition %)
                     :renderers {:music (fn [_] [music-preview {:status :ready :playing? true}])
                                 :changes (fn [_] [changes-preview {}])
                                 :epub (fn [_] [epub-preview {:status "ready"}])
                                 :markdown (fn [_] [markdown-preview {}])}}]]]))

(rf/reg-view ^{:rf/id ::conversations} conversations [{:keys [empty? theme indicators]}]
  (r/with-let [state (r/atom (-> slots/initial
                                (slots/open-thread "a" nil)
                                (slots/open-thread (when-not empty? "b") {:edge :right})
                                (model/transition {:op :show-view :view-id :detail})))]
    (let [threads {"a" {:title "Frontend"} "b" {:title "Backend"}}
          t (i18n/translator :en)]
      [ds/theme theme
       [:div {:data-app "my-agent-web-rf2" :style {:height "65vh"}}
        [ws/workspace {:state (desktop/labeled-layout @state threads indicators t)
                       :on-command #(swap! state (fn [s command] (:state (slots/command-result s command))) %)
                       :renderers {:conversation (fn [{:keys [thread-id title]}]
                                                   (if thread-id [:div.workspace-empty title] (desktop/empty-slot t)))
                                   :detail (fn [{:keys [title]}] [:div.workspace-empty title])}}]]])))

(def ^:private commits
  [{:sha "e4c3d89a5" :parents ["af19c412f"] :title "TASK-1210: 适配 develop，保留事务补投和审计逻辑"}
   {:sha "af19c412f" :parents ["238d9fa70" "e21c71b5e"] :title "合并 #1186 · 修复续费与查单"}
   {:sha "e21c71b5e" :parents ["238d9fa70"] :title "TASK-2124: 兼容 MIYA 到期时间"}
   {:sha "238d9fa70" :parents ["9ba42d767"] :title "合并 #1184 · 静态实例归档"}])

(def ^:private git-files
  (mapv (fn [path] (let [n (if (= path "mq/AbstractMqConsumer") 9 0)]
                     {:path (str "backend-common/src/main/java/" path ".java")
                      :added (+ 2 n) :deleted (+ 1 n) :status "M"}))
        ["mq/AbstractMqConsumer" "mq/AbstractMqProducer" "mq/RabbitMQUtils" "trace/TraceContext"
         "trace/TraceHttpFilter" "trace/TraceScheduled" "trace/ScheduledTraceInterceptor"]))

(defn- example-source [side]
  (let [old? (#{"base" "index"} side)
        lines (merge {1 "public class AbstractMqConsumer {" 16 "    public void execute() {"
                      17 "        var event = next();" 99 "    private void send(Event event, String id) {"
                      100 "        dispatch(event, event.headers(), id);" 101 "    }" 401 "}"}
                     (if old? {18 "        send(event);" 19 "        complete();" 20 "    }"}
                         {18 "        var id = currentTraceId();" 19 "        send(event, id);"
                          20 "        complete();" 21 "    }"}))]
    (apply str (for [n (range 1 402)
                     :let [k (if old? n (dec n)) i (dec (quot k 20))]]
                 (str (or (lines n)
                          (when (<= 1 i 9)
                            (case (mod k 20)
                              0 (str "    public void handle" i "(Event event) {")
                              1 (if old? "        dispatch(event, event.headers());"
                                  "        dispatch(event, event.headers(), currentTraceId(), deliveryContext.current());")
                              2 "    }" nil))
                          (when (= 4 (mod k 20)) (str "    // Event routing · " n))) "\n")))))

(defn- git-fixture [{:keys [range path paths source-side workdir tree base tip start] :as query}]
  (let [scope (or tree workdir)
        rows (if (= start "refs/remotes/origin/develop") (subvec commits 1) commits)
        resolve-ref {"HEAD" (:sha (first commits)) "refs/remotes/origin/develop" (:sha (second commits))}
        tip (get resolve-ref tip tip)
        base (or (get resolve-ref base base) (first (:parents (first (filter #(= tip (:sha %)) commits)))))]
    (if paths
      (-> (js/Promise.all (into-array (map #(git-fixture (assoc (dissoc query :paths) :path %)) paths)))
          (.then (fn [results] {:patches (vec results)})))
      (js/Promise.resolve
     (merge {:available? true :scope scope :source-reader? true :definitions? true}
            (cond
              (:job query)
              (let [target {:handle "sample" :path path :blob "def" :line 99 :signature "send(Event, String)" :variant "java"}]
                (case (:line query)
                  17 {:status "unresolved"}
                  18 {:status "candidates" :targets [(assoc target :signature "currentTraceId()" :line 23 :path "src/main/TraceContext.java")
                                                     (assoc target :signature "currentTraceId()" :handle "test" :line 31 :path "src/test/TraceContext.java")]}
                  {:status "resolved" :targets [target]}))
              source-side {:text (example-source source-side)}
              (= range "history")
              {:commits (mapv #(assoc % :author "Jan" :date "2026-12-22") rows)
               :head (resolve-ref "HEAD") :trees [workdir (str workdir "-1210-develop")]
               :branch "refs/heads/task/TASK-1210"
               :refs [{:ref "refs/remotes/origin/develop" :sha "af19c412f"}]}
              path {(if (= range "compare") :comparison :unstaged)
                    {:patch (str "index abc..def\n@@ -16,5 +16,6 @@\n     public void execute() {\n         var event = next();\n-        send(event);\n+        var id = currentTraceId();\n+        send(event, id);\n         complete();\n     }"
                                 (when (= path (:path (first git-files)))
                                   (apply str (for [i (cljs.core/range 1 10)]
                                                (str "\n@@ -" (* 20 (inc i)) ",3 +" (inc (* 20 (inc i))) ",3 @@"
                                                     "\n     public void handle" i "(Event event) {"
                                                     "\n-        dispatch(event, event.headers());"
                                                     "\n+        dispatch(event, event.headers(), currentTraceId(), deliveryContext.current());"
                                                     "\n     }")))))}}
              (= range "unpushed") {:revisions [(resolve-ref "refs/remotes/origin/develop") (resolve-ref "HEAD")]
                                    :files git-files}
              (= range "uncommitted") {:files [(first git-files)]}
              :else {:revisions [base tip]
                     :files (cond (= base tip) []
                                  (= tip (resolve-ref "HEAD")) git-files
                                  :else (subvec git-files 1 3))}))))))

(rf/reg-view ^{:rf/id ::git-review} git-review [{:keys [locale theme] :or {locale :zh}}]
  (r/with-let [target {:runner-id "local" :workdir "/workspace/backend" :tree "/workspace/backend-1210-develop"}
               state (r/atom (model/initial-state
                              {:root (panel :main :history)
                               :views {:history {:type :git-graph :title (git/title target) :git-target target}}} []))
               root (atom nil)
               command! (fn [cmd]
                          (swap! state #(-> (slots/command-result % (assoc cmd :width (some-> @root .-clientWidth))) :state)))]
    [ds/theme theme
     [:div {:ref #(reset! root %) :data-app "my-agent-web-rf2" :style {:height "82vh" :width "100%"}}
      [ws/workspace {:state @state :on-command command!
                     :renderers (git/renderers (i18n/translator locale) ["/workspace/backend" "/workspace/demo"]
                                               git-fixture command!)}]]]))

(def scenes
  (into docking-scenes
        cat
        [(pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-git :component ::git-review
           :title "Git Graph & Diff" :scope :page
           :states [[:review {}] [:minimal {:theme {:design-system :minimal}}]
                    [:english {:locale :en :theme {:design-system :graphite}}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-conversations :component ::conversations
           :title "Conversation slots" :scope :page
           :states [[:split {}] [:empty {:empty? true}]
                    [:minimal {:theme {:design-system :minimal}
                               :indicators {"a" :unread-completed "b" :running}}]
                    [:graphite {:theme {:design-system :graphite}
                                :indicators {"a" :unread-failed "b" :running}}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-minimal :component ::minimal-panes
           :title "Minimal workspace" :scope :page :states [[:panes {}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-changes :component ::changes-preview
           :title "Workspace Changes" :scope :page
           :states [[:files {}] [:empty {:empty? true}] [:empty-zh {:empty? true :locale :zh}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-markdown :component ::markdown-preview
           :title "Workspace Markdown Preview" :scope :page
           :states [[:default {}] [:graphite {:theme {:design-system :graphite}}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-epub :component ::epub-preview
           :title "Workspace EPUB Reader" :scope :page
           :states [[:ready {:status "ready"}] [:large-text {:status "ready" :font-size 28}]
                    [:loading {:status "loading"}] [:error {:status "error"}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-epub-recent :component ::epub-recent-preview
           :title "Workspace EPUB Recent Reading" :scope :page
           :states [[:books {}] [:empty {:empty? true}]]})
         (pb/module-scenes
          {:app-ns "my-agent-web" :module-id :workspace-music :component ::music-preview
           :title "Workspace Music" :scope :page
           :states [[:playing {:status :ready :playing? true}] [:empty {:status :empty}]
                    [:loading {:status :loading}] [:error {:status :error}]
                    [:audius {:search {}}]
                    [:audius-results {:search {:status :ready :query "lofi"
                                               :tracks [{:id "audius:Ab123" :title "After the Rain"
                                                         :artist "Station Quartet" :available? true}
                                                        {:id "audius:Cd456" :title "Quiet Hours (Late Night Study Mix · Extended Session)"
                                                         :artist "Night Desk" :available? true}]}}]
                    [:audius-empty {:search {:status :ready :query "lofi" :tracks []}}]
                    [:audius-loading {:search {:status :loading :query "lofi"}}]
                    [:audius-error {:search {:status :error :query "lofi"}}]
                    [:audius-playback-error {:search {} :failed? true}]
                    [:radio {:radio :idle}]
                    [:radio-playing {:radio :playing}]
                    [:radio-paused {:radio :paused}]
                    [:radio-error {:radio :error}]]})]))
