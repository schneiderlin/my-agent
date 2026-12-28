(ns com.zihao.my-agent-web.rf2.ui.learning-machine.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-learning.interface :as learning]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.wire :as wire]))

(def state-path [:ui :learning-machine])

(defn local-path [db thread-id]
  (if (some? (get-in db (conj state-path :fixture)))
    state-path
    (conj state-path :by-thread (or thread-id (:active-thread-id db)))))

(def select-option-action "learning-question/select-option")
(def select-confidence-action "learning-question/select-confidence")
(def update-free-text-action "learning-question/update-free-text")
(def update-other-text-action "learning-question/update-other-text")
(def update-thinking-action "learning-question/update-thinking")
(def choose-unknown-action "learning-question/choose-unknown")
(def submit-action "learning-question/submit")
;; The op this machine dispatches for an answer. It is a browser-owned command
;; id, not Server data: the projection never carries it.
(def answer-command "learning/answer")
(def open-plan-action "learning-plan/open")
(def close-plan-action "learning-plan/close")

(def collapse-distance-px 72)
(def expand-distance-px 24)

(def empty-answer-draft
  {:selected-option-ids #{}
   :free-text nil
   :other-text nil
   :confidence nil
   :thinking ""
   :thinking-while-reading nil
   :dont-know false})

(def confidence-levels
  [{:id 25 :label "不太确定"}
   {:id 60 :label "有些把握"}
   {:id 90 :label "很有把握"}])

