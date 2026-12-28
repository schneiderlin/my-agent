(ns com.zihao.agent-rf2-chat-surface.ui.agent-drawer.event
  (:require
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.ui.agent-drawer.model :as model]))

(def open-id ::open)
(def close-id ::close)
(def toggle-id ::toggle)

(defn- update-drawer
  [db event f]
  (let [[context] (scope/event-context event)]
    (scope/update-state db context f)))

(rf/reg-event
 open-id
 (fn [{:keys [db]} event]
   {:db (update-drawer db event model/open)}))

(rf/reg-event
 close-id
 (fn [{:keys [db]} event]
   {:db (update-drawer db event model/close)}))

(rf/reg-event
 toggle-id
 (fn [{:keys [db]} event]
   {:db (update-drawer db event model/toggle)}))

(defonce ^:private shortcut-dispatch* (atom nil))
(defonce ^:private shortcut-installed? (atom false))

(defn install-shortcut!
  [{:keys [frame-api root-path]}]
  (let [dispatch (:dispatch frame-api)
        context (scope/context root-path)]
    (when-not dispatch
      (throw (js/Error. "Agent drawer shortcut requires a captured frame API.")))
    (reset! shortcut-dispatch*
            #(dispatch (scope/event toggle-id context)))
    (when (compare-and-set! shortcut-installed? false true)
      (.addEventListener
       js/window
       "keydown"
       (fn [event]
         (when (and (not (.-repeat event))
                    (= "j" (.toLowerCase (or (.-key event) "")))
                    (or (.-metaKey event) (.-ctrlKey event)))
           (.preventDefault event)
           (when-let [dispatch-drawer @shortcut-dispatch*]
             (dispatch-drawer))))))))
