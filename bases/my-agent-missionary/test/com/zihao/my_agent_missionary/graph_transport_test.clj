(ns com.zihao.my-agent-missionary.graph-transport-test
  "The production seams, tested where the logic lives: the Thread read projects the
   transcript the browser reads, the Auditor's tools only read the folded graph, and
   the cell-to-journal conversion is the one place the two shapes meet."
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.graph-transport :as transport])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

;; ── the Thread read ─────────────────────────────────────────────────────────

(deftest a-thread-reads-as-its-transcript-rows-and-title
  (let [turn {:status :completed
              :user-messages [{:text "why?"}]
              :rounds {0 {:status :completed :result {:text "Because the queue drains."}}
                       1 {:status :completed :result {:text ""}}}}]
    (with-redefs [session/load-session (fn [_ id]
                                         (is (= "thread-runtime" id))
                                         {:state {:turns {0 turn}}})]
      (let [read (transport/sources
                   {:db :unused
                    :sessions {:metadata-for (fn [_ _] {:summary {:title "Runtime"}})}})
            {:keys [title items]} (read "user-1" "thread-runtime")]
        (is (= "Runtime" title))
        (is (= [:user :assistant :assistant] (mapv :type items)))
        (is (= ["thread-runtime/0/user/0" "thread-runtime/0/0/assistant"
                "thread-runtime/0/1/assistant"]
               (mapv :id items))
            "the rows carry the transcript's own ids, which coverage fingerprints embed")
        (is (= "Because the queue drains." (:content (second items))))
        (testing "a Thread this account does not own answers nothing"
          (let [foreign (transport/sources
                          {:db :unused
                           :sessions {:metadata-for (fn [_ _]
                                                     (throw (ex-info "Unknown user session"
                                                                     {:code :session_not_found})))}})]
            (is (nil? (foreign "user-1" "someone-elses")))))))))

;; ── the Auditor's graph ─────────────────────────────────────────────────────

(deftest graph-tools-read-the-folded-graph-and-never-write
  (let [root (.toFile (Files/createTempDirectory "graph-tools" (make-array FileAttribute 0)))]
    (try
      (let [store (graph/open-store root)]
        (doseq [[id name statement aliases]
                [["n_1" "Event loop" "JavaScript runs callbacks from a queue." []]
                 ["n_2" "Microtask priority" "Microtasks run before timers." ["microtask order"]]]]
          (graph/append-node! store "user-1"
                              {:id id :name name :statement statement :aliases aliases
                               :created-at "2026-10-19T23:50:00Z"
                               :provenance [{:chat-id "thread-old" :message-id ""}]}))
        (let [tools ((transport/graph-tools {:store store
                                             :titles (fn [_] {"thread-old" "Old lesson"})})
                     "user-1")
              search (:search-propositions tools)
              read (:read-proposition tools)]
          (testing "search matches a name, a statement or an alias"
            (is (= ["n_1"] (mapv :id (:propositions (search {:query "queue"})))))
            (is (= ["n_2"] (mapv :id (:propositions (search {:query "timers"})))))
            (is (= ["n_2"] (mapv :id (:propositions (search {:query "microtask order"})))))
            (is (= [] (:propositions (search {:query "nothing here"})))))
          (testing "a match names where it was born"
            (is (= {:id "n_1" :name "Event loop"
                    :statement "JavaScript runs callbacks from a queue."
                    :source "Old lesson"}
                   (first (:propositions (search {:query "event"}))))))
          (testing "the limit is bounded by what a model may ask for"
            (is (= 1 (count (:propositions (search {:query "" :limit 1}))))))
          (testing "one proposition reads by id, and an unknown id is nothing"
            (is (= ["microtask order"] (:aliases (read "n_2"))))
            (is (nil? (read "n_missing"))))))
      (finally (doseq [file (reverse (file-seq root))] (io/delete-file file true))))))

;; ── the cell-to-journal conversion ──────────────────────────────────────────

(deftest a-tool-round-trip-survives-the-conversion
  (let [messages [{:role :user :text "Proposed propositions: []"}
                  {:role :assistant :text "Looking." :tool-calls [{:id "c1" :name "search_propositions"
                                                                   :args {:query "event loop"}}]}
                  {:role :tool :id "c1" :name "search_propositions"
                   :text "{\"propositions\":[]}"}]
        journal (transport/journal-messages messages)]
    (is (= [:user :assistant :tool] (mapv :role journal)))
    (is (= "Proposed propositions: []" (:text (first journal))))
    (testing "the assistant's tool call becomes a content block the relay renders"
      (is (= [{"text" "Looking."}
              {"id" "c1" "name" "search_propositions" "args" {"query" "event loop"}}]
             (:content (second journal)))
          "arguments arrive as a map with string keys, which is what the relay's tool-use block is"))
    (testing "a tool result keeps the call it answers"
      (is (= "c1" (:id (last journal)))))
    (testing "an assistant that only answered text carries text alone"
      (is (= [{"text" "Only words."}]
             (:content (first (transport/journal-messages
                               [{:role :assistant :text "Only words."}]))))))
    (testing "an assistant with neither text nor calls still renders as an empty turn"
      (is (= [] (:content (first (transport/journal-messages [{:role :assistant}]))))))))
