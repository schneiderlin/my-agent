(ns com.zihao.agent-session.chat
  "One lazily shared row index per session runtime; each socket owns only its
   viewport and compact delivery baselines."
  (:require [clojure.string :as str]
            [com.zihao.agent-flow.interface :as flow]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [missionary.core :as m]))

(defn- learning-turns [turns]
  (let [learning-tools #{"probe_done" "plan_init" "ask_user_question"}]
    (into {}
          (keep (fn [[id turn]]
                  (let [rounds (into {}
                                     (keep (fn [[id round]]
                                             (let [calls (into {} (filter #(learning-tools (:name (val %)))) (:tool-calls round))
                                                   result (filterv #(learning-tools (:name %)) (get-in round [:result :tool-calls]))
                                                   tools (into {} (filter #(learning-tools (get-in (val %) [:call :name]))) (:tools round))]
                                               (when (or (seq calls) (seq result) (seq tools))
                                                 [id (cond-> {:tool-calls calls :tools tools}
                                                       (:result round) (assoc :result {:tool-calls result}))]))))
                                     (:rounds turn))]
                    (when (seq rounds) [id {:status (:status turn) :rounds rounds}]))))
          turns)))

(defn- notes-changed? [value]
  (or (= :snapshot (:kind value))
      (contains? value :annotation-drafts) (contains? value :pending-inputs)
      (some (fn [turn]
              (or (contains? turn :user-messages)
                  (some (fn [round]
                          (or (:reset? round) (some #(contains? % :output) (vals (:tools round)))))
                        (vals (:rounds turn)))))
            (vals (:turns value)))))

(defn- outline-input [item]
  (cond
    (= :user (:type item)) item
    (= :assistant (:type item)) (boolean (chat/visible-row? item))
    (chat/groupable-tool? item) [(:status item) (chat/tool-error? item)]))

(defn- positions [ids]
  (into {} (map-indexed (fn [i id] [id i])) ids))

(defn- catalog [rows ordered rev old]
  (let [items (into [] (comp (map #(get-in rows [% :data]))
                             (filter chat/visible-row?)) ordered)
        [top groups parents]
        (reduce (fn [[top groups parents] [group? items]]
                  (if-not group?
                    [(into top (map :id) items) groups parents]
                    (let [ids (mapv :id items)
                          id (str "tools:" (first ids))
                          data {:id id :type :tool-group :summary (chat/tool-summary items)}]
                      [(conj top id)
                       (assoc groups id {:ids ids :positions (positions ids)
                                         :row (chat/publish-row (get-in old [:groups id :row]) rev data)})
                       (reduce #(assoc %1 %2 id) parents ids)])))
                [[] {} {}]
                (chat/display-runs items))]
    {:top top :positions (positions top) :groups groups :parents parents
     :users (filterv #(= :user (:type %)) items)}))

(def ^:private empty-totals
  {:turns 0 :rounds 0 :inputs 0 :outputs 0 :cache-reads 0 :usage-rounds 0 :unknown-cache 0 :external-requests 0})

(defn- add-turn-totals [totals turn sign]
  (if-not turn
    totals
    (let [rounds (:rounds turn)
          external-usage (:external-usage turn)]
      (reduce
       (fn [totals {:keys [input-tokens output-tokens cached-input-tokens]}]
         (if (or (some? input-tokens) (some? output-tokens))
           (cond-> (-> totals
                       (update :inputs + (* sign (or input-tokens 0)))
                       (update :outputs + (* sign (or output-tokens 0)))
                       (update :cache-reads + (* sign (or cached-input-tokens 0)))
                       (update :usage-rounds + sign))
             (or (nil? input-tokens)
                 (and (pos? input-tokens) (nil? cached-input-tokens)))
             (update :unknown-cache + sign))
           totals))
       (-> totals
           (update :turns + sign)
           (update :rounds + (* sign (+ (count rounds) (count external-usage))))
           (update :external-requests + (* sign (count external-usage))))
       (concat (map (comp :usage :result) (vals rounds)) (vals external-usage))))))

(defn- session-statistics [{:keys [inputs outputs cache-reads usage-rounds unknown-cache external-requests] :as totals}]
  (cond-> (select-keys totals [:turns :rounds])
    (pos? usage-rounds) (assoc :total-tokens (+ inputs outputs))
    (pos? external-requests) (assoc :input-tokens inputs :output-tokens outputs
                                           :cached-input-tokens cache-reads)
    (and (pos? inputs) (zero? unknown-cache)) (assoc :cache-hit (/ (double cache-reads) inputs))))

(defn- project [id learning? {:keys [full rev rows by-turn ordered notes active] :as previous} value]
  (let [next-full (state/ingest-session full value)
        turns (:turns next-full)
        pending (:pending-inputs next-full)
        rev (inc (or rev 0))
        notes' (if (notes-changed? value) (chat/notes-by-reply next-full) notes)
        ;; A terminal status cascades into descendant rounds and tools even if
        ;; the delta didn't name them. Ordinary stream chunks touch one turn.
        candidates (if (or (= :snapshot (:kind value)) (contains? #{:failed :cancelled} (:status value)))
                     (into (set (keys (:turns full))) (keys turns))
                     (keys (:turns value)))
        changed (into #{} (filter #(not (identical? (get-in full [:turns %]) (get turns %)))) candidates)
        ;; Replace each changed turn's contribution. Count only committed result
        ;; usage, not streaming observations, and never rescan unchanged history.
        totals (reduce (fn [totals turn]
                         (-> totals
                             (add-turn-totals (get-in full [:turns turn]) -1)
                             (add-turn-totals (get turns turn) 1)))
                       (or (:totals previous) empty-totals) changed)
        dirty (into changed
                    (when (not= notes notes')
                      (keep (fn [[turn :as k]] (when (not= (get notes k) (get notes' k)) turn))
                            (into (set (keys notes)) (keys notes')))))
        active (reduce (fn [active id]
                         (let [{:keys [status] :as turn} (get turns id)]
                           (if (contains? #{:running :paused} status)
                             (assoc active id (cond-> {:status status}
                                                (contains? turn :external-items) (assoc :external? true)))
                             (dissoc active id))))
                       (or active (sorted-map)) dirty)
        dirty (cond-> dirty (not (identical? pending (:pending-inputs full))) (conj nil))
        [rows by-turn] (reduce (fn [[rows order] turn]
                                 (let [items (if (nil? turn) (chat/pending-items id pending)
                                                 (chat/display-rows (chat/turn-items id turn (get turns turn))))
                                       ids (mapv :id items)
                                       rows' (reduce (fn [result {:keys [id type turn-id round-id] :as item}]
                                                       (assoc result id
                                                              (chat/publish-row (get rows id) rev
                                                                                (cond-> item (= :assistant type)
                                                                                  (assoc :review-notes (get notes' [turn-id round-id]))))))
                                                     rows items)]
                                   (if (= ids (get order turn []))
                                     [rows' order]
                                     [(reduce dissoc rows' (remove (set ids) (get order turn)))
                                      (if (seq ids) (assoc order turn ids) (dissoc order turn))])))
                               [(or rows {}) (or by-turn {})] dirty)
        order-changed? (not (identical? by-turn (:by-turn previous)))
        ordered (if order-changed?
                  (into (into [] cat (map val (sort-by key (dissoc by-turn nil)))) (get by-turn nil))
                  ordered)
        old-catalog (:catalog previous)
        outline (if (or order-changed?
                        (some (fn [turn]
                                (some #(not= (outline-input (get-in previous [:rows % :data]))
                                             (outline-input (get-in rows [% :data])))
                                      (get by-turn turn))) dirty))
                  (catalog rows ordered rev old-catalog)
                  old-catalog)
        rows (if (identical? outline old-catalog)
               rows
               (into (reduce dissoc rows (keys (:groups old-catalog)))
                     (map (fn [[id group]] [id (:row group)]))
                     (:groups outline)))
        current (when-let [[id status] (first (rseq active))] [id status])
        last-error (get-in rows [(peek ordered) :data :error])
        questions (when (= :running (:status (second current)))
                    (into [] (comp (map #(get-in rows [% :data]))
                                   (filter #(and (= "ask_user_question" (:tool %)) (= :running (:status %)))))
                          (get by-turn (first current))))]
    {:full next-full :rev rev :rows rows :by-turn by-turn :ordered ordered :notes notes' :active active
     :catalog outline :totals totals
     :session (cond-> (assoc (select-keys next-full [:status :title :execution-held? :last-usage
                                                    :annotation-drafts :learning-roadmap])
                             :current-turn current :pending-questions questions
                             :statistics (session-statistics totals))
                (:chatgpt-code last-error) (assoc :plan-error (select-keys last-error [:model-id :chatgpt-code :category]))
                learning? (assoc :turns (learning-turns turns)))}))

(defn index-signal [id config signal]
  (let [learning? (= "learn-teach" (or (:workflow-kind config) (get-in config [:agent-definition :workflow-kind])))]
    (m/signal (m/eduction (drop 1) (m/reductions (partial project id learning?) nil signal)))))

(defn- user-entry [positions {:keys [id content source images time]}]
  (let [sender (chat/index-source source)
        text (str/trim (str/replace (or content "") #"(?U)\s+" " "))
        preview (if (> (.codePointCount text 0 (count text)) 100)
                  (str (subs text 0 (.offsetByCodePoints text 0 99)) "…")
                  text)]
    (cond-> {:row-id id :position (get positions id) :preview preview :image? (boolean (seq images))}
      sender (assoc :source sender)
      (integer? time) (assoc :time time))))

(defn- user-page [before {:keys [positions users]}]
  (let [cursor (if before (get positions before -1) (count positions))
        end (loop [lo 0 hi (count users)]
              (if (= lo hi)
                lo
                (let [mid (quot (+ lo hi) 2)]
                  (if (< (get positions (:id (nth users mid))) cursor)
                    (recur (inc mid) hi)
                    (recur lo mid)))))
        start (max 0 (- end 100))]
    {:kind :snapshot :before? (pos? start)
     :entries (mapv (partial user-entry positions) (subvec users start end))}))

(defn user-message-index [index> before]
  ;; Streaming chunks reuse the same catalog. Only materialize previews for
  ;; subscribed pages, and suppress unrelated outline changes on the wire.
  (m/eduction (comp (map :catalog) (dedupe) (map (partial user-page before)) (dedupe)) index>))

(defn- select-window [{:keys [catalog]} {:keys [anchor children] :as request}]
  (let [{:keys [top positions groups parents]} catalog
        parent (get parents anchor)
        top-window (chat/resolve-window top positions (cond-> request parent (assoc :anchor parent)))
        child-windows
        (into {}
              (keep (fn [id]
                      (let [{:keys [ids positions]} (get groups id)
                            range (or (get children id)
                                      (when (and (= id parent) (not (contains? request :children)))
                                        {:anchor anchor :limit 24}))]
                        (when (and ids range)
                          [id (dissoc (chat/resolve-window ids positions range) :request)]))))
              (:keys top-window))]
    (assoc top-window :request request :top (:keys top-window) :children child-windows
           :keys (into (:keys top-window) (mapcat :keys) (vals child-windows)))))

(defn observe [index> metadata initial]
  (let [input (m/store initial)
        metadata> (if (map? metadata) (m/signal (m/seed [metadata])) metadata)
        source (m/latest #(assoc-in %1 [:session :metadata] %2) index> metadata>)]
    {:input! (fn [value] (when-let [window (chat/window value)] (input window)))
     :flow (flow/window-frames {:baseline chat/baseline :snapshot chat/snapshot :diff chat/diff
                                :max-baselines 384}
                               select-window source input)}))
