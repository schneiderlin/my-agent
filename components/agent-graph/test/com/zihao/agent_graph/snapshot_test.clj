(ns com.zihao.agent-graph.snapshot-test
  "Browser graph projections for small synthetic graphs."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-graph.snapshot :as snapshot]))

(defn- node [id name chat-id]
  {:id id :name name :statement name :aliases [] :created-at id
   :provenance [{:chat-id chat-id :message-id "m1"}]})

(deftest prober-sees-birth-sessions-and-proposition-names-only
  (let [data (graph/fold-lines [(node "z" "Zebra" "chat") (node "a" "Alfa" "chat")
                               (assoc (node "a" "Alias" "notes") :statement "Private statement")
                               (node "b" "Beta" "notes") (node "c" "Gamma" "deleted")] [])
        chats {"chat" {:title "Lesson" :created-at "2026-01-01" :activity-at "2026-03-01"}}
        files {"notes" {:file-path "chapter.md" :imported-at "2026-02-01"}}]
    (is (= [["chat" "Lesson" "chat" 2] ["notes" "chapter.md" "file" 1] ["deleted" "deleted" "file" 1]]
           (mapv (juxt :id :name :kind :propositions) (graph/birth-sessions data chats files))))
    (is (= ["Alfa" "Zebra"] (graph/birth-proposition-names data "chat")))
    (is (= ["Beta"] (graph/birth-proposition-names data "notes")))
    (is (= [] (graph/birth-proposition-names data "other")))))

(defn- chain
  ([id premises conclusion] (chain id premises conclusion "lesson"))
  ([id premises conclusion chat-id]
   {:id id :premises premises :conclusion conclusion :created-at id
    :provenance [{:chat-id chat-id :message-id "m1"}]}))

(deftest a-joint-derivation-becomes-its-own-node
  (let [graph {:nodes [(node "n_a" "A" "lesson")
                       (node "n_b" "B" "lesson")
                       (node "n_c" "C" "lesson")]
               :chains [(chain "arg_joint" ["n_a" "n_b"] "n_c")]}
        modeled (snapshot/model graph {:thread-labels {"lesson" "Runtime lesson"}})]
    (testing "propositions stay the stored truth; the implication is presentation"
      (is (= ["n_a" "n_b" "n_c"] (mapv :id (:propositions modeled))))
      (is (= ["n_a" "n_b" "n_c" "arg_joint"] (mapv :id (:nodes modeled))))
      (let [implication (peek (:nodes modeled))]
        (is (= "⟹" (:name implication)))
        (is (= "A, B → C" (:statement implication)))
        (is (= "lesson" (:chat-id (first (:provenance implication)))))))
    (testing "a hyperedge is drawn as ordinary edges through the implication node"
      (is (= [{:from "n_a" :to "arg_joint"}
              {:from "n_b" :to "arg_joint"}
              {:from "arg_joint" :to "n_c"}] (:edges modeled)))
      (is (= [{:from "n_a" :to "n_c"} {:from "n_b" :to "n_c"}]
             (:logical-edges modeled)))
      (is (= [{:id "arg_joint" :premises ["n_a" "n_b"] :conclusion "n_c"}]
             (:imp-links modeled))))
    (testing "one source labels the session, its nodes, and its cluster"
      (is (= {"lesson" "Runtime lesson"} (:sessions modeled)))
      (is (= {} (:file-sources modeled)))
      (is (= {"n_a" ["lesson"] "n_b" ["lesson"] "n_c" ["lesson"] "arg_joint" ["lesson"]}
             (:node-sessions modeled)))
      (is (= [{:id "lesson" :label "Runtime lesson"
               :members ["arg_joint" "n_a" "n_b" "n_c"]}]
             (:clusters modeled))))
    (testing "layout is the browser's business, so it is never part of the model"
      (is (not (contains? modeled :positions))))))

