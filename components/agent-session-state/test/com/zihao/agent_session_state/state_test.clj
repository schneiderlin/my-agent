(ns com.zihao.agent-session-state.state-test
  "Pin the meaning of published deltas that the server and browser share."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.state :as state]))

(def sample-result
  {:text "Let me read it." :model "fixture" :stop-reason "ToolUse"
   :content [{"text" "Let me read it."}
             {"summary" "checked a.clj"}
             {"id" "a" "name" "read" "args" {"path" "a.clj"}}]
   :tool-calls [{:id "a" :name "read" :args {"path" "a.clj"}}]})

(defn- round-at [state] (get-in state [:turns 0 :rounds 0]))

(deftest append-only-fields-concatenate-and-never-replace
  (let [first-chunk {:turns {0 {:rounds {0 {:text "A" :thinking "x"}}}}}
        second-chunk {:turns {0 {:rounds {0 {:text "BC" :thinking "yz"}}}}}
        folded (state/combine first-chunk second-chunk)]
    (is (= "ABC" (get-in folded [:turns 0 :rounds 0 :text])))
    (is (= "xyz" (get-in folded [:turns 0 :rounds 0 :thinking])))
    ;; Nothing can overwrite streamed text: a duplicate publication appends the
    ;; same chunk again. Delivery must therefore stay at-most-once.
    (is (= "AA" (get-in (state/combine first-chunk first-chunk) [:turns 0 :rounds 0 :text])))))

(deftest keyed-fields-merge-and-the-newest-field-wins
  (let [started {:turns {0 {:rounds {0 {:tools {"a" {:status :running :call {:id "a"}}}}}}}}
        completed {:turns {0 {:rounds {0 {:tools {"a" {:status :completed :output "file"}}}}}}}
        folded (state/combine started completed)]
    (is (= {:status :completed :call {:id "a"} :output "file"}
           (get-in folded [:turns 0 :rounds 0 :tools "a"])))
    ;; A delta about another tool must not disturb a sibling's fields.
    (is (= {:status :completed :call {:id "a"} :output "file"}
           (get-in (state/combine folded
                                  {:turns {0 {:rounds {0 {:tools {"b" {:status :running}}}}}}})
                   [:turns 0 :rounds 0 :tools "a"])))))

(deftest terminal-status-closes-in-flight-descendants
  (let [running {:turns {0 {:status :running
                            :rounds {0 {:status :running
                                        :tools {"a" {:status :running}}}}}}}
        folded (state/combine running {:status :failed})]
    (is (= :failed (get-in folded [:turns 0 :status])))
    (is (= :failed (get-in folded [:turns 0 :rounds 0 :status])))
    (is (= :failed (get-in folded [:turns 0 :rounds 0 :tools "a" :status])))))

(deftest a-snapshot-replaces-and-a-delta-folds
  (is (= {:status :waiting :turns {}}
         (state/ingest {:status :running :turns {0 {}}}
                       {:kind :snapshot :status :waiting :turns {}})))
  (is (= "AB" (get-in (state/ingest (state/ingest nil {:kind :delta :turns {0 {:rounds {0 {:text "A"}}}}})
                                    {:kind :delta :turns {0 {:rounds {0 {:text "B"}}}}})
                      [:turns 0 :rounds 0 :text]))))

(deftest a-committed-result-describes-the-same-round-as-its-deltas
  ;; The runtime accumulates these fields from streamed deltas; a reload derives
  ;; them from the committed result. Both must mean the same thing, otherwise the
  ;; same round reads differently before and after a restart.
  (let [streamed (-> {}
                   (state/combine {:turns {0 {:rounds {0 (state/round-shell)}}}})
                   (state/combine {:turns {0 {:rounds {0 {:text "Let me read it."}}}}})
                   (state/combine {:turns {0 {:rounds {0 {:tool-calls {"a" {:id "a" :name "read"
                                                                          :args {"path" "a.clj"}}}}}}}})
                   (state/combine {:turns {0 {:rounds {0 {:tools {"a" {:status :running
                                                                      :call {:id "a" :name "read"
                                                                             :args {"path" "a.clj"}}}}}}}}})
                   (state/combine {:turns {0 {:rounds {0 {:tools {"a" {:status :completed
                                                                       :output "file"}}}}}}}))
        loaded (merge {:status :completed}
                      (state/round-attrs-from-result sample-result)
                      {:tools (state/round-tools sample-result {"a" "file"} nil nil)})]
    (testing "agrees"
      (is (= (:text (round-at streamed)) (:text loaded)))
      (is (= (:tool-calls (round-at streamed)) (:tool-calls loaded)))
      (is (= (:tools (round-at streamed)) (:tools loaded)))
      (is (= {"a" {:status :completed :call {:id "a" :name "read" :args {"path" "a.clj"}}
                   :output "file"}}
             (:tools loaded))))
    (testing "documented divergence"
      ;; Streamed reasoning is provider-dependent and is not part of the result,
      ;; so a reloaded round reconstructs :thinking from final content only.
      (is (= "" (:thinking (round-at streamed))))
      (is (= "checked a.clj" (:thinking loaded))))))

(deftest a-cancelled-tool-keeps-its-call-and-explanation
  (let [loaded (merge (state/round-attrs-from-result sample-result)
                      {:tools (state/round-tools sample-result {} {"a" :dispatched} nil)})]
    ;; A tool without an output but named by the cancellation record reads as
    ;; cancelled, never as success and never with a synthetic output.
    (is (= {:status :cancelled :call {:id "a" :name "read" :args {"path" "a.clj"}}}
           (get-in loaded [:tools "a"])))))
