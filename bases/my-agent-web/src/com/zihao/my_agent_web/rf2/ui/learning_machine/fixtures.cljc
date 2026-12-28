(ns com.zihao.my-agent-web.rf2.ui.learning-machine.fixtures
  (:require
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.state :as app-state]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as model]))

(def empty-answer-draft
  {:selected-option-ids #{}
   :free-text nil
   :other-text nil
   :confidence nil
   :thinking ""
   :thinking-while-reading nil
   :dont-know false})

(def base-question
  {:workflow-kind "learn-teach"
   :workflow-phase "probe"
   :workflow-version 1
   :turn-id "turn-closures"
   :round-id "round-closures"
   :answer-state "waiting"
   :question
   {:tool-call-id "probe-call-closures"
    :question-id "concept-check-closures"
    :answer-version 1
    :locked? false
    :kind "single-choice"
    :question "下面哪一项最准确地描述了**闭包**？"
    :options [{:id "scope" :label "函数会记住创建它时可访问的词法环境"}
              {:id "cache" :label "函数的返回值会被运行时自动缓存"}
              {:id "thread" :label "函数会自动在独立线程中运行"}]
    :answer-fields {:confidence true
                    :thinking true
                    :thinking-while-reading true
                    :dont-know true}}
   :answer-draft empty-answer-draft
   :validation nil})

(def single-pending base-question)

(def multiple-selected
  {:workflow-kind "learn-teach"
   :workflow-phase "probe"
   :workflow-version 1
   :turn-id "turn-state"
   :round-id "round-state"
   :answer-state "waiting"
   :question
   {:tool-call-id "probe-call-state"
    :question-id "transfer-check-state"
    :answer-version 1
    :locked? false
    :kind "multiple-choice"
    :question "哪些做法能让状态转换更容易验证？"
    :options [{:id "pure" :label "把转换写成纯函数"}
              {:id "boundary" :label "把副作用留在明确边界"}
              {:id "copy" :label "根据按钮文案判断业务动作"}
              {:id "global" :label "把临时选择写入全局变量"}]
    :answer-fields {:confidence true
                    :thinking true
                    :thinking-while-reading true
                    :dont-know true}}
   :answer-draft (assoc empty-answer-draft
                        :selected-option-ids #{"pure" "boundary"}
                        :thinking "纯转换与 effect shell 的边界可以分别验证。")
   :interaction-status :answering
   :validation nil})

(def confidence-thinking
  (-> base-question
      (assoc :answer-draft
             (assoc empty-answer-draft
                    :selected-option-ids #{"scope"}
                    :confidence 60
                    :thinking "我记得闭包保留的是词法环境中的绑定，而不是把整个调用栈冻结。"))
      (assoc :interaction-status :answering)))

(def unknown-answer
  (-> base-question
      (assoc :answer-draft (assoc empty-answer-draft :dont-know true))
      (assoc :interaction-status :answering)))

(def free-recall
  (-> base-question
      (assoc :turn-id "turn-free-recall")
      (assoc :round-id "round-free-recall")
      (assoc-in [:question :tool-call-id] "explain-call-free-recall")
      (assoc-in [:question :question-id] "explain-closures")
      (assoc-in [:question :kind] "explain")
      (assoc-in [:question :question]
                "用你自己的话解释：闭包捕获了什么，又不能让它成立什么？")
      (assoc-in [:question :options] [])))

(def reasoning-not-requested
  "A question whose tool call did not ask for reasoning. The surface still
   offers it: whether the tutor asked is not the learner's problem."
  (-> base-question
      (assoc-in [:question :answer-fields]
                {:confidence true :thinking false :dont-know true})))

(def validation-error
  (-> base-question
      (assoc :interaction-status :error)
      (assoc :validation {:code "answer_required"
                          :field "selected-option-ids"
                          :message "请选择一个答案，或选择“不知道”。"})))

(def submitted-answer
  {:version 1
   :question-id "concept-check-closures"
   :selected-option-ids ["scope"]
   :free-text nil
   :other-text nil
   :confidence 90
   :thinking "闭包保留创建位置的词法绑定。"
   :thinking-while-reading nil
   :dont-know false
   :correct true
   :committed-correct-answer
   "{\"option_ids\":[\"scope\"],\"explanation\":\"闭包保留创建位置的词法绑定。\"}"
   :feedback
   {:verdict "correct"
    :correct-answer "闭包保留创建位置的词法绑定。"
    :explanation "闭包保留创建位置的词法绑定。"}})

