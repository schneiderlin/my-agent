(ns com.zihao.my-agent-web.rf2.runtime.flow-connection
  "Product browser runtime: authenticated flow connection, resource ownership,
   and Thread selection persistence. All live chat data comes from flow
   resources; this namespace only owns the connection lifecycle around them."
  (:require [clojure.set :as set]
            [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
            [com.zihao.re-frame-runtime.interface.flow :as flow]
            [re-frame.core :as rf]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.runtime.web-update :as web-update]
            [com.zihao.my-agent-web.rf2.server-session :as server-session]
            [com.zihao.my-agent-web.rf2.ui.items.model :as items]
            [com.zihao.my-agent-web.rf2.ui.knowledge-graph.event :as graph]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as spaces]
            [com.zihao.my-agent-web.rf2.ui.spaces.source :as space-source]
            [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as admin-model]
            [com.zihao.my-agent-web.rf2.ui.agents.model :as agents]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as workspace-model]
            [com.zihao.my-agent-web.rf2.ui.plugins.event :as plugins-event]
            [com.zihao.my-agent-web.rf2.ui.plugins.model :as plugins]
            [com.zihao.my-agent-web.rf2.ui.settings.event :as settings-event]
            [com.zihao.my-agent-web.rf2.ui.thread-list.event :as thread-list-event]
            [com.zihao.my-agent-web.rf2.ui.thread-attention.event :as thread-attention-event]
            [com.zihao.my-agent-web.rf2.ui.mobile.paths :as mobile-paths]
            [com.zihao.my-agent-web.rf2.ui.mobile.model :as mobile]))

(def sync-id ::sync)
(def retry-spaces-id ::retry-spaces)
(def refresh-session-id ::refresh-session)
(def select-id ::select)
(def start-id ::start)
(def stop-id ::stop)
(def check-auth-id ::check-auth)
(def check-auth-fx-id ::check-auth)
(def persist-selection-fx-id ::persist-selection)
(def flow-url-cofx-id ::flow-url)
(def shell-owner ::shell)
(def chat-owner ::chat)
(def admin-thread-owner ::admin-thread-session)
(def anchor-path [:ui :pending-thread-anchor])

(defn windowed-chat? [db]
  (true? (get-in db [:rf2/host :chat-window?])))

(defn- flow-url []
  (str (if (= "https:" (.-protocol js/location)) "wss://" "ws://")
       (.-host js/location) "/api/flow"))

(rf/reg-cofx
 flow-url-cofx-id
 {:doc "Browser flow endpoint for the current origin, read once by start-id and kept in the host config."
  ;; Recordable so a test can supply the endpoint instead of running the
  ;; browser read, and so a replay re-presents the same fact.
  :recordable? true}
 (fn [] (flow-url)))

(defn- flow-configured?
  "The host config — and with it the flow endpoint — only exists once the browser
   knows who it is signed in as. Until then nothing can be observed: the shared
   surface normalizes a missing config to a Missionary host, so the endpoint is
   the fact that says the host is really configured."
  [db]
  (let [host (chat-surface/host-config db)]
    (and (= :missionary (:kind host)) (seq (:flow-url host)))))

(defn- acquire
  ([db key owner] (acquire db key owner nil))
  ([db key owner options]
   [:dispatch [flow/acquire-id
               (merge {:key key :owner owner
                       :url (:flow-url (chat-surface/host-config db))
                       :on-error [check-auth-id]}
                      options)]]))

(defn- selection-key [user-id] (str "my-agent/session/" user-id))

(rf/reg-fx
 persist-selection-fx-id
 {:doc "Internal: persist the selected Thread id for one user in localStorage."}
 (fn [_ {:keys [user-id session-id]}]
   (try
     (if session-id (.setItem js/localStorage (selection-key user-id) session-id)
         (.removeItem js/localStorage (selection-key user-id)))
     (catch :default _))))

