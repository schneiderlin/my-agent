(ns com.zihao.agent-flow.interface
  "Multiplexed EDN flows over one duplex text channel.

   `serve!` is the Server half: it turns a text channel into many independent
   flows. `flow` tags a shared aggregating signal at transfer time so a reader
   sees `:snapshot` once and `:delta` afterwards, without prefetching."
  (:require [com.zihao.agent-flow.flow-transport :as flow-transport]
            [com.zihao.agent-flow.snapshot-delta :as snapshot-delta]
            [com.zihao.agent-flow.window-delivery :as delivery]))

(def window-frames delivery/frames)

(defn serve!
  "Starts the Server half of one multiplexed flow socket and owns every slot on it.

  One serial task drives the channel: it applies inbound subscribe/unsubscribe
  operations, samples each ready slot once per outbound packet, and sends a
  packet only when it carries values, ends, errors, or a non-zero ACK count.
  Transfer is gated by local write completion, never by a peer ACK, so there is
  no replay and no remote read credit. Cancelling the returned `:cancel!` stops
  every slot source and closes the channel.

  Parameters:
  - `flow-for` — function of one slot `key` returning a source, or
    `{:flow source :input! accept}` for a slot accepting `:input` operations; the source is
    itself a function of `(notify terminate)` that starts the flow and returns a
    cancellable/`IDeref` handle whose deref transfers the next value.
  - `text-channel` — duplex `com.zihao.agent-net.channel` link:
    - `:send!` — function of `(text success failure)` reporting local write
      completion; the failure callback receives the write error.
    - `:close!` — zero-argument function tearing the socket down.

  Returns: map with `:receive!` (function of one decoded inbound packet
  `{:acks n :ops [{:op :subscribe|:unsubscribe|:input :slot s :key k :input v}]}`, where `:acks`
  counts non-pure-ACK packets) and `:cancel!` (zero-argument cancellation).

  Throws `ex-info` (`\"Unknown transport operation\"`) on an unknown `:op`, and
  `ex-info` (`\"Unexpected ACK\"`) when an inbound packet acknowledges more
  packets than are unacknowledged."
  [flow-for text-channel]
  (flow-transport/serve! flow-for text-channel))

(defn flow
  "Tags every transfer of a shared aggregating signal as a snapshot or a delta.

  Parameters:
  - `signal` — shared aggregating signal: a function of `(notify terminate)` that
    starts the underlying flow and returns a handle whose deref transfers the
    current value. The signal is shared, so it is not drained by this wrapper.

  Returns: a flow of the same shape, a function of `(notify terminate)`, whose
  transferred values carry `:kind` — `:snapshot` on the first transfer of the
  returned flow and `:delta` on every later one. Printing the handle never
  transfers a value."
  [signal]
  (snapshot-delta/flow signal))
