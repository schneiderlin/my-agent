(ns com.zihao.my-agent-missionary.graph-extract.merge-test
  "The merge's contract: it is the only writer of graph data, it advances the
   coverage checkpoint in that same write, and it answers the one boolean the
   orchestrator loops on."
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.my-agent-missionary.graph-extract.merge :as merge]
            [com.zihao.my-agent-missionary.graph-extract.support :as support]
            [com.zihao.cell-missionary.interface :as cell]
            [missionary.core :as m]))

(def user-id "user-1")
(def source-id "thread-runtime")

(def at-ms 1792453800000)
(def at "2026-10-19T23:50:00Z")

(def source
  (support/source source-id "JavaScript runtime foundations"))

(def batch
  [(support/slot (str source-id "/0/0/assistant") "The event loop is a queue.")
   (support/slot (str source-id "/0/1/assistant") "Microtasks run before timers.")])

(def proposal
  {:propositions [{:id "p1" :name "Event loop"
                   :statement "JavaScript runs callbacks from a queue."
                   :aliases ["event-loop"] :message-id (str source-id "/0/0/assistant")}
                  {:id "p2" :name "Microtask priority"
                   :statement "Microtasks run before timers."
                   :message-id (str source-id "/0/1/assistant")}]
   :chains [{:premises ["p1"] :conclusion "p2"}]})

(defn- run
  [graph-resource coverage & {:keys [findings verdicts user-id clock]}]
  (let [[reports report!] (support/reporter)
        ids (atom 0)]
    {:result (m/? (cell/task merge/cell
                                   {:graph graph-resource
                                    :extractions report!
                                    :clock (or clock (constantly at-ms))
                                    :new-id (fn [prefix] (str prefix (swap! ids inc)))}
                                   {:run-id "run-1"
                                    :user-id (or user-id "user-1")
                                    :source source
                                    :coverage coverage
                                    :batch batch
                                    :findings (or findings proposal)
                                    :verdicts (or verdicts {})}))
     :reports @reports}))

(deftest a-batch-becomes-graph-data-and-coverage-in-one-write
  (support/with-store
    (fn [graph-resource]
      (let [{:keys [result reports]}
            (run graph-resource (support/coverage {:index 1 :of 2 :covered 0 :uncovered 2}))
            data (graph/graph-data (:store graph-resource) user-id)
            entries (graph/coverage (:store graph-resource) user-id)]
        (is (= {:nodes 2 :chains 1} (select-keys (:merge-stats result) [:nodes :chains])))
        (is (= ["Event loop" "Microtask priority"] (mapv :name (:nodes data)))
            "the propositions are in the account's graph folder")
        (is (= [source-id source-id] (mapv :chat-id (mapcat :provenance (:nodes data))))
            "provenance names the Thread the propositions were read from")
        (is (= (map :fp batch) (map :fp entries))
            "coverage for the batch's messages is written with the same lines, so the
             next run resumes after them")
        (is (= [at at] (mapv :folded-at entries))
            "the timestamps are the injected clock's, not the machine's")
        (is (= [at] (distinct (map :created-at (:nodes data)))))
        (is (true? (:remaining? result))
            "one batch of two leaves more to extract")
        (is (= [[:run-1 {:phase :merging :batch {:index 1 :of 2}}]]
               (mapv (fn [[run-id report]] [(keyword run-id) report]) reports))
            "the run hears the merging phase before the write")))))

(deftest the-last-batch-ends-the-loop
  (support/with-store
    (fn [graph-resource]
      (let [{:keys [result]}
            (run graph-resource (support/coverage {:index 3 :of 3 :covered 4 :uncovered 2}))]
        (is (false? (:remaining? result)))))))

(deftest an-audited-identity-reuses-the-stored-node
  (support/with-store
    (fn [graph-resource]
      (graph/append-node! (:store graph-resource) user-id
                          {:id "n_stored" :name "Event loop"
                           :statement "Callbacks run from a queue." :aliases []
                           :created-at at :provenance [{:chat-id "thread-old" :message-id ""}]})
      (let [{:keys [result]} (run graph-resource
                                  (support/coverage {:index 1 :of 2 :covered 0 :uncovered 2})
                                  :verdicts {"p1" "n_stored"})
            data (graph/graph-data (:store graph-resource) user-id)]
        (is (= 1 (:nodes (:merge-stats result)))
            "only the proposition the Auditor did not place creates a node")
        (is (= #{"n_stored" "n_1"} (into #{} (map :id) (:nodes data)))
            "the stored node keeps its id, and the chain keys off it")))))

(deftest a-store-failure-is-not-a-refusal
  (support/with-store
    (fn [graph-resource]
      (let [error (try
                    (run graph-resource
                         (support/coverage {:index 1 :of 2 :covered 0 :uncovered 2})
                         :user-id "../escape")
                    nil
                    (catch clojure.lang.ExceptionInfo error error))]
        (is (= :invalid_user_id (:code (ex-data error)))
            "an unusable account id is infrastructure: it escapes to the seam, which
             reports a failed run, instead of becoming a product answer")))))
