(ns com.zihao.agent-net.interface
  "Transport plumbing that stays below every protocol above it.

   A channel is a value/text duplex pair and nothing else; conditions wrap a
   channel (or an HTTP handler) with one link's latency without either side
   learning that the link is simulated."
  (:require [com.zihao.agent-net.channel :as channel]
            [com.zihao.agent-net.channel.jvm :as channel-jvm]
            [com.zihao.agent-net.channel.ring :as channel-ring]
            [com.zihao.agent-net.conditions :as network]
            [com.zihao.agent-net.http :as http]))

;; Text and value channels.
(defn text
  "Builds one duplex text channel from a platform send function and a teardown.

  Parameters:
  - `send!` — function of `(text ok fail)`; `ok` is called when the local
    asynchronous write completed, `fail` with the write error.
  - `close!` — zero-argument function tearing this side of the link down.

  Returns: channel map `{:send! send! :close! close!}`; protocols above a
  channel own their codec, inbound wiring and state machine."
  [send! close!]
  (channel/text send! close!))

(defn encode
  "Turns a text channel into a value channel by applying a codec on the way out.

  Parameters:
  - `channel` — text channel map (`:send!`, `:close!`).
  - `encode` — one-argument function turning an outbound value into the text
    written to the link.

  Returns: channel map with the same `:close!` and a `:send!` that encodes each
  value before writing it. Inbound decoding is not installed here; each peer
  parses its own shape."
  [channel encode]
  (channel/encode channel encode))

;; Platform adapters.
(defn wrap-websocket-keepalive
  "Wrap the host's sync or async Ring handler once, before starting Jetty.
   Ping every 20s, below Jetty's 30s idle timeout, without sending application data."
  [handler]
  (channel-ring/wrap-keepalive handler))

(defn ring-channel
  "Adapts a Ring WebSocket socket to a text channel (Server side only).

  Parameters:
  - `socket` — `ring.websocket` socket; Ring already reports local write
    completion through the channel's callback shape, so the outbound path needs
    no adaptation.
  - `close!` — zero-argument teardown the host supplies; the socket may only
    close after the host released its own registration and worker.

  Returns: channel map `{:send! ... :close! close!}`."
  [socket close!]
  (channel-ring/channel socket close!))

(defn jvm-channel
  "Adapts a `java.net.http.WebSocket` to a text channel (Runner client side).

  Parameters:
  - `socket` — atom holding the `java.net.http.WebSocket`, or nil before the
    listener supplies it on open. Sending before open fails immediately instead
    of blocking; closing aborts the socket, the only teardown a bare client
    socket has.

  Returns: channel map whose `:send!` fails with `ex-info`
  (`:code :socket_not_open`) until a socket is installed."
  [socket]
  (channel-jvm/channel socket))

(defn future-task
  "Adapts one `CompletableFuture` to the cold `[ok fail]` task contract.

  Parameters:
  - `future` — the `CompletableFuture` to observe.

  Returns: cold task, a function of `(ok fail)` that registers the callbacks and
  returns a zero-argument cancellation that cancels `future`."
  [future]
  (channel-jvm/future-task future))

;; One link's conditions.
(defn conditions
  "Builds one link's latency conditions, with a separate FIFO per direction.

  Outbound and inbound releases are independent and monotonically ordered, so a
  delayed write never overtakes an earlier one and inbound frames are never
  reordered; jitter changes lateness, never order. A profile without a positive
  `:latency-ms` yields identity wrappers, so production stays direct.

  Parameters:
  - `profile` — one link's profile map:
    - `:latency-ms` — optional one-way latency in milliseconds; zero or absent
      means direct.
    - `:jitter-ms` — optional extra random lateness in milliseconds.
    - other keys — carried through as `:profile` for logging.
  - `options` — optional injection map:
    - `:schedule!` — function of `(delay-ms thunk)`; defaults to a daemon
      scheduled pool shared by every link in the process.
    - `:now-fn` — zero-argument clock in epoch milliseconds; defaults to
      `System/currentTimeMillis`.
    - `:random` — zero-argument function returning a double in `[0,1)` for
      jitter; defaults to `rand`.

  Returns: conditions map:
  - `:profile` — the source profile, for logging.
  - `:active?` — true when the profile has a positive latency.
  - `:wrap-send` — function turning a channel `:send!` into a delayed `:send!`;
    the write itself is delayed, not just its completion, so a caller's gate
    stays closed for the whole delay.
  - `:deliver!` — function turning a thunk into a delayed thunk for the inbound
    handoff."
  ([profile] (network/conditions profile))
  ([profile options] (network/conditions profile options)))

(defn active?
  "Tests whether a conditions map actually delays traffic.

  Parameters:
  - `conditions` — conditions map produced by `conditions`.

  Returns: true only for `:active? true`, so an absent or nil entry reads as
  inactive."
  [conditions]
  (network/active? conditions))

(defn describe
  "Renders one startup log line for a link profile.

  Parameters:
  - `profile` — profile map; only `:latency-ms` and `:jitter-ms` are read.

  Returns: `\"direct\"` when latency is absent or zero, otherwise
  `\"<latency>ms\"` or `\"<latency>ms +-<jitter>ms\"`."
  [profile]
  (network/describe profile))

;; Inbound conditions for the HTTP command surface.
(defn wrap
  "Delays the inbound handoff of product HTTP commands on one link.

  Only the product command surface (`/api/`, `/agents/`) is delayed; static
  assets, `/health` and WebSocket upgrades are untouched. Latency is one-way per
  request, so it is doubled to model the whole round trip, and conditions are
  built per request so two requests cannot reorder through one shared queue.

  Parameters:
  - `handler` — Ring handler `(request respond raise)`.
  - `profile` — one link's profile map; only `:latency-ms` and `:jitter-ms` are
    read, and a non-positive `:latency-ms` returns `handler` unchanged.

  Returns: Ring handler that either calls `handler` directly or after the
  configured delay."
  [handler profile]
  (http/wrap handler profile))
