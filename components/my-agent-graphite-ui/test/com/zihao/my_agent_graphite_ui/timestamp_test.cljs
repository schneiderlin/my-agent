(ns com.zihao.my-agent-graphite-ui.timestamp-test
  (:require [cljs.test :refer [deftest is testing]]
            [com.zihao.my-agent-graphite-ui.timestamp :as timestamp]))

(def ^:private sample-ms 1794538980837)

(defn- wall-clock
  "Local `YYYY-MM-DD HH:MM` for a Date, built without locale-dependent
   formatting so the expectation holds in any time zone."
  [^js date]
  (let [pad #(if (< % 10) (str "0" %) (str %))]
    (str (.getFullYear date)
         "-" (pad (inc (.getMonth date)))
         "-" (pad (.getDate date))
         " " (pad (.getHours date))
         ":" (pad (.getMinutes date)))))

(deftest display-formats-epoch-milliseconds-as-wall-clock-time
  (let [label (timestamp/display sample-ms)]
    (testing "the label is the local date and time of that instant"
      (is (= (wall-clock (js/Date. sample-ms)) label)))
    (testing "the label is readable text, not the raw millisecond number"
      (is (re-matches #"\d{4}-\d{2}-\d{2} \d{2}:\d{2}" label)))))

(deftest display-hides-values-that-are-not-millisecond-timestamps
  (is (nil? (timestamp/display nil)))
  (is (nil? (timestamp/display "1794538980837")))
  (is (nil? (timestamp/display :updated-at)))
  (is (nil? (timestamp/display js/NaN)))
  (is (nil? (timestamp/display js/Infinity))))