(rf/reg-fx
 check-auth-fx-id
 {:doc "Internal: probe the account endpoint and drop the connection when the browser session is gone."}
 (fn [_ _]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/api/auth/me")
         (.catch (fn [error]
                   (when (= 401 (:http-status (chat-surface/error->data error)))
                     (dispatch [stop-id])
                     (dispatch [server-session/session-changed-id {:status :signed-out}]))))))))

(rf/reg-event
 check-auth-id
 {:doc "Internal: revalidate the browser session after a resource connection fails."}
 (fn [_ _] {:fx [[check-auth-fx-id nil]]}))

(rf/reg-event
 ::runner-catalogue-changed
 {:doc "Internal: fan out Runner catalogue updates to modules that react to directory or online changes."}
 (fn [_ _]
   {:fx [[:dispatch [plugins-event/sync-target-id]]
         [:dispatch [thread-list-event/sync-local-folder-from-catalogue-id]]]}))

(defn- inspected-session
  "The account Session the console is reading, or nil while the rail is still
   loading that account."
  [db]
  (when-let [[user-id thread-id] (admin-model/inspected-session
                                  (get-in db admin-model/state-path))]
    {:owner admin-thread-owner
     :key (chat-surface/session-key thread-id user-id)}))

(defn- desktop-workspace [db]
  (when (not= :mobile (get-in db mobile-paths/layout-mode-path))
    (get-in db workspace-model/workspace-path)))

(defn- chat-thread-ids [db]
  (if-let [state (desktop-workspace db)]
    (workspace-model/visible-thread-ids state)
    (when (or (not= :mobile (get-in db mobile-paths/layout-mode-path))
              (get-in db mobile-paths/thread-view-path))
      (some-> (:active-thread-id db) vector))))

(defn- enter-space [db]
  ;; A deep link opens once. Directory pushes must not undo a tab close or focus change.
  (when-let [query (space-source/route-query db)]
    (let [state (desktop-workspace db)
          directory (space-source/directory db)
          thread (when directory (spaces/private-thread directory query))
          entry [(boolean state) query thread]]
      (when (and (chat-surface/capability? db :spaces)
                 (or directory (not (:bot query))) (not= entry (::spaces/entered db)))
        (let [db (assoc db ::spaces/entered entry)
              effects (cond-> [[:dispatch [sync-id]]]
                        (and (:bot query) (not thread) (nil? (:panel query))
                             (= :bot (first (spaces/page directory query))))
                        (conj [:dispatch [:com.zihao.my-agent-web.rf2.ui.spaces.event/action query [:start-private]]]))]
          (cond
            thread {:db db :fx [[:dispatch [select-id thread {:private-query query}]]]}
            state (let [opened (workspace-model/open-space state query)
                        id (workspace-model/active-thread-id opened)]
                    {:db (-> db (assoc-in workspace-model/workspace-path opened) (assoc :active-thread-id id))
                     :fx (cond-> effects
                           (not= id (:active-thread-id db)) (conj [:dispatch [thread-attention-event/sync-id]]))})
            :else {:db (mobile/back-to-thread-list db) :fx effects}))))))

(defn- enter-item [db]
  (when-let [page (items/route-page db)]
    (let [state (desktop-workspace db)
          entry [(boolean state) page]]
      (when (and (chat-surface/capability? db :items) (not= entry (::items/entered db)))
        (let [opened (when state (workspace-model/open-item state page))]
          {:db (cond-> (assoc db ::items/entered entry)
                 opened (assoc-in workspace-model/workspace-path opened)
                 opened (assoc :active-thread-id (workspace-model/active-thread-id opened))
                 (not opened) mobile/back-to-thread-list)
           :fx [[:dispatch [sync-id]]]})))))

