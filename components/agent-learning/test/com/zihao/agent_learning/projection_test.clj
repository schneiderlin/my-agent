(ns com.zihao.agent-learning.projection-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-learning.interface :as learning]))

(def ^:private question-args
  {:question-id "q-1"
   :kind "single-choice"
   :prompt "哪个是向量空间？"
   :options [{:id "a" :label "R^2"} {:id "b" :label "整数集"}]
   :answer-version 1
   :answer-fields {:confidence true :thinking true}})

(defn- node
  ([args] (node args :running nil))
  ([args status output]
   (cond-> {:status status :call {:id "any" :name "ask_user_question" :args args}}
     output (assoc :output output))))

(defn- answered [answer]
  (node question-args :completed answer))

(defn- session
  "A session whose tools are given as {turn {round {tool-id node}}}.

   Only the node status matters to the projection, so rounds are always running."
  [workflow-kind turn->round->tools]
  {:metadata {:config (cond-> {} workflow-kind (assoc :workflow-kind workflow-kind))}
   :turns (into {}
            (map (fn [[turn rounds]]
                   [turn {:status :running
                          :rounds (into {} (map (fn [[round tools]]
                                                  [round {:status :running :tools tools}])
                                                rounds))}]))
            turn->round->tools)})

(defn- one-question [workflow-kind node]
  (session workflow-kind {0 {0 {"tool-1" node}}}))

(deftest a-session-without-a-workflow-kind-has-no-projection
  (is (nil? (learning/projection (session nil {0 {0 {"tool-1" (node question-args)}}}))))
  (is (nil? (learning/projection (session "default" {0 {0 {"tool-1" (node question-args)}}}))))
  (is (nil? (learning/projection {:turns {}}))))

(deftest a-learning-session-starts-in-probe-before-its-first-question
  (is (= {:workflow-kind "learn-teach" :workflow-phase "probe"}
         (learning/projection (session "learn-teach" {}))))
  (testing "a tool that is not the question tool is ignored"
    (is (= {:workflow-kind "learn-teach" :workflow-phase "probe"}
           (learning/projection
             (session "learn-teach"
                      {0 {0 {"t" {:status :running :call {:id "t" :name "read_file" :args {}}}}}}))))))

(deftest a-running-question-projects-as-waiting
  (let [projection (learning/projection (one-question "learn-teach" (node question-args)))]
    (is (= "learn-teach" (:workflow-kind projection)))
    (is (= 0 (:turn-id projection)))
    (is (= "waiting" (:answer-state projection)))
    (is (= "q-1" (get-in projection [:question :question-id])))
    (is (= "single-choice" (get-in projection [:question :kind])))
    (is (= "哪个是向量空间？" (get-in projection [:question :question])))
    (is (= ["a" "b"] (mapv :id (get-in projection [:question :options]))))
    (is (= {:confidence true :thinking true :dont-know true}
           (get-in projection [:question :answer-fields])))
    (is (not (get-in projection [:question :locked?])))
    (is (nil? (get-in projection [:question :answer])))))

(deftest a-completed-question-projects-as-answered-and-locked
  (let [answer {:version 1 :question-id "q-1" :selected-option-ids ["a"] :dont-know false}
        projection (learning/projection (one-question "learn-teach" (answered answer)))]
    (is (= "answered" (:answer-state projection)))
    (is (true? (get-in projection [:question :locked?])))
    (is (= answer (get-in projection [:question :answer])))))

(deftest a-pending-question-wins-over-an-answered-one
  (let [projection
        (learning/projection
          (session "learn-teach"
                   {0 {0 {"tool-1" (answered {:version 1 :question-id "q-1"})}}
                    1 {0 {"tool-2" (node (assoc question-args :question-id "q-2"))}}}))]
    (is (= 1 (:turn-id projection)))
    (is (= "q-2" (get-in projection [:question :question-id])))
    (is (= "waiting" (:answer-state projection)))))

(deftest the-newest-answered-question-is-the-one-shown
  (let [projection
        (learning/projection
          (session "learn-teach"
                   {0 {0 {"tool-1" (answered {:version 1 :question-id "q-1"})}}
                    1 {0 {"tool-2" (node (assoc question-args :question-id "q-2")
                                         :completed
                                         {:version 1 :question-id "q-2"})}}}))]
    (is (= 1 (:turn-id projection)))
    (is (= "answered" (:answer-state projection)))
    (is (= "q-2" (get-in projection [:question :question-id])))))

(deftest the-latest-question-inside-one-round-wins
  (let [projection
        (learning/projection
          (session "learn-teach"
                   {0 {0 {"a" (answered {:version 1 :question-id "q-1"})
                          "b" (node (assoc question-args :question-id "q-2"))}}}))]
    (is (= "q-2" (get-in projection [:question :question-id])))))

(deftest args-carrying-string-keys-still-project
  (testing "a JSON-shaped model adapter must not break the browser projection"
    (let [args {"question_id" "q-9"
                "kind" "recall"
                "prompt" "用自己的话说明"
                "answer_version" 2
                "answer_fields" {"confidence" false "dont-know" false}}
          projection (learning/projection (one-question "learn-teach" (node args)))]
      (is (= "q-9" (get-in projection [:question :question-id])))
      (is (= "recall" (get-in projection [:question :kind])))
      (is (= 2 (get-in projection [:question :answer-version])))
      (is (= {:confidence false :thinking true :dont-know true}
             (get-in projection [:question :answer-fields]))
          "historical flags cannot hide reasoning or the unknown answer"))))