(def submitted
  (-> base-question
      (assoc :answer-state "submitted")
      (assoc :answer-draft
             (assoc empty-answer-draft
                    :selected-option-ids #{"scope"}
                    :confidence 90
                    :thinking "闭包保留创建位置的词法绑定。"))
      (assoc-in [:question :locked?] true)
      (assoc-in [:question :answer] submitted-answer)
      (assoc :interaction-status :submitted)))

(def desktop-layout
  {:width 900
   :height 450
   :nodes {"syntax" {:x 20 :y 162 :width 160 :height 112}
           "scope" {:x 240 :y 54 :width 180 :height 112}
           "functions" {:x 240 :y 270 :width 180 :height 112}
           "closures" {:x 480 :y 162 :width 185 :height 112}
           "callbacks" {:x 720 :y 54 :width 155 :height 112}
           "state" {:x 720 :y 270 :width 155 :height 112}}})

(def mobile-layout
  {:width 250
   :height 930
   :nodes {"syntax" {:x 10 :y 20 :width 230 :height 108}
           "scope" {:x 10 :y 170 :width 108 :height 128}
           "functions" {:x 132 :y 170 :width 108 :height 128}
           "closures" {:x 10 :y 356 :width 230 :height 112}
           "callbacks" {:x 10 :y 536 :width 108 :height 128}
           "state" {:x 132 :y 536 :width 108 :height 128}}})

(def plan-nodes
  [{:id "syntax" :title "函数与调用"}
   {:id "scope" :title "词法作用域"}
   {:id "functions" :title "函数作为值"}
   {:id "closures" :title "闭包"}
   {:id "callbacks" :title "回调组合"}
   {:id "state" :title "私有状态"}])

(def plan-edges
  [{:from "syntax" :to "scope"}
   {:from "syntax" :to "functions"}
   {:from "scope" :to "closures"}
   {:from "functions" :to "closures"}
   {:from "closures" :to "callbacks"}
   {:from "closures" :to "state"}])

(def node-summaries
  {"syntax" "参数、返回值与调用边界"
   "scope" "名称如何解析到外层绑定"
   "functions" "传递、返回与延迟执行"
   "closures" "保留创建位置的词法环境"
   "callbacks" "把行为交给其他函数"
   "state" "用闭包封装可变绑定"})

(def base-plan-presentation
  {:title "闭包与函数式状态"
   :summary "节点状态只表示教学轨迹位置，不代表掌握程度。"
   :node-summaries node-summaries
   :layouts {:desktop desktop-layout :mobile mobile-layout}})

(def no-plan
  {:workflow-kind "learn-teach"
   :workflow-phase "probe"
   :workflow-version 1
   :turn-id "turn-probe"
   :round-id "round-probe"
   :answer-state "none"
   :question nil
   :plan nil
   :plan-presentation
   {:title "先了解你已经知道什么"
    :summary "Probe 阶段尚未生成计划。回答几个概念问题后，系统才会提出学习路径。"
    :node-summaries {}
    :layouts {:desktop {:width 900 :height 0 :nodes {}}
              :mobile {:width 250 :height 0 :nodes {}}}}})

(def awaiting-confirmation
  {:workflow-kind "learn-teach"
   :workflow-phase "plan"
   :workflow-version 1
   :turn-id "turn-plan"
   :round-id "round-plan"
   :answer-state "none"
   :question nil
   :plan {:version 1
          :topology {:nodes plan-nodes :edges plan-edges}
          :current-node-id nil
          :visited-node-ids []
          :upcoming-node-ids ["syntax" "scope" "functions" "closures" "callbacks" "state"]}
   :plan-presentation base-plan-presentation})

(def teach-in-progress
  (-> awaiting-confirmation
      (assoc :workflow-phase "teach")
      (assoc-in [:plan :current-node-id] "closures")
      (assoc-in [:plan :visited-node-ids] ["syntax" "scope" "functions"])
      (assoc-in [:plan :upcoming-node-ids] ["callbacks" "state"])
      (assoc-in [:plan-presentation :summary]
                "Teach 正在进行：已访问过前置节点，当前停留在闭包，后续节点尚未进入。")))

