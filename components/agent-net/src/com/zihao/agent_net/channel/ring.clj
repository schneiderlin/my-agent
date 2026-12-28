(ns com.zihao.agent-net.channel.ring
  "Ring WebSocket socket -> text channel. Server-side only, so nothing the
   Runner ships is pulled into Ring."
  (:require [ring.websocket :as ws]
            [ring.websocket.keepalive :as keepalive])
  (:import [java.util.concurrent ScheduledThreadPoolExecutor ThreadFactory]))

;; Ring's default scheduler keeps the JVM alive after the server stops.
(defonce ^:private pings
  (doto (ScheduledThreadPoolExecutor.
          1 (reify ThreadFactory
              (newThread [_ runnable]
                (doto (Thread. ^Runnable runnable "net-ws-ping") (.setDaemon true)))))
    (.setRemoveOnCancelPolicy true)))

(defn wrap-keepalive [handler]
  (keepalive/wrap-websocket-keepalive handler {:executor pings :period 20000}))

(defn channel
  "Ring reports local write completion through the same callback shape a channel
   promises, so no adaptation is needed on the outbound path. `close!` stays the
   host's teardown: the socket may only close after the host released its own
   registration and worker."
  [socket close!]
  {:send! (fn [text ok fail] (ws/send socket text ok fail))
   :close! close!})
