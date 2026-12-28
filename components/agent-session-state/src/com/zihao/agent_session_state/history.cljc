(ns com.zihao.agent-session-state.history
  "Bounded, model-facing reading of one Thread's durable history.

   A reader that wants to know what happened asks this instead of loading a
   runtime: the input is the stored state `store/load-session` already returns,
   and the output is a payload a model can read. Nothing here does IO.

   This is not the browser's projection. Browser items carry interaction — item
   ids, retry/branch actions, annotation anchors, question references — which a
   model-facing payload must never grow; what the two share is the stored shape
   and the tool-result envelope's own model text.

   Bounds are part of the contract (`docs/decisions/thread-history-reading.md`):
   a Turn range, a detail level, a character budget, and a cursor that says where
   to continue. A Thread's history has no size a reader can predict, so an
   unbounded transcript is never returned."
  (:require [clojure.string :as str]
            [com.zihao.agent-session-state.chat-row :as row]
            [com.zihao.agent-session-state.interface.thread-location :as loc]
            [com.zihao.agent-session-state.thread-reference :as thread-reference]
            [com.zihao.agent-session-state.tool-result :as tool-result]))

(def elision "…")

(def detail-levels
  "Per-field display limits, before the response-wide budget."
  {:summary {:user 200 :answer 400 :thinking 0 :tool-args 0 :tool-result 0}
   :transcript {:user 1200 :answer 4000 :thinking 0 :tool-args 240 :tool-result 500}
   :full {:user :all :answer :all :thinking :all :tool-args :all :tool-result :all}})

(def default-detail :summary)
(def default-max-turns 10)
(def max-turns-limit 50)
(def default-max-chars 20000)
(def max-chars-limit 50000)
(def min-chars 1000)

(defn detail
  "The requested level, or the default when a caller names nothing. An unknown
   level throws rather than silently answering with the wrong amount of history."
  [value]
  (let [level (cond (nil? value) default-detail
                    (keyword? value) value
                    :else (keyword (str value)))]
    (if (contains? detail-levels level)
      level
      (throw (ex-info (str "Unknown detail '" value "'; use "
                           (str/join ", " (map name (keys detail-levels))) ".")
                      {:code :invalid_history_detail :detail value})))))

(defn- clamp [value low high fallback]
  (let [n (if (number? value) (long value) fallback)]
    (max low (min high n))))

