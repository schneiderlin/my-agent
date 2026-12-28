(ns com.zihao.agent-graph.schema-test
  "The extraction contract: a live run and a finished run are one value, coverage
   is counts, and the two reads a panel makes are the only behaviour here."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.interface :as graph]))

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
  (is (graph/valid? graph/extraction-schema live-run)
      "a run in progress validates, phase and batch included")
  (is (graph/valid? graph/extraction-schema failed-run)
      "the same run shape holds once it has ended and lost its batch")
  (is (not (graph/valid? graph/extraction-schema (assoc failed-run :status :done)))
      "a status outside the vocabulary is not an extraction")
  (is (not (graph/valid? graph/extraction-schema (assoc failed-run :retryable nil)))
      "whether a run may be retried is always answered, never absent"))

(deftest only-a-terminal-run-is-finished
  (is (graph/live? live-run))
  (is (not (graph/terminal? live-run)))
  (is (graph/terminal? failed-run))
  (is (not (graph/live? failed-run)))
  (testing "every terminal status a retry can start from is terminal"
    (is (every? graph/terminal? (map #(assoc failed-run :status %) graph/terminal-statuses)))
    (is (= #{:completed :failed :cancelled} graph/terminal-statuses)))
  (testing "a cancelled run is terminal, not live"
    (is (graph/terminal? (assoc failed-run :status :cancelled)))))

(deftest elapsed-time-follows-the-clock-that-matters
  (is (= 183000 (graph/elapsed-ms failed-run 0))
      "a finished run measures to its own end, whatever the clock now says")
  (is (= 62000 (graph/elapsed-ms live-run 1792453862000))
      "a live run measures to now")
  (is (zero? (graph/elapsed-ms live-run 1792453700000))
      "a clock that disagrees with the Server cannot render a negative duration"))

(deftest coverage-is-counts-for-one-source
  (let [partial {:slots 42 :covered 30 :uncovered 12
                 :tokens {:covered 9120 :uncovered 3660}
                 :next-batch {:index 1 :of 3}
                 :state :partial}
        complete {:slots 42 :covered 42 :uncovered 0
                  :tokens {:covered 12780 :uncovered 0}
                  :next-batch nil
                  :state :complete}
        untouched {:slots 42 :covered 0 :uncovered 42
                   :tokens {:covered 0 :uncovered 12780}
                   :next-batch {:index 1 :of 4}
                   :state :pending}]
    (is (graph/valid? graph/coverage-schema partial))
    (is (graph/valid? graph/coverage-schema complete)
        "a fully covered source answers no next batch")
    (is (graph/valid? graph/coverage-schema untouched))
    (is (not (graph/valid? graph/coverage-schema
                           (assoc partial :covered [["m1" "fp"]])))
        "coverage carries counts, never a per-message list")))

(deftest the-source-kind-has-exactly-one-case
  (is (= #{:chat} graph/source-kinds))
  (is (graph/valid? graph/source-schema {:kind :chat :id "thread-1" :label "Title"}))
  (is (graph/valid? graph/source-schema {:kind :chat :id "thread-1" :label nil})
      "a Thread that was never named still has a source")
  (is (not (graph/valid? graph/source-schema {:kind :note :id "notes/a.md" :label nil}))
      "notes import is out of scope, so a note is not a source this contract admits"))

(deftest a-refusal-is-a-code-a-message-and-sometimes-a-status
  (is (graph/valid? graph/refusal-schema
                    {:code :nothing_to_extract :message "This Thread taught nothing."}))
  (is (graph/valid? graph/refusal-schema
                    {:code :graph_models_missing :message "Configure both slots."
                     :status 422}))
  (is (contains? graph/refusal-codes :already_covered))
  (is (not (graph/valid? graph/refusal-schema {:code :disk_full :message "…"}))
      "an infrastructure fault is not a refusal and has no code here"))
