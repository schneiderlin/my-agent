(ns com.zihao.agent-session.loop.cells
  "The handles one running session keeps about its Turns and Rounds.

   None of this is durable state. A cancelled Turn's durable record is the
   :turn/cancelled event, a dispatched tool's is its delivery row, and a paused
   Round's is the :round/failed row. These are the in-process ends of those
   facts: the rendezvous a cancelled Turn leaves through, the dataflow variable a paused
   Round parks on until somebody retries it, and the set of tools already handed
   to a Runner. A restart begins with every cell empty and rebuilds meaning from
   storage, which is why nothing here has to be committed.

   Every operation takes the runtime's gate, the same lock that serializes
   commits and admission. That is what stops a cancel from interleaving with the
   dispatch it is trying to withdraw, and a retiring Turn from running while one
   of its events is being published."
  (:require [missionary.core :as m]))

(defn registry
  "Create the cell registry of one runtime. `gate` serializes every read and
   write, exactly as it serializes the event write path."
  [gate]
  (let [withdrawn (atom #{})     ; Turns whose events must no longer pass
        leaves (atom {})         ; turn -> rendezvous the cancelled Turn exits through
        retries (atom {})        ; [turn round] -> rendezvous a paused Round parks on
        dispatched (atom #{})]   ; [turn round call-id] already handed to a Runner
    (letfn [(cell
              ;; create-or-get under the gate: two waiters must never end up on
              ;; two different rendezvous, because one of them would park forever.
              [cells k]
              (locking gate
                (or (get @cells k)
                    (let [cell (m/dfv)]
                      (swap! cells assoc k cell)
                      cell))))]
      {;; Withdrawal. From here the Turn publishes nothing but its terminal
       ;; :turn/cancelled event, and compaction refuses to commit for it.
       :withdrawn? (fn [turn]
                     (locking gate (contains? @withdrawn turn)))
       :withdraw! (fn [turn]
                    (locking gate (swap! withdrawn conj turn)))

       ;; Where the business race of a Turn parks. Cancelling delivers one value,
       ;; usually a function that rebuilds the reply or throws the failure, so the
       ;; waiter never has to distinguish "cancelled" from "crashed" by itself.
       :leave-cell (fn [turn] (cell leaves turn))

       ;; A paused Round parks here until an explicit retry assigns the cell.
       :retry-cell (fn [turn round] (cell retries [turn round]))
       :forget-retry! (fn [turn round]
                        (locking gate (swap! retries dissoc [turn round])))

       ;; Dispatched-tool evidence, for the durable cancellation record.
       :dispatched? (fn [turn round id]
                      (locking gate (contains? @dispatched [turn round id])))
       :dispatched! (fn [turn round id]
                      (locking gate (swap! dispatched conj [turn round id])))

       ;; A finished Turn releases every handle it held.
       :retire-turn! (fn [turn]
                       (locking gate
                         (swap! leaves dissoc turn)
                         (swap! retries #(into {} (remove (fn [[[t _] _]] (= turn t))) %))
                         (swap! dispatched #(into #{} (remove (fn [key] (= turn (first key)))) %))))})))
