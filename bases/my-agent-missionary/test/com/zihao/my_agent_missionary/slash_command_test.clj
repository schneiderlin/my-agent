(ns com.zihao.my-agent-missionary.slash-command-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-missionary.slash-command :as command]))

(deftest only-standalone-normal-agent-command-expands
  (let [text "/consolidate-memory"
        prompt (command/expand "normal" text)]
    (is (and (not (str/blank? prompt)) (not= text prompt)))
    (is (= prompt (command/expand "normal" (str " " text "\n"))))
    (is (= prompt (command/expand "normal" {:runtime {:kind :builtin}} text)))
    (is (= text (command/expand "normal" {:runtime {:kind :dsh}} text)))
    (is (= text (command/expand "custom" text)))
    (doseq [literal ["" " /unknown " (str text " now") (str "Explain " text)]]
      (is (= literal (command/expand "normal" literal))))))