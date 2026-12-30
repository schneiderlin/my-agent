(ns com.zihao.agent-flow.interface
  "Agent snapshot, delta and window delivery."
  (:require [com.zihao.agent-flow.snapshot-delta :as snapshot-delta]
            [com.zihao.agent-flow.window-delivery :as delivery]))

(def window-frames delivery/frames)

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
