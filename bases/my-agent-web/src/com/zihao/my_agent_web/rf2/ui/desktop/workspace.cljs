(ns com.zihao.my-agent-web.rf2.ui.desktop.workspace
  (:require [cljs.reader :as reader]
            [com.zihao.agent-rf2-chat-surface.interface.thread-selector :as selector]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.route-event :as routes]
            [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
            [com.zihao.my-agent-web.rf2.ui.global-search :as search]
            [com.zihao.my-agent-web.rf2.ui.items.model :as item-model]
            [com.zihao.my-agent-web.rf2.ui.items.view :as items]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as live]
            [com.zihao.my-agent-web.rf2.ui.spaces.source :as source]
            [com.zihao.my-agent-web.rf2.ui.spaces.view :as spaces]
            [com.zihao.my-agent-web.rf2.ui.thread-attention.event :as attention]
            [com.zihao.my-agent-web.rf2.ui.knowledge-graph.runtime :as graph]
            [com.zihao.my-agent-web.ui.icons :as icons]
            [com.zihao.my-agent-web.rf2.ui.design-system :as design-system]
            [com.zihao.design-system.interface.controls :as ds]
            [com.zihao.markdown-rendering.interface :as markdown]
            [com.zihao.my-agent-web.rf2.ui.chat-link :as chat-link]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as desktop-model]
            [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-model]
            [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native]
            [com.zihao.my-agent-web.rf2.ui.native-host.sub :as native-sub]
            [com.zihao.my-agent-web.rf2.ui.workspace.changes :as changes]
            [com.zihao.my-agent-web.rf2.ui.workspace.git :as git]
            [com.zihao.my-agent-web.rf2.ui.workspace.epub :as epub]
            [com.zihao.my-agent-web.rf2.ui.workspace.model :as model]
            [com.zihao.my-agent-web.rf2.ui.workspace.music :as music]
            [com.zihao.re-frame-workspace.interface :as layout]
            [com.zihao.re-frame-workspace.interface.geometry :as geometry]
            [com.zihao.re-frame-workspace.interface.view :as view]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def command-id ::command)
(def state-id ::state)
(def ^:private workspace-path desktop-model/workspace-path)
(def ^:private preset-path desktop-model/preset-path)
(def ^:private recent-path [:ui :desktop :recent-epubs])
(def ^:private preset-key "my-agent.workspace.layout.v1")
(def ^:private recent-key "my-agent.epub.recent.v1")
(defonce ^:private documents* (r/atom {}))

(defn- read-local [key]
  (try (some-> (.getItem js/localStorage key) reader/read-string)
       (catch :default _ nil)))

(defn restore-event [] [::restore-local (read-local preset-key) (read-local recent-key)])

(rf/reg-fx ::persist (fn [_ [key value]]
                       (try (.setItem js/localStorage key (pr-str value)) (catch :default _ nil))))
