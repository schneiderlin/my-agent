(ns com.zihao.my-agent-web.rf2.ui.native-host.runtime
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.native-host.bridge :as bridge]
   [com.zihao.my-agent-web.rf2.ui.native-host.diagnostics :as diagnostics]
   [com.zihao.my-agent-web.rf2.ui.native-host.event :as event]))

(defonce runtime* (atom nil))

(def available? bridge/available?)

(def report! diagnostics/report!)

(defn- error-name
  [error]
  (or (some-> error .-name)
      (some-> error .-constructor .-name)
      "Unknown"))

(defn- start-diagnostics!
  []
  (let [error-listener
        (fn [event]
          (report! "window-error"
                   {:error-name (error-name (.-error event))
                    :source (some-> (.-filename event)
                                    (.split "/")
                                    (.pop))
                    :line (.-lineno event)}))
        rejection-listener
        (fn [event]
          (report! "unhandled-rejection"
                   {:error-name (error-name (.-reason event))}))
        click-listener
        (fn [event]
          (when-let [action (some-> (.-target event)
                                    (.closest "[data-action]")
                                    .-dataset
                                    .-action)]
            (report! "ui-action" {:action action})))
        app-node (.getElementById js/document "app")
        observer (when app-node
                   (js/MutationObserver.
                    (fn [_]
                      (when (zero? (.-length (.-children app-node)))
                        (report! "app-root-empty")))))]
    (.addEventListener js/window "error" error-listener)
    (.addEventListener js/window "unhandledrejection" rejection-listener)
    (.addEventListener js/document "click" click-listener true)
    (when observer
      (.observe observer app-node #js {:childList true}))
    (report! "web-runtime-started")
    {:error-listener error-listener
     :rejection-listener rejection-listener
     :click-listener click-listener
     :observer observer}))

(defn- stop-diagnostics!
  [{:keys [error-listener rejection-listener click-listener observer]}]
  (.removeEventListener js/window "error" error-listener)
  (.removeEventListener js/window "unhandledrejection" rejection-listener)
  (.removeEventListener js/document "click" click-listener true)
  (when observer
    (.disconnect observer)))

(defn- dispatch!
  "Dispatches through the frame handle installed by `start!`. Native promise
   replies and callbacks run after the event scope that captured it has ended."
  [event]
  (when-let [dispatch (get-in @runtime* [:frame-api :dispatch])]
    (dispatch event)))

(defn- receive-state!
  "Applies a state pushed by the native host. The native bridge answers
   asynchronously, so it dispatches through the frame handle installed by
   `start!` instead of a bare `rf/dispatch`."
  [state]
  (dispatch! [event/state-received-id
              (js->clj state :keywordize-keys true)]))

(defn- receive-music-playback! [state]
  (dispatch! [event/music-playback-received-id (js->clj state :keywordize-keys true)]))

(def request! bridge/request!)

(defn command!
  ([action]
   (command! action nil))
  ([action payload]
   (.then (request! action payload)
          (fn [state]
            (receive-state! state)
            state))))

(defn start!
  "Wires the native host bridge for `frame-api` — the frame handle the caller
   captured while a scope was live."
  [frame-api]
  (when (available?)
    (reset! runtime* {:frame-api frame-api})
    (aset js/window "__applyNativeState" receive-state!)
    (aset js/window "__applyMusicPlayback" receive-music-playback!)
    (aset js/window "__handleNativeNotificationClick"
          (fn [thread-id]
            (.focus js/window)
            (when (string? thread-id)
              (dispatch! [chat-surface/thread-select-id thread-id])
              (dispatch! [route-event/navigate-id "/"]))))
    (-> (command! :native-state)
        (.then (fn [state]
                 (when (aget state "workspace-music?")
                   (request! :workspace-music {:op "status"}))))
        (.then (fn [playback]
                 (when playback
                   ((:dispatch frame-api)
                    [event/music-playback-received-id (js->clj playback :keywordize-keys true)]))))
        (.catch #(js/console.error "Native host initialization failed" %)))
    {:receive-state! receive-state!
     :diagnostics (start-diagnostics!)}))

(defn stop!
  [runtime]
  (when-let [diagnostics (:diagnostics runtime)]
    (stop-diagnostics! diagnostics))
  (when (and runtime
             (= (:receive-state! runtime)
                (aget js/window "__applyNativeState")))
    (js-delete js/window "__applyNativeState")
    (js-delete js/window "__applyMusicPlayback")
    (js-delete js/window "__handleNativeNotificationClick"))
  (reset! runtime* nil))
