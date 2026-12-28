(ns my-agent-runner.bounded-text-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.bounded-text :as bounded]))

(defn- byte-count [text] (alength (.getBytes text "UTF-8")))
(defn- repeated [n text] (apply str (repeat n text)))
(def marker "\n[... output truncated ...]\n")
(def budget (* 32 1024))
(def side-budget (quot (- budget (byte-count marker)) 2))

(deftest complete-output-and-writer-overloads
  (let [sink (bounded/collector)
        writer (bounded/writer sink)
        chars (char-array [\x \中 \y])]
    (is (= {:text "" :truncated false :total-bytes 0 :dropped-bytes 0}
           (bounded/snapshot sink)))
    (.write writer (int \A))
    (.write writer "中文")
    (.write writer "_😀_" 1 1)
    (.write writer chars)
    (.write writer chars 1 1)
    (.flush writer)
    (.close writer)
    (bounded/append! sink "!")
    (is (= {:text "A中文😀x中y中!" :truncated false
            :total-bytes (byte-count "A中文😀x中y中!") :dropped-bytes 0}
           (bounded/snapshot sink)))))

(deftest exact-budget-is-not-truncated
  (let [sink (bounded/collector)
        text (repeated (/ budget 4) "😀")]
    (bounded/append! sink text)
    (is (= {:text text :truncated false :total-bytes budget :dropped-bytes 0}
           (bounded/snapshot sink)))
    (bounded/append! sink "a")
    (let [result (bounded/snapshot sink)
          retained (str/replace (:text result) marker "")]
      (is (:truncated result))
      (is (<= (byte-count (:text result)) budget))
      (is (= (inc budget) (:total-bytes result)))
      (is (= (- (:total-bytes result) (byte-count retained)) (:dropped-bytes result)))
      (is (not (str/includes? (:text result) "�"))))))

(deftest head-and-tail-share-the-budget-including-the-marker
  (let [sink (bounded/collector)
        head (repeated side-budget "h")
        tail (repeated side-budget "t")]
    (bounded/append! sink (str head (repeated (* 1024 1024) "m") tail))
    (is (= {:text (str head marker tail) :truncated true
            :total-bytes (+ (* 2 side-budget) (* 1024 1024))
            :dropped-bytes (* 1024 1024)}
           (bounded/snapshot sink)))
    (testing "all channels keep draining into the same tail after truncation"
      (let [stdout (bounded/writer sink)
            stderr (bounded/writer sink)]
        (.write stdout "out")
        (.write stderr "err")
        (bounded/append! sink "value")
        (bounded/append! sink "error")
        (let [result (bounded/snapshot sink)]
          (is (= (str head marker (subs tail 0 (- side-budget 16)) "outerrvalueerror")
                 (:text result)))
          (is (= budget (byte-count (:text result))))
          (is (= (+ (* 1024 1024) 16) (:dropped-bytes result)))
          (is (= (+ (* 2 side-budget) (* 1024 1024) 16) (:total-bytes result))))))))

(deftest utf8-boundaries-have-no-partial-characters
  (doseq [[unit head-extra] [["中" ""] ["😀" ""] ["a中😀" "a"]]]
    (let [sink (bounded/collector)
          input (repeated 20000 unit)
          full-units (repeated (quot side-budget (byte-count unit)) unit)]
      (bounded/append! sink input)
      (let [{:keys [text total-bytes dropped-bytes truncated]} (bounded/snapshot sink)
            [head tail] (str/split text #"\n\[\.\.\. output truncated \.\.\.\]\n")]
        (is truncated)
        (is (= (str full-units head-extra) head))
        (is (= full-units tail))
        (is (<= (byte-count text) budget))
        (is (= (byte-count input) total-bytes))
        (is (= (- total-bytes (byte-count head) (byte-count tail)) dropped-bytes))
        (is (= text (String. (.getBytes text "UTF-8") "UTF-8")))
        (is (not (str/includes? text "�")))))))


(deftest the-budget-is-a-parameter
  (let [sink (bounded/collector 64)]
    (bounded/append! sink (repeated 200 "x"))
    (let [{:keys [text truncated]} (bounded/snapshot sink)]
      (is truncated)
      (is (<= (byte-count text) 64)))))

(deftest bound-shapes-one-complete-value
  (is (= {:text "ok" :truncated false :total-bytes 2 :dropped-bytes 0}
         (bounded/bound "ok")))
  (let [{:keys [text truncated dropped-bytes]} (bounded/bound 16 (repeated 100 "y"))]
    (is truncated)
    (is (pos? dropped-bytes))
    (is (str/includes? text (str/trim bounded/truncation-marker)))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.bounded-text-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