(def teach-with-question
  (-> teach-in-progress
      (assoc :turn-id "turn-teach-cross-entropy")
      (assoc :round-id "round-teach-cross-entropy")
      (assoc :answer-state "waiting")
      (assoc :question
             (-> (:question base-question)
                 (assoc :tool-call-id "teach-call-cross-entropy")
                 (assoc :question-id "teach-check-cross-entropy")
                 (assoc :kind "explain")
                 (assoc :question
                        "你能解释分类任务中的 softmax、log loss 与标签分布之间的关系吗？")
                 (assoc :options [])))))

(def shell-thread-id "thread-learning-shell")

(def shell-thread
  {:id shell-thread-id
   :title "交叉熵：从 Probe 到 Teach"
   :workdir-id "synapse"
   ;; Thread times are epoch milliseconds, like every host supplies them.
   :updated-at 1793089800000
   :message-count 2})

(def shell-conversation-items
  [{:type :user
    :step-id "learning-user-1"
    :content "我想系统理解交叉熵涉及的信息论和概率论知识。"
    :status :completed}
   {:type :assistant
    :step-id "learning-assistant-1"
    :content "先确认当前理解，再沿依赖关系安排后续教学。"
    :status :completed}])

(defn production-shell-state
  "Product shell with an optional local Playbook fixture."
  [learning-state layout-mode]
  (let [state (-> app-state/default-state
                  (assoc :threads [shell-thread]
                         :workdirs [{:id "synapse"
                                     :name "synapse"
                                     :path "/Users/demo/workspace/synapse"}]
                         :active-thread-id shell-thread-id
                         :conversation-items-by-thread-id
                         {shell-thread-id shell-conversation-items})
                  (assoc-in [:ui :loading?] false)
                  (assoc-in [:ui :layout-mode] layout-mode)
                  (assoc-in [:ui :mobile :thread-view?] (= :mobile layout-mode)))]
    (cond-> state
      learning-state (assoc-in (conj model/state-path :fixture) learning-state))))

(defn roadmap-shell-state [layout with-roadmap?]
  (let [ref {:turn-id 0 :round-id 0 :tool-id "q"}
        key (session/session-key shell-thread-id)
        args {"kind" "multiple-choice" "prompt" "哪些绑定遵循词法作用域？"
              "options" [{"id" "a" "label" "let 中定义的局部绑定"}
                         {"id" "b" "label" "调用者同名的局部绑定"}
                         {"id" "c" "label" "函数参数"}]
              "answer_fields" {"confidence" true}
              "correct_answer_ids" ["c" "a"] "explanation" "函数参数和 let 绑定都是局部绑定。"}
        question-round (fn [text args]
                         {:status :completed
                          :result {:text text :stop-reason "ToolUse"
                                   :tool-calls [{:id "q" :name "ask_user_question" :args args}]}
                          :tools {"q" {:status :running}}})
        graph {:nodes [{:id "scope" :title "词法作用域" :status "mastered" :question-refs [ref]}
                       {:id "closure" :title "闭包" :status "in_progress" :question-refs [ref]}
                       {:id "binding" :title "动态绑定" :status "not_started"}]
               :edges [{:from "scope" :to "closure"} {:from "scope" :to "binding"}]
               :focus-node-id "closure"}
        snapshot {:kind :snapshot :turns {0 {:status :running
                                            :user-messages [{:text "我想理解作用域和闭包。"}]
                                            :rounds {0 (question-round "先区分定义的位置和调用的位置。" args)}}}}
        answered {:kind :delta
                  :turns {0 {:status :completed
                             :rounds {0 {:tools {"q" {:status :completed
                                                      :output {:kind "succeeded"
                                                               :value {:selected-option-ids ["a" "c"]
                                                                       :confidence 60 :correct true
                                                                       :correct-answer-ids ["c" "a"]
                                                                       :explanation (get args "explanation")}}}}}}}
                          1 {:status :running
                             :rounds {0 (question-round "闭包可以继续引用定义处的绑定。"
                                                        {"kind" "free-text" "prompt" "为什么闭包离开定义位置后还能引用局部变量？"
                                                         "answer_fields" {"confidence" true "dont_know" true}})}}}}
        data (session/ingest key (session/ingest key nil snapshot)
                             (cond-> answered with-roadmap? (assoc :learning-roadmap graph)))]
    (-> (production-shell-state nil layout)
        (assoc :rf2/host {:kind :missionary})
        (assoc-in [:resources session/index-key :data :sessions shell-thread-id]
                  (assoc shell-thread :title "理解作用域与闭包"))
        (assoc-in [:resources key] {:data data}))))
