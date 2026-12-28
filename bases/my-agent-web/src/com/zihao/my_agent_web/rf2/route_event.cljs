(ns com.zihao.my-agent-web.rf2.route-event
  (:require
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.ui.admin.event :as admin-event]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.event :as admin-thread-index-event]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.event :as admin-threads-event]
   [com.zihao.my-agent-web.rf2.ui.agent-config.event :as agent-config-event]
   [com.zihao.my-agent-web.rf2.ui.agents.event :as agents-event]
   [com.zihao.my-agent-web.rf2.ui.agents.model :as agents]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.event :as chatgpt-account-event]
   [com.zihao.my-agent-web.rf2.ui.items.model :as items]
   [com.zihao.my-agent-web.rf2.ui.plugins.event :as plugins-event]
   [com.zihao.my-agent-web.rf2.ui.plugins.model :as plugins]
   [com.zihao.my-agent-web.rf2.ui.providers.event :as providers-event]
   [com.zihao.my-agent-web.rf2.ui.spaces.live :as spaces]
   [com.zihao.my-agent-web.rf2.ui.settings.event :as settings-event]))

(def initialize-id ::initialize)
(def activate-current-id ::activate-current)
(def navigate-id ::navigate)
(def location-changed-id ::location-changed)
(def route-id ::route)
(def page-id ::page)
(def push-state-fx-id ::push-state)

(defonce runtime* (atom nil))

(defn- activation-effects
  [db previous next-route]
  (let [previous-section (:settings-section-id previous)
        next-section (:settings-section-id next-route)
        previous-page (:page-id previous)
        next-page (:page-id next-route)]
    (cond-> []
      (and (= route/admin-threads-page-id next-page)
           (or (not= (:params previous) (:params next-route))
               (not= (:query previous) (:query next-route))))
      (conj [:dispatch [admin-threads-event/activate-id
                        (get-in next-route [:params :user-id])
                        (get-in next-route [:params :thread-id])
                        (route/admin-thread-index-return-path
                         (get-in next-route [:query :return-to]))]])

      ;; Leaving the console drops the inspected session resource: an
      ;; administrator's browser does not keep another account's history open.
      (and (= route/admin-threads-page-id previous-page)
           (not= route/admin-threads-page-id next-page))
      (conj [:dispatch [admin-threads-event/deactivate-id]])

      (and (= route/admin-thread-index-page-id next-page)
           (or (not= previous-page next-page)
               (not= (:query previous) (:query next-route))))
      (conj [:dispatch [admin-thread-index-event/activate-id (:query next-route)]])

      (and (= route/admin-page-id next-page)
           (not= previous-page next-page))
      (conj [:dispatch [admin-event/activate-id]])

      (and (= route/providers-settings-section-id next-section)
           (not= previous-section next-section))
      (into (cond-> [[:dispatch [providers-event/activate-id]]]
              (not= :missionary (chat-surface/host-kind db))
              (conj [:dispatch [chatgpt-account-event/activate-id]])))

      (and (= route/agent-settings-section-id next-section)
           (chat-surface/capability? db :agent-skills-config)
           (not= previous-section next-section))
      (conj [:dispatch [agent-config-event/activate-id]])

      (and (= route/agent-settings-section-id previous-section)
           (not= previous-section next-section))
      (conj [:dispatch [agent-config-event/release-id]])

      (route/agents-entry? (agents/available? db) :location-changed previous next-route)
      (conj [:dispatch [agents-event/load-id]])

      (route/plugins-entry? (plugins/available? db) :location-changed previous next-route)
      (conj [:dispatch [plugins-event/load-id]])

      (and (= route/knowledge-settings-section-id next-section)
           (not= previous-section next-section))
      (conj [:dispatch [settings-event/load-knowledge-id]]))))

(defn location-plan
  [db pathname]
  (let [previous (get-in db route/route-path)
        next-route (route/route-state pathname)
        leaving-knowledge? (and (= route/knowledge-settings-section-id (:settings-section-id previous))
                                (not= route/knowledge-settings-section-id (:settings-section-id next-route)))]
    {:db (cond-> (-> db (assoc-in route/route-path next-route)
                     (dissoc ::spaces/entered ::items/entered ::connection/graph-entry))
           leaving-knowledge? (update-in (pop settings-event/knowledge-path)
                                         dissoc (peek settings-event/knowledge-path)))
     :fx (into [[:dispatch [connection/sync-id]]]
               (activation-effects db previous next-route))}))

