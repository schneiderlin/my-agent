(ns com.zihao.my-agent-web.rf2.runtime.shell
  "App-shell runtimes: the browser listeners and the transport connection.

   Frame-owned, per Spec 002: `install-id` sits in the root frame's
   `:initial-events` and `teardown-id` in its `:on-destroy`, so installation and
   removal run as ordinary events rather than from a React lifecycle hook.

   The install effect executes inside an event drain, so it captures a frame
   handle there (`rf/capture-frame`) and threads that handle into every listener
   and promise reply. `window` and native callbacks fire with no frame scope of
   their own, and a bare `rf/dispatch` from them raises
   `:rf.error/no-frame-context`.

   Nothing here dispatches back into the frame synchronously: `:initial-events`
   drain while the frame is still under construction, and a nested dispatch from
   a captured handle is rejected there."
  (:require
   [com.zihao.my-agent-web.rf2.notification-event :as notification-event]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.ui.mobile.event :as mobile-event]
   [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native-host]
   [com.zihao.my-agent-web.rf2.ui.thread-attention.runtime :as thread-attention-runtime]
   [re-frame.core :as rf]))

(def install-id ::install)
(def teardown-id ::teardown)

(def install-fx-id ::install-runtimes)
(def teardown-fx-id ::teardown-runtimes)

(def ^:private mobile-layout-max-width 960)

(defonce ^:private runtimes* (atom {}))

(defn layout-mode
  "Layout the viewport calls for right now."
  []
  (let [window-width (or (some-> js/window .-innerWidth)
                         (some-> js/document .-documentElement .-clientWidth)
                         1024)]
    (if (<= window-width mobile-layout-max-width)
      :mobile
      :desktop)))

(defn- viewport-listener
  [dispatch]
  (fn [_event]
    (dispatch [mobile-event/set-layout-mode-id (layout-mode)])))

(defn- stop-runtimes!
  [frame]
  (when-let [{:keys [resize attention native connection]} (get @runtimes* frame)]
    (when resize
      (.removeEventListener js/window "resize" resize))
    (thread-attention-runtime/stop! attention)
    (route-event/stop!)
    (native-host/stop! native)
    (when connection
      (connection/stop! connection)))
  (swap! runtimes* dissoc frame))

(defn- start-runtimes!
  [frame-api]
  (let [frame (:frame frame-api)
        dispatch (:dispatch frame-api)
        resize (viewport-listener dispatch)]
    (route-event/start! frame-api)
    (.addEventListener js/window "resize" resize)
    (swap! runtimes* assoc frame
           {:resize resize
            :attention (thread-attention-runtime/start! dispatch)
            :native (native-host/start! frame-api)
            :connection (connection/start! frame-api notification-event/turn-ended-event-id
                                           route-event/activate-current-id)})))

(rf/reg-fx
 install-fx-id
 {:doc "Internal: install the app-shell listeners and connection for this frame."}
 (fn [_ _]
   (let [frame-api (rf/capture-frame)]
     (stop-runtimes! (:frame frame-api))
     (start-runtimes! frame-api))))

(rf/reg-fx
 teardown-fx-id
 {:doc "Internal: remove every app-shell runtime this frame installed."}
 (fn [_ _]
   (stop-runtimes! (:frame (rf/capture-frame)))))

(rf/reg-event
 install-id
 {:doc "Boot: install the app-shell runtimes for the active frame."}
 (fn [_ _event]
   {:fx [[install-fx-id nil]]}))

(rf/reg-event
 teardown-id
 {:doc "Frame teardown: remove the app-shell runtimes."}
 (fn [_ _]
   {:fx [[teardown-fx-id nil]]}))