(def choice-question-kinds
  #{"single-choice" "multiple-choice"})

(defn question-identity
  [state]
  (when-let [question (:question state)]
    [(:thread-id state) (:turn-id state) (:round-id state)
     (:tool-call-id question)
     (:question-id question)
     (:answer-version question) (:writer-generation state)]))

(defn- answer->draft
  [answer]
  (merge empty-answer-draft
         (select-keys (or answer {})
                      [:free-text :other-text :confidence :thinking
                       :thinking-while-reading :dont-know])
         {:selected-option-ids (set (:selected-option-ids answer))}))

(defn session-question
  "Project only committed questions that can be answered or reviewed."
  [{:keys [question-ref committed? status output-present? question-answer arg]}]
  (when (and question-ref committed?
             (or (map? question-answer) (and (= :running status) (not output-present?))))
    (let [{:keys [kind prompt options answer-fields question-id]} (wire/decode-value arg)
          {:keys [reference-answer correct-answer-ids explanation]} question-answer
          correct-ids (set correct-answer-ids)
          feedback (when question-answer
                     (when-let [correct-answer
                                (or reference-answer
                                    (when (seq correct-ids)
                                      (str/join ", " (keep #(when (correct-ids (:id %)) (:label %)) options))))]
                       {:correct-answer correct-answer :reference? (some? reference-answer)
                        :explanation explanation}))]
      (when (and (nil? question-id) (string? prompt)
                 (contains? #{"single-choice" "multiple-choice" "free-text"} kind))
        (assoc question-ref
               :answer-draft (answer->draft question-answer)
               :question {:tool-call-id (:tool-id question-ref)
                          :kind kind :question prompt :options options
                          :answer-fields answer-fields :locked? (some? question-answer)
                          :answer (cond-> question-answer feedback (assoc :feedback feedback))})))))

(defn session-data
  "The session slice the learning surface derives from.

   The chat window and the row cache are deliberately left out: streaming a
   message must not invalidate the question, the plan, or the transcript rows
   the plan's review cards read."
  ([db] (session-data db (:active-thread-id db)))
  ([db thread-id]
   (select-keys (session/data db (session/read-key db thread-id))
                [:learning-roadmap :metadata :turns :pending-questions :current-turn])))

(defn- pending-question
  [thread-id data]
  (if (contains? data :pending-questions)
    (some session-question (:pending-questions data))
    (let [[turn-id turn] (session/current-turn data)]
      (when (= :running (:status turn))
        (some (fn [item]
                (when (= :running (:status item)) (session-question item)))
              (session/turn-items thread-id turn-id turn nil))))))

(defn active-learning
  "Read current questions from committed calls and keep historical questions read-only."
  [thread-id data]
  (or (some-> (pending-question thread-id data)
              (assoc :thread-id thread-id :writer-generation (get-in data [:metadata :writer-generation])))
      (let [history (learning/projection data)]
        (if (= "waiting" (:answer-state history))
          (dissoc history :question :answer-state)
          history))))

(defn merge-draft
  "Combine the authoritative active-learning projection with the local
   interaction recorded for that same question.

   The local facts are keyed by `question-identity`, so a draft follows the
   question it was typed into: another question — or the same one at a new
   `:answer-version` — starts from the Server's stored answer instead of
   carrying the previous draft. Playbook initialization stores a `:fixture` and
   deliberately bypasses the production projection."
  [projection local]
  (if-let [fixture (:fixture local)]
    fixture
    (when projection
      (let [interaction (get-in local [:interactions (question-identity projection)])
            answer (get-in projection [:question :answer])]
        (merge projection
               {:answer-draft (or (:answer-draft interaction) (answer->draft answer))
                :validation (:validation interaction)
                :submission-id (:submission-id interaction)
                :question-collapsed? (true? (:collapsed? interaction))
                :plan-overlay-open? (true? (:plan-overlay-open? local))
                :interaction-status (if (get-in projection [:question :locked?])
                                      :submitted
                                      (:status interaction))})))))

(defn derived-state
  "The learning state of a caller that holds the whole app-db.

   The subscription graph composes these same three functions for views, so this
   is a view of the derivation, never a copy of it: app-db keeps only the local
   facts [[local-after]] writes back."
  ([db] (derived-state db (:active-thread-id db)))
  ([db thread-id]
   (let [id (or thread-id (:active-thread-id db))]
     (merge-draft (active-learning id (session-data db id))
                  (get-in db (local-path db id))))))

(defn local-after
  "Keep the local facts a transition produced, under the question they belong
   to. At most one question per thread is answerable at a time, so any other
   identity is dropped rather than accumulating."
  [local state]
  (let [identity (question-identity state)
        interaction (cond-> {:answer-draft (:answer-draft state)
                             :collapsed? (true? (:question-collapsed? state))}
                      (:submission-id state) (assoc :submission-id (:submission-id state))
                      (:interaction-status state) (assoc :status (:interaction-status state))
                      (:validation state) (assoc :validation (:validation state)))]
    (-> local
        (assoc :interactions (if identity {identity interaction} {}))
        (assoc :plan-overlay-open? (true? (:plan-overlay-open? state))))))

(defn set-plan-overlay-open
  [state open?]
  (assoc state :plan-overlay-open? (boolean open?)))

(defn question-read-only?
  [state]
  (true? (get-in state [:question :locked?])))

(defn- option-id?
  [state option-id]
  (boolean (some #(= option-id (:id %)) (get-in state [:question :options]))))

(defn select-option
  [state option-id]
  (if (or (question-read-only? state) (not (option-id? state option-id)))
    state
    (let [kind (get-in state [:question :kind])
          selected (set (get-in state [:answer-draft :selected-option-ids]))
          next-selected (if (= "multiple-choice" kind)
                          (if (contains? selected option-id)
                            (disj selected option-id)
                            (conj selected option-id))
                          #{option-id})]
      (-> state
          (assoc-in [:answer-draft :selected-option-ids] next-selected)
          (assoc-in [:answer-draft :dont-know] false)
          (assoc :interaction-status :answering)
          (assoc :validation nil)))))

(defn select-confidence
  [state level]
  (if (or (question-read-only? state)
          (not (int? level))
          (not (<= 0 level 100)))
    state
    (-> state
        (assoc-in [:answer-draft :confidence] level)
        (assoc-in [:answer-draft :dont-know] false)
        (assoc :interaction-status :answering)
        (assoc :validation nil))))

(defn update-thinking
  [state value]
  (if (question-read-only? state)
    state
    (-> state
        (assoc-in [:answer-draft :thinking] (or value ""))
        (assoc :interaction-status :answering))))

(defn update-free-text
  [state value]
  (if (question-read-only? state)
    state
    (-> state
        (assoc-in [:answer-draft :free-text] (or value ""))
        (assoc-in [:answer-draft :dont-know] false)
        (assoc :interaction-status :answering)
        (assoc :validation nil))))

(defn update-other-text
  [state value]
  (if (question-read-only? state)
    state
    (-> state
        (assoc-in [:answer-draft :other-text] (or value ""))
        (assoc-in [:answer-draft :dont-know] false)
        (assoc :interaction-status :answering)
        (assoc :validation nil))))

(defn choose-unknown
  [state]
  (if (question-read-only? state)
    state
    (-> state
        (assoc-in [:answer-draft :selected-option-ids] #{})
        (assoc-in [:answer-draft :confidence] nil)
        (assoc-in [:answer-draft :dont-know] true)
        (assoc :interaction-status :answering)
        (assoc :validation nil))))

(defn set-question-collapsed
  [state collapsed?]
  (if (or (nil? (:question state))
          (question-read-only? state))
    state
    (assoc state :question-collapsed? (boolean collapsed?))))

(defn question-collapse-after-scroll
  [state {:keys [direction distance-from-bottom]}]
  (let [collapsed? (true? (:question-collapsed? state))]
    (cond
      (and (not collapsed?)
           (= :up direction)
           (> distance-from-bottom collapse-distance-px))
      (set-question-collapsed state true)

      (and collapsed?
           (= :down direction)
           (< distance-from-bottom expand-distance-px))
      (set-question-collapsed state false)

      :else state)))

(defn validation-error
  [state]
  (let [{:keys [kind]} (:question state)
        {:keys [selected-option-ids free-text other-text dont-know]} (:answer-draft state)]
    (cond
      dont-know nil

      (and (contains? choice-question-kinds kind)
           (empty? selected-option-ids))
      {:code "answer_required"
       :field "selected-option-ids"
       :message "请选择一个答案，或选择“不知道”。"}

      (and (contains? #{"recall" "explain" "free-text"} kind)
           (str/blank? free-text))
      {:code "answer_required"
       :field "free-text"
       :message "请输入回答，或选择“不知道”。"}

      (and (= "open-question" kind)
           (str/blank? other-text))
      {:code "answer_required"
       :field "other-text"
       :message "请输入回答，或选择“不知道”。"}

      :else nil)))

(defn answer-payload
  [state]
  (let [{:keys [selected-option-ids free-text confidence thinking dont-know]} (:answer-draft state)
        {:keys [kind answer-fields]} (:question state)]
    (cond-> {}
      (and (not dont-know) (choice-question-kinds kind))
      (assoc :selected-option-ids (vec (sort selected-option-ids)))
      (and (not dont-know) (= "free-text" kind))
      (assoc :free-text (str/trim free-text))
      (and (:dont-know answer-fields) dont-know) (assoc :dont-know true)
      (and (:confidence answer-fields) (some? confidence)) (assoc :confidence confidence)
      (not (str/blank? thinking)) (assoc :thinking (str/trim thinking)))))

(defn answer-command-descriptor
  "One intent for the answer route: `turn`, `round` and `tool` plus the answer.

   A question only means something inside the turn/round/tool that asked it, so
   the durable identity travels with the answer instead of being re-derived
   Server side from \"the latest round\". Everything here comes from the
   projection the browser already holds. Only identity is sent; the stored
   output is the normalized answer, which the route derives."
  [state thread-id]
  {:op answer-command
   :thread-id thread-id
   :request (chat-surface/session-request
              thread-id "answers"
              (cond-> {:turn-id (:turn-id state)
                       :round-id (:round-id state)
                       :tool-id (get-in state [:question :tool-call-id])
                       :answer (answer-payload state)}
                (:writer-generation state) (assoc :writer-generation (:writer-generation state))))})

(defn submit-answer
  [state]
  (if (question-read-only? state)
    state
    (if-let [error (validation-error state)]
      (-> state
          (assoc :validation error)
          (assoc :interaction-status :error))
      (let [answer (answer-payload state)]
        (-> state
            (assoc-in [:question :answer]
                      (assoc answer
                             :correct nil
                             :committed-correct-answer nil))
            (assoc-in [:question :locked?] true)
            (assoc :answer-state "submitted")
            (assoc :validation nil)
            (assoc :interaction-status :submitted))))))

(defn question-render-model
  [state]
  (let [{:keys [question answer-draft validation interaction-status]} state
        selected (set (:selected-option-ids answer-draft))
        locked? (question-read-only? state)
        submitting? (= :submitting interaction-status)
        read-only? (or locked? submitting?)
        status (cond
                 locked? :submitted
                 submitting? :submitting
                 (= :error interaction-status) :error
                 (= :answering interaction-status) :answering
                 :else :pending)]
    {:semantic-id (:question-id question)
     :turn-id (:turn-id state)
     :tool-call-id (:tool-call-id question)
     :answer-version (:answer-version question)
     :status status
     :kind (:kind question)
     :prompt (:question question)
     :prompt-hiccup (:prompt-hiccup question)
     :options (mapv #(assoc % :selected? (contains? selected (:id %)))
                    (:options question))
     :confidence (:confidence answer-draft)
     :confidence-levels (mapv #(assoc % :selected? (= (:id %) (:confidence answer-draft)))
                              confidence-levels)
     :confidence-enabled? (true? (get-in question [:answer-fields :confidence]))
     :free-text-enabled? (contains? #{"recall" "explain" "free-text"} (:kind question))
     :free-text (:free-text answer-draft)
     :other-text-enabled? (= "open-question" (:kind question))
     :other-text (:other-text answer-draft)
     :unknown-enabled? (true? (get-in question [:answer-fields :dont-know]))
     :thinking (:thinking answer-draft)
     :unknown? (true? (:dont-know answer-draft))
     :read-only? read-only?
     :collapsed? (and (not read-only?) (true? (:question-collapsed? state)))
     :submitting? submitting?
     :can-submit? (and (not read-only?) (nil? (validation-error state)))
     :validation validation
     :submitted-answer (:answer question)
     :feedback (get-in question [:answer :feedback])}))

(defn- node-by-id
  [nodes]
  (into {} (map (juxt :id identity)) nodes))

(defn- endpoint
  [layout node-id side]
  (let [{:keys [x y width height]} (get layout node-id)]
    [(+ x (if (= side :out) width 0)) (+ y (/ height 2))]))

(defn- vertical-endpoint
  [layout node-id side]
  (let [{:keys [x y width height]} (get layout node-id)]
    [(+ x (/ width 2)) (+ y (if (= side :out) height 0))]))

(defn- edge-path
  [layout {:keys [from to]} viewport]
  (let [[x1 y1] (if (= :mobile viewport)
                  (vertical-endpoint layout from :out)
                  (endpoint layout from :out))
        [x2 y2] (if (= :mobile viewport)
                  (vertical-endpoint layout to :in)
                  (endpoint layout to :in))]
    (if (= :mobile viewport)
      (let [mid-y (/ (+ y1 y2) 2)]
        (str "M " x1 " " y1 " C " x1 " " mid-y ", " x2 " " mid-y ", " x2 " " y2))
      (let [mid-x (/ (+ x1 x2) 2)]
        (str "M " x1 " " y1 " C " mid-x " " y1 ", " mid-x " " y2 ", " x2 " " y2)))))

(defn- layout-model
  [plan viewport]
  (let [layout (get-in plan [:layouts viewport])]
    {:width (:width layout)
     :height (:height layout)
     :nodes (mapv (fn [node]
                    (merge node (get-in layout [:nodes (:id node)])))
                  (:nodes plan))
     :edges (mapv (fn [edge]
                    (assoc edge :path (edge-path (:nodes layout) edge viewport)))
                  (:edges plan))}))

(defn- node-ranks
  [nodes edges]
  (let [initial (zipmap (map :id nodes) (repeat 0))]
    (nth (iterate (fn [ranks]
                    (reduce (fn [result {:keys [from to]}]
                              (update result to max (inc (get result from 0))))
                            ranks
                            edges))
                  initial)
         (count nodes))))

(defn- generated-layouts
  [nodes edges]
  (let [ranks (node-ranks nodes edges)
        grouped (group-by #(get ranks (:id %)) nodes)
        desktop-nodes
        (into {}
              (mapcat (fn [[rank ranked-nodes]]
                        (map-indexed
                         (fn [index node]
                           [(:id node) {:x (+ 20 (* rank 220))
                                        :y (+ 20 (* index 134))
                                        :width 180
                                        :height 104}])
                         ranked-nodes)))
              grouped)
        mobile-nodes
        (into {}
              (map-indexed (fn [index node]
                             [(:id node) {:x 10
                                          :y (+ 20 (* index 132))
                                          :width 230
                                          :height 104}])
                           nodes))
        max-rank (apply max 0 (vals ranks))
        max-rank-size (apply max 1 (map count (vals grouped)))]
    {:desktop {:width (max 420 (+ 220 (* max-rank 220)))
               :height (max 170 (+ 40 (* max-rank-size 134)))
               :nodes desktop-nodes}
     :mobile {:width 250
              :height (max 170 (+ 40 (* (count nodes) 132)))
              :nodes mobile-nodes}}))

(defn- default-plan-presentation
  [state]
  (let [topology (get-in state [:plan :topology])]
    {:title "学习计划"
     :summary "节点状态只表示教学轨迹位置，不代表掌握程度。"
     :node-summaries {}
     :layouts (generated-layouts (:nodes topology) (:edges topology))}))

(defn roadmap-render-model [thread-id data]
  (when-let [{:keys [nodes edges focus-node-id]} (:learning-roadmap data)]
    (let [turn-items (memoize #(session/turn-items thread-id % (get-in data [:turns %]) nil))
          review (fn [{:keys [turn-id] :as ref}]
                   (some (fn [{:keys [id question-ref] :as item}]
                           (when (= ref question-ref)
                             (when-let [{:keys [question]} (session-question item)]
                               (when-let [answer (:answer question)]
                                 {:id id :prompt (:question question)
                                  :answer (or (when (:dont-know answer) "不知道")
                                              (:free-text answer)
                                              (let [selected (set (:selected-option-ids answer))]
                                                (str/join ", " (keep #(when (selected (:id %)) (:label %))
                                                                     (:options question)))))}))))
                         (turn-items turn-id)))
          nodes (mapv #(assoc % :focused? (= (:id %) focus-node-id)
                                :questions (into [] (keep review) (:question-refs %))) nodes)
          plan {:nodes nodes :edges edges :layouts (generated-layouts nodes edges)}]
      {:thread-id thread-id :focus-node-id focus-node-id
       :desktop (layout-model plan :desktop) :mobile (layout-model plan :mobile)})))

(defn- state-with-plan-presentation
  [state]
  (if (:plan-presentation state)
    state
    (assoc state :plan-presentation (default-plan-presentation state))))

(defn plan-render-model
  [state]
  (let [state (state-with-plan-presentation state)
        plan (:plan state)
        presentation (:plan-presentation state)
        topology (:topology plan)
        current-node-id (:current-node-id plan)
        visited (set (:visited-node-ids plan))
        upcoming (set (:upcoming-node-ids plan))
        nodes (mapv (fn [node]
                      (assoc node
                             :summary (get-in presentation [:node-summaries (:id node)])
                             :position (cond
                                         (= current-node-id (:id node)) :current
                                         (contains? visited (:id node)) :visited
                                         (contains? upcoming (:id node)) :upcoming
                                         :else :upcoming)))
                    (:nodes topology))
        plan* {:nodes nodes
               :edges (:edges topology)
               :layouts (:layouts presentation)}
        nodes-by-id (node-by-id nodes)]
    {:version (:version plan)
     :phase (:workflow-phase state)
     :title (:title presentation)
     :summary (:summary presentation)
     :empty? (empty? nodes)
     :node-count (count nodes)
     :current-node (some #(when (= :current (:position %)) %) nodes)
     :dependencies (mapv (fn [{:keys [from to] :as edge}]
                           (assoc edge
                                  :from-label (:title (get nodes-by-id from))
                                  :to-label (:title (get nodes-by-id to))))
                         (:edges topology))
     :desktop (layout-model plan* :desktop)
     :mobile (layout-model plan* :mobile)}))

(def phase-order ["probe" "plan" "teach"])

(defn phase-markers
  [phase]
  (let [current-index (get (zipmap phase-order (range)) phase 0)]
    (mapv (fn [index phase-id]
            {:id phase-id
             :position (cond
                         (< index current-index) :visited
                         (= index current-index) :current
                         :else :upcoming)})
          (range)
          phase-order)))

(defn plan-access-render-model
  [state plan]
  {:phase (:workflow-phase state)
   :node-count (:node-count plan)
   :current-node (:current-node plan)
   :open? (true? (:plan-overlay-open? state))
   :available? (some? (:plan state))
   :markers (phase-markers (:workflow-phase state))})

(defn plan-path-items
  [plan]
  (let [nodes (get-in plan [:topology :nodes])
        edges (get-in plan [:topology :edges])
        ranks (node-ranks nodes edges)
        current-node-id (:current-node-id plan)
        visited (set (:visited-node-ids plan))]
    (->> nodes
         (map-indexed
          (fn [index node]
            (assoc node
                   :depth (get ranks (:id node) 0)
                   :source-index index
                   :position (cond
                               (= current-node-id (:id node)) :current
                               (contains? visited (:id node)) :visited
                               :else :upcoming))))
         (sort-by (juxt :depth :source-index))
         vec)))

(defn fit-transform
  [{:keys [viewport-width viewport-height canvas-width canvas-height padding]
    :or {padding 48}}]
  (let [available-width (max 1 (- viewport-width (* 2 padding)))
        available-height (max 1 (- viewport-height (* 2 padding)))
        zoom (-> (min (/ available-width (max 1 canvas-width))
                      (/ available-height (max 1 canvas-height)))
                 (max 0.35)
                 (min 1.35))]
    {:x (/ (- viewport-width (* canvas-width zoom)) 2)
     :y (/ (- viewport-height (* canvas-height zoom)) 2)
     :zoom zoom}))

(defn zoom-transform
  [{:keys [x y zoom]} next-zoom anchor-x anchor-y]
  (let [next-zoom (-> next-zoom (max 0.35) (min 2.5))
        ratio (/ next-zoom zoom)]
    {:x (- anchor-x (* (- anchor-x x) ratio))
     :y (- anchor-y (* (- anchor-y y) ratio))
     :zoom next-zoom}))

(defn state-flags
  "The learning facts a shell's chrome reads.

   Deliberately cheaper than [[render-model]]: no question tree and no plan
   geometry, because a shell decides layout and dock classes, not content."
  [state]
  (let [waiting? (and (some? (:question state)) (not (question-read-only? state)))
        workflow? (or waiting? (= "learn-teach" (:workflow-kind state)))]
    {:workflow? workflow?
     :waiting? waiting?
     :plan? (and workflow? (some? (:plan state)))
     :question-collapsed? (and waiting? (true? (:question-collapsed? state)))}))

(defn render-model
  [state submit-shortcut]
  (let [{:keys [workflow? waiting?]} (state-flags state)
        plan (when workflow? (plan-render-model state))]
    {:workflow? workflow?
     :waiting? waiting?
     :question (when (:question state)
                 ;; The dock shares the composer's send gesture, so the answer
                 ;; fields submit with the same keystroke the composer does.
                 (assoc (question-render-model state)
                        :submit-shortcut submit-shortcut))
     :plan (when (and workflow? (:plan state)) plan)
     :plan-workspace plan
     :plan-access (when workflow? (plan-access-render-model state plan))
     :plan-path-items (when workflow? (plan-path-items (:plan state)))}))