(rf/reg-fx
 push-state-fx-id
 (fn [_ctx {:keys [pathname leaving entering]}]
   ;; Ordinary Threads share `/`. Remember which one each history entry showed.
   (when leaving (.replaceState js/history (clj->js leaving) ""))
   (.pushState js/history (clj->js entering) "" pathname)))

(rf/reg-event
 initialize-id
 (fn [{:keys [db]} [_ pathname]]
   (location-plan db pathname)))

(rf/reg-event
 activate-current-id
 (fn [{:keys [db]} _]
   (let [current (route/route db)]
     {:fx (cond-> []
            (route/agents-entry? (agents/available? db) :reactivate current current)
            (conj [:dispatch [agents-event/load-id]])
            (route/plugins-entry? (plugins/available? db) :reactivate current current)
            (conj [:dispatch [plugins-event/load-id]]))})))

(rf/reg-event
 location-changed-id
 (fn [{:keys [db]} [_ pathname {:keys [user-id thread-id]}]]
   (let [plan (location-plan db pathname)]
     (cond-> plan
       (and user-id (= user-id (get-in db [:server-session :user-id]))
            (= route/chat-page-id (:page-id (route/route (:db plan))))
            thread-id)
       (update :fx #(into [[:dispatch [connection/select-id thread-id]]] %))))))

(rf/reg-event
 navigate-id
 (fn [{:keys [db]} [_ pathname thread-id]]
   (let [plan (location-plan db pathname)
         entry (fn [state id]
                 (when (and id (= route/chat-page-id (:page-id (route/route state))))
                   {:user-id (get-in db [:server-session :user-id]) :thread-id id}))
         change {:pathname pathname :leaving (entry db (:active-thread-id db))
                 :entering (entry (:db plan) (or thread-id (:active-thread-id db)))}]
     (update plan :fx #(into [[push-state-fx-id change]] %)))))

(rf/reg-sub
 route-id
 (fn [db _query]
   (route/route db)))

(rf/reg-sub
 page-id
 :<- [route-id]
 (fn [route _query] (:page-id route)))

(defn- dispatch!
  "Dispatches through the frame handle installed by `start!`, so route
   callbacks that fire outside a render/event scope still target the app frame."
  [event]
  (if-let [dispatch (get-in @runtime* [:frame-api :dispatch])]
    (dispatch event)
    (rf/dispatch event)))

(declare stop!)

(defn- handle-link! [dom-event on-open]
  (when (and (not (.-defaultPrevented dom-event))
             (= 0 (.-button dom-event))
             (not (.-metaKey dom-event))
             (not (.-ctrlKey dom-event))
             (not (.-shiftKey dom-event))
             (not (.-altKey dom-event)))
    (.preventDefault dom-event)
    (on-open)))

(defn navigate! [dom-event pathname]
  (handle-link! dom-event #(dispatch! [navigate-id pathname])))

(defn link-attrs
  ([pathname] (link-attrs pathname nil))
  ([pathname on-open]
   {:href pathname
    :on-click (if on-open #(handle-link! % on-open) #(navigate! % pathname))}))

(defn start!
  "Installs the history listener for `frame-api` — the frame handle the caller
   captured while a scope was live. Its `:dispatch` survives the callback."
  [frame-api]
  (stop!)
  (let [dispatch (:dispatch frame-api)
        listener (fn [event]
                   (dispatch [location-changed-id
                              (str (.-pathname js/window.location)
                                   (.-search js/window.location))
                              (js->clj (.-state event) :keywordize-keys true)]))]
    (.addEventListener js/window "popstate" listener)
    (reset! runtime* {:frame-api frame-api :listener listener})))

(defn stop!
  []
  (when-let [listener (:listener @runtime*)]
    (.removeEventListener js/window "popstate" listener))
  (reset! runtime* nil))
