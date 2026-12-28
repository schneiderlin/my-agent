(ns my-agent-runner.websocket-frames-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [my-agent-runner.websocket-frames :as frames]
            [com.zihao.agent-runner-wire.wire :as wire]))

(deftest fragmented-and-consecutive-messages-retain-websocket-boundaries
  (let [[partial-state partial] (frames/accept frames/initial-state "{\"kind\":\"wel" false)
        [complete-state complete] (frames/accept partial-state "come\",\"protocol\":1}\n" true)
        [next-state next-message] (frames/accept complete-state "{\"kind\":\"ping\"}" true)]
    (is (nil? partial))
    (is (= {:kind "welcome" :protocol 1} complete))
    (is (= {:kind "ping"} next-message))
    (is (= frames/initial-state next-state))))

(deftest wire-unicode-survives-the-native-frame-boundary
  (let [message {:kind "directories" :name "📌 中文" :directories []}
        encoded (wire/encode message)
        [_ decoded] (frames/accept frames/initial-state encoded true)]
    (is (str/includes? encoded "📌 中文"))
    (is (= message decoded))))

(deftest adapter-boundary-errors-are-directly-injectable
  (testing "binary callbacks are rejected"
    (is (= :text-required
           (:reason (ex-data (try
                               (frames/accept frames/initial-state (byte-array 1) true)
                               (catch Exception error error)))))))
  (testing "the size boundary can be exercised without a multi-megabyte fixture"
    (is (= :message-too-large
           (:reason (ex-data (try
                               (frames/accept {:fragments "1234"} "5" false 4)
                               (catch Exception error error)))))))
  (testing "merged or interleaved messages fail instead of being misrouted"
    (is (= :multiple-messages
           (:reason (ex-data (try
                               (frames/accept frames/initial-state
                                              "{\"kind\":\"welcome\"}{\"kind\":\"execute\"}"
                                              true)
                               (catch Exception error error))))))))
