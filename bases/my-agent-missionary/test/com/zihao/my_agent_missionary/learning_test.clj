(ns com.zihao.my-agent-missionary.learning-test
  "The `ask_user_question` tool contract and its rendezvous with the answer path.

   No session runtime runs here: the tool task is invoked exactly the way the
   loop invokes it, so these tests own the parking semantics while
   `host-test` owns the HTTP surface over a real parked turn."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [clojure.string :as str]
            [com.zihao.agent-learning.interface :as learning]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.learning :as teaching])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(def ^:private question-args
  "One question exactly as the model sends it: the wire spelling the tool
   schema declares, which is what an adapter produces after JSON."
  {"kind" "single-choice"
   "prompt" "What does a closure capture?"
   "options" [{"id" "environment" "label" "Its lexical environment"}
              {"id" "stack" "label" "The stack pointer"}]
   "answer_fields" {"confidence" true}})

(def ^:private call
  {:id "call-1" :name learning/question-tool :args question-args})

;; The answer path receives the body already kebab-cased: `http/input-kebab` is
;; what turns the browser's snake_case JSON back into this shape.
(def ^:private answer-body
  {:turn-id 0 :round-id 0 :tool-id "call-1"
   :answer {:selected-option-ids ["environment"] :confidence 90}})

(def ^:private other-answer-body
  (assoc-in answer-body [:answer :selected-option-ids] ["stack"]))

