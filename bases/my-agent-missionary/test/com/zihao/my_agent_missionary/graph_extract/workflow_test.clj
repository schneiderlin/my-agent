(ns com.zihao.my-agent-missionary.graph-extract.workflow-test
  "Exercise resumable batch extraction through the composed Cell."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [com.zihao.my-agent-missionary.graph-extract.support :as support]
            [com.zihao.my-agent-missionary.graph-extract.workflow :as workflow]
            [missionary.core :as m]))

(def user-id "user-1")
(def source-id "thread-runtime")

(def messages
  "Three messages whose sizes batch as [[m1 m2] [m3]]: the first two fit one
   batch's 4096-token budget together, the third does not fit with them."
  [{:id (str source-id "/0/0/assistant") :chars 12000}
   {:id (str source-id "/0/1/assistant") :chars 4000}
   {:id (str source-id "/1/0/assistant") :chars 12000}])

(defn- extractor
  "The Extractor's two answers: one proposal per batch, keyed by the message the
   passage came from."
  [calls]
  (fn [request]
    (let [batch (swap! calls inc)
          text (get-in request [:messages 0 :text])]
      {:model "extractor-model"
       :steps [{:batch batch}]
       :text (json/write-str
              (if (= 1 batch)
                {:propositions [{:id "p1" :name "Event loop"
                                 :statement "JavaScript runs callbacks from a queue."
                                 :message-id (str source-id "/0/0/assistant")}
                                {:id "p2" :name "Microtask priority"
                                 :statement "Microtasks run before timers."
                                 :message-id (str source-id "/0/1/assistant")}]
                 :chains [{:premises ["p1"] :conclusion "p2"}]}
                (let [digest (json/read-str (first (filter #(str/starts-with? % "{") (str/split-lines text)))
                                            :key-fn keyword)
                      prior (get-in digest [:chains 0 :conclusion])]
                  (is (= ["Event loop" "Microtask priority"] (mapv :name (:nodes digest))))
                  {:propositions [{:id "p3" :name "Timer ordering"
                                   :statement "Timers run after the queue drains."
                                   :message-id (str source-id "/1/0/assistant")}]
                   :chains [{:premises [prior] :conclusion "p3"}]})))})))

(defn- resources
  [graph-resource reports]
  (let [calls (atom 0)]
    {:sources (fn [_user-id _source-id]
                {:title "JavaScript runtime foundations"
                 :items (mapv (fn [{:keys [id chars]}]
                                (support/assistant-item id (support/text chars)))
                              messages)})
     :graph graph-resource
     :extractor (extractor calls)
     :cancelled? (atom false)
     :auditor (fn [_request]
                {:model "auditor-model"
                 :steps [{}]
                 :text (json/write-str {"verdicts" {}})})
     :graph-tools {:search-propositions (fn [_] {:propositions []})
                   :read-proposition (fn [_] nil)}
     :extractions (fn [run-id report] (swap! reports conj [run-id report]))
     :clock (constantly 1792453800000)
     :new-id (fn [prefix] (str prefix (swap! calls inc)))}))

(deftest two-runs-cover-one-thread-batch-by-batch
  (support/with-store
    (fn [graph-resource]
      (let [reports (atom [])
            resources (resources graph-resource reports)
            start {:run-id "run-1" :user-id user-id
                   :source (support/source source-id nil)}
            first-run (m/? (cell-workflow/step workflow/cell resources start))]
        (testing "the first run takes the oldest batch of two"
          (is (= {:index 1 :of 2} (get-in first-run [:coverage :next-batch])))
          (is (= {:nodes 2 :chains 1}
                 (select-keys (:merge-stats first-run) [:nodes :chains])))
          (is (true? (:remaining? first-run))))
        (testing "the phases of that run were reported, in order"
          (is (every? #(= "run-1" (first %)) @reports)
              "every report names the run it belongs to")
          (is (= [{:phase :extracting :batch {:index 1 :of 2} :stage :extractor}
                  {:phase :extracting :batch {:index 1 :of 2} :stage :extractor
                   :model "extractor-model" :steps [{:batch 1}]}
                  {:phase :auditing :batch {:index 1 :of 2} :stage :auditor}
                  {:phase :auditing :batch {:index 1 :of 2} :stage :auditor
                   :model "auditor-model" :steps [{}]}
                  {:phase :merging :batch {:index 1 :of 2}}]
                 (mapv second @reports))))
        (let [second-run (m/? (cell-workflow/step workflow/cell resources start))]
          (testing "the second run resumes after the covered messages and ends the loop"
            (is (= {:index 1 :of 1} (get-in second-run [:coverage :next-batch]))
                "only the uncovered message is left, and it is one batch")
            (is (= {:nodes 1 :chains 1}
                   (select-keys (:merge-stats second-run) [:nodes :chains]))
                "the Auditor placed nothing, so the one proposal created a node")
            (is (false? (:remaining? second-run))))
          (testing "the account folder holds both batches"
            (let [data (graph/graph-data (:store graph-resource) user-id)
                  entries (graph/coverage (:store graph-resource) user-id)]
              (is (= ["Event loop" "Microtask priority" "Timer ordering"]
                     (mapv :name (:nodes data))))
              (is (= 2 (count (:chains data))))
              (is (= [(get-in data [:nodes 1 :id])] (get-in data [:chains 1 :premises])))
              (is (= (map :fp (map #(support/slot (:id %) (support/text (:chars %))) messages))
                     (map :fp entries))
                  "every message of the Thread recorded its coverage")))
          (testing "a third run of a covered Thread ends before any model is called"
            (let [before (count @reports)
                  third-run (m/? (cell-workflow/step workflow/cell resources start))]
              (is (= :already_covered (get-in third-run [:refusal :code])))
              (is (nil? (:merge-stats third-run)))
              (is (= before (count @reports))
                  "the refusing run reported nothing: no phase began"))))))))

(deftest a-passage-with-no-new-ideas-advances-coverage-without-audit
  (support/with-store
    (fn [graph-resource]
      (let [resources (assoc (resources graph-resource (atom []))
                             :extractor (constantly {:model "m" :steps []
                                                     :text "{\"propositions\":[],\"chains\":[]}"})
                             :auditor (fn [_] (throw (ex-info "No identities to check" {}))))
            input {:run-id "run" :user-id user-id :source (support/source source-id nil)}
            result (m/? (cell-workflow/step workflow/cell resources input))]
        (is (true? (:remaining? result)))
        (is (= 2 (count (graph/coverage (:store graph-resource) user-id))))
        (is (empty? (:nodes (graph/graph-data (:store graph-resource) user-id))))))))
