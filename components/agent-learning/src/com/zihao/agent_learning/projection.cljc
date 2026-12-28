(ns com.zihao.agent-learning.projection
  "The active-learning projection: a pure function of one session's display state.

   This is the whole of the browser's learning state. Nothing durable is added;
   the browser derives it from the `:agent/session` resource it already holds,
   using the same code the Server can call, because it lives in a `.cljc` brick
   both sides require.

   Input is the folded session map (`com.zihao.agent-session-state`), plus
   `:metadata` when the flow payload attaches it. Output is either nil (not a
   learning session) or

     {:workflow-kind \"learn-teach\"
      :turn-id t :round-id r
      :answer-state \"waiting\" | \"answered\"
      :question {...}          ; com.zihao.agent-learning.schema/question
      :workflow-phase \"probe\" | \"plan\" | \"teach\"
      :plan ..}

   Successful transition tool results and node-tagged questions determine phase
   and position. Question fields are present only for a readable question."
  (:require [com.zihao.agent-learning.schema :as schema]
            [com.zihao.agent-learning.rules :as rules]
            [com.zihao.agent-session-state.interface :as state]))

(def workflow-kind "learn-teach")

(defn- workflow-kind-of [session]
  (let [config (get-in session [:metadata :config])]
    (or (:workflow-kind config)
        (get-in config [:agent-definition :workflow-kind]))))

(defn- tool-nodes
  "[{:turn t :round r :id id :node node} ..] for one session, newest last."
  [session]
  (vec
    (for [[turn-id turn] (sort-by key (:turns session))
          [round-id round] (sort-by key (:rounds turn))
          [id call] (sort-by key (merge (into {} (map (fn [[id node]] [id (:call node)])) (:tools round))
                                      (:tool-calls round)))
          :let [node (or (get-in round [:tools id])
                         {:call call :status (if (contains? #{:running :completed} (:status turn))
                                             :running (:status turn))})]]
      {:turn turn-id :round round-id :id id :node node})))

(defn- payload
  "The structured value a tool committed, unwrapped from its result envelope."
  [node]
  (let [output (:output node)]
    (if (state/tool-result? output) (:value output) output)))

(defn- accepted-transition? [node]
  (and (= :completed (:status node))
       (true? (:accepted (payload node)))))

(defn- replace-plan [state topology]
  (let [{:keys [version current-node-id visited-node-ids]} (:plan state)
        ids (set (map :id (:nodes topology)))
        current (when (ids current-node-id) current-node-id)]
    (assoc state :workflow-phase (if current "teach" "plan")
                 :plan {:version (inc (or version 0))
                        :topology topology
                        :current-node-id current
                        :visited-node-ids (filterv ids visited-node-ids)})))

(defn- move-to-node [{:keys [current-node-id visited-node-ids] :as plan} next-id]
  (let [visited (cond-> (or visited-node-ids [])
                  (and current-node-id (not= current-node-id next-id)) (conj current-node-id))]
    (assoc plan :current-node-id next-id :visited-node-ids (vec (distinct visited)))))

(defn- advance [state {:keys [node]}]
  (let [{:keys [name args]} (:call node)
        next-id (schema/value args :node-id)]
    (cond
      (and (= name "probe_done") (accepted-transition? node))
      (assoc state :workflow-phase "plan" :assessment (schema/value args :assessment))

      (and (= name "plan_init") (accepted-transition? node))
      (replace-plan state (rules/plan args))

      (and (= name schema/question-tool) next-id
           (contains? #{"quiz" "explain"} (schema/value args :source))
           (contains? #{:running :completed} (:status node)))
      (-> state
          (assoc :workflow-phase "teach")
          (update :plan move-to-node next-id))

      :else state)))

(defn- question-nodes
  "Nodes produced by the question tool, newest last."
  [session]
  (filterv (fn [{:keys [node]}]
             (= schema/question-tool (get-in node [:call :name])))
           (tool-nodes session)))

(defn- running? [{:keys [node]}] (= :running (:status node)))

(defn- current-question-node
  "The node the learner is looking at.

   A pending question always wins, because that is the only one that needs an
   answer. Otherwise the newest completed question stays visible as read-only
   history. One question per round is the expected shape; within a round the
   question with the greatest id wins so the choice is deterministic."
  [session]
  (let [questions (question-nodes session)]
    (or (last (filter running? questions))
        (last questions))))

(defn projection
  "Derive the active-learning projection for one session, or nil.

   Returns nil only for non-learning sessions. A learning session without a
   readable question still has its initial Probe state."
  [session]
  (when (= workflow-kind (workflow-kind-of session))
    (merge (let [state (reduce advance {:workflow-kind workflow-kind :workflow-phase "probe"}
                               (tool-nodes session))]
             (if-let [plan (:plan state)]
               (assoc-in state [:plan :upcoming-node-ids]
                         (vec (remove (conj (set (:visited-node-ids plan)) (:current-node-id plan))
                                      (map :id (get-in plan [:topology :nodes])))))
               state))
      (when-let [{:keys [turn round id node]} (current-question-node session)]
        (when-let [question (schema/question (get-in node [:call :args]) id)]
          (let [completed? (= :completed (:status node))]
            {:turn-id turn
             :round-id round
             :answer-state (if completed? "answered" "waiting")
             :question (cond-> question
                         completed? (assoc :locked? true
                                           :answer (payload node)))}))))))
