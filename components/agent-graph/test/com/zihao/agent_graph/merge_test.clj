(ns com.zihao.agent-graph.merge-test
  "Exercise graph updates and replay through both the planner and the file store."
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [com.zihao.agent-graph.fold :as fold]
            [com.zihao.agent-graph.merge :as merge]
            [com.zihao.agent-graph.store :as store])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(def ^:private source "thread")

(defn- ids
  "A deterministic id generator: `n_1`, `arg_2`, …"
  []
  (let [counter (atom 0)]
    (fn [prefix] (str prefix (swap! counter inc)))))

(defn- existing-graph []
  {:nodes [{:id "n_existing0000" :name "Canonical" :statement "Canonical statement."
            :aliases [] :created-at "2026-01-01T00:00:00Z"
            :provenance [{:chat-id "older" :message-id "m0"}]}]
   :chains []})

(defn- findings []
  {:propositions [{:id "p1" :name "Reworded" :statement "Equivalent wording."
                   :aliases ["alias"] :message-id "m1"}
                  {:id "p2" :name "Conclusion" :statement "A conclusion."
                   :aliases [] :message-id "m2"}]
   :chains [{:premises ["p1"] :conclusion "p2"}]})

(defn- plan [graph verdicts options]
  (merge/plan graph (merge {:source-id source :findings (findings) :verdicts verdicts
                            :now "now" :new-id (ids)}
                           options)))

