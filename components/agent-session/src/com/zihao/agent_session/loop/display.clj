(ns com.zihao.agent-session.loop.display
  "The observer-facing side of one session runtime: durable prefix + live view.

   A reader needs the complete session state, which is the display prefix loaded
   from durable history overlaid by every delta the runtime has published since.
   This namespace owns that join and the flow that carries it, so the execution
   never knows who is watching; `com.zihao.agent-session-state.state` owns how a
   reader folds what it receives.

   Lifetimes. The display opens lazily: deltas published before it opens are not
   lost, because the runtime's live view already carries them and the first
   snapshot is built from that view. It also stays readable after the runtime
   ends, so a late subscriber still sees the final state before its flow
   terminates."
  (:require [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-flow.interface :as snapshot]
            [missionary.core :as m]))

(defn- merge-full
  "Overlay the live view onto the display prefix loaded from durable history.

   For a fresh runtime the prefix is empty and this is just the view. After a
   reload-with-compaction the prefix is the compacted display and the view is
   only the suffix, so a reader of the full session state needs both.

   Rounds keep their identity on both sides, and the newer (view) value wins per
   turn and round. `state/combine-session` is the wrong tool here: its append
   semantics would double the text of rounds present in both."
  [prefix published]
  (assoc (merge prefix published) :turns
    (merge-with
      (fn [a b] (assoc (merge a b) :rounds (merge (:rounds a) (:rounds b))))
      (:turns prefix) (:turns published))))

(defn- publish!
  "Publish one delta to every subscriber, or close the display on 0-arity.

   A delta published before the display opens reaches nobody and is not lost:
   the live view carries it, so the first snapshot is complete either way."
  [opened ended?]
  (fn
    ([] (reset! ended? true) (when-let [store (:store @opened)] (store)))
    ([delta] (when-let [store (:store @opened)] (store delta)))))

(defn runtime
  "Open the display of one runtime and return the three capabilities the loop
   needs: `:signal` (one transfer per read, snapshot then sparse deltas),
   `:publish!` (delta -> nothing; 0-arity ends the display) and `:full-state`
   (the complete state, durable prefix included, for callers that read history
   rather than deltas).

   `view` is the runtime's live view atom, `gate` its single writer lock,
   `ended?` its end flag, `cut` the recovered compaction record and
   `load-display!` the durable prefix reader.

   Opening is lazy and double-checked under the gate, because a runtime that
   recovered from a cut pays for the prefix only when somebody actually reads
   the full state — `:round-ctx` on a headless recovered runtime does, an
   observer subscription does too. A runtime without a cut has no prefix to
   load: its recovered view is already the complete display, so it opens now."
  [{:keys [gate view ended? cut load-display!]}]
  (let [opened (atom nil)
        open! (fn []
                (or @opened
                    (locking gate
                      (or @opened
                          (let [prefix (when (and load-display! cut) (load-display!))
                                initial (merge-full prefix @view)
                                store (m/store state/combine-session initial)
                                signal (m/signal state/combine-session store)
                                ;; Drains the signal even with no subscriber, so
                                ;; a reader always sees an up-to-date snapshot.
                                keep-reading ((m/reduce (fn [_ _]) nil signal) (fn [_]) (fn [_]))
                                instance {:prefix prefix :store store
                                          :signal (snapshot/flow signal)
                                          :keep-reading keep-reading}]
                            (reset! opened instance)
                            ;; Opened after the end: close it, so the flow
                            ;; terminates for whoever subscribes now.
                            (when @ended? (store))
                            instance)))))]
    (when-not cut (open!))
    {:signal (fn [notify terminate] ((:signal (open!)) notify terminate))
     :publish! (publish! opened ended?)
     :full-state (fn [] (merge-full (:prefix (open!)) @view))}))
