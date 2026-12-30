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
            [com.zihao.flow-transport.interface :as transport]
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
