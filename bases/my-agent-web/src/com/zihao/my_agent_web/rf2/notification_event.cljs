(ns com.zihao.my-agent-web.rf2.notification-event
  "System notification wiring for `agent/turn-ended`.

   Native desktop hosts own permission, foreground detection and delivery.
   Standalone browsers retain the Web Notification fallback: the page must be
   open, permission is armed on the first user gesture, and delivery happens
   only while the page is hidden."
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.notification-model :as model]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native-host]))

(def turn-ended-id ::turn-ended)
(def turn-ended-event-id ::turn-ended-event)
(def notify-fx-id ::notify)
(def notify-native-fx-id ::notify-native)
(def request-permission-fx-id ::request-permission)

(defn- notifications-supported?
  []
  (exists? js/Notification))

(defn- current-permission
  []
  (when (and (notifications-supported?) (not (native-host/available?)))
    (.-permission js/Notification)))

(rf/reg-fx
 notify-fx-id
 (fn [_ {:keys [thread-id title body]}]
   (when (notifications-supported?)
     (let [notification (js/Notification. title
                                          #js {:body (or body "")
                                               :tag (or thread-id "my-agent")})]
       (set! (.-onclick notification)
             (fn []
               (.focus js/window)
               (when thread-id
                 (rf/dispatch [chat-surface/thread-select-id thread-id])
                 (rf/dispatch [route-event/navigate-id "/"]))))))))

(rf/reg-fx
 notify-native-fx-id
 (fn [_ notification]
   (-> (native-host/command! :show-notification notification)
       (.catch (fn [_]
                 (native-host/report! "native-notification-failed"))))))

(rf/reg-fx
 request-permission-fx-id
 (fn [_ _]
   (when (= "default" (current-permission))
     (-> (.requestPermission js/Notification)
         (.catch (fn [_] nil))))))

(rf/reg-event
 turn-ended-id
 (fn [{:keys [db]} [_ payload]]
   (let [outcome (model/normalize-outcome (:outcome payload))
         native? (native-host/available?)
         native-settings (get-in db [:rf2/native-host :settings])
         decision (model/notification-decision
                   {:permission (current-permission)
                    :hidden? (boolean (.-hidden js/document))
                    :outcome outcome
                    :native? native?
                    :native-enabled? (:notifications-enabled? native-settings)
                    :native-permission (:notification-permission native-settings)})]
     (case decision
       :notify-native
       {:db db
        :fx [[notify-native-fx-id
              (model/notification-content db (assoc payload :outcome outcome))]]}

       :notify
       {:db db
        :fx [[notify-fx-id (model/notification-content db (assoc payload :outcome outcome))]]}

       :request-permission
       {:db db
        :fx [[request-permission-fx-id nil]]}

       {:db db}))))

(rf/reg-event
 turn-ended-event-id
 {:doc "Receives one online best-effort Turn event from the server and re-dispatches it through the notification policy."}
 (fn [_ [_ event]]
   {:fx [[:dispatch [turn-ended-id (model/turn-ended-payload event)]]]}))

(defn install-permission-asking!
  "Arm notification permission on the first user gesture. One-time listeners
   remove themselves after firing (and after permission is settled)."
  []
  (when (and (notifications-supported?) (not (native-host/available?)))
    (letfn [(ask [_]
              (when (= "default" (current-permission))
                (-> (.requestPermission js/Notification)
                    (.catch (fn [_] nil))))
              (.removeEventListener js/document "pointerdown" ask)
              (.removeEventListener js/document "keydown" ask))]
      (.addEventListener js/document "pointerdown" ask)
      (.addEventListener js/document "keydown" ask))))
