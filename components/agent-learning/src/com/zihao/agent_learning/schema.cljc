(ns com.zihao.agent-learning.schema
  "The `ask_user_question` / answer contract, shared by Server and browser.
   This namespace is the single definition of what a learner question is. Three
   things read it:

   - the Server tool that produces the question when the model asks one,
   - `com.zihao.agent-learning.projection`, which the browser runs over the
     session state it already holds,
   - the answer route that validates what the browser submitted.

   Keys may arrive as keywords or strings: Server-authored tool args keep
   keywords, but a model adapter that goes through JSON produces string keys
   (`baml_agent.clj` reads `(get block \"args\")`). Reads therefore go through
   `value`, and a projection never depends on which adapter produced the call."
  (:require [clojure.string :as str]))

(def question-tool "ask_user_question")

(def question-kinds
  "Question kinds the shared UI knows how to render. `single-choice` and
   `multiple-choice` answer with option ids; `recall` and `explain` with free
   text; `open-question` with other-text."
  #{"single-choice" "multiple-choice" "recall" "explain" "open-question"})

(def legacy-question-tool-definition
  "The tool descriptor a teaching host freezes into its agent definition.

   The JSON Schema is the *model's* contract, so its property names are the
   wire spelling (`snake_case`), which `value` already reads. Keeping it here
   means the description the model sees and the fields `question` accepts
   cannot drift apart."
  {:name question-tool
   :description
   (str "Ask the learner one question and wait for the answer. The turn stays "
        "blocked until the learner submits, so ask one question at a time and "
        "make it answerable from the prompt alone.")
   :input-schema
   {"type" "object"
    "properties"
    {"source" {"type" "string" "enum" ["ask" "probe" "recall" "quiz" "explain"]
               "description" "ask is ungraded (default). probe/recall are Probe questions; quiz/explain are teaching questions."}
     "node_id" {"type" "string" "description" "Required for quiz/explain: exact active plan node id."}
     "question_type" {"type" "string" "enum" ["predict" "check"]}
     "correct_answer_ids" {"type" "array" "items" {"type" "string"}
                            "description" "Required for probe/quiz: commit the correct option ids before asking."}
     "explanation" {"type" "string" "description" "Required for probe/quiz: explanation revealed after submission."}
     "correct_answer" {"type" "string" "description" "Required for recall/explain: complete answer committed before asking, revealed after submission for comparison."}
     "kind" {"type" "string" "enum" (vec (sort question-kinds))
             "description" "single-choice and multiple-choice need options; recall and explain take free text; open-question takes other-text."}
     "question_id" {"type" "string"
                    "description" "Stable id for this question within the session."}
     "prompt" {"type" "string"
               "description" "The question the learner reads, in the learner's language."}
     "options" {"type" "array"
                "description" "Answer choices; the submitted answer reports these ids."
                "items" {"type" "object"
                         "properties" {"id" {"type" "string"}
                                       "label" {"type" "string"}}
                         "required" ["id" "label"]}}
     "answer_fields" {"type" "object"
                      "description" "Optional answer inputs the learner may fill in."
                      "properties" {"confidence" {"type" "boolean"}
                                    "thinking" {"type" "boolean"}}}
     "answer_version" {"type" "integer"
                       "description" "Increase when re-asking the same question_id with different content."}}
    "required" ["kind" "question_id" "prompt"]}})

(def choice-kinds #{"single-choice" "multiple-choice"})
(def free-text-kinds #{"recall" "explain" "free-text"})

(def question-tool-definition
  {:name question-tool
   :description "Ask the learner one question and wait for their answer. It returns their submitted answer and, for a graded choice, whether it was correct. Include relevant existing roadmap node IDs so the learner can find the question later."
   :input-schema
   {"type" "object" "required" ["prompt" "kind"] "additionalProperties" false
    "properties"
    {"prompt" {"type" "string" "description" "Question in the learner's language, with enough context to answer."}
     "kind" {"type" "string" "enum" ["single-choice" "multiple-choice" "free-text"]}
     "options" (assoc (get-in legacy-question-tool-definition [:input-schema "properties" "options"])
                      "description" "Content choices only. The app provides ‘I don’t know’ for every question.")
     "correct_answer_ids" {"type" "array" "items" {"type" "string"}
                           "description" "Choice only. Omit for ungraded practice; otherwise grade by exact ID set equality."}
     "explanation" {"type" "string" "description" "Required for graded choice; revealed after submission."}
     "reference_answer" {"type" "string" "description" "Free text only. Shown after submission for comparison, not grading."}
     "node_ids" {"type" "array" "items" {"type" "string"}}
     "answer_fields" (get-in legacy-question-tool-definition [:input-schema "properties" "answer_fields"])}}})

(defn value
  "Read `k` from a map that may use keyword or string keys.

   JSON adapters emit underscore keys (`question_id`) while EDN and the wire
   keep the kebab-case keyword (`:question-id`), so both spellings are tried."
  [m k]
  (when (map? m)
    (let [n (name k) snake (str/replace n "-" "_")]
      (some-> (some #(find m %) [k n snake (keyword snake)]) val))))

(defn present?
  "True when a caller actually supplied a value, distinguishing false from
   absent. Used for flags that default to off."
  [m k]
  (let [n (name k) snake (str/replace n "-" "_")]
    (and (map? m) (some #(contains? m %) [k n snake (keyword snake)]))))

(defn- flag [m k]
  (let [v (value m k)]
    (boolean (if (string? v) (= "true" v) v))))

(defn- legacy-question
  "Normalize tool args into the shape the shared UI renders, or nil when the
   args cannot describe a question.

   `:answer-version` exists because the same `:question-id` may be asked again
   (for example after a wrong answer); the browser keys its local draft on
   `[turn-id tool-call-id question-id answer-version]`, so re-asking cannot
   resurrect a stale draft."
  [args tool-call-id]
  (when (map? args)
    (let [kind (value args :kind)
          question-id (value args :question-id)
          prompt (value args :prompt)]
      (when (and (string? kind) (contains? question-kinds kind)
                 (some? question-id) (some? prompt))
        (let [fields (or (value args :answer-fields) {})]
          (cond-> {:tool-call-id tool-call-id
                   :question-id question-id
                   :answer-version (or (value args :answer-version) 1)
                   :kind kind
                   :question prompt
                   :options (vec (or (value args :options) []))
                   :answer-fields {:confidence (flag fields :confidence)
                                   :thinking true
                                   :dont-know true}}
            (value args :source) (assoc :source (value args :source))
            (value args :node-id) (assoc :node-id (value args :node-id))
            (value args :question-type) (assoc :question-type (value args :question-type))))))))

(defn- not-blank? [s] (and (string? s) (not (str/blank? s))))

(defn current-question
  "Parse a question supported for execution, excluding committed answers."
  [args tool-call-id]
  (when-not (present? args :question-id)
    (let [kind (value args :kind)
          prompt (value args :prompt)
          options (value args :options)
          ids (mapv #(value % :id) (when (vector? options) options))
          correct (value args :correct-answer-ids)
          fields (value args :answer-fields)
          choice? (choice-kinds kind)]
      (when (and (or choice? (= "free-text" kind)) (not-blank? prompt)
                 (if choice?
                   (and (vector? options) (<= 2 (count ids)) (every? not-blank? ids)
                        (apply distinct? ids) (every? #(not-blank? (value % :label)) options))
                   (not (present? args :options)))
                 (if (present? args :correct-answer-ids)
                   (and choice? (vector? correct) (seq correct) (apply distinct? correct)
                        (every? (set ids) correct)
                        (or (not= "single-choice" kind) (= 1 (count correct)))
                        (not-blank? (value args :explanation)))
                   (not (present? args :explanation)))
                 (or (not (present? args :reference-answer))
                     (and (= "free-text" kind) (not-blank? (value args :reference-answer))))
                 (or (not (present? args :answer-fields))
                     (and (map? fields) (every? boolean? (vals fields)))))
        {:tool-call-id tool-call-id :kind kind :question prompt
         :options (mapv (fn [o] {:id (value o :id) :label (value o :label)}) options)
         :answer-fields {:confidence (true? (value fields :confidence))
                         :thinking true
                         :dont-know true}}))))

(defn question
  "Read current or historical question arguments for projection."
  [args tool-call-id]
  (if (present? args :question-id)
    (legacy-question args tool-call-id)
    (current-question args tool-call-id)))

(defn- valid-selection? [{:keys [kind options]} selected]
  (and (seq selected)
       (apply distinct? selected)
       (every? (set (map :id options)) selected)
       (or (not= "single-choice" kind) (= 1 (count selected)))))

(defn- invalid-answer-field [{:keys [kind answer-fields] :as question} submitted]
  (let [confidence (value submitted :confidence)
        skip (value submitted :dont-know)
        thinking (value submitted :thinking)
        selected (value submitted :selected-option-ids)
        text (value submitted :free-text)]
    (cond
      (not (map? submitted)) :answer
      (and (some? confidence)
           (not (and (:confidence answer-fields) (integer? confidence) (<= 0 confidence 100)))) :confidence
      (and (some? skip) (not (and (:dont-know answer-fields) (boolean? skip)))) :dont-know
      (and (some? thinking) (not (string? thinking))) :thinking
      (and (some? selected) (not (and (vector? selected) (every? string? selected)))) :selected-option-ids
      (and (some? text) (not (string? text))) :free-text
      skip (when (or (seq selected) (not-blank? text)) :dont-know)
      (choice-kinds kind) (when (or (not-blank? text) (not (valid-selection? question selected)))
                            :selected-option-ids)
      (or (seq selected) (str/blank? text)) :free-text)))

(defn answer-error [question submitted]
  (when-let [field (invalid-answer-field question submitted)]
    {:code "invalid_answer" :field (name field) :message "请提交符合题目要求的回答。"}))

(defn answer [submitted]
  (let [selected (value submitted :selected-option-ids)
        text (some-> (value submitted :free-text) str/trim not-empty)
        thinking (some-> (value submitted :thinking) str/trim not-empty)
        confidence (value submitted :confidence)]
    (cond-> {}
      (seq selected) (assoc :selected-option-ids (vec (sort selected)))
      text (assoc :free-text text)
      thinking (assoc :thinking thinking)
      (some? confidence) (assoc :confidence confidence)
      (true? (value submitted :dont-know)) (assoc :dont-know true))))