(defn- clip [text limit]
  (when (and (some? text) (or (= :all limit) (pos? limit)))
    (cond
      (or (= :all limit) (<= (count text) limit)) text
      :else (str (str/replace (subs text 0 (dec limit)) #"[\uD800-\uDBFF]$" "") elision))))

(defn- user-entry [message policy]
  (let [sender (thread-reference/from-source (:source message))]
    (cond-> {:text (clip (:text message) (:user policy))}
      sender (assoc :from (thread-reference/label sender))
      (seq (:images message)) (assoc :images (count (:images message))))))

(defn- user-entries [turn-id turn {:keys [thread-id] :as policy}]
  (mapv (fn [n message]
          (cond-> (user-entry message policy)
            thread-id (assoc :location (loc/location thread-id (row/user thread-id turn-id n)))))
        (range) (:user-messages turn)))

(defn- ordered-tools [{:keys [result tools]}]
  (if (contains? result :tool-calls)
    (map (fn [{:keys [id] :as call}]
           (get tools id {:call call :status :pending}))
         (:tool-calls result))
    (map val (sort-by key tools))))

(defn- tool-status [{:keys [status output]}]
  (or (:kind output) (some-> status name)))

(defn- tool-entry [{:keys [call output] :as tool} policy]
  (let [args (when (and (not= 0 (:tool-args policy)) (some? (:args call)))
               (clip (pr-str (:args call)) (:tool-args policy)))
        result (when (and (not= 0 (:tool-result policy)) (some? output))
                 (clip (tool-result/model-text output) (:tool-result policy)))]
    (cond-> {:tool (:name call) :status (tool-status tool)}
      args (assoc :args args)
      result (assoc :result result))))

(defn- round-entry [round-id round {:keys [thread-id turn-id] :as policy}]
  (let [address (when thread-id (row/assistant thread-id turn-id round-id))
        tools (mapv (fn [tool]
                      (cond-> (tool-entry tool policy)
                        address (assoc :location (loc/location thread-id (row/tool address (get-in tool [:call :id]))))))
                    (ordered-tools round))
        text (when-not (str/blank? (:text round)) (clip (:text round) (:answer policy)))
        thinking (when-not (str/blank? (:thinking round)) (clip (:thinking round) (:thinking policy)))]
    (cond-> {:round round-id :status (some-> (:status round) name)}
      address (assoc :location (loc/location thread-id address))
      text (assoc :text text)
      (seq tools) (assoc :tools tools)
      thinking (assoc :thinking thinking)
      (:error round) (assoc :error (clip (get-in round [:error :message]) (:answer policy))))))

(defn- tool-counts [names]
  (->> names frequencies (sort-by key) (mapv (fn [[tool n]] {:tool tool :count n}))))

(defn- round-index-entry [id round policy]
  (let [{:keys [tools] :as entry} (round-entry id round policy)]
    (cond-> (dissoc entry :tools)
      (seq tools) (assoc :tool-counts (tool-counts (map :tool tools)))
      (some #(#{"failed" "cancelled"} (:status %)) tools) (assoc :tool-failure? true))))

(defn- summary-entry [turn-id turn {:keys [thread-id] :as policy}]
  (let [rounds (sort-by key (:rounds turn))
        answer-round (when (= :completed (:status turn)) (last (filter #(= :completed (:status (val %))) rounds)))
        answer (when answer-round (clip (or (:answer turn) (:text (val answer-round))) (:answer policy)))
        answer (when-not (str/blank? answer) answer)
        counts (tool-counts (map #(get-in % [:call :name]) (mapcat (comp ordered-tools val) rounds)))
        highlights (into []
                         (keep (fn [[id r]]
                                 (let [text (when (and (not (str/blank? (:text r)))
                                                       (not (and answer (= id (key answer-round)))))
                                              (clip (:text r) (:answer policy)))
                                       failures (->> (ordered-tools r)
                                                     (filter #(contains? #{"failed" "cancelled"} (tool-status %)))
                                                     (mapv #(tool-entry % policy)))
                                       failed? (or (:error r) (= :failed (:status r)))]
                                   (when (or text failed? (seq failures))
                                     (cond-> {:round id}
                                       thread-id (assoc :location (loc/location thread-id (row/assistant thread-id turn-id id)))
                                       text (assoc :text text)
                                       failed? (assoc :status "failed" :error (clip (get-in r [:error :message]) (:answer policy)))
                                       (seq failures) (assoc :tools failures))))))
                         rounds)]
    (cond-> {:turn turn-id :status (name (:status turn))
             :user (user-entries turn-id turn policy)}
      answer (assoc :answer answer :answer-round (key answer-round))
      (and thread-id answer) (assoc :answer-location (loc/location thread-id (row/assistant thread-id turn-id (key answer-round))))
      (seq counts) (assoc :tool-counts counts)
      (seq highlights) (assoc :highlights highlights))))

(defn- trim [value text-limit item-limit]
  (cond
    (map? value) (into (empty value)
                       (map (fn [[k v]]
                              [k (if (and (string? v) (#{:text :title :args :result :thinking :error :answer} k))
                                   (or (clip v text-limit) "")
                                   (trim v text-limit item-limit))])) value)
    (vector? value) (mapv #(trim % text-limit item-limit) (take item-limit value))
    :else value))

(defn- largest-fit [upper fits?]
  (loop [low 0 high upper]
    (if (= low high)
      low
      (let [mid (quot (+ low high 1) 2)]
        (if (fits? mid) (recur mid high) (recur low (dec mid)))))))

(defn- fit [value fits? cap]
  ;; Keep coordinates, names and statuses intact. First retain as many list
  ;; entries as fit with short text, then share the remaining room across fields.
  (let [items (if (fits? (trim value 1 cap)) cap
                  (largest-fit cap #(fits? (trim value 1 %))))
        text (largest-fit cap #(fits? (trim value % items)))
        fitted (trim value text items)]
    (if (fits? fitted) fitted
        (throw (ex-info "History header exceeds the character budget" {:code :history_budget_too_small})))))

(defn- paginate [entries since limit page fits? cap]
  (loop [pending (seq entries) included [] cursor since]
    (if-let [[id entry] (first pending)]
      (let [candidate (page (conj included entry) (inc id) (boolean (next pending)))]
        (cond
          (= limit (count included)) (page included cursor true)
          (fits? candidate) (recur (next pending) (conj included entry) (inc id))
          (seq included) (page included cursor true)
          ;; Fit the first entry, not the outer array: always return its coordinate.
          :else (fit (page [entry] (inc id) true) fits? cap)))
      (let [result (page included cursor false)]
        (if (fits? result) result (fit (assoc result :truncated? true) fits? cap))))))

(defn- message-rows [thread-id [turn-id turn]]
  ;; Delay projection of potentially large tool results until inside the window.
  (let [policy (:full detail-levels)]
    (concat
     (map-indexed (fn [n message]
                    [(row/user thread-id turn-id n) #(assoc (user-entry message policy) :type :user)])
                  (:user-messages turn))
     (mapcat (fn [[rid round]]
               (let [id (row/assistant thread-id turn-id rid)]
                 (cons [id #(assoc (round-entry rid (dissoc round :tools :result) policy) :type :assistant)]
                       (map (fn [tool]
                              [(row/tool id (get-in tool [:call :id])) #(assoc (tool-entry tool policy) :type :tool)])
                            (ordered-tools round)))))
             (sort-by key (:rounds turn))))))

(defn- resolve-row [state {:keys [location-thread-id row-id before after]} fits? cap]
  (let [rows (mapcat #(message-rows location-thread-id %) (sort-by key (:turns state)))
        render (fn [[id entry]] (assoc (entry) :location (loc/location location-thread-id id)))
        n (clamp before 0 20 0)]
    (loop [prior [] remaining (seq rows)]
      (if-let [[id :as current] (first remaining)]
        (if (= row-id id)
          (let [result {:message (render current) :before (mapv render prior)
                        :after (mapv render (take (clamp after 0 20 0) (rest remaining)))
                        :truncated? false}]
            (if (fits? result) result (fit (assoc result :truncated? true) fits? cap)))
          (recur (vec (take-last n (conj prior current))) (next remaining)))
        {:error :message_not_found}))))

(defn project
  "Project a history page, a Turn's Round index, or a single Round. The Server
   supplies its actual encoder and response header so the budget includes both."
  ([state] (project state {}))
  ([state {:keys [turn round since max-turns max-chars encode header] :as options}]
   (let [level (detail (:detail options))
         thread-id (:location-thread-id options)
         policy (assoc (detail-levels level) :thread-id thread-id :turn-id turn)
         since (if (number? since) (long since) 0)
         cap (clamp max-chars min-chars max-chars-limit default-max-chars)
         fits? #(<= (count ((or encode pr-str) %)) cap)
         node (get-in state [:turns turn])
         ordered-from (fn [rows] (drop-while #(< (key %) since) (sort-by key rows)))]
     (when (or (and (some? round) (nil? turn))
               (some #(and (some? %) (not (and (integer? %) (<= 0 %)))) [turn round]))
       (throw (ex-info "Use non-negative turn and round numbers; round requires turn"
                       {:code :invalid_history_coordinate})))
     (when (and (some? turn) (nil? node))
       (throw (ex-info "No such Turn" {:code :unknown_history_turn :turn turn})))
     (cond
       (and thread-id (:row-id options))
       (resolve-row state options fits? cap)

       (some? round)
       (if-let [r (get-in node [:rounds round])]
         (let [entry (round-entry round r (assoc (detail-levels :full) :thinking (if (= level :full) :all 0)
                                                 :thread-id thread-id :turn-id turn))
               result (merge header (dissoc entry :status)
                             {:turn turn :round-status (:status entry) :truncated? false})]
           (if (fits? result) result (fit (assoc result :truncated? true) fits? cap)))
         (throw (ex-info "No such Round" {:code :unknown_history_round :turn turn :round round})))

       (some? turn)
       (paginate (map (fn [[id r]] [id (round-index-entry id r (assoc (detail-levels :summary) :thread-id thread-id :turn-id turn))])
                      (ordered-from (:rounds node))) since cap
                 (fn [rows cursor truncated?]
                   (merge header {:turn turn :rounds rows :cursor cursor :truncated? truncated?}))
                 fits? cap)

       :else
       (paginate (map (fn [[id t]]
                        [id (if (= level :summary)
                              (summary-entry id t policy)
                              {:turn id :status (name (:status t))
                               :user (user-entries id t policy)
                               :rounds (mapv (fn [[rid r]] (round-entry rid r (assoc policy :turn-id id))) (sort-by key (:rounds t)))})])
                      (ordered-from (:turns state))) since
                 (clamp max-turns 1 max-turns-limit default-max-turns)
                 (fn [rows cursor truncated?]
                   (merge header {:detail level :since since :cursor cursor :truncated? truncated?
                                  :turn-count (count (:turns state)) :turns rows}))
                 fits? cap)))))