(deftest a-single-premise-derivation-is-a-plain-edge
  (let [graph {:nodes [(node "n_1" "One" "lesson") (node "n_2" "Two" "lesson")]
               :chains [(chain "arg_1" ["n_1"] "n_2")]}
        modeled (snapshot/model graph {})]
    (is (= ["n_1" "n_2"] (mapv :id (:nodes modeled))))
    (is (= [{:from "n_1" :to "n_2"}] (:edges modeled)))
    (is (= [{:from "n_1" :to "n_2"}] (:logical-edges modeled)))
    (is (= [] (:imp-links modeled)))
    (is (= [] (:clusters modeled)) "two nodes are not a cluster")))

(deftest a-derivation-with-a-missing-endpoint-is-not-drawn
  (let [graph {:nodes [(node "n_1" "One" "lesson")]
               :chains [(chain "arg_dead" ["n_1"] "n_gone")
                        (chain "arg_half" ["n_missing" "n_1"] "n_1")]}
        modeled (snapshot/model graph {})]
    (is (= [] (:edges modeled)))
    (is (= [] (:logical-edges modeled)))
    (is (= [] (:imp-links modeled)))
    (is (= 2 (count (:chains modeled))) "a dead derivation is still stored truth")))

(deftest a-notes-source-labels-with-its-file-path
  (let [graph {:nodes [(node "n_1" "One" "src_a")
                       (node "n_2" "Two" "src_a")
                       (node "n_3" "Three" "src_a")]}
        modeled (snapshot/model graph
                                 {:sources {"src_a" {:id "src_a" :file-path "notes/a.md"}}})]
    (is (= {"src_a" "notes/a.md"} (:file-sources modeled)))
    (is (= {} (:sessions modeled)))
    (is (= {"n_1" ["src_a"] "n_2" ["src_a"] "n_3" ["src_a"]} (:node-sessions modeled)))
    (is (= [{:id "src_a" :label "notes/a.md" :members ["n_1" "n_2" "n_3"]}]
           (:clusters modeled)))))

(deftest clusters-are-largest-first-and-unknown-sources-have-no-label
  (let [graph {:nodes (into [(node "s1_a" "a" "src_1") (node "s1_b" "b" "src_1")
                             (node "s1_c" "c" "src_1") (node "s1_d" "d" "src_1")]
                            [(node "s2_a" "a" "src_2") (node "s2_b" "b" "src_2")
                             (node "s2_c" "c" "src_2")])
               :chains []}
        modeled (snapshot/model graph {})]
    (is (= ["src_1" "src_2"] (mapv :id (:clusters modeled))))
    (is (nil? (:label (first (:clusters modeled))))
        "a source with neither a thread nor a file record keeps its id as label")
    (is (= {} (:node-sessions modeled))
        "a node whose only sources are unlabeled still draws, without a source row")))

(deftest the-wire-body-uses-the-api-spelling-and-keeps-data-keys
  (let [graph {:nodes [(node "n_1" "One" "src_a")
                       (node "n_2" "Two" "src_a")
                       (node "n_3" "Three" "src_a")]
               :chains [(chain "arg_1" ["n_1" "n_2"] "n_3" "src_a")]}
        body (snapshot/wire (snapshot/model graph
                                             {:sources {"src_a" {:id "src_a"
                                                                 :file-path "notes/a.md"}}}))]
    (is (contains? body "logical_edges"))
    (is (contains? body "imp_links"))
    (is (contains? body "file_sources"))
    (is (contains? body "node_sessions"))
    (testing "id-keyed maps keep their data keys, as the browser decoder requires"
      (is (= {"src_a" "notes/a.md"} (get body "file_sources")))
      (is (= {"n_1" ["src_a"] "n_2" ["src_a"] "n_3" ["src_a"] "arg_1" ["src_a"]}
             (get body "node_sessions"))))
    (testing "ordinary field names are snake_case"
      (is (= "src_a" (get-in body ["propositions" 0 "provenance" 0 "chat_id"])))
      (is (= {"from" "n_1" "to" "arg_1"} (get-in body ["edges" 0])))
      (is (not (contains? body "file-sources"))))))
