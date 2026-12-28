(ns com.zihao.my-agent-missionary.learning
  "The `ask_user_question` rendezvous, for teaching sessions only.

   A question is a Server tool, so it runs inside the session loop's own
   Missionary scheduling and cannot poll storage for an answer. It parks on a
   `m/dfv` published here, keyed by the durable identity of the question it
   asked: `[session-id turn round tool-id]`. The answer arrives over HTTP and
   resolves that cell.

   Two owners write one fact, so the order is fixed:

   1. storage: the answer commits the `:tool/completed` row itself, exactly as
      the loop would after the tool returned. A session that is not running (a
      restart) still records the answer, and the loop's own later publish is an
      idempotent no-op because the row already matches.
   2. the rendezvous: only after that commit does the cell resolve, waking the
      parked tool with the value that is already durable.

   Resolving first would make the loop publish a result it never stored through
   this path, so a second, different row could appear and kill the runtime.

   The registry lives in one host-wide atom and is deliberately not part of
   session state: a runtime restart drops it, and a restart is exactly a session
   whose pending question either already has a committed answer (which recovery
   skips, so nothing is asked again) or has none (the model asks again)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-learning.interface :as learning]
            [com.zihao.agent-session-state.interface :as session-state]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [missionary.core :as m]))

(def ^:private closed-turn-statuses
  "Turn statuses that can no longer accept an answer. A paused or failing turn
   is judged by the structural check instead: a failed round keeps no committed
   `:tool-calls`, so it no longer names a question."
  #{:completed :interrupted :cancelled :failed})

(defn- fail!
  ([status code] (fail! status code nil))
  ([status code data]
   (throw (ex-info (name code) (merge {:status status :code code} data)))))

(defn- forget!
  "Claim one pending question exactly once, or return nil when it is gone."
  [waiting key]
  (get (first (swap-vals! waiting dissoc key)) key))

(defn- result-with-roadmap
  "The one tool result a learning tool commits: the payload's JSON as the model
   text, the roadmap when this call changed it, and — for an answer — the review
   annotations the learner's reply delivered.

   `:value` stays exactly the payload: it is the identity a repeated call is
   judged by, so it cannot carry anything that depends on what was pending when
   the call ran. Annotations ride the envelope as `:annotations` for hosts and the
   browser, and their model rendering is appended to `:output` — the only field
   the model reads — through the same renderer an accepted message uses."
  ([payload before after] (result-with-roadmap payload before after nil))
  ([payload before after annotations]
   (cond-> (assoc (session-state/tool-result-valued payload)
                  :output (session/with-annotation-feedback
                            (json/write-str payload :escape-unicode false) annotations))
     (not= before after) (assoc :session/learning-roadmap after)
     (seq annotations) (assoc :annotations (vec annotations)))))

(defn- ask-task
  "Park this turn on the question the model just asked.

   Registration happens before the wait so an answer that arrives immediately
   after the round is published cannot miss the cell. Cancellation removes the
   entry without publishing, which is why the answer path judges staleness from
   the turn before it commits anything."
  [db waiting session-id context call]
  (m/sp
    (when-not (learning/current-question (:args call) (:id call))
      (throw (ex-info "ask_user_question arguments are not a question"
                      {:code :invalid_question})))
    (let [key [(str session-id) (:turn context) (:round context) (:id call) (:writer-generation context)]
          cell (m/dfv)]
      (swap! waiting assoc key cell)
      (try (or (get-in (session/load-session db session-id)
                       [:state :turns (:turn context) :rounds (:round context) :tools (:id call) :output])
               (m/? cell))
           (finally (swap! waiting dissoc key))))))

(defn- commit-answer!
  "Record one answer, and with it the review annotations it was written with.

   An answer is the learner's reply, so it spends the pending drafts exactly the
   way a submitted message does — in the transaction that records the reply, so
   the annotations are delivered once even when no runtime is running.

   Returns `{:output committed-result :settle [annotation ids]}`. `:settle` is
   empty for an answer that carried none; a repeated answer returns the stored
   result unchanged and re-names what it delivered, so the caller can retry the
   live-runtime step that follows the commit."
  [db session-id turn round tool-id generation submitted]
  (sqlite/with-write-lock db
    (let [saved (or (session/load-session db session-id) (fail! 404 :session_not_found))
          state (:state saved)
          turn-node (get-in state [:turns turn])
          round-node (get-in turn-node [:rounds round])
          calls (get-in round-node [:result :tool-calls])
          call (some #(when (= tool-id (:id %)) %) calls)
          args (:args call)
          question (when (= learning/question-tool (:name call))
                     (learning/current-question args tool-id))
          existing (get-in round-node [:tools tool-id :output])]
      (when-not (and (= generation (:writer-generation saved)) question (not (contains? closed-turn-statuses (:status turn-node))))
        (fail! 409 :answer_stale {:message "这个问题已经不需要回答了。"}))
      (when-let [error (learning/answer-error question submitted)]
        (fail! 422 :invalid_answer {:message (:message error)}))
      (let [payload (learning/grade-answer args (learning/answer submitted))
            before (:learning-roadmap state)
            after (learning/replace-links before {:turn-id turn :round-id round :tool-id tool-id}
                                          (learning/value args :node-ids) false)]
        (if existing
          (if (= (:value existing) payload)
            {:output existing :settle (into [] (map :id) (:annotations existing))}
            (fail! 409 :tool_result_conflict))
          (let [annotations (vec (:annotation-drafts state))
                output (result-with-roadmap payload before after annotations)]
            (when (or (not (and (:active? saved) (= turn (:turn saved)) (= round (:round saved))))
                      (some #(nil? (get-in round-node [:tools (:id %) :output]))
                            (take-while #(not= tool-id (:id %)) calls)))
              (fail! 409 :answer_stale {:message "这个问题已经不需要回答了。"}))
            (session/commit! db session-id {:kind :tool/completed :turn turn :round round :id tool-id
                                            :output output
                                            :annotation-drafts []})
            {:output output :settle (into [] (map :id) annotations)}))))))

(defn- answer!
  [waiting {:keys [db settle-drafts!]} session-id data]
  (let [turn (learning/value data :turn-id)
        round (learning/value data :round-id)
        tool-id (learning/value data :tool-id)]
    (when-not (and (integer? turn) (not (neg? turn))
                   (integer? round) (not (neg? round))
                   (string? tool-id) (not (str/blank? tool-id)))
      (fail! 400 :invalid_answer_identity {:message "回答缺少有效的 turn/round/tool 标识。"}))
    (let [generation (learning/value data :writer-generation)
          commit #(commit-answer! % session-id turn round tool-id generation (learning/value data :answer))
          {:keys [output settle]} (if-let [write! (:answer-transaction! db)] (write! generation commit) (commit db))]
      ;; The durable answer already spent the drafts. A runtime that is still
      ;; holding the same list has to follow before the question wakes, because
      ;; an annotation save writes that list back whole; a Thread with no
      ;; running runtime has nothing to repair.
      (when (seq settle) (settle-drafts! session-id settle))
      ;; Wake outside the DB gate; the resumed tool takes the runtime gate.
      (when-let [cell (forget! waiting [session-id turn round tool-id generation])]
        (cell output))
      {:accepted true})))

(def ^:private graph-tools
  [{:name "list_sessions"
    :description "Find recent threads and documents that contributed claims to this account. Pick a relevant result before calling list_propositions."
    :input-schema {"type" "object" "properties" {}}}
   {:name "list_propositions"
    :description "Get topic names introduced by one source. Use these as leads for a question, not as evidence of mastery."
    :input-schema {"type" "object" "required" ["session"]
                   "properties" {"session" {"type" "string" "minLength" 1
                                            "description" "Use the id field of a result from list_sessions, not its display name."}}}}])

(def graph-tool-names (set (map :name graph-tools)))

(def tool-names
  (into (conj graph-tool-names learning/question-tool) (map :name) learning/roadmap-tool-definitions))

(defn- graph-tasks [db store uid]
  (when (and store uid)
    {"list_sessions"
     (fn [_ _]
       (m/sp
         (let [chats (update-vals (session/summaries db uid)
                                  (fn [summary]
                                    (reduce (fn [row k]
                                              (update row k #(when % (str (java.time.Instant/ofEpochMilli %)))))
                                            summary [:created-at :activity-at])))]
           {:sessions (graph/birth-sessions (graph/graph-data store uid) chats (graph/sources store uid))})))
     "list_propositions"
     (fn [_ {:keys [args]}]
       (m/sp
         (let [source (learning/value args :session)]
           (when-not (and (string? source) (seq source))
             (throw (ex-info "Supply the source ID from list_sessions." {:code :invalid_graph_session})))
           {:propositions (graph/birth-proposition-names (graph/graph-data store uid) source)})))}))

(defn- roadmap-task [db id tool]
  (fn [_ {:keys [args]}]
    (m/sp
      (let [state (:state (session/load-session db id))
            roadmap (:learning-roadmap state)]
        (case tool
          "read_learning_roadmap" {:roadmap roadmap}
          "list_learning_questions" (learning/list-questions state args)
          (let [updated (case tool
                          "edit_learning_roadmap" (learning/edit-roadmap roadmap (learning/value args :operations))
                          "set_learning_question_links" (learning/set-question-links state args))]
            (result-with-roadmap {:roadmap updated} roadmap updated)))))))

(defn service
  "Build the teaching host's question machinery over the Server database.

   `options` carries the host's one hook for the live side of an answer:

   - `:settle-drafts!` — `(session-id, annotation-ids)`, called after the answer
     is committed and before the question wakes, so a running runtime drops the
     drafts that answer delivered. It must not throw and must not block: the
     durable answer already spent them, so a Thread with no running runtime simply
     has nothing to repair.

   Returns `:tool-tasks`, the `[session-id definition] -> {tool-name tool-task}`
   map the session service installs as `:server-tools` (empty for definitions
   that do not declare the question tool, so Normal is unaffected), and
   `:answer!`, the capability the answer route calls."
  ([db] (service db nil))
  ([db graph-store] (service db graph-store nil))
  ([db graph-store {:keys [settle-drafts!]}]
   (let [waiting (atom {})
         host {:db db :settle-drafts! (or settle-drafts! (fn [_ _] nil))}]
    {:tool-tasks
     (fn tool-tasks
       ([id definition] (tool-tasks id definition nil))
       ([id definition uid]
        (select-keys
          (merge {learning/question-tool (fn [context call] (ask-task db waiting id context call))}
                 (into {} (map (fn [{:keys [name]}] [name (roadmap-task db id name)]))
                       learning/roadmap-tool-definitions)
                 (graph-tasks db graph-store uid))
          (map :name (:tools definition)))))
     :answer!
     (fn [session-id data] (answer! waiting host session-id data))})))

(defn prepare-definition
  "Complete a host agent definition for the learning workflow.

   The definition is frozen into every session, so the question tool has to be
   present before the first session exists. Deriving it here keeps the model's
   JSON Schema in the brick that owns the contract instead of duplicating it in
   configuration, and an explicit declaration still wins."
  [definition]
  (if (= learning/workflow-kind (:workflow-kind definition))
    (update definition :tools
            (fn [tools]
              (into (vec tools)
                    (remove (fn [tool] (some #(= (:name tool) (:name %)) tools)))
                    (concat [learning/question-tool-definition] learning/roadmap-tool-definitions graph-tools))))
    definition))
