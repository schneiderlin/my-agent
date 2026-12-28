(ns com.zihao.agent-rf2-chat-surface.wire-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.wire :as wire]))

(deftest wire-keys-convert-mechanically
  (testing "a wire key nobody has seen before lands on the keyword a handler reads"
    (let [decoded (wire/decode-value {"brand_new_field" "x"
                                      "nested" {"another_new_key" 1}})]
      (is (= "x" (:brand-new-field decoded)))
      (is (= 1 (get-in decoded [:nested :another-new-key])))
      (is (nil? (get-in decoded [:brand_new_field]))))))

(deftest semantic-predicate-overrides-survive
  (testing "only the `?`-suffixed semantic renames keep explicit entries"
    (let [decoded (wire/decode-value {"streaming" true
                                      "is_default" false
                                      "execution_available" true})]
      (is (true? (:streaming? decoded)))
      (is (false? (:default? decoded)))
      (is (true? (:execution-available? decoded))))))

(deftest dynamic-key-maps-preserve-arbitrary-keys
  (testing "ids used as map keys stay literal strings"
    (let [decoded (wire/decode-value
                   {"conversation_items_by_thread_id" {"thread-abc-def" []}
                    "sessions" {"thread-runtime" "Runtime"}
                    "file_sources" {"src_123" "notes/runtime.md"}
                    "node_sessions" {"n_123" ["thread-runtime"]}})]
      (is (contains? (:conversation-items-by-thread-id decoded) "thread-abc-def"))
      (is (= "Runtime" (get-in decoded [:sessions "thread-runtime"])))
      (is (= "notes/runtime.md" (get-in decoded [:file-sources "src_123"])))
      (is (= ["thread-runtime"] (get-in decoded [:node-sessions "n_123"]))))))

(deftest conversation-items-normalize-enum-and-diff-fields
  (testing "type/phase keywordize and ui-diff :available renames to :available?"
    (let [decoded (wire/decode-value {"type" "assistant"
                                      "step_id" "s-1"
                                      "phase" "final_answer"
                                      "ui_diff" {"available" true}})]
      (is (= :assistant (:type decoded)))
      (is (= :final_answer (:phase decoded)))
      (is (= {:available? true} (:ui-diff decoded))))))

(deftest conversation-item-contract-holds-for-nested-history-items
  (let [decoded (wire/decode-value
                 {"thread_id" "parent"
                  "items" [{"type" "tool"
                            "step_id" "search"
                            "tool_kind" "subthread"
                            "status" "pending"
                            "sub_thread_id" nil}]})]
    (is (= "parent" (:thread-id decoded)))
    (is (= :tool (get-in decoded [:items 0 :type])))
    (is (= "subthread" (get-in decoded [:items 0 :tool-kind])))
    (is (nil? (get-in decoded [:items 0 :sub-thread-id])))))

(deftest request-bodies-encode-to-wire-keys
  (testing "parsed kebab-case keys become snake_case wire keys"
    (is (= {"model_id" "m-1"
            "runner_id" "r-1"
            "context_window" 1000
            "max_output_tokens" 200}
           (wire/encode-value {:model-id "m-1"
                               :runner-id "r-1"
                               :context-window 1000
                               :max-output-tokens 200})))))

(deftest encode-is-idempotent-for-keys-already-in-wire-form
  (testing "a call site that still writes snake_case keywords keeps working"
    (is (= {"model_id" "m-1" "runner_id" "r-1"}
           (wire/encode-value {:model_id "m-1" :runner_id "r-1"})))))

(deftest encode-rebuilds-predicate-keys-and-drops-the-suffix
  (testing "semantic predicates come back in their wire form"
    (is (= {"is_default" true "execution_available" true}
           (wire/encode-value {:default? true :execution-available? true}))))
  (testing "an ordinary predicate key loses its trailing `?`"
    (is (= {"enter_to_send" true}
           (wire/encode-value {:enter-to-send? true})))))

(deftest encode-preserves-dynamic-key-maps-and-string-keys
  (is (= {"sessions" {"thread-runtime" "Runtime"}
          "conversation_items_by_thread_id" {"thread-abc-def" []}
          "already_wire" 1}
         (wire/encode-value {:sessions {"thread-runtime" "Runtime"}
                             :conversation-items-by-thread-id {"thread-abc-def" []}
                             "already_wire" 1}))))

(deftest values-are-never-key-converted
  (testing "strings that look like wire keys, and nil values, pass through"
    (is (= {"file_path" "a_b/c_d.md" "text" nil}
           (wire/encode-value {:file-path "a_b/c_d.md" :text nil})))))

(deftest decode-then-encode-returns-the-wire-shape
  (testing "keys survive a decode/encode round trip, including id-keyed maps"
    (let [wire-payload {"thread_id" "t-1"
                        "tool_kind" "subthread"
                        "is_default" true
                        "node_sessions" {"n_123" ["thread-runtime"]}}]
      (is (= wire-payload
             (wire/encode-value (wire/decode-value wire-payload)))))))
