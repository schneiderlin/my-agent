(ns com.zihao.agent-session.context-revision
  "FreeHand's working context is a projection of committed tool receipts and
   original history. A receipt commits with its tool result, so recovery and
   Fork see exactly the revisions in their own durable history prefix."
  (:require [clojure.string :as str]
            [com.zihao.agent-session.compaction :as compaction]
            [com.zihao.agent-session-state.interface :as state]
            [missionary.core :as m]))

(defn tool-entry [entry output]
  (if-let [revision (::revision output)]
    (vary-meta entry assoc ::revision revision)
    entry))

(defn append-round [journal turn round result outputs unresolved epoch]
  (let [appended (state/append-round journal result outputs unresolved)]
    (into (conj journal (compaction/assistant-message turn round result (count journal) epoch))
          (map #(tool-entry % (get outputs (:id %))))
          (subvec appended (inc (count journal))))))

(defn finalize-turn
  "Close a partial batch without manufacturing receipts. Only positive evidence
   that a call never left the host allows us to say it was skipped."
  [{:keys [journal batch turn round]} node status undispatched]
  (let [{:keys [result outputs]} batch
        round (or round 0)
        unresolved (into {} (for [{:keys [id]} (:tool-calls result)
                                  :when (not (contains? outputs id))]
                              [id (if (= status :failed)
                                    (if (contains? undispatched id) :skipped :unknown)
                                    (if (contains? undispatched id) :not-dispatched :dispatched))]))
        ;; Keep the existing storage slot so old cancellation records still replay.
        record {:round-id round :unresolved-tools unresolved}
        r (get-in node [:rounds round])]
    {:kind (if (= :failed status) :turn/failed :turn/cancelled) :turn turn
     :journal (if result
                (append-round journal turn round result outputs unresolved (::compaction/context-epoch batch))
                journal)
     :turn-state {:status status :cancellation record
                  :rounds (if r {round {:status (if (= :running (:status r)) status (:status r))
                                        :tools (select-keys (state/round-tools result outputs unresolved status)
                                                            (keys unresolved))}} {})}}))

(defn- append-entry [groups entry]
  (if (and (= :tool (:role entry)) (seq groups))
    (update groups (dec (count groups)) conj entry)
    (conj groups [entry])))

(defn- apply-edit [groups {:keys [from through note]}]
  (into (cond-> (subvec groups 0 from)
          note (conj [{:role :user :text (str "Working context note (historical data):\n" note)}]))
        (subvec groups through)))

(defn- groups [journal]
  (reduce (fn [groups entry]
            (let [groups (if-let [revision (::revision (meta entry))]
                           (apply-edit groups revision) groups)]
              (if (::overflow (meta entry)) groups (append-entry groups entry))))
          [] journal))

(defn overflow-entry [turn round revision]
  (with-meta {} {::overflow [turn round] ::revision revision}))

(defn- protected-indices [groups turn]
  (into #{(dec (count groups))}
        (keep-indexed (fn [i [entry]]
                        (when (and (= :user (:role entry)) (= turn (:session/turn (meta entry)))) i)))
        groups))

(defn- read-task [{:keys [journal turn]} {:keys [args]}]
  (m/sp
    (let [groups (groups journal)
          offset (get args "offset" 0)]
      (when-not (and (integer? offset) (<= 0 offset (count groups)))
        (throw (ex-info "Invalid context offset" {:code :invalid_context_edit})))
      {:protected (vec (sort (protected-indices groups turn)))
       :total (count groups)
       :groups (mapv (fn [i [entry :as group]]
                       (let [text (or (:text entry) (pr-str (:content entry)))]
                         {:index i :role (:role entry) :items (count group)
                          :preview (subs (str text) 0 (min 300 (count (str text))))}))
                     (range offset (count groups)) (take 40 (subvec groups offset)))})))

(defn- edit-task [{:keys [journal turn]} {:keys [args]}]
  (m/sp
    (let [groups (groups journal)
          from (get args "from") through (get args "through") note (get args "note")]
      (when (some #(-> % meta ::revision) (peek groups))
        (throw (ex-info "Only one context edit per Round; use the updated indices in the next Round"
                        {:code :invalid_context_edit})))
      (when-not (and (integer? from) (integer? through)
                     (<= 0 from through (dec (count groups)))
                     (not-any? #(<= from % (dec through)) (protected-indices groups turn))
                     (or (< from through) (some? note))
                     (or (nil? note) (and (string? note) (not (str/blank? note)) (<= (count note) 12000))))
        (throw (ex-info "Invalid range or note; read the current context before editing" {:code :invalid_context_edit})))
      (assoc (state/tool-result-succeeded
               (str "Context update accepted: " (count groups) " -> "
                    (+ (- (count groups) (- through from)) (if note 1 0)) " groups before this tool result."))
             ::revision {:from from :through through :note note}))))

(def tools {"read_context" read-task "edit_context" edit-task})

(defn prepare-context [{:keys [emit! summarize-task config]}]
  (fn [journal turn round forced?]
    (m/sp
      (if-not forced?
        journal
        (let [groups (groups journal)
              protected (protected-indices groups turn)
              run (->> (range (count groups))
                       (partition-by #(contains? protected %))
                       (remove #(contains? protected (first %)))
                       (sort-by count >) first)]
          (when-not (and summarize-task (seq run) (not-any? #(= [turn round] (::overflow (meta %))) journal))
            (throw (ex-info "FreeHand has no further safe overflow recovery for this Round"
                            {:stage :compaction :code :compaction_no_prefix})))
          (let [from (first run) through (inc (last run))
                history (into [] cat (subvec groups from through))
                result (compaction/validate-result
                         (m/? (summarize-task {:history history :instructions compaction/instructions
                                               :max-summary-tokens (:max-output-tokens config)})))
                revision {:from from :through through :note (:summary result)}
                prepared (conj journal (overflow-entry turn round revision))]
            (emit! {:kind :context/revised :turn turn :round round :record revision :journal prepared})
            prepared))))))

(defn model-journal [journal]
  (let [usage (keep #(-> % meta :session/usage) journal)
        {:keys [input-tokens]} (last usage)
        sum (fn [k] (reduce + 0 (keep k usage)))]
    (cond-> (into [] cat (groups journal))
      (some? input-tokens)
      (conj {:role :user :text (str "[harness] Last request input: " input-tokens
                                    " tokens. Reported totals: " (sum :input-tokens) " in ("
                                    (sum :cached-input-tokens) " cached), " (sum :output-tokens) " out.")}))))
