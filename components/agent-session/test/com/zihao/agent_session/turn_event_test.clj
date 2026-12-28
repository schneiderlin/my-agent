(ns com.zihao.agent-session.turn-event-test
  (:require [clojure.test :refer [deftest is]]
            [missionary.core :as m]
            [com.zihao.agent-session.turn-event :as turn-event])
  (:import [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(defn- observe! [service user-id]
  (let [values (LinkedBlockingQueue.)]
    {:values values
     :cancel! ((m/reduce (fn [_ value] (.offer values value)) nil
                 ((:flow-for service) user-id))
               (fn [_]) (fn [_]))}))

(defn- take! [^LinkedBlockingQueue queue]
  (.poll queue 1000 TimeUnit/MILLISECONDS))

(deftest events-reach-only-current-readers-for-the-owning-user
  (let [service (turn-event/service)
        publish! (:publish! service)]
    (publish! "alice" :before)
    (let [a (observe! service "alice")
          a2 (observe! service "alice")
          b (observe! service "bob")]
      (try
        (is (nil? (.poll ^LinkedBlockingQueue (:values a))))
        (publish! "alice" :online)
        (is (= :online (take! (:values a))))
        (is (= :online (take! (:values a2))))
        (is (nil? (.poll ^LinkedBlockingQueue (:values b))))
        ((:cancel! a))
        (publish! "alice" :after-cancel)
        (is (= :after-cancel (take! (:values a2))))
        (let [reconnected (observe! service "alice")]
          (try
            (is (nil? (.poll ^LinkedBlockingQueue (:values reconnected)))
                "a new reader receives no event published before it connected")
            (finally ((:cancel! reconnected)))))
        (finally ((:cancel! a)) ((:cancel! a2)) ((:cancel! b)))))))
