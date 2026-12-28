(ns com.zihao.my-agent-web.rf2.ui.learning-machine.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.fixtures :as fixtures]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as model]))

(defn- render-model
  "The render model the way the subscription graph builds it: the merged state
   plus the account's send gesture."
  [db]
  (model/render-model (model/derived-state db) (chat-surface/submit-shortcut db)))

(defn- roadmap-model
  [db]
  (model/roadmap-render-model (:active-thread-id db) (model/session-data db)))

(deftest question-state-transitions-preserve-semantic-answer-contract
  (testing "single choice and confidence form a submittable answer"
    (let [answered (-> fixtures/single-pending
                       (model/select-option "scope")
                       (model/select-confidence 90)
                       (model/update-thinking " lexical scope "))
          submitted (model/submit-answer answered)]
      (is (= "submitted" (:answer-state submitted)))
      (is (= {:selected-option-ids ["scope"]
              :confidence 90
              :thinking "lexical scope"}
             (model/answer-payload submitted)))
      ;; Identity (turn/round/tool) travels with the answer: a question only
      ;; means something inside the round that asked it.
      (is (= {:op "learning/answer"
              :thread-id "thread-learning"
              :request {:url "/api/sessions/thread-learning/answers"
                        :method :post
                        :body {:turn-id "turn-closures"
                               :round-id "round-closures"
                               :tool-id "probe-call-closures"
                               :answer {:selected-option-ids ["scope"]
                                        :confidence 90
                                        :thinking "lexical scope"}}}}
             (model/answer-command-descriptor submitted "thread-learning")))
      (is (= submitted (model/select-option submitted "cache")))))
  (testing "multiple selection toggles without depending on visible labels"
    (let [updated (model/select-option fixtures/multiple-selected "pure")]
      (is (= #{"boundary"} (get-in updated [:answer-draft :selected-option-ids])))))
  (testing "unknown is a distinct answer path"
    (is (= {:dont-know true}
           (-> fixtures/single-pending
               model/choose-unknown
               model/answer-payload)))))

(deftest question-model-matches-learning-web-projection-contract
  (is (= {:code "answer_required" :field "selected-option-ids"}
         (select-keys (model/validation-error fixtures/single-pending)
                      [:code :field])))
  (is (nil? (-> fixtures/single-pending
                (model/select-option "scope")
                model/validation-error)))
  (is (= #{:tool-call-id :question-id :answer-version :locked? :kind
           :question :options :answer-fields}
         (set (keys (:question fixtures/single-pending)))))
  (is (= "single-choice" (get-in fixtures/single-pending [:question :kind])))
  ;; The fixture carries the whole durable question identity, because that is
  ;; what the answers route keys on.
  (is (= ["turn-closures" "round-closures" "probe-call-closures"]
         [(:turn-id fixtures/single-pending)
          (:round-id fixtures/single-pending)
          (get-in fixtures/single-pending [:question :tool-call-id])]))
  (testing "a current free-text question preserves the free-text wire field"
    (let [state (-> fixtures/single-pending
                    (assoc-in [:question :kind] "free-text")
                    (assoc-in [:question :options] [])
                    (model/update-free-text " lexical environment "))]
      (is (nil? (model/validation-error state)))
      (is (= "lexical environment" (:free-text (model/answer-payload state)))))))

(deftest question-render-model-respects-server-authored-answer-fields
  (let [open-question (-> fixtures/single-pending
                          (assoc-in [:question :kind] "open-question")
                          (assoc-in [:question :options] [])
                          (assoc-in [:question :answer-fields]
                                    {:confidence false
                                     :thinking false
                                     :thinking-while-reading false
                                     :dont-know false}))
        render-model (model/question-render-model open-question)]
    (is (:other-text-enabled? render-model))
    (is (false? (:confidence-enabled? render-model)))
    (is (false? (:unknown-enabled? render-model)))
    (is (nil? (:prompt-hiccup render-model))
        "a question without a prebuilt tree falls back to its Markdown prompt")))

(deftest reasoning-is-part-of-every-answer-surface
  (testing "a question whose fields say nothing about reasoning still records what the learner wrote"
    (let [state (-> fixtures/single-pending
                    (assoc-in [:question :answer-fields] {:confidence false :thinking false})
                    (model/select-option "scope")
                    (model/update-thinking "先看 ρ 再看方差，我押 B"))
          payload (model/answer-payload state)]
      (is (= "先看 ρ 再看方差，我押 B" (:thinking payload)))
      (is (nil? (model/validation-error state))
          "reasoning never blocks submitting the answer itself"))))

(deftest submitted-question-exposes-server-authored-feedback
  (let [render-model (model/question-render-model fixtures/submitted)]
    (is (= {:verdict "correct"
            :correct-answer "闭包保留创建位置的词法绑定。"
            :explanation "闭包保留创建位置的词法绑定。"}
           (select-keys (:feedback render-model)
                        [:verdict :correct-answer :explanation])))))

(deftest question-collapses-away-from-bottom-without-losing-draft
  (let [answered (model/update-thinking fixtures/single-pending "保留这段中文思路")
        collapsed (model/question-collapse-after-scroll
                   answered {:direction :up :distance-from-bottom 120})
        layout-clamped-to-bottom (model/question-collapse-after-scroll
                                  collapsed
                                  {:direction :up :distance-from-bottom 0})
        expanded (model/question-collapse-after-scroll
                  collapsed {:direction :down :distance-from-bottom 0})
        manually-expanded (model/set-question-collapsed collapsed false)]
    (is (:question-collapsed? collapsed))
    (is (= "保留这段中文思路" (get-in collapsed [:answer-draft :thinking])))
    (is (= collapsed layout-clamped-to-bottom)
        "collapsing the dock must not let the resulting viewport resize reopen it")
    (is (false? (:question-collapsed? expanded)))
    (is (false? (:question-collapsed? manually-expanded)))))

(deftest learning-plan-model-describes-trajectory-without-mastery
  (let [render-model (model/plan-render-model fixtures/teach-in-progress)]
    (is (= "teach" (:phase render-model)))
    (is (= 1 (:version render-model)))
    (is (= "closures" (get-in render-model [:current-node :id])))
    (is (= #{:visited :current :upcoming}
           (set (map :position (get-in render-model [:desktop :nodes])))))
    (is (= (count fixtures/plan-edges)
           (count (get-in render-model [:desktop :edges]))))
    (is (every? #(re-matches #"M .+ C .+" (:path %))
                (get-in render-model [:desktop :edges])))
    (is (every? #(re-matches #"M .+ C .+" (:path %))
                (get-in render-model [:mobile :edges])))))

(deftest plan-workspace-derives-navigation-without-changing-learning-semantics
  (let [model (render-model
               {:ui {:learning-machine
                     {:fixture (assoc fixtures/teach-in-progress
                                      :plan-overlay-open? true)}}})]
    (is (= {:phase "teach"
            :node-count 6
            :open? true
            :available? true}
           (select-keys (:plan-access model)
                        [:phase :node-count :open? :available?])))
    (is (= [[:visited "probe"] [:visited "plan"] [:current "teach"]]
           (mapv (juxt :position :id)
                 (get-in model [:plan-access :markers]))))
    (is (= [0 1 1 2 3 3]
           (mapv :depth (:plan-path-items model))))
    (is (= :current
           (:position (some #(when (= "closures" (:id %)) %)
                            (:plan-path-items model)))))))

(deftest plan-viewport-fits-and-zooms-around-an-anchor
  (let [fitted (model/fit-transform {:viewport-width 1000
                                     :viewport-height 600
                                     :canvas-width 900
                                     :canvas-height 450
                                     :padding 40})
        zoomed (model/zoom-transform fitted
                                     (* 1.25 (:zoom fitted))
                                     500 300)]
    (is (= 46/45 (:zoom fitted)))
    (is (< (Math/abs (- 500.0 (+ (:x zoomed) (* 450 (:zoom zoomed))))) 1e-9))
    (is (< (Math/abs (- 300.0 (+ (:y zoomed) (* 225 (:zoom zoomed))))) 1e-9))))

(deftest production-plan-generates-layout-from-semantic-topology
  (let [state (dissoc fixtures/teach-in-progress :plan-presentation)
        render-model (model/plan-render-model state)]
    (is (= (count fixtures/plan-nodes)
           (count (get-in render-model [:desktop :nodes]))))
    (is (= (count fixtures/plan-edges)
           (count (get-in render-model [:desktop :edges]))))
    (is (every? number?
                (mapcat (juxt :x :y)
                        (get-in render-model [:mobile :nodes]))))))

(def ^:private live-thread-id "thread-live-learning")

(defn- live-session-db
  "The production shape: the folded `:agent/session` resource is the only input.

   `workflow-kind` is what the Server froze from the agent definition, and the
   question tool call arrives as an ordinary round tool node."
  [workflow-kind status]
  (let [call {:id "call-1" :name "ask_user_question"
              :args {:question-id "q-1" :kind "recall" :prompt "什么是向量空间？"}}
        tool (cond-> {:status status :call call}
               (= :completed status) (assoc :output {:free-text "具备线性结构的集合"}))]
    {:active-thread-id live-thread-id
     :resources {(chat-surface/session-key live-thread-id)
                 {:data {:metadata {:config {:workflow-kind workflow-kind}}
                         :turns {0 {:status :running
                                    :rounds {0 {:status :completed
                                                :result {:tool-calls [call]}
                                                :tools {"call-1" tool}}}}}}}}}))

(deftest frozen-old-question-is-only-readable-with-an-existing-answer
  (let [pending (render-model (live-session-db "learn-teach" :running))
        answered (:question (render-model (live-session-db "learn-teach" :completed)))]
    (is (false? (:waiting? pending)))
    (is (nil? (:question pending)))
    (is (:read-only? answered))
    (is (= "具备线性结构的集合" (:free-text answered)))))

(deftest the-session-slice-leaves-the-streaming-cache-out
  ;; The question and the plan derive from this slice alone. A streaming chunk
  ;; lands in the row cache, so a slice that carried it would re-derive the dock
  ;; and rebuild the plan geometry for every chunk the bubble receives.
  (let [db (fixtures/roadmap-shell-state :desktop true)
        key (session/session-key fixtures/shell-thread-id)
        streamed (-> db
                     (assoc-in [:resources key :data :row-cache "row-1"] {:text "chunk"})
                     (assoc-in [:resources key :data :window] {:keys ["row-1"]}))]
    (is (= (model/session-data db) (model/session-data streamed)))))

(deftest live-session-state-stays-cold-for-other-workflows
  (let [db (live-session-db "default" :running)]
    (is (false? (:workflow? (render-model db))))))

(deftest roadmap-resolves-durable-answers-to-original-transcript-items
  (let [db (fixtures/roadmap-shell-state :desktop true)
        resource [:resources (session/session-key fixtures/shell-thread-id) :data]
        nodes #(get-in (roadmap-model %) [:desktop :nodes])
        [scope closure] (nodes db)
        pending (model/derived-state db)]
    (is (= {:id (str fixtures/shell-thread-id "/0/0/assistant/tool/q")
            :prompt "哪些绑定遵循词法作用域？"
            :answer "let 中定义的局部绑定, 函数参数"}
           (first (:questions scope))))
    (is (= (:questions scope) (:questions closure)))
    (is (= ["mastered" false "in_progress" true]
           [(:status scope) (:focused? scope) (:status closure) (:focused? closure)]))
    (is (every? (comp empty? :questions) (nodes (update-in db (conj resource :turns) dissoc 0))))
    (is (= {:free-text "词法环境" :confidence 60}
           (-> pending (model/update-free-text " 词法环境 ") (model/select-confidence 60) model/answer-payload)))
    (is (= {:dont-know true}
           (-> pending (model/update-free-text "draft") model/choose-unknown model/answer-payload)))
    (is (nil? (model/derived-state (assoc-in db (into resource [:turns 1 :rounds 0 :tools "q" :status]) :pending))))))

(deftest a-draft-is-kept-under-the-question-it-was-typed-into
  (let [db (fixtures/roadmap-shell-state :desktop false)
        projection (model/active-learning (:active-thread-id db) (model/session-data db))
        identity (model/question-identity projection)
        state (-> (model/merge-draft projection nil)
                  (model/update-free-text "词法环境"))
        local (model/local-after nil state)]
    (is (= {identity {:answer-draft (assoc model/empty-answer-draft :free-text "词法环境")
                      :collapsed? false
                      :status :answering}}
           (:interactions local))
        "the local facts are stored under the question, not beside it")
    (is (= "词法环境" (get-in (model/merge-draft projection local) [:answer-draft :free-text]))
        "the same question reads its own draft back")
    (is (nil? (get-in (model/merge-draft (assoc-in projection [:question :answer-version] 42)
                                         local)
                      [:answer-draft :free-text]))
        "another question — here the same one at a new answer version — starts clean")))

(deftest current-question-draft-follows-the-session-question
  (let [db (fixtures/roadmap-shell-state :desktop false)
        round [:resources (session/session-key fixtures/shell-thread-id) :data :turns 1 :rounds 0]
        state (-> (model/derived-state db)
                  (model/update-free-text "词法环境")
                  (assoc :interaction-status :submitting))
        submitting (update-in db (model/local-path db nil) model/local-after state)
        rendered (:question (render-model submitting))
        completed (assoc-in submitting (into round [:tools "q"])
                            {:status :completed
                             :output {:kind "succeeded" :value {:free-text "词法环境"}}})]
    (is (:waiting? (render-model db)) "a live question replaces the composer without legacy phase metadata")
    (is (:waiting? (render-model submitting)) "keep the dock until the answer commits")
    (is (false? (:waiting? (render-model completed))))
    (is (:submitting? rendered)
        "the in-flight submission survives a second derivation")
    (is (:read-only? rendered))
    (is (false? (:can-submit? rendered)))
    (is (nil? (:question (render-model completed))))))
