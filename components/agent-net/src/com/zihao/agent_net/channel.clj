(ns com.zihao.agent-net.channel
  "A duplex text channel, and nothing else.

   A channel is

     {:send!  (fn [text ok fail])   ; ok: the local asynchronous write completed
      :close! (fn [])}              ; tear this side down

   Protocols above a channel own their codec, their inbound wiring and their
   state machine. `com.zihao.agent-net.conditions` wraps a channel without changing this shape,
   so latency or loss stays invisible to those protocols, and only the platform
   adapter differs per runtime.")

(defn text
  "One text channel from a platform send function and a teardown."
  [send! close!]
  {:send! send! :close! close!})

(defn encode
  "Value channel: apply the protocol's own codec on the way out. Inbound
   decoding stays with the protocol, because each peer parses its own shape."
  [channel encode]
  (assoc channel :send! (fn [value ok fail] ((:send! channel) (encode value) ok fail))))