(deftest an-identity-link-merges-instead-of-creating
  (let [{:keys [nodes chains stats]}
        (plan (existing-graph) {"p1" "n_existing0000"} {})]
    (is (= 1 (:nodes stats)) "only the conclusion is new")
    (is (= 1 (:chains stats)))
    (is (= ["n_existing0000" "n_1"] (mapv :id nodes))
        "the linked proposition is written back to the stored id")
    (is (= "Reworded" (:name (first nodes)))
        "the fold keeps the first definition's name and adds the new statement")
    (is (= [{:chat-id source :message-id "m1"}] (:provenance (first nodes))))
    (testing "the appended lines fold to the merged node"
      (let [{:keys [nodes]} (fold/fold-lines (into (vec (:nodes (existing-graph))) nodes)
                                             chains)]
        (is (= 2 (count nodes)))
        (is (= "Canonical" (:name (first nodes))))
        (is (some #{"Equivalent wording." "alias"} (:aliases (first nodes))))))))

(deftest a-hallucinated-link-creates-instead-of-dangling
  (let [{:keys [nodes stats]} (plan (existing-graph) {"p1" "n_missing00000"} {})]
    (is (= 2 (:nodes stats)))
    (is (not-any? #{"n_missing00000"} (mapv :id nodes)))))

(deftest replaying-the-same-source-is-a-no-op
  (let [first-plan (plan (existing-graph) {"p1" "n_existing0000"} {})
        after-first {:nodes (into (vec (:nodes (existing-graph))) (:nodes first-plan))
                     :chains (:chains first-plan)}
        conclusion-id (:id (second (:nodes first-plan)))
        replay (plan after-first {"p1" "n_existing0000" "p2" conclusion-id} {})]
    (is (= 0 (get-in replay [:stats :nodes])))
    (is (= 0 (get-in replay [:stats :chains])))
    (is (= [] (:chains replay)))
    (testing "a replay appends no graph fact the fold would add"
      (let [before (fold/fold-lines (:nodes after-first) (:chains after-first))
            after (fold/fold-lines (into (vec (:nodes after-first)) (:nodes replay))
                                   (:chains after-first))]
        (is (= (mapv :id (:nodes before)) (mapv :id (:nodes after))))
        (is (= (count (:chains before)) (count (:chains after))))))))

(defn- shared-derivation-graph
  "`n_existing0000 -> n_c`, asserted by `by-source`."
  [by-source]
  {:nodes (into (vec (:nodes (existing-graph)))
                [{:id "n_c" :name "Conclusion" :statement "A conclusion." :aliases []
                  :created-at "2" :provenance [{:chat-id by-source :message-id "m2"}]}])
   :chains [{:id "arg_shared" :premises ["n_existing0000"] :conclusion "n_c"
             :created-at "1" :provenance [{:chat-id by-source :message-id ""}]}]})

(def ^:private resolved-verdicts
  "The Auditor linked both proposals to stored nodes."
  {"p1" "n_existing0000" "p2" "n_c"})

(deftest another-source-asserting-the-same-derivation-reuses-its-id
  (let [graph (shared-derivation-graph "other")
        {:keys [chains stats]} (plan graph resolved-verdicts {})]
    (is (= 1 (:chains stats)))
    (is (= ["arg_shared"] (mapv :id chains))
        "the same derivation keeps one id and gains a provenance line")
    (is (= [{:chat-id source :message-id ""}] (:provenance (first chains))))
    (testing "folding the second line unions the sources"
      (let [folded (fold/fold-lines [] (into (:chains graph) chains))]
        (is (= 1 (count (:chains folded))))
        (is (= #{"other" source}
               (into #{} (map :chat-id) (get-in folded [:chains 0 :provenance]))))))))

(deftest already-asserted-derivations-are-not-asserted-again
  (let [{:keys [chains]} (plan (shared-derivation-graph source) resolved-verdicts {})]
    (is (= [] chains) "this source already asserted it")))

(deftest coverage-and-the-notes-checkpoint-are-mutually-exclusive
  (let [entry {:chat-id source :fp "fp" :tokens 5 :folded-at "now"}
        chat (plan (existing-graph) {} {:coverage [entry]})
        notes (plan (existing-graph) {} {:notes? true :folded-at "now" :coverage [entry]})]
    (is (= [entry] (:coverage chat)))
    (is (nil? (:checkpoint chat)))
    (is (= [] (:coverage notes)))
    (is (= {:chat-id source :folded-at "now"} (:checkpoint notes)))))


(def ^:dynamic *store* nil)

(use-fixtures :each
  (fn [run]
    (let [dir (.toFile (Files/createTempDirectory "agent-graph-merge-"
                                                 (make-array FileAttribute 0)))]
      (try
        (binding [*store* (store/service dir)] (run))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file true)))))))

(deftest merging-through-the-store-dedupes-and-stamps-the-format
  (store/append-node! *store* "user-1" (first (:nodes (existing-graph))))
  (let [first-stats (store/merge-findings! *store* "user-1" source (findings)
                                           {"p1" "n_existing0000"}
                                           {:now "now" :new-id (ids)})
        after-first (store/data *store* "user-1")
        conclusion-id (:id (some #(when (= "Conclusion" (:name %)) %) (:nodes after-first)))]
    (is (= {:nodes 1 :chains 1 :dropped-chains nil} first-stats))
    (is (= 1 (store/ensure-format! *store* "user-1")))
    (is (= ["Canonical" "Conclusion"] (mapv :name (:nodes after-first))))
    (testing "the linked node kept its identity and gained the new phrasing"
      (is (= "Canonical" (:name (first (:nodes after-first)))))
      (is (some #{"Equivalent wording."} (:aliases (first (:nodes after-first))))))
    (testing "replaying the same source writes nothing"
      (is (= {:nodes 0 :chains 0 :dropped-chains nil}
             (store/merge-findings! *store* "user-1" source (findings)
                                    {"p1" "n_existing0000" "p2" conclusion-id}
                                    {:now "later" :new-id (ids)}))))
    (is (= (mapv :id (:nodes after-first))
           (mapv :id (:nodes (store/data *store* "user-1"))))
        "a replay adds nothing the fold would treat as a new node")
    (testing "the wire is still account camelCase"
      (let [raw (slurp (io/file (store/graph-directory *store* "user-1") "nodes.jsonl")
                       :encoding "UTF-8")]
        (is (.contains raw "\"createdAt\""))
        (is (.contains raw "\"chatId\""))
        (is (not (.contains raw "\"created_at\"")))))))

(deftest a-redundant-route-does-not-change-existing-evidence
  (let [base {:id "arg_ab" :premises ["n_a"] :conclusion "n_b" :created-at "1"
              :provenance [{:chat-id "older" :message-id ""}]}
        existing {:id "arg_bc" :premises ["n_b"] :conclusion "n_c" :created-at "2"
                  :provenance [{:chat-id "older" :message-id ""}]}]
    (doseq [node [{:id "n_a" :name "A" :statement "A" :aliases [] :created-at "1"
                   :provenance [{:chat-id "older" :message-id ""}]}
                  {:id "n_b" :name "B" :statement "B" :aliases [] :created-at "1"
                   :provenance [{:chat-id "older" :message-id ""}]}
                  {:id "n_c" :name "C" :statement "C" :aliases [] :created-at "1"
                   :provenance [{:chat-id "older" :message-id ""}]}]]
      (store/append-node! *store* "user-1" node))
    (store/append-chain! *store* "user-1" base)
    (store/append-chain! *store* "user-1" existing)
    (let [stats (store/merge-findings!
                 *store* "user-1" source
                 {:propositions [] :chains [{:premises ["n_a"] :conclusion "n_c"}]}
                 {} {:now "now" :new-id (ids)})]
      (is (= 1 (:dropped-chains stats)) "-a->c is already derivable as -a->b->c")
      (is (= ["arg_ab" "arg_bc"] (mapv :id (store/chains *store* "user-1")))))))