(rf/reg-fx ::discard-documents (fn [_ keys] (swap! documents* #(apply dissoc % keys))))

(defn- workspace-state [db]
  (or (get-in db workspace-path) (desktop-model/restore-layout db) desktop-model/initial))

(rf/reg-sub state-id (fn [db _] (workspace-state db)))
(rf/reg-sub ::threads (fn [db _] (:sessions (session/data db session/index-key))))
(rf/reg-sub ::indicators :<- [selector/state {:root-path []}] (fn [selector _] (:attention-by-id selector)))
(rf/reg-sub ::details-open? :<- [state-id] (fn [state _] (not (layout/hidden? state :detail))))
(rf/reg-sub ::reading? :<- [state-id] (fn [state _] (model/visible-epub? state)))
(rf/reg-sub ::saved-layout? (fn [db _] (some? (get-in db preset-path))))
(rf/reg-sub ::recent-books (fn [db _] (get-in db recent-path)))
(rf/reg-sub ::recent
  :<- [::recent-books]
  (fn [books _] (sort-by (comp :opened-at val) > books)))

(defn- apply-layout [db previous state]
  (let [id (desktop-model/active-thread-id state)
        active (desktop-model/active-view state)
        query (or (:space-query active)
                  (when-let [thread (:thread-id active)]
                    (some (fn [[bot tid]] (when (= thread tid) {:bot bot})) (:private (source/directory db)))))
        page (:item-page active)
        graph? (= :knowledge-graph (:type active))
        navigate? (and (not= active (desktop-model/active-view previous))
                       (or (not= graph? (= route/knowledge-graph-page-id (:page-id (route/route db))))
                           (not= page (item-model/route-page db)) (not= query (source/route-query db))))]
    {:db (-> db (assoc-in workspace-path state) (assoc :active-thread-id id))
     :fx (cond-> []
           (not= id (:active-thread-id db)) (conj [:dispatch [attention/sync-id]])
           navigate? (conj [:dispatch [routes/navigate-id (cond graph? "/knowledge-graph"
                                                                page (item-model/location page)
                                                                query (route/with-query "/spaces" query)
                                                                :else "/") id]])
           (or (not= (desktop-model/visible-items previous) (desktop-model/visible-items state))
               (not= (desktop-model/visible-queries previous) (desktop-model/visible-queries state))
               (not= (desktop-model/visible-thread-ids previous) (desktop-model/visible-thread-ids state)))
           (conj [:dispatch [connection/sync-id]]))}))

(defn- install-layout [db previous state & [opened-key]]
  (let [old-views (get-in previous [:layout :views])
        new-views (get-in state [:layout :views])
        changed (into [] (keep (fn [[id {:keys [type document-key slot?]}]]
                                 (when (and (#{:markdown :epub} type)
                                            (or (not (contains? new-views id))
                                                (not= document-key (get-in new-views [id :document-key]))))
                                   [id (or document-key (when-not slot? id))]))) old-views)
        needed (into #{} (keep (fn [[id {:keys [slot? document-key]}]] (if slot? document-key id))) new-views)]
    (-> (apply-layout db previous state)
        (update :db #(reduce (fn [db [id]] (epub/forget-location db id)) % changed))
        (update :fx conj [::discard-documents (remove needed (cond-> (keep second changed) opened-key (conj opened-key)))]))))

(rf/reg-event ::restore-local
 (fn [{:keys [db]} [_ preset recent]]
   {:db (cond-> db
          (model/restore-preset desktop-model/initial preset {:epub? true :music? true :knowledge-graph? true}) (assoc-in preset-path preset)
          (map? recent) (assoc-in recent-path recent))}))

(rf/reg-event ::save-layout
 (fn [{:keys [db]} _]
   (let [state (workspace-state db)
         preset (model/layout-preset state)]
     {:db (-> db (assoc-in workspace-path state) (assoc-in preset-path preset))
      :fx [[::persist [preset-key preset]]]})))

(rf/reg-event ::restore-layout
 (fn [{:keys [db]} _]
   (when-let [state (desktop-model/restore-layout db)]
     (install-layout db (workspace-state db) state))))

(rf/reg-event ::remember-epub
 (fn [{:keys [db]} [_ book-id entry]]
   (let [recent (assoc (get-in db recent-path {}) book-id entry)]
     {:db (assoc-in db recent-path recent) :fx [[::persist [recent-key recent]]]})))

(defn workspace-width []
  (some-> (.querySelector js/document "[data-region=conversation-workspace] [data-workspace]")
          .getBoundingClientRect .-width))

(rf/reg-event command-id
 (fn [{:keys [db]} [_ command]]
   (let [previous (workspace-state db)
         {:keys [state shake-panel-id]} (desktop-model/command-result previous command)]
     (cond
       (and (= :search-source (get-in command [:record :type]))
            (not= (get-in command [:record :account]) (get-in db [:server-session :user-id]))) {}
       shake-panel-id
       {:fx [[::view/shake-panel ["[data-region=conversation-workspace]" shake-panel-id]]]}
       :else (if (#{:close-tab :clear-epub-slot :open-epub} (:op command))
         (install-layout db previous state (when (= :open-epub (:op command)) (:view-id command)))
         (apply-layout db previous state))))))

(rf/reg-event ::open-search
 (fn [{:keys [db]} [_ account query title view-id]]
   (when (= account (get-in db [:server-session :user-id]))
     (let [previous (workspace-state db)
           command {:op :open-tab :view-id view-id
                    :with-view-id (desktop-model/active-conversation previous)
                    :record {:type :search :account account :query query :title title :closable? true}}]
       (apply-layout db previous (:state (desktop-model/command-result previous command)))))))

(defn- search-tab [query t open!]
  (r/with-let [state (r/atom nil) _ (search/query! state {:query query :mode "tab"})]
    [search/tab {:state state :t t :open-source! open!}]
    (finally (reset! state nil))))

(rf/reg-event ::new-conversation
 (fn [{:keys [db]} [_ options]]
   (let [previous (workspace-state db)]
     (apply-layout db previous (desktop-model/open-thread previous nil options)))))

(rf/reg-event ::open-music
 (fn [{:keys [db]} [_ width opening-size]]
   (when (:workspace-music? (native-model/native-state db))
     {:fx [[:dispatch [command-id {:op :open-tab :edge :right :view-id :music
                                   :workspace-width width :opening-size opening-size :record model/music-tab}]]
           [:dispatch [::music/control {:op "status"}]]]})))

(defn- show-markdown! [dispatch opening-size {:keys [path title source]}]
  (let [view-id (str "markdown:" path)]
    (swap! documents* assoc view-id {:path path :tree (markdown/parse source)})
    (dispatch [command-id {:op :open-markdown
                           :workspace-width (workspace-width) :opening-size opening-size
                           :view-id view-id
                           :record {:type :markdown :title title :closable? true}}])))

(defn- open-markdown! [dispatch opening-size payload]
  (-> (native/request! :read-workspace-markdown payload)
      (.then #(show-markdown! dispatch opening-size (js->clj % :keywordize-keys true)))
      (.catch (fn [_] (js/window.alert "This Markdown file could not be previewed. It must be a readable Markdown file in a Runner directory.")))))

(defn open-router-memory! [dispatch t opening-size payload]
  (-> (native/request! :read-router-memory payload)
      (.then (fn [reply]
               (if reply
                 (show-markdown! dispatch opening-size
                                 (assoc (js->clj reply :keywordize-keys true)
                                        :title (t :command/router-memory-title)))
                 (js/window.alert (t :command/router-memory-missing)))))
      (.catch (fn [_] (js/window.alert (t :command/router-memory-unavailable))))))

(defn- remember-epub! [dispatch {:keys [book-id path title]}]
  (dispatch [::remember-epub book-id {:path path :title title :opened-at (js/Date.now)}]))

(defn- open-epub! [dispatch t opening-size {:keys [slot-id] :as payload}]
  (-> (native/request! :read-workspace-epub (dissoc payload :slot-id))
      (.then (fn [reply]
               (let [{:keys [path title book-id] :as book} (js->clj reply :keywordize-keys true)
                     view-id (str "epub:" book-id ":" path)
                     validated? (:validated? (get @documents* view-id))]
                 (when-not validated? (swap! documents* assoc view-id book))
                 (dispatch [command-id {:op :open-epub :view-id view-id :slot-id slot-id
                                        :workspace-width (workspace-width) :opening-size opening-size
                                        :record {:type :epub :title title :closable? true}}])
                 (when validated? (remember-epub! dispatch book)))))
      (.catch (fn [_] (js/window.alert (t :epub/open-error))))))

(defn preview-actions [dispatch t epub? workspace-layout]
  (cond-> {:open-markdown (partial open-markdown! dispatch (get-in workspace-layout [:markdown :opening-size]))}
    epub? (assoc :open-epub (partial open-epub! dispatch t (get-in workspace-layout [:epub :opening-size])))))

(defn markdown-preview [tree link-options]
  (design-system/with-markdown
   (fn [presentation _ render-link]
     [:article (assoc (:markdown-content presentation)
                      :data-region "workspace-markdown"
                      :style {:height "100%" :box-sizing "border-box" :overflow "auto"
                              :background-color "var(--web-ui-color-surface)"
                              :overflow-wrap "anywhere" :padding "16px 24px"})
      (markdown/render tree {:presentation presentation
                             :render-link #(render-link % link-options)
                             :render-image :alt})])))

(defn recent-panel [{:keys [books t on-open]}]
  [:section {:data-region "workspace-epub-recent" :aria-label (t :epub/recent)
             :style {:height "100%" :overflow "auto" :box-sizing "border-box"
                     :padding "16px" :background "var(--web-ui-color-surface)"}}
   [:h2 {:style {:font-size "1rem" :margin "0 0 12px"}} (t :epub/recent)]
   (if (seq books)
     (into [:ul {:style {:list-style "none" :padding 0 :margin 0 :display "grid" :gap "8px"}}]
           (map (fn [[hash {:keys [path title]}]]
                  [:li {:key hash}
                   [ds/button {:label title :attrs {:title path :data-action "epub/open-recent"
                                                     :style {:max-width "100%" :white-space "normal"
                                                             :text-align "left" :overflow-wrap "anywhere"}}
                               :on-click #(on-open path)}]]))
           books)
     [:p {:style {:margin 0}} (t :epub/recent-empty)])])

(defn labeled-layout [state threads indicators t & [directory titles]]
  (let [active (desktop-model/active-conversation state)
        title #(or (get-in threads [% :title]) %)]
    (reduce-kv
     (fn [state id {:keys [type thread-id space-query item-page]}]
       (let [indicator (when (= type :conversation) (get indicators thread-id))
             label (case type
                     :spaces (live/title directory space-query)
                     :items "Items"
                     :triggers "Triggers"
                     :needs "Needs me"
                     :ticket (or (get titles item-page) (when item-page (str "#" (subs item-page 0 7))) "Ticket")
                     :conversation (or (title thread-id) (t :account/conversation))
                     :detail (str (t :details/title) (when-let [thread (desktop-model/active-thread-id state)]
                                                      (str " · " (title thread))))
                     :knowledge-graph (t :nav/knowledge-graph)
                     :music (t :music/title)
                     nil)]
         (cond-> state
           label (assoc-in [:layout :views id :title] label)
           indicator (assoc-in [:layout :views id :tab-indicator] [design-system/thread-attention t indicator])
           (= id active) (assoc-in [:layout :views id :highlighted?] true))))
     state (get-in state [:layout :views]))))

(defn empty-slot [t]
  [:div.workspace-empty {:tab-index 0} (t :conversation/select-thread)])

(rf/reg-view ^{:rf/id ::workspace} workspace [{:keys [conversation detail workspace-layout changes-target t preview-actions graph-panel on-thread-open search-only?]}]
             (let [state @(subscribe [state-id])
                   account @(subscribe [::search/account])
                   threads @(subscribe [::threads])
                   indicators @(subscribe [::indicators])
                   directories (mapv :path (:directories @(subscribe [native-sub/state-id])))
                   git-views (git/renderers t directories changes/request!
                                            #(dispatch [command-id (assoc % :width (workspace-width))]))
                   recent @(subscribe [::recent])]
               [view/workspace
                {:workspace-layout workspace-layout
                 :state (labeled-layout state threads indicators t @(subscribe [::spaces/directory]) @(subscribe [::items/titles]))
                 :empty (empty-slot t)
                 :drop-type "application/x-my-agent-thread"
                 :on-drop (fn [id target]
                            (when (contains? threads id) (on-thread-open id {:target target :new-tab? true})))
                 :hide-bar? (fn [{:keys [tabs selected]} width]
                              (and (= 1 (count tabs))
                                   (or (not-any? :closable? (vals (get-in state [:layout :views])))
                                       (and (= selected :detail)
                                            (= :icon (geometry/display-mode width (get-in workspace-layout [:detail :breakpoints])))))))
                 :renderers (into (merge git-views items/renderers)
                            {:conversation (fn [{:keys [thread-id visible?]}]
                                             (if search-only?
                                               ^{:key account} [search-tab "" t (partial search/open! dispatch command-id account t)]
                                               (if thread-id (conversation thread-id visible?) (empty-slot t))))
                             :spaces (fn [{:keys [id space-query]}]
                                       [spaces/panel {:query (or space-query {})
                                                      :close! #(dispatch [command-id {:op :close-tab :view-id id
                                                                                     :workspace-width (workspace-width)}])}])
                             :detail (fn [record]
                                       (if (desktop-model/active-thread-id state)
                                         (detail record)
                                         [:div.workspace-empty
                                          (t :conversation/select-thread)
                                          [ds/button {:label (t :details/close)
                                                      :on-click #(dispatch [command-id {:op :hide-view :view-id :detail}])}]]))
                             :knowledge-graph
                             (fn [{:keys [display-mode panel-id visible?]}]
                               (let [icon? (= :icon display-mode)]
                                 [:<>
                                  [:div {:style {:height "100%" :display (when icon? "none")}}
                                   [(or graph-panel graph/panel) {:embedded? true :display-mode display-mode
                                                                 :visible? (and visible? (not icon?))}]]
                                  (when icon?
                                    [:button.workspace-action
                                     {:type "button" :aria-label (t :nav/knowledge-graph) :data-action "workspace/focus-graph"
                                      :style {:display "flex" :margin "8px auto" :width 32 :height 32}
                                      :on-click #(dispatch [command-id {:op :focus :node-id panel-id}])}
                                     (icons/icon :share-2 {:size 18})])]))
                             :search (fn [{:keys [id query] :as record}]
                                       (when (and account (= account (:account record)))
                                         ^{:key id} [search-tab query t (partial search/open! dispatch command-id account t)]))
                             :search-source (fn [{:keys [id] :as record}]
                                              (when (and account (= account (:account record)))
                                                ^{:key [id (:revision record)]} [search/source record t (partial search/open! dispatch command-id account t)]))
                             :changes (fn [_] [changes/workspace-panel changes-target t])
                             :music (fn [_] [music/view {:t t}])
                             :markdown (fn [{:keys [id]}]
                                         (when-let [{:keys [path tree]} (get @documents* id)]
                                           [markdown-preview tree (chat-link/preview-link-options path preview-actions)]))
                             :epub (fn [{:keys [id slot? document-key]}]
                                     (let [key (if slot? document-key id)]
                                       (if-let [book (get @documents* key)]
                                         ^{:key key}
                                         [epub/view {:book book :t t :view-id id
                                                     :on-opened #(when-let [cached (get @documents* key)]
                                                                   (when-not (:validated? cached)
                                                                     (swap! documents* assoc-in [key :validated?] true)
                                                                     (remember-epub! dispatch book)))
                                                     :on-recent (when slot? #(dispatch [command-id {:op :clear-epub-slot :view-id id}]))}]
                                         (when-let [open (and slot? (:open-epub preview-actions))]
                                           [recent-panel {:books recent :t t :on-open #(open {:target % :slot-id id})}]))))})
                 :on-command #(dispatch [command-id %])
                 :slots {:topbar (fn [{:keys [tabs]}] tabs)}}]))
