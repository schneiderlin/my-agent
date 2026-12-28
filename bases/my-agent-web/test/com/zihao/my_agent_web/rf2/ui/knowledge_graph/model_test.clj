(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.model :as model]))

(deftest persisted-settings-are-sanitized
  (let [settings (model/sanitize-settings
                  {:node-size 99
                   :regions {:enabled? false :padding 999 :opacity -1}
                   :physics {:node-repulsion -320 :depth-anchor :radial}})]
    (is (= 6 (:node-size settings)))
    (is (false? (get-in settings [:regions :enabled?])))
    (is (= 96 (get-in settings [:regions :padding])))
    (is (= 0.05 (get-in settings [:regions :opacity])))
    (is (= -320 (get-in settings [:physics :node-repulsion])))
    (is (= :radial (get-in settings [:physics :depth-anchor])))
    (testing "missing values retain safe defaults"
      (is (= (:edge-width model/default-settings) (:edge-width settings)))
      (is (= (get-in model/default-settings [:physics :edge-length])
             (get-in settings [:physics :edge-length]))))))

(deftest proposition-search-is-case-insensitive
  (let [nodes [{:id "n1" :name "Event Loop" :statement "Runs queued tasks."}
               {:id "n2" :name "Frame budget" :statement "Rendering stays responsive."}]]
    (is (= #{"n1"} (model/matching-node-ids nodes " event ")))
    (is (= #{"n2"} (model/matching-node-ids nodes "RESPONSIVE")))
    (is (nil? (model/matching-node-ids nodes "  ")))))

(deftest selected-node-projects-thread-and-file-sources
  (let [snapshot {:propositions
                  [{:id "n1"
                    :name "Event loop"
                    :provenance [{:chat-id "thread-1" :message-id "thread-1/0/4/assistant"}
                                 {:chat-id "thread-1"}
                                 {:chat-id "notes/runtime.md" :message-id "line-8"}
                                 {:chat-id "imported" :message-id "m1"}]}]
                  :sessions {"thread-1" "Runtime lesson"}
                  :file-sources {"notes/runtime.md" "Runtime notes"}}
        selected (model/selected-node-model snapshot "n1")]
    (is (= [{:id "thread-1" :label "Runtime lesson"
             :target {:thread-id "thread-1" :row-id "thread-1/0/4/assistant"}}
            {:id "thread-1" :label "Runtime lesson" :target {:thread-id "thread-1"}}
            {:id "notes/runtime.md" :label "Runtime notes"}
            {:id "imported" :label "imported"}]
           (:sources selected)))))

(deftest runtime-snapshot-state-is-total
  (is (= :loading (:state (model/runtime-model nil))))
  (let [state (model/loaded nil {:propositions [{:id "n1"}]})
        runtime (model/runtime-model state)]
    (is (= :ready (:state runtime)))
    (is (= [{:id "n1"}] (get-in runtime [:snapshot :propositions])))
    (is (= [] (get-in runtime [:snapshot :chains])))
    (is (= {} (get-in runtime [:snapshot :sessions]))))
  (is (= :error
         (:state (model/runtime-model
                  (model/load-failed nil {:message "offline"}))))))

(deftest graph-and-thread-read-the-same-activity
  (let [live {:id "new" :source {:id "a"} :status "running" :batch {:index 2 :of 4}}
        old {:id "old" :source {:id "a"} :status "failed" :retryable true}
        other {:id "other" :source {:id "b"} :status "completed"}
        rows [live other old]
        panel (model/activity-model {:extractions rows})]
    (is (= [live] (:runs panel)))
    (is (empty? (:failures panel)))
    (is (= {:id "new" :status "running"} (model/thread-run rows "a")))
    (is (= {:id "other" :status "completed"} (model/thread-run rows "b")))
    (is (nil? (model/thread-run rows "c")))
    (is (:loading? (model/activity-model nil)))
    (is (false? (:loading? (model/activity-model {:extractions []}))))))

(deftest only-the-latest-failure-per-source-is-actionable
  (let [failed {:id "retry" :source {:id "a" :label "Shared title"} :status "failed"}
        other (-> failed (assoc :id "other") (assoc-in [:source :id] "b"))
        old (-> failed (assoc :id "original") (assoc-in [:source :label] "Before rename"))
        rows [failed other old]]
    (is (= [failed other] (:failures (model/activity-model {:extractions rows}))))
    (doseq [status ["completed" "cancelled"]]
      (let [latest (assoc failed :id "last" :status status)
            panel (model/activity-model {:extractions (cons latest rows)})]
        (is (empty? (:runs panel)))
        (is (= [other] (:failures panel)))))))

(deftest only-visible-consumers-keep-activity-live
  (let [rows [{:source {:id "a"} :status "running"}
              {:source {:id "b"} :status "failed"}]]
    (is (< 0 (model/poll-delay #{:graph} rows) (model/poll-delay #{:graph} [])))
    (is (= (model/poll-delay #{:graph} rows) (model/poll-delay #{"a" "b"} rows)))
    (is (nil? (model/poll-delay #{"b"} rows)))
    (is (nil? (model/poll-delay #{} rows)))))

(deftest extraction-progress-projects-real-stages-and-time
  (let [run {:phase "auditing"
             :started-at 1000
             :stage-turns 1
             :stages {:extractor {:model "extract-model" :steps [{} {}]}
                     :auditor {:model "audit-model" :steps [{} {} {}]}}}]
    (is (= :audit (model/extraction-phase run)))
    (is (= [:complete :active :pending]
           (mapv #(model/phase-state run %) model/extraction-phases)))
    (is (= {:phase :audit :model "audit-model" :turns 1}
           (model/stage-summary run)))
    (is (= 92000 (model/elapsed-ms 1000 93000)))
    (is (= "1m 32s" (model/format-duration 92000)))))

(deftest snapshot-refresh-compares-versions-even-on-the-first-status
  (let [graph (model/loaded nil {:graph-revision "a"})]
    (is (model/should-refresh-snapshot? graph "b"))
    (is (not (model/should-refresh-snapshot? graph "a")))
    (is (not (model/should-refresh-snapshot? graph nil)))
    (is (not (model/should-refresh-snapshot? (assoc graph :request-id 3) "b")))))

(deftest active-runs-auto-open-extractions-only-before-dismissal
  (is (model/should-auto-open-extractions? false false 1))
  (is (not (model/should-auto-open-extractions? true false 1)))
  (is (not (model/should-auto-open-extractions? false true 1)))
  (is (not (model/should-auto-open-extractions? false false 0))))
