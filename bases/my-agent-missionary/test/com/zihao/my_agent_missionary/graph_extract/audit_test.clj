(ns com.zihao.my-agent-missionary.graph-extract.audit-test
  "The audit's contract: the Auditor sees the proposed propositions and nothing
   else and can use its read tools until it submits verdicts."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-missionary.graph-extract.audit :as audit]
            [com.zihao.my-agent-missionary.graph-extract.support :as support]
            [com.zihao.cell-missionary.interface :as cell]
            [missionary.core :as m]))

(def run-id "run-1")

(def coverage
  (support/coverage {:index 1 :of 2 :covered 0 :uncovered 2}))

(def findings
  {:propositions [{:id "p1" :name "Event loop"
                   :statement "JavaScript runs callbacks from a queue."
                   :message-id "thread-runtime/0/0/assistant"}
                  {:id "p2" :name "Microtask priority"
                   :statement "Microtasks run before timers."}]
   :chains [{:premises ["p1"] :conclusion "p2"}]})

(defn- tool-call
  [id name args]
  {:id id :name name :args args})

(defn- answer
  [turn & {:keys [text tool-calls]}]
  (cond-> {:model "auditor-model" :steps [{:turn turn}]}
    text (assoc :text text)
    tool-calls (assoc :tool-calls (vec tool-calls))))

(defn- scripted
  "The Auditor answers `answers` in order, one per turn."
  [& answers]
  (let [remaining (atom (vec answers))]
    (fn [_n]
      (let [next-answer (first @remaining)]
        (swap! remaining subvec 1)
        next-answer))))

(defn- run
  "One audit over a scripted Auditor, with the read tools recording their calls."
  [answers & {:keys [tools]}]
  (let [[reports report!] (support/reporter)
        turn (atom 0)
        requests (atom [])
        tool-calls (atom [])
        tools (or tools
                  {:search-propositions (fn [{:keys [query]}]
                                          (swap! tool-calls conj [:search query])
                                          {:propositions [{:id "n_stored" :name "Event loop"
                                                           :statement "A queue of callbacks."
                                                           :source "thread-old"}]})
                   :read-proposition (fn [id]
                                       (swap! tool-calls conj [:read id])
                                       {:id id :name "Event loop"})})
        resources {:auditor (fn [request]
                              (swap! requests conj request)
                              (answers (swap! turn inc)))
                   :graph-tools tools
                   :cancelled? (atom false)
                   :extractions report!}]
    {:result (m/? (cell/task audit/cell resources
                                   {:run-id run-id :coverage coverage :findings findings}))
     :requests @requests
     :tool-calls @tool-calls
     :reports @reports}))

(deftest a-search-then-an-answer-decides-identity
  (let [{:keys [result requests tool-calls reports]}
        (run (scripted (answer 1 :tool-calls [(tool-call "c1" "search_propositions"
                                                         {"query" "event loop"})])
                       (answer 2 :text (json/write-str {"verdicts" {"p1" "n_stored"}}))))]
    (is (= {:search "event loop"} (into {} (take 1 tool-calls)))
        "the model's call reaches the injected read tool with keyword arguments")
    (is (= {"p1" "n_stored"} (:verdicts result))
        "the verdict maps a proposed id to the stored node the graph already holds")
    (is (= {:model "auditor-model" :steps [{:turn 1} {:turn 2}]} (:auditor-stage result))
        "the stage reports the model and every turn the audit took")
    (testing "the tool result goes back to the model as the next thing it reads"
      (is (= 2 (count requests)))
      (let [messages (:messages (second requests))]
        (is (= [:user :assistant :tool] (mapv :role messages)))
        (is (str/includes? (:text (last messages)) "n_stored"))))
    (testing "each completed round reports only its own usage"
      (is (= [[run-id {:phase :auditing :batch {:index 1 :of 2} :stage :auditor}]
              [run-id {:phase :auditing :batch {:index 1 :of 2} :stage :auditor
                       :model "auditor-model" :steps [{:turn 1}] :tool-requests 1}]
              [run-id {:phase :auditing :batch {:index 1 :of 2} :stage :auditor
                       :model "auditor-model" :steps [{:turn 2}]}]]
             reports)))))

(deftest the-auditor-sees-the-propositions-and-nothing-else
  (let [{:keys [requests]}
        (run (scripted (answer 1 :text (json/write-str {"verdicts" {}}))))
        request (first requests)
        text (apply str (map :text (:messages request)))]
    (is (str/includes? text "Event loop"))
    (is (str/includes? text "JavaScript runs callbacks from a queue.")
        "the propositions go over as they were proposed")
    (is (not (str/includes? text "TEACHER"))
        "the passages the propositions were read from never reach the Auditor")
    (is (not (str/includes? text "premises"))
        "the derivations never reach the Auditor: it decides identity, not relations")
    (is (= ["search_propositions" "read_proposition"]
           (mapv :name (:tools request)))
        "the read tools are declared at the graph level, not hidden in the transport")))

(deftest verdicts-after-four-tool-rounds-still-count
  (let [{:keys [result requests]}
        (run (fn [turn]
               (if (< turn 5)
                 (answer turn :tool-calls [(tool-call (str "c" turn) "read_proposition"
                                                      {:id (str "n_" turn)})])
                 (answer turn :text (json/write-str {:verdicts {:p1 "n_4"}})))))]
    (is (= "c4" (:id (last (:messages (last requests))))))
    (is (= {"p1" "n_4"} (:verdicts result)))
    (is (= [1 2 3 4 5] (mapv :turn (get-in result [:auditor-stage :steps]))))))

(deftest a-verdict-about-something-it-was-not-asked-is-refused
  (let [{:keys [result]}
        (run (scripted (answer 1 :text (json/write-str {"verdicts" {"p9" "n_stored"}}))))]
    (is (= :audit_failed (get-in result [:refusal :code])))
    (is (str/includes? (get-in result [:refusal :message]) "p9"))))

(deftest an-unknown-tool-is-data-the-model-can-correct
  (let [{:keys [result requests]}
        (run (scripted (answer 1 :tool-calls [(tool-call "c1" "delete_everything" {})])
                       (answer 2 :text (json/write-str {"verdicts" {"p2" "n_stored"}}))))]
    (is (= {"p2" "n_stored"} (:verdicts result))
        "a mistaken tool call costs a turn, not the run")
    (is (str/includes? (get-in (second requests) [:messages 2 :text])
                       "No tool named delete_everything"))))

(deftest a-partly-answered-audit-leaves-the-rest-to-the-merge
  (let [{:keys [result]}
        (run (scripted (answer 1 :text (json/write-str {"verdicts" {"p1" "n_stored"}}))))]
    (is (= {"p1" "n_stored"} (:verdicts result))
        "a proposition with no verdict is one the merge creates, not a failed audit")))
