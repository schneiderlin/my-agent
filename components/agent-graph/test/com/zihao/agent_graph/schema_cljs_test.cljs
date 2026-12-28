(ns com.zihao.agent-graph.schema-cljs-test
  "The extraction contract as the browser loads it.

   `interface.clj` is `.clj`, so a browser cannot reach it; the browser requires
   `com.zihao.agent-graph.schema` itself. That is the reason this namespace is
   `.cljs` and why it is a copy of the fixtures rather than a second set: the
   whole claim of a shared contract is that these exact values validate here as
   well as on the Server, so if a schema value authored against one malli version
   failed to compile against the other this file would be the first to know."
  (:require [cljs.test :refer [deftest is testing]]
            [com.zihao.agent-graph.schema :as schema]))

(def live-run
  "A run mid-audit, as `GET /api/graph/status` would answer it."
  {:id "thread-runtime:1792453800000"
   :source {:kind :chat :id "thread-runtime" :label "JavaScript runtime foundations"}
   :status :running
   :phase :auditing
   :batch {:index 2 :of 4}
   :started-at 1792453800000
   :ended-at nil
   :stages {:extractor {:model "claude-sonnet-5" :steps [{} {}]}
            :auditor {:model "gpt-5.2" :steps [{}]}}
   :code nil
   :error nil
   :retryable false})

(def failed-run
  "A finished run that can be retried. Same keys, different values."
  {:id "thread-performance:1792450200000"
   :source {:kind :chat :id "thread-performance"
            :label "Responsive main-thread performance"}
   :status :failed
   :phase nil
   :batch nil
   :started-at 1792450200000
   :ended-at 1792450383000
   :stages {:extractor {:model "claude-sonnet-5" :steps [{} {}]}
            :auditor {:model "gpt-5.2" :steps []}}
   :code :audit_failed
   :error "Auditor model request timed out."
   :retryable true})

(deftest a-live-run-and-a-finished-run-are-one-shape
  (is (schema/valid? schema/extraction live-run)
      "a run in progress validates, phase and batch included")
  (is (schema/valid? schema/extraction failed-run)
      "the same run shape holds once it has ended and lost its batch")
  (is (not (schema/valid? schema/extraction (assoc failed-run :status :done)))
      "a status outside the vocabulary is not an extraction"))

(deftest only-a-terminal-run-is-finished
  (is (schema/live? live-run))
  (is (not (schema/terminal? live-run)))
  (is (schema/terminal? failed-run))
  (is (not (schema/live? failed-run)))
  (testing "every terminal status is terminal, and the vocabulary is the Set"
    (is (every? schema/terminal? (map #(assoc failed-run :status %) schema/terminal-statuses)))
    (is (= #{:completed :failed :cancelled} schema/terminal-statuses))))

(deftest elapsed-time-follows-the-clock-that-matters
  (is (= 183000 (schema/elapsed-ms failed-run 0))
      "a finished run measures to its own end, whatever the clock now says")
  (is (= 62000 (schema/elapsed-ms live-run 1792453862000))
      "a live run measures to now")
  (is (zero? (schema/elapsed-ms live-run 1792453700000))
      "a clock that disagrees with the Server cannot render a negative duration"))

(deftest coverage-is-counts-for-one-source
  (let [partial {:slots 42 :covered 30 :uncovered 12
                 :tokens {:covered 9120 :uncovered 3660}
                 :next-batch {:index 1 :of 3}
                 :state :partial}
        complete {:slots 42 :covered 42 :uncovered 0
                  :tokens {:covered 12780 :uncovered 0}
                  :next-batch nil
                  :state :complete}]
    (is (schema/valid? schema/coverage partial))
    (is (schema/valid? schema/coverage complete)
        "a fully covered source answers no next batch")
    (is (not (schema/valid? schema/coverage (assoc partial :covered [["m1" "fp"]])))
        "coverage carries counts, never a per-message list")))

(deftest the-source-kind-has-exactly-one-case
  (is (= #{:chat} schema/source-kinds))
  (is (schema/valid? schema/source {:kind :chat :id "thread-1" :label "Title"}))
  (is (not (schema/valid? schema/source {:kind :note :id "notes/a.md" :label nil}))
      "notes import is out of scope, so a note is not a source this contract admits"))

(deftest a-refusal-is-a-code-a-message-and-sometimes-a-status
  (is (schema/valid? schema/refusal
                     {:code :nothing_to_extract :message "This Thread taught nothing."}))
  (is (schema/valid? schema/refusal
                     {:code :graph_models_missing :message "Configure both slots."
                      :status 422}))
  (is (not (schema/valid? schema/refusal {:code :disk_full :message "..."}))
      "an infrastructure fault is not a refusal and has no code here"))
