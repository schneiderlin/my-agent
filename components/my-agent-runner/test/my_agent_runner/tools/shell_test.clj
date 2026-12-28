(ns my-agent-runner.tools.shell-test
  "The model reads `:output` and nothing else, so a shell result folds its
   meaningful machine metadata into that text. Everything else stays structured
   for the Server and the UI."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.tools.execution :as tool-shell]))

(defn- byte-count [text] (alength (.getBytes text "UTF-8")))

(deftest a-non-zero-exit-reaches-the-model-through-output
  (testing "a nonzero process exit is data, not a tool failure"
    (let [snapshot {:status :failed :exit-code 7 :output "partial output"}
          result (tool-shell/result snapshot)]
      (is (= "succeeded" (:kind result)))
      (is (= "partial output\n[exit 7]" (:output result)))
      (is (= snapshot (:shell result)))))
  (testing "a clean exit adds no marker"
    (is (= "ok" (:output (tool-shell/result {:status :completed :exit-code 0 :output "ok"})))))
  (testing "a killed run keeps the reason instead of an exit marker"
    (is (= {:kind "succeeded" :output "partial" :truncated false :dropped-bytes 0
            :shell {:status :killed :output "partial"}}
           (tool-shell/result {:status :killed :output "partial"})))))

(deftest truncation-keeps-the-tail-the-agent-acts-on-next
  (let [tail "final-error-line"
        result (tool-shell/result {:status :completed :exit-code 0
                                   :output (str (apply str (repeat 60000 "a")) tail)})]
    (is (true? (:truncated result)))
    (testing "the marker is part of the text the model reads"
      (is (str/includes? (:output result) (str/trim bounded/truncation-marker))))
    (testing "head and tail survive; only the middle is dropped"
      (is (str/starts-with? (:output result) "a"))
      (is (str/includes? (:output result) tail)))
    (testing "the return stays inside the window, and the drop is machine-readable"
      (is (<= (byte-count (:output result)) bounded/tool-return-bytes))
      (is (pos? (:dropped-bytes result))))))

(deftest a-failed-shell-keeps-its-failure-shape
  (let [result (tool-shell/result {:status :failed :output "spawn failed"})]
    (is (= "failed" (:kind result)))
    (is (= "spawn failed" (:message result)))
    (testing "the failure text is what the model reads"
      (is (not (contains? result :output)))))
  (testing "a known exit code does not hide a Runner output-read error"
    (is (= "failed" (:kind (tool-shell/result {:status :failed :exit-code 7
                                              :output "partial" :output-error "read failed"}))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.tools.shell-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
