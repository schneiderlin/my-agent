(ns com.zihao.agent-learning.interface
  "Public surface of the learning brick.

   Everything here is pure and `.cljc`, so the browser may require it: the
   Server owns the tool and the route; both sides derive the same projection."
  (:require [com.zihao.agent-learning.projection :as proj]
            [com.zihao.agent-learning.roadmap :as roadmap]
            [com.zihao.agent-learning.schema :as schema]))

(def question-tool
  "Name of the learning tool the model calls to ask the learner one question
  (\"ask_user_question\"); the tool, the projection and the answer route all key
  on this string."
  schema/question-tool)

(def question-tool-definition
  "Tool descriptor (`:name`, `:description`, `:input-schema`) a teaching host
  freezes into its agent definition. Its properties use the model's wire
  spelling (`snake_case`)."
  schema/question-tool-definition)

(def question-kinds
  "Question kinds understood by the shared parser, including frozen legacy calls."
  (conj schema/question-kinds "free-text"))

(def choice-kinds
  "Set of question kinds answered by option ids (`\"single-choice\"`,
  `\"multiple-choice\"`)."
  schema/choice-kinds)

(def free-text-kinds
  "Question kinds answered by `:free-text`, including legacy recall/explain."
  schema/free-text-kinds)

(def workflow-kind
  "The `:workflow-kind` value that marks a session as a learning session
  (\"learn-teach\"); every other session projects to nil."
  proj/workflow-kind)

(defn value
  "Reads one key from a map that may use keyword or string keys.

  Parameters:
  - `m` — map to read; may be nil (reads as absent).
  - `k` — keyword or string key; `:question-id` matches `:question-id`,
    `\"question-id\"`, and `\"question_id\"`.

  Returns: the value for `k` in either spelling, or nil when none is present.
  A present but false/nil value reads as that value, not as absent — use
  `present?` to distinguish."
  [m k]
  (schema/value m k))

(defn present?
  "Tests whether a map actually contains a key, distinguishing false from absent.

  Parameters:
  - `m` — map to test; may be nil (reads as absent).
  - `k` — keyword or string key; matches the kebab keyword, the kebab string,
    and the snake_case string.

  Returns: true when the key is present in any of those spellings, even when its
  value is false or nil."
  [m k]
  (schema/present? m k))

(def current-question
  "Parse the current executable question protocol; historical calls return nil."
  schema/current-question)

(def answer-error
  "Validate an HTTP answer against a current question, without grading it."
  schema/answer-error)

(def answer
  "Canonicalize a validated answer for durable storage."
  schema/answer)

(defn projection
  "Derives the active-learning projection of one folded session.

  Pure: nothing durable is added, so both the Server and the browser run this
  over the session state they already hold (`:turns` with `:rounds`,
  `:tool-calls`, `:tools`, plus `:metadata`) and agree on phase and position.
  The newest pending question wins; otherwise the newest completed question is
  shown read-only.

  Parameters:
  - `session` — folded session map:
    - `:metadata` — optional; `:config` supplies `:workflow-kind` or
      `[:agent-definition :workflow-kind]`.
    - `:turns` — map of turn id to turn, each with `:status`, `:rounds`, and
      each round with `:tool-calls` / `:tools`.

  Returns: nil for a non-learning session, otherwise
  `{:workflow-kind \"learn-teach\" :workflow-phase \"probe\"|\"plan\"|\"teach\"
  :plan {:version :topology :current-node-id :visited-node-ids
  :upcoming-node-ids} ...}` plus, when a readable question exists, `:turn-id`,
  `:round-id`, `:answer-state` (`\"waiting\"`|`\"answered\"`), `:question`, and on
  an answered question `:locked? true` with the stored `:answer`."
  [session]
  (proj/projection session))

(defn grade-answer
  "Grade a choice against committed option IDs, or reveal a free-text reference."
  [args answer]
  (let [ids (schema/value args :correct-answer-ids)
        reference (schema/value args :reference-answer)]
    (cond-> answer
      (seq ids) (assoc :correct (and (not (:dont-know answer))
                                    (= (set ids) (set (:selected-option-ids answer))))
                       :correct-answer-ids ids :explanation (schema/value args :explanation))
      reference (assoc :reference-answer reference))))

(def roadmap-tool-definitions roadmap/tool-definitions)
(def edit-roadmap roadmap/edit)
(def replace-links roadmap/replace-links)
(def list-questions roadmap/list-questions)
(def set-question-links roadmap/set-question-links)