(deftest every-current-question-offers-the-system-unknown-answer
  (doseq [kind ["single-choice" "multiple-choice" "free-text"]
          legacy-fields? [false true]]
    (testing (str kind (when legacy-fields? " with a frozen false flag"))
      (let [choice? (not= "free-text" kind)
            args (cond-> {"kind" kind "prompt" "Explain lexical scope"}
                   choice? (assoc "options" [{"id" "a" "label" "Definition site"}
                                             {"id" "b" "label" "Call site"}])
                   legacy-fields? (assoc "answer_fields" {"dont_know" false}))
            question (:question (learning/projection (one-question "learn-teach" (node args))))
            submitted {:dont-know true :thinking "I haven't read it yet."}
            mixed (merge submitted (if choice? {:selected-option-ids ["a"]} {:free-text "Scope"}))]
        (is (true? (get-in question [:answer-fields :dont-know])))
        (is (= (if choice? ["a" "b"] []) (mapv :id (:options question))))
        (is (nil? (learning/answer-error (learning/current-question args "q") submitted)))
        (is (= submitted (learning/answer submitted)))
        (is (= "dont-know" (:field (learning/answer-error (learning/current-question args "q") mixed))))))))

(deftest unreadable-args-do-not-produce-a-question
  (doseq [args [nil {} {:question-id "q" :kind "unheard-of" :prompt "p"}
                {:question-id "q" :kind "recall"}]]
    (is (= {:workflow-kind "learn-teach" :workflow-phase "probe"}
           (learning/projection (one-question "learn-teach" (node args))))
        (pr-str args))))

(def ^:private topology
  {:nodes [{:id "A" :title "Basics"} {:id "B" :title "Functions"} {:id "C" :title "Closures"}]
   :edges [{:from "A" :to "B"} {:from "B" :to "C"}]})

(defn- phase-call [name args]
  {:status :completed :call {:id name :name name :args args} :output {:accepted true}})

(def ^:private assessment {:assessment {:strands [{:strand "functions" :assessment "Needs lexical scope"}]}})

(defn- teaching-args [node-id]
  (assoc question-args :source "quiz" :node-id node-id :question-type "check"
                      :correct-answer-ids ["a"] :explanation "A is the vector space."))

(deftest phases-and-plan-position-replay-from-successful-tools
  (let [rounds {0 {"done" (phase-call "probe_done" assessment)}
                1 {"plan" (phase-call "plan_init" topology)}}
        planned (learning/projection (session "learn-teach" {0 rounds}))
        taught (assoc rounds 2 {"q-a" (node (teaching-args "A") :completed {:correct false})}
                            3 {"q-b" (node (teaching-args "B"))})
        state (learning/projection (session "learn-teach" {0 taught}))]
    (is (= "plan" (:workflow-phase planned)))
    (is (= (:assessment assessment) (:assessment planned)))
    (is (= topology (get-in planned [:plan :topology])))
    (is (= 1 (get-in planned [:plan :version])))
    (is (= "teach" (:workflow-phase state)))
    (is (= "B" (get-in state [:plan :current-node-id])))
    (is (= ["A"] (get-in state [:plan :visited-node-ids])))
    (is (= ["C"] (get-in state [:plan :upcoming-node-ids])))
    (is (not (contains? (:question state) :correct-answer-ids)))
    (is (not (contains? (:question state) :explanation)))
    (testing "a replacement plan retains only positions still present"
      (let [replacement {:nodes [{:id "C" :title "Closures"}] :edges []}
            revised (learning/projection
                      (session "learn-teach" {0 (assoc taught 4 {"plan" (phase-call "plan_init" replacement)})}))]
        (is (= 2 (get-in revised [:plan :version])))
        (is (= "plan" (:workflow-phase revised)))
        (is (nil? (get-in revised [:plan :current-node-id])))
        (is (= [] (get-in revised [:plan :visited-node-ids])))))
    (testing "failed transition tools do not change phase"
      (is (= "probe" (:workflow-phase
                        (learning/projection
                          (session "learn-teach" {0 {0 {"done" (assoc (phase-call "probe_done" assessment)
                                                                 :output "Tool failed")}}}))))))))

(deftest pending-tool-calls-project-before-their-first-output
  (let [state (assoc-in (session "learn-teach" {}) [:turns 0]
                        {:status :running :rounds {0 {:tool-calls {"q" {:name learning/question-tool
                                                                                 :args question-args}}}}})]
    (is (= "waiting" (:answer-state (learning/projection state))))
    (is (= "q-1" (get-in (learning/projection state) [:question :question-id])))))

(deftest grading-is-exact-choice-set-comparison
  (let [args {:correct-answer-ids ["a" "b"]}]
    (is (true? (:correct (learning/grade-answer args {:selected-option-ids ["b" "a"]}))))
    (is (false? (:correct (learning/grade-answer args {:selected-option-ids ["a"]}))))
    (is (false? (:correct (learning/grade-answer args {:dont-know true}))))))
