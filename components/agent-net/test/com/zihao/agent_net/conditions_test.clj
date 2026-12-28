(ns com.zihao.agent-net.conditions-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.missionary-test-support.interface :as clock]
            [com.zihao.agent-net.conditions :as network]))

(defn- conditions [profile manual & {:as opts}]
  (network/conditions profile
                      (merge {:schedule! (:schedule! manual) :now-fn (:now manual)} opts)))

(deftest direct-conditions-do-not-wrap-anything
  (let [send! (fn [text ok _] (ok text))]
    (is (false? (network/active? (network/conditions nil))))
    (is (identical? send! ((:wrap-send (network/conditions nil)) send!)))
    (is (= :ran ((:deliver! (network/conditions {:latency-ms 0})) (constantly :ran))))
    (is (= "direct" (network/describe nil)))
    (is (= "direct" (network/describe {:latency-ms 0})))))

(deftest a-delayed-write-reaches-the-socket-only-after-the-latency
  (let [manual (clock/clock) written (atom [])
        channel (conditions {:latency-ms 120} manual)
        send! ((:wrap-send channel) (fn [text ok _] (swap! written conj text) (ok text)))]
    (send! "one" (fn [& _]) (fn [_]))
    (is (empty? @written) "the protocol gate must stay closed before the latency")
    ((:advance! manual) 119)
    (is (empty? @written))
    ((:advance! manual) 1)
    (is (= ["one"] @written))))

(deftest writes-keep-tcp-order-even-when-jitter-would-overtake
  ;; Jitter changes how late one write is, never the order of the queue: the
  ;; second write has the shorter natural delay but may not pass the first.
  (let [manual (clock/clock) written (atom [])
        randoms (atom [1.0 0.0])
        channel (conditions {:latency-ms 100 :jitter-ms 100} manual
                            :random #(let [[value] (swap-vals! randoms rest)] (first value)))
        send! ((:wrap-send channel) (fn [text ok _] (swap! written conj text) (ok nil)))]
    (send! "first" (fn [& _]) (fn [_]))
    (send! "second" (fn [& _]) (fn [_]))
    ((:advance! manual) 199)
    (is (empty? @written) "the queue releases at the first write's delayed time")
    ((:advance! manual) 1)
    (is (= ["first" "second"] @written))))

(deftest inbound-delivery-is-delayed-without-reordering
  (let [manual (clock/clock) delivered (atom [])
        channel (conditions {:latency-ms 80} manual)
        deliver! (:deliver! channel)]
    (deliver! #(swap! delivered conj :a))
    (deliver! #(swap! delivered conj :b))
    (is (empty? @delivered))
    ((:advance! manual) 80)
    (is (= [:a :b] @delivered))))

(deftest a-failing-write-still-reports-failure-on-the-callback
  (let [manual (clock/clock)
        channel (conditions {:latency-ms 50} manual)
        outcome (atom nil)]
    (((:wrap-send channel) (fn [_ _ _] (throw (ex-info "socket gone" {}))))
     "one" (fn [_] (reset! outcome :ok)) (fn [error] (reset! outcome (ex-message error))))
    (is (nil? @outcome))
    ((:advance! manual) 50)
    (is (= "socket gone" @outcome))))

(deftest profiles-describe-affect-logging-only
  (is (= "120ms" (network/describe {:latency-ms 120})))
  (is (= "120ms +-30ms" (network/describe {:latency-ms 120 :jitter-ms 30}))))