(defn- with-teaching
  "One database, the teaching service over it, and a session service that can
   only create sessions: no runtime is ever started."
  [f]
  (let [dir (.toFile (Files/createTempDirectory "missionary-learning" (make-array FileAttribute 0)))
        path (str (io/file dir "server.sqlite"))
        db (session/open! path)
        sessions (session/service db (fn [_ _] {}))
        teaching (teaching/service db)]
    (try (f {:db db :teaching teaching :sessions sessions})
         (finally ((:shutdown! sessions))
                  (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))

(defn- create-session! [sessions id user-id]
  ((:create! sessions) id {:user-id user-id :config {:user-id user-id}}))

(defn- seed-question!
  "Write the durable rows a paused runtime leaves behind: one running turn with
   one committed round result that asked `call` as a tool call."
  [db session-id {:keys [id args]}]
  (session/commit! db session-id {:kind :turn/started :turn 0 :messages []})
  (session/commit! db session-id {:kind :round/started :turn 0 :round 0})
  (session/commit! db session-id {:kind :round/completed :turn 0 :round 0
                                  :result {:text "Let's check." :content []
                                           :stop-reason "ToolUse"
                                           :tool-calls [{:id id
                                                         :name learning/question-tool
                                                         :args args}]}}))

(defn- tool-output [db session-id]
  (get-in (session/load-session db session-id)
          [:state :turns 0 :rounds 0 :tools "call-1" :output :value]))

(defn- park!
  "Run the Server tool task the way the loop does and return a reader for its
   outcome. The task registers its cell before it waits, so this returns only
   once the question is answerable."
  [teaching session-id context]
  (let [outcome (promise)
        tool-task (get ((:tool-tasks teaching) session-id
                        {:tools [learning/question-tool-definition]})
                       learning/question-tool)]
    (when-not tool-task
      (throw (ex-info "the frozen definition does not declare the question tool" {})))
    (let [task (tool-task context call)]
      {:cancel (task #(deliver outcome [:ok %])
                     #(deliver outcome [:error %]))
       :read (fn [] (deref outcome 5000 ::still-parked))})))

(defn- rejected
  "Run one answer and return its typed rejection, or nil when it was accepted."
  [answer!]
  (try (answer!) nil
       (catch clojure.lang.ExceptionInfo error (ex-data error))))

(deftest the-question-tool-schema-and-the-parser-agree
  (let [args {"kind" "free-text" "prompt" "Explain closures." "reference_answer" "Lexical scope"}
        parsed (learning/current-question args "call-1")]
    (is (= {:kind "free-text" :tool-call-id "call-1" :question "Explain closures."
            :options [] :answer-fields {:confidence false :thinking true :dont-know true}}
           parsed))
    (is (= {:free-text "My answer" :reference-answer "Lexical scope"}
           (learning/grade-answer args (learning/answer {:free-text " My answer "}))))
    (is (= "confidence" (:field (learning/answer-error parsed {:free-text "answer" :confidence 60}))))
    (let [confidence (learning/current-question (assoc args "answer_fields" {"confidence" true}) "call-1")]
      (is (nil? (learning/answer-error confidence {:free-text "answer" :confidence 0})))
      (is (= "confidence" (:field (learning/answer-error confidence {:free-text "answer" :confidence 101})))))))

(deftest prepare-definition-completes-only-teaching-hosts
  (let [normal {:id "dev-agent" :prompt "Write code." :tools []}
        definition {:id "tutor" :prompt "Teach by asking."
                    :workflow-kind learning/workflow-kind :tools []}
        prepared (teaching/prepare-definition definition)]
    (testing "a teaching definition gains the shared question tool"
      (is (= learning/question-tool-definition (first (:tools prepared))))
      (is (= (dissoc definition :tools) (dissoc prepared :tools))
          "nothing but the tool list changes"))
    (testing "completing a definition twice changes nothing"
      (is (= prepared (teaching/prepare-definition prepared))))
    (testing "an explicit declaration wins"
      (let [explicit (assoc definition :tools
                            [{:name learning/question-tool
                              :description "mine" :input-schema {}}])]
        (is (= (first (:tools explicit)) (first (:tools (teaching/prepare-definition explicit)))))))
    (testing "other workflows are left exactly as the host wrote them"
      (is (= normal (teaching/prepare-definition normal)))
      (is (= (assoc normal :workflow-kind "default")
             (teaching/prepare-definition (assoc normal :workflow-kind "default")))))))

(deftest choice-grades-are-durable-and-idempotent
  (with-teaching
    (fn [{:keys [db teaching sessions]}]
      (create-session! sessions "graded" "alice")
      (seed-question! db "graded" (assoc call :args (assoc question-args
                                                          "correct_answer_ids" ["environment"]
                                                          "explanation" "Lexical scope")))
      ((:answer! teaching) "graded" answer-body)
      (is (true? (:correct (tool-output db "graded"))))
      (is (= ["environment"] (:correct-answer-ids (tool-output db "graded"))))
      (let [before (session/load-session db "graded")]
        ((:answer! teaching) "graded" answer-body)
        (is (= before (session/load-session db "graded")))))))

(deftest a-frozen-old-question-cannot-record-an-answer
  (with-teaching
    (fn [{:keys [db teaching sessions]}]
      (create-session! sessions "old" "alice")
      (seed-question! db "old" (assoc-in call [:args "question_id"] "old-question"))
      (let [before (session/load-session db "old")
            body (update answer-body :answer assoc :version 1 :question-id "old-question")]
        (is (= {:status 409 :code :answer_stale}
               (select-keys (rejected #((:answer! teaching) "old" body)) [:status :code])))
        (is (= before (session/load-session db "old")))))))

(deftest a-parked-question-accepts-exactly-one-answer
  (with-teaching
    (fn [{:keys [db teaching sessions]}]
      (create-session! sessions "asked" "alice")
      (seed-question! db "asked" call)
      (let [{:keys [cancel read]} (park! teaching "asked" {:turn 0 :round 0})]
        (try
          (testing "the answer is recorded first and only then published"
            (is (= {:accepted true} ((:answer! teaching) "asked" answer-body)))
            (let [[kind parked] (read)]
              (is (= :ok kind))
              (is (= ["environment"] (get-in parked [:value :selected-option-ids])))
              (is (= (tool-output db "asked") (:value parked))
                  "the parked tool is woken with the row it already stores")))
          (testing "the same answer twice is a durable no-op"
            (let [before (session/load-session db "asked")]
              (is (= {:accepted true} ((:answer! teaching) "asked" answer-body)))
              (is (= before (session/load-session db "asked")))))
          (testing "a different outcome for a recorded question is a conflict"
            (let [error (rejected #((:answer! teaching) "asked" other-answer-body))]
              (is (= :tool_result_conflict (:code error)))
              (is (= ["environment"] (:selected-option-ids (tool-output db "asked"))))))
          (testing "a closed turn has no question left to answer"
            (session/commit! db "asked" {:kind :turn/completed :turn 0 :answer "done"})
            (let [error (rejected #((:answer! teaching) "asked" other-answer-body))]
              (is (= :answer_stale (:code error)))
              (is (= 409 (:status error)))
              (is (= ["environment"] (:selected-option-ids (tool-output db "asked")))
                  "a stale answer is rejected before anything is written")))
          (finally (cancel)))))))

(deftest an-answer-records-without-the-runtime-that-asked
  (with-teaching
    (fn [{:keys [db teaching sessions]}]
      (create-session! sessions "restarted" "alice")
      (seed-question! db "restarted" call)
      ;; A restarted host builds a fresh registry: nothing is parked, and the
      ;; committed row alone is what the recovered runtime will read.
      (let [restarted (teaching/service db)]
        (testing "answering an unarmed question still records it"
          (is (= {:accepted true} ((:answer! restarted) "restarted" answer-body)))
          (is (= ["environment"] (:selected-option-ids (tool-output db "restarted")))))
        (testing "only a definition that declares the tool can ask"
          (is (= #{learning/question-tool}
                 (set (keys ((:tool-tasks restarted) "restarted"
                             {:tools [learning/question-tool-definition]})))))
          (is (= {} ((:tool-tasks restarted) "restarted" {:tools []})))
          (is (= {} ((:tool-tasks restarted) "restarted" {}))))
        (testing "a malformed identity is rejected before any session is read"
          (is (= :invalid_answer_identity
                 (:code (rejected #((:answer! restarted) "restarted"
                                    (dissoc answer-body :tool-id)))))))
        (testing "an unknown session is not an error the caller can paper over"
          (is (= :session_not_found
                 (:code (rejected #((:answer! restarted) "missing" answer-body))))))))))

(deftest an-answer-delivers-the-review-annotations-it-was-written-with
  ;; The answer is the learner's reply, so it spends the drafts pending when it
  ;; was accepted — in the transaction that records it, and rendered into the one
  ;; field the model reads.
  (with-teaching
    (fn [{:keys [db sessions]}]
      (let [settled (atom [])
            teaching (teaching/service db nil
                       {:settle-drafts! (fn [session-id ids] (swap! settled conj [session-id ids]))})
            draft {:id "note-1" :turn-id 0 :round-id 0 :start 6 :end 12
                   :quote "check." :comment "This example is confusing."}
            later (assoc draft :id "note-2" :comment "And this one too.")
            result #(get-in (session/load-session db %)
                            [:state :turns 0 :rounds 0 :tools "call-1" :output])]
        (create-session! sessions "annotated" "alice")
        (create-session! sessions "plain" "alice")
        (seed-question! db "annotated" call)
        (seed-question! db "plain" call)
        (session/commit! db "annotated" {:kind :annotation/drafts-changed
                                         :annotation-drafts [draft later]})
        (let [{:keys [cancel read]} (park! teaching "annotated" {:turn 0 :round 0})]
          (try
            (testing "the answer is recorded and wakes the parked tool"
              (is (= {:accepted true} ((:answer! teaching) "annotated" answer-body)))
              (is (= ["environment"] (get-in (read) [1 :value :selected-option-ids]))))
            (testing "the annotations ride the result without changing the answer"
              (let [annotated (result "annotated")]
                (is (= [draft later] (:annotations annotated)))
                (is (str/includes? (:output annotated) "Review feedback (quoted passages are source text):"))
                (is (str/includes? (:output annotated) "Feedback: This example is confusing."))))
            (testing "a running runtime is told exactly which ids the answer spent"
              (is (= [["annotated" ["note-1" "note-2"]]] @settled)))
            (testing "the durable draft list is emptied by the same commit"
              (is (empty? (get-in (session/load-session db "annotated")
                                  [:state :annotation-drafts]))))
            (testing "an answer that delivered nothing is the plain result it was before"
              (is (= {:accepted true} ((:answer! teaching) "plain" answer-body)))
              (let [plain (result "plain")]
                (is (not (contains? plain :annotations)))
                (is (= (:output plain) (json/write-str (:value plain) :escape-unicode false)))
                (is (= (:value plain) (:value (result "annotated")))
                    "review feedback never changes the graded answer a reader repeats")
                (is (= [["annotated" ["note-1" "note-2"]]] @settled)
                    "nothing to settle means no runtime is touched")))
            (testing "repeating the answer keeps one record and re-names what it delivered"
              (reset! settled [])
              (is (= {:accepted true} ((:answer! teaching) "annotated" answer-body)))
              (is (= [["annotated" ["note-1" "note-2"]]] @settled))
              (is (= [draft later] (:annotations (result "annotated")))))
            (finally (cancel))))))))

(deftest roadmap-edits-and-review-links-validate-as-a-unit
  (let [ref {:turn-id 0 :round-id 0 :tool-id "call-1"}
        a {:op "add_node" :node-id "A" :title "Scope" :status "mastered"}
        graph (learning/edit-roadmap nil [a {:op "add_node" :node-id "B" :title "Closures"}
                                           {:op "add_edge" :from-node-id "A" :to-node-id "B"}
                                           {:op "set_focus" :node-id "A"}])
        linked (learning/replace-links graph ref ["A" "B"] true)
        state {:learning-roadmap linked
               :turns {0 {:rounds {0 {:result {:tool-calls [call (assoc call :id "pending")]}
                                      :tools {"call-1" {:output {:kind "succeeded"
                                                                :value {:selected-option-ids ["environment"]}}}}}}}}}
        unlinked (learning/set-question-links state {:question_ref ref :node_ids []})
        removed (learning/edit-roadmap linked [{:op "remove_node" :node-id "A"}])]
    (is (= :invalid_roadmap_operation
           (:code (rejected #(learning/edit-roadmap graph [{:op "remove_node" :node-id "A"} a a])))))
    (is (= :invalid_roadmap_node
           (:code (rejected #(learning/set-question-links state {:question_ref ref :node_ids ["B" "missing"]})))))
    (is (= :invalid_question_ref
           (:code (rejected #(learning/set-question-links state {:question_ref (assoc ref :tool-id "pending") :node_ids []})))))
    (is (= [{:question_ref ref :question "What does a closure capture?"
             :answer {:selected-option-ids ["environment"]} :node_ids ["A" "B"]}]
           (:questions (learning/list-questions state {:node_id "B"}))))
    (is (empty? (:questions (learning/list-questions state {:unlinked_only true}))))
    (is (= [ref] (mapv :question_ref (:questions (learning/list-questions (assoc state :learning-roadmap unlinked)
                                                                         {:unlinked_only true})))))
    (is (= {:nodes [{:id "B" :title "Closures" :status "not_started" :question-refs [ref]}]
            :edges [] :focus-node-id nil} removed))))
