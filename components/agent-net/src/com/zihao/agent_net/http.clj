(ns com.zihao.agent-net.http
  "Inbound conditions for HTTP on the browser <-> Server link.

   Only the product command surface is delayed. Static assets, /health and
   WebSocket upgrades are not part of a command round trip, and the flow upgrade
   carries its own per-direction conditions. A profile's latency is one way, so
   HTTP doubles it into a round trip: the request travels out and the response
   travels back over the same link."
  (:require [clojure.string :as str]
            [com.zihao.agent-net.conditions :as network]
            [ring.websocket :as ws]))

(def ^:private command-paths ["/api/" "/agents/"])

(defn- command-request? [uri]
  (some #(str/starts-with? (or uri "") %) command-paths))

(defn- round-trip [profile]
  (-> profile
      (update :latency-ms #(when % (* 2 %)))
      (update :jitter-ms #(when % (* 2 %)))))

(defn wrap
  "Delay the inbound handoff for product commands. Conditions are built per
   request, so two requests cannot reorder each other through one shared queue."
  [handler profile]
  (if (pos? (long (or (:latency-ms profile) 0)))
    (fn [request respond raise]
      (if (and (command-request? (:uri request)) (not (ws/upgrade-request? request)))
        ((:deliver! (network/conditions (round-trip profile))) #(handler request respond raise))
        (handler request respond raise)))
    handler))
