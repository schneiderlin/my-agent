(ns com.zihao.agent-session.tool-result-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session.tool-result :as tool-result]
            [com.zihao.agent-session-state.interface :as state]))

(deftest machine-results-pass-through-normalization
  (testing "a Runner success keeps its text and metadata"
    (let [value {:kind "succeeded" :output "ok" :media [{:id "asset"}]}]
      (is (= value (tool-result/normalize value)))))
  (testing "a failure keeps its code"
    (is (= {:kind "failed" :message "lost" :code "execution_interrupted"}
           (tool-result/normalize {:kind "failed" :message "lost" :code "execution_interrupted"})))))

(deftest server-payloads-become-a_value-with-model-text
  (let [payload {:accepted true :legacy-result {:kind "succeeded" :output "legacy"}}
        normalized (tool-result/normalize payload)]
    (is (= "succeeded" (:kind normalized)))
    (is (= payload (:value normalized)))
    (testing "the model reads the payload as JSON, not as the envelope"
      (is (= "{\"accepted\":true,\"legacy-result\":{\"kind\":\"succeeded\",\"output\":\"legacy\"}}"
             (:output normalized))))
    (testing "unicode stays literal so CJK content is not escaped into token noise"
      (let [text (:output (tool-result/normalize {:body "制作海报、宣传图"}))]
        (is (= "{\"body\":\"制作海报、宣传图\"}" text))
        (is (not (re-find #"\\u" text)))))))

(deftest text-outputs-become-a_result-or-a-failure
  (is (= {:kind "succeeded" :output "{\"name\":\"poster-html\"}"}
         (tool-result/normalize "{\"name\":\"poster-html\"}")))
  (testing "the loop's pre-envelope failure text loses its prefix but not its reason"
    (is (= {:kind "failed" :message "no such file"}
           (tool-result/normalize (str state/tool-result-failure-prefix "no such file"))))
    (is (= {:kind "failed" :message "gone"}
           (tool-result/normalize (str state/tool-result-interrupted-prefix "gone"))))))

(deftest normalization-is-idempotent-and-nil-safe
  (is (nil? (tool-result/normalize nil)))
  (let [once (tool-result/normalize {:body "x"})]
    (is (= once (tool-result/normalize once))))
  (testing "a committed failure envelope never regains the failure prefix"
    (is (= "succeeded" (:kind (tool-result/normalize {:kind "succeeded" :output "ok"}))))))

(deftest a-thrown-tool-becomes-a-failure-envelope
  (is (= {:kind "failed" :message "Denied"}
         (tool-result/failure (ex-info "Denied" {}))))
  (testing "the machine reason survives so the model keeps its wording"
    (is (= {:kind "failed" :message "unknown" :code "execution_interrupted"}
           (tool-result/failure (ex-info "unknown" {:code :execution_interrupted})))))
  (testing "the failure text is the documented wording"
    (is (= "Tool failed: Denied"
           (state/tool-result-model-text (tool-result/failure (ex-info "Denied" {})))))))
