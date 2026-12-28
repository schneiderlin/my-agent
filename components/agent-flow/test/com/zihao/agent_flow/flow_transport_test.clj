(ns com.zihao.agent-flow.flow-transport-test
  "The transport protocol against a recording channel.

   Writes are held open by the test, not by a timer: `send!` stores its success
   callback and `complete!` releases it. That is already the strongest form of
   \"a slow link\" (the write stays in flight for as long as the test wants), so
   most invariants need no clock at all. The one test that goes through
   `com.zihao.agent-net.conditions` uses the shared manual clock, because that is what proves the
   injected link composes with the protocol."
  (:require [clojure.edn :as edn]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-flow.flow-transport :as transport]
            [com.zihao.missionary-test-support.interface :as clock]
            [missionary.core :as m]
            [com.zihao.agent-model.interface :as model]
            [com.zihao.agent-net.interface :as net]))

(defn- recording-channel
  [messages writes closed?]
  (net/text
    (fn [text success failure]
      (swap! messages conj (edn/read-string text))
      (swap! writes conj [success failure]))
    #(reset! closed? true)))

(defn connect! [flow-for]
  (let [messages (atom []) writes (atom clojure.lang.PersistentQueue/EMPTY)
        closed? (atom false)]
    (assoc (transport/serve! flow-for (recording-channel messages writes closed?))
           :messages messages :writes writes :closed? closed?)))

(defn- lagged-connect!
  "connect! through one injected link. `:advance!` releases one one-way delay at
   a time; `:deliver!` is the inbound half the host installs."
  [flow-for profile]
  (let [messages (atom []) writes (atom clojure.lang.PersistentQueue/EMPTY)
        closed? (atom false)
        manual (clock/clock)
        conditions (net/conditions profile
                     {:schedule! (:schedule! manual) :now-fn (:now manual)})
        linked (update (recording-channel messages writes closed?)
                       :send! (:wrap-send conditions))]
    (assoc (transport/serve! flow-for linked)
           :messages messages :writes writes :closed? closed?
           :advance! (:advance! manual) :deliver! (:deliver! conditions))))

(defn- manual-source
  "A discrete flow the test pushes into. Unlike a signal, every pushed value is
   transferred on its own and in order."
  []
  (let [mailbox (m/mbx)]
    {:push! mailbox
     :flow (m/ap (loop [] (m/amb (m/? mailbox) (recur))))}))

(defn receive! [session & ops] ((:receive! session) {:acks 0 :ops (vec ops)}))
(defn subscribe [slot key] {:op :subscribe :slot slot :key key})
(defn unsubscribe [slot] {:op :unsubscribe :slot slot})
(defn complete! [session]
  (let [[success] (peek @(:writes session))]
    (swap! (:writes session) pop)
    (success)))
(defn values [session slot] (into [] (keep #(get-in % [:values slot])) @(:messages session)))

(deftest local-write-gates-transfer-not-peer-ack
  (let [{:keys [append! cancel!] :as request} (model/model-request!)
        session (connect! (constantly (model/flow-for request)))]
    (try
      (append! "A") (append! "β")
      (receive! session (subscribe 3 :thinking))
      (is (= [{:kind :snapshot :text "Aβ" :revision 2}]
             (mapv #(select-keys % [:kind :text :revision]) (values session 3))))
      (append! "C") (append! "D")
      (is (= 1 (count (values session 3))) "No deref during the pending local write")
      (complete! session)
      (is (= {:kind :delta :text "CD" :revision 4}
             (select-keys (last (values session 3)) [:kind :text :revision]))
          "Local completion alone transfers the aggregate, without any peer ACK")
      (is (= [1 0] (mapv :acks @(:messages session))))
      (receive! session (unsubscribe 3))
      (append! "E")
      (complete! session)
      (is (= 2 (count (values session 3))) "Unsubscribe is processed while writing")
      (complete! session)
      (receive! session (subscribe 3 :thinking))
      (is (= {:kind :snapshot :text "AβCDE" :revision 5}
             (select-keys (last (values session 3)) [:kind :text :revision])))
      (finally ((:cancel! session)) (cancel!)))))

(deftest multiplexing-discrete-order-and-slot-local-terminals
  (let [session (connect! #(case %
                            :numbers (m/seed [7 2 9])
                            :broken (m/eduction (map (fn [_] (throw (ex-info "broken" {}))))
                                                (m/seed [1]))))]
    (try
      (receive! session (subscribe 5 :numbers) (subscribe 8 :broken))
      (is (= {5 7} (:values (first @(:messages session)))))
      (is (= {8 "broken"} (:errors (first @(:messages session)))))
      (dotimes [_ 4] (when (seq @(:writes session)) (complete! session)))
      (is (= [7 2 9] (values session 5)))
      (is (= #{5} (:ends (last @(:messages session)))))
      (is (false? @(:closed? session)) "One slot ending/failing leaves the connection usable")
      (finally ((:cancel! session))))))

(deftest all-ready-slots-share-the-next-write
  (let [cells (into {} (map #(vector % (atom %))) (range 12))
        session (connect! #(m/watch (cells %)))]
    (try
      (apply receive! session (map #(subscribe % %) (range 12)))
      (is (= (zipmap (range 12) (range 12)) (:values (first @(:messages session)))))
      (doseq [[slot cell] cells] (reset! cell (+ 100 slot)))
      (is (= 1 (count @(:messages session))))
      (complete! session)
      (is (= (zipmap (range 12) (range 100 112)) (:values (last @(:messages session)))))
      (is (= 2 (count @(:messages session))))
      (finally ((:cancel! session))))))

(deftest ack-only-does-not-echo-and-cancellation-cleans-all-slots
  (doseq [failure? [false true]]
    (let [cancelled (atom #{})
          session (connect! (fn [key] (m/observe (fn [_] #(swap! cancelled conj key)))))]
      (receive! session (subscribe 1 :a) (subscribe 2 :b))
      (is (= 1 (:acks (first @(:messages session)))))
      (complete! session)
      ((:receive! session) {:acks 0 :ops []})
      (is (= 1 (count @(:messages session))) "Pure ACKs are never ACKed")
      (if failure?
        (do
          (receive! session (unsubscribe 1))
          (let [[_ failure] (peek @(:writes session))] (failure (ex-info "write failed" {}))))
        ((:cancel! session)))
      (is (= #{:a :b} @cancelled))
      (is @(:closed? session)))))

(deftest resubscription-ignores-old-source-callbacks
  (let [callbacks (atom []) transfers (atom [])
        session (connect!
                  (fn [key]
                    (fn [notify terminate]
                      (swap! callbacks conj [notify terminate])
                      (reify
                        clojure.lang.IFn (invoke [_])
                        clojure.lang.IDeref (deref [_] (swap! transfers conj key) key)))))]
    (try
      (receive! session (subscribe 4 :old))
      (complete! session)
      (receive! session (unsubscribe 4) (subscribe 4 :new))
      (let [[[old-ready old-end] [new-ready]] @callbacks]
        (old-ready)
        (old-end)
        (complete! session)
        (is (empty? @transfers))
        (new-ready))
      (is (= [:new] @transfers))
      (is (= [:new] (values session 4)))
      (finally ((:cancel! session))))))

(deftest every-discrete-value-pushed-during-a-pending-write-survives-in-order
  (let [{:keys [push! flow]} (manual-source)
        session (connect! (constantly flow))]
    (try
      (push! "A")
      (receive! session (subscribe 1 :app))
      (is (= {1 "A"} (:values (first @(:messages session)))))
      (doseq [value ["B" "C" "D"]] (push! value))
      (is (= 1 (count @(:messages session)))
          "no second packet while the local write is still pending")
      (complete! session)
      (is (= {1 "B"} (:values (last @(:messages session))))
          "a queued discrete value is transferred alone, never coalesced")
      (complete! session)
      (complete! session)
      (is (= ["A" "B" "C" "D"] (values session 1))
          "every pushed value survives the wait, in order")
      (finally ((:cancel! session))))))

(deftest a-peer-ack-during-a-pending-write-does-not-open-the-local-gate
  (let [cell (atom 0)
        session (connect! (constantly (m/watch cell)))]
    (try
      (receive! session (subscribe 1 :a))
      (is (= {1 0} (:values (first @(:messages session)))))
      ;; The peer ACKs our snapshot while the next local write is in flight.
      ((:receive! session) {:acks 1 :ops []})
      (reset! cell 1)
      (is (= 1 (count @(:messages session)))
          "neither a peer ACK nor new readiness may release the local gate")
      (is (false? @(:closed? session)) "a valid peer ACK is accepted, not fatal")
      (complete! session)
      (is (= {:acks 0 :values {1 1}}
             (select-keys (last @(:messages session)) [:acks :values]))
          "the ACK was already consumed, so the next packet does not repeat it")
      (finally ((:cancel! session))))))

(deftest an-injected-link-defers-both-directions-without-changing-the-sequence
  (let [cell (atom 0)
        session (lagged-connect! (constantly (m/watch cell)) {:latency-ms 100})]
    (try
      (receive! session (subscribe 1 :a))
      (is (empty? @(:messages session)) "the packet is still inside the link")
      ((:advance! session) 99)
      (is (empty? @(:messages session)))
      ((:advance! session) 1)
      (is (= {1 0} (:values (first @(:messages session)))))

      (reset! cell 1)
      (is (= 1 (count @(:messages session)))
          "new readiness cannot release a gate that the link has not opened")
      (complete! session)
      (is (= 1 (count @(:messages session)))
          "the next packet waits out its own one-way delay")
      ((:advance! session) 100)
      (is (= {1 1} (:values (last @(:messages session)))))

      ;; Inbound travels the same link, and the ACK it obliges still waits for
      ;; the local gate rather than for the link alone.
      ((:deliver! session) #(receive! session (unsubscribe 1)))
      (is (= 2 (count @(:messages session))))
      ((:advance! session) 100)
      (is (= 2 (count @(:messages session)))
          "an op processed mid-write may not produce a packet on its own")
      (complete! session)
      (is (= 2 (count @(:messages session))))
      ((:advance! session) 100)
      (is (= {:acks 1 :values {} :ends #{} :errors {}}
             (last @(:messages session))))
      (is (false? @(:closed? session)))
      (finally ((:cancel! session))))))