(defn- enter-graph [db]
  (let [state (desktop-workspace db)
        mode (if state :desktop :mobile)]
    (when (and (= route/knowledge-graph-page-id (:page-id (route/route db)))
               (chat-surface/capability? db :knowledge-graph)
               (not= mode (::graph-entry db)))
      (let [opened (when state (:state (workspace-model/command-result state {:op :open-graph})))]
        {:db (cond-> (assoc db ::graph-entry mode)
               opened (assoc-in workspace-model/workspace-path opened)
               opened (assoc :active-thread-id (workspace-model/active-thread-id opened)))
         :fx (cond-> [[:dispatch [sync-id]]]
               (not opened) (conj [:dispatch [graph/activate-id]]))}))))

(defn- desired-sessions
  [db]
  (let [page-id (:page-id (route/route db))
        desktop (desktop-workspace db)
        settings? (route/settings-page? page-id)
        key-for (if (windowed-chat? db) chat-surface/chat-key chat-surface/session-key)
        directory (if (chat-surface/capability? db :spaces)
                    #{{:owner ::spaces :key spaces/directory-key}} #{})]
    (cond
      (= route/admin-threads-page-id page-id)
      (if-let [session (inspected-session db)] #{session} #{})

      (or (#{:pages/admin :pages/admin-thread-index} page-id)
          (and (not desktop) (or settings? (= route/knowledge-graph-page-id page-id)))) #{}

      ;; The rail owns the directory and item count even when settings covers the workspace.
      :else
      (let [pages (cond settings? #{}
                        desktop (workspace-model/visible-items desktop)
                        :else (when-let [page (items/route-page db)] #{page}))
            tickets (when (chat-surface/capability? db :items)
                      (items/leases db (cond-> pages (not (chat-surface/capability? db :triggers)) (disj :triggers))))
            queries (when-not settings?
                      (if desktop (workspace-model/visible-queries desktop)
                          (when-let [query (space-source/route-query db)] [query])))
            details (when (seq directory)
                      (keep (fn [query]
                              (when-let [key (:key (space-source/selection db query))]
                                {:owner [::space-detail key] :key key})) queries))]
        (into (into directory (concat tickets details)) (map (fn [id] {:owner [chat-owner id] :key (key-for id)}))
              (when-not settings? (chat-thread-ids db)))))))

(defn- release-session [{:keys [owner]}]
  [:dispatch [flow/release-owner-id owner]])

(defn- acquire-session [db {:keys [key owner]}]
  (let [{:keys [thread-id row-id]} (get-in db anchor-path)]
    (acquire db key owner
             (case (second key)
               :spaces/directory {:on-value sync-id}
               :items/detail {:on-value ::items/title}
               :agent/chat {:mode :batched
                            :window (chat-surface/chat-window (when (= thread-id (second owner)) row-id))}
               nil))))

(rf/reg-event
 retry-spaces-id
 (fn [{:keys [db]} _]
   (when-let [held (some #(when (= ::spaces (:owner %)) %) (get-in db [:ui ::held-sessions]))]
     {:fx [(release-session held) (acquire-session db held)]})))

(rf/reg-event
 refresh-session-id
 {:doc "Session metadata is sampled on subscribe. Renew only the affected visible Thread."}
 (fn [{:keys [db]} [_ id]]
   (when-let [held (some #(when (= [chat-owner id] (:owner %)) %)
                         (get-in db [:ui ::held-sessions]))]
     {:fx [(release-session held) (acquire-session db held)]})))

(rf/reg-event
 sync-id
 {:doc "Hold exactly the current route's live Sessions. Focus and layout changes preserve leases for Threads that remain visible."}
 (fn [{:keys [db]} _]
   (when (flow-configured? db)
     (or (enter-graph db) (enter-item db) (enter-space db)
         (let [desired (desired-sessions db)
               held (get-in db [:ui ::held-sessions] #{})]
           (when (not= desired held)
             {:db (assoc-in db [:ui ::held-sessions] desired)
              :fx (into (mapv release-session (set/difference held desired))
                        (map #(acquire-session db %)) (set/difference desired held))}))))))

(rf/reg-event
 select-id
 {:doc "Product lifecycle: select a Thread, enter the mobile thread view, and persist the choice together with the read position it moves. The fold after the change is the one that marks the Thread being opened as read; the Thread being left is already current, because index changes are folded as they arrive."}
 (fn [{:keys [db]} [_ id options]]
   (let [state (when-let [workspace (desktop-workspace db)]
                 (if-let [query (:private-query options)]
                   (workspace-model/open-private workspace query id)
                   (workspace-model/open-thread workspace id options)))
         selected (if state (workspace-model/active-thread-id state) id)
         {:keys [thread-id row-id]} (get-in db anchor-path)
         ;; A reference to another visible panel won't trigger a fresh acquire.
         ;; References within the active Thread already move its window directly.
         held-target (when (and row-id (= thread-id selected) (not= selected (:active-thread-id db))
                                (windowed-chat? db) (contains? (:resources db) (chat-surface/chat-key selected)))
                       (chat-surface/chat-key selected))]
     {:db (cond-> (assoc db :active-thread-id selected)
            state (assoc-in workspace-model/workspace-path state)
            (and (not state) id) (mobile/open-thread-view id))
      :fx (cond-> [[persist-selection-fx-id {:user-id (get-in db [:server-session :user-id]) :session-id selected}]
                   [:dispatch [thread-attention-event/sync-id]]
                   [:dispatch [sync-id]]]
            (and (or (items/route-page db) (space-source/route-query db)
                     (and state (route/settings-page? (:page-id (route/route db))))
                     (= route/knowledge-graph-page-id (:page-id (route/route db))))
                 (not (:private-query options)))
            (conj [:dispatch [:com.zihao.my-agent-web.rf2.route-event/navigate "/" selected]])
            held-target (conj [:dispatch [chat-surface/session-window-id held-target (chat-surface/chat-window row-id)]]))})))

(defn- host-config [cofx runtime]
  {:kind :missionary
   :flow-url (::flow-url cofx)
   :chat-window? (= 2 (:chat-window runtime))
   :runtimes (vec (or (seq (:runtimes runtime)) ["builtin"]))
   :select-session-event select-id
   :capabilities (cond-> #{:submit :steer :cancel :rename-thread :attachments
                   :archive-thread :generate-thread-title :thread-tags
                   :account-preferences
                   :model-providers :knowledge-extraction-settings
                   :knowledge-graph :knowledge-thread-extraction
                   ;; The Thread freezes its skill catalog into the session
                   ;; config, so the composer can suggest `$skill` without a
                   ;; request of its own.
                   :completions}
                   (true? (:global-search runtime)) (conj :global-search)
                   (true? (:search-only runtime)) (conj :search-only)
                   (true? (:agent-directory runtime)) (conj :agent-directory)
                   (true? (:items runtime)) (conj :items)
                   (true? (:triggers runtime)) (conj :triggers)
                   (true? (:spaces runtime)) (conj :spaces)
                   (true? (:runner-plugins runtime)) (conj :runner-plugins))
   :image-upload {:url "/api/uploads/image" :encoding :base64-json}})

(rf/reg-event
 start-id
 {:doc "Product lifecycle: apply the authenticated identity, configure the chat host, and acquire the shell resources."
  :rf.cofx/requires [flow-url-cofx-id]}
 (fn [{:keys [db] :as cofx} [_ identity selected turn-event runtime activate-current-event]]
   (let [db (-> db
                (assoc :active-thread-id selected)
                (server-session/change-session (assoc identity :status :authenticated))
                (dissoc ::spaces/entered ::items/entered ::graph-entry)
                (assoc-in items/root nil)
                (assoc-in spaces/root nil)
                (assoc :split-server? true)
                (assoc-in [:ui :loading?] false)
                (assoc-in [:rf2/host] (host-config cofx runtime))
                workspace-model/initialize)]
     (if (:search-only runtime)
       {:db (assoc-in (assoc db :active-thread-id nil) workspace-model/workspace-path workspace-model/initial)}
       {:db db
      :fx (cond-> [[:dispatch [settings-event/load-id]]
           [thread-list-event/load-models-fx-id nil]
           [:dispatch [settings-event/load-knowledge-id]]
           ;; The tag vocabulary is an account read model: one fetch per shell
           ;; start, then the tag commands keep it in sync locally.
           [:dispatch [thread-list-event/load-tags-id]]
           ;; The Thread read position is browser-owned: restore this account's
           ;; copy before the index arrives so settled activity stays unread
           ;; across a reload. Every index arrival then re-folds it, so a Thread
           ;; is stamped the moment it appears rather than at the reader's next
           ;; click.
           [:dispatch [thread-attention-event/load-id]]
           (acquire db chat-surface/session-index-key shell-owner
                    {:on-value thread-attention-event/sync-id})
           (acquire db chat-surface/runner-catalogue-key shell-owner
                    {:on-value ::runner-catalogue-changed})
           (acquire db chat-surface/turn-events-key shell-owner
                    {:mode :events
                     :on-value turn-event})
           [:dispatch [sync-id]]]
            web-update/version (conj (acquire db [:rf.scope/global :desktop/web-version {}] shell-owner
                                              {:mode :events :on-value web-update/available-id}))
            activate-current-event (conj [:dispatch [activate-current-event]]))}))))

(rf/reg-event
 stop-id
 {:doc "Product lifecycle: release every owned resource and clear connection-scoped state."}
 (fn [{:keys [db]} _]
   {:db (-> db (update :ui dissoc ::held-sessions :pending-thread-anchor :knowledge-graph :graph-activity :graph-sync)
               (assoc-in items/root nil)
               (assoc-in spaces/root nil)
               (update-in (pop workspace-model/workspace-path) dissoc (peek workspace-model/workspace-path))
               (update :rf2/host dissoc :flow-url :runtimes)
               (update-in (pop agents/root-path) dissoc (peek agents/root-path))
               (update-in (pop plugins/path) dissoc (peek plugins/path))
               (update-in [:rf2/host :capabilities] disj :agent-directory :runner-plugins :spaces :items :triggers :global-search :search-only)
               (assoc :active-thread-id nil :models nil :plan-accounts nil)
               ;; Drafts, panel interactions and read markers belong to this account.
               (update :ui dissoc :composer :conversation :thread-title :learning-machine :providers
                       :thread-attention :page-hidden?))
    :fx (conj (mapv release-session (get-in db [:ui ::held-sessions]))
              [:dispatch [flow/release-owner-id shell-owner]])}))

(defn start!
  "Starts the transport runtime against the caller's frame handle: the POST and
   its reply handlers run outside any scope, so they dispatch through it.

   The shell always observes the authenticated user's online Turn event stream."
  [frame-api turn-event activate-current-event]
  (let [{:keys [dispatch]} frame-api
        stopped? (atom false)]
    (-> (chat-surface/get-json! "/api/auth/me")
        (.then (fn [identity]
                 (when-not @stopped?
                   (-> (chat-surface/get-json! "/api/runtime")
                       ;; Older servers need not advertise the directory.
                       (.catch (constantly nil))
                       (.then (fn [runtime]
                                (when-not @stopped?
                                  (dispatch [start-id identity
                                             (try (.getItem js/localStorage (selection-key (:user-id identity)))
                                                  (catch :default _ nil))
                                             turn-event runtime activate-current-event]))))))))
        (.catch (fn [error]
                  (when-not @stopped?
                    (dispatch [server-session/session-changed-id
                               {:status (if (= 401 (:http-status (chat-surface/error->data error))) :signed-out :error)}])))))
    {:frame-api frame-api :stopped? stopped? :stop-updates (web-update/listen! dispatch)}))

(defn stop! [{:keys [frame-api stopped? stop-updates]}]
  (when stop-updates (stop-updates))
  (when stopped? (reset! stopped? true))
  (when-let [dispatch (:dispatch frame-api)]
    (dispatch [stop-id])))
