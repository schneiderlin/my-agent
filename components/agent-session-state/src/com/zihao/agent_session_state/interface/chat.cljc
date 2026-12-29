(ns com.zihao.agent-session-state.interface.chat
  "The chat row projection and window wire contract shared by Server and browser."
  (:require [clojure.string :as str]
            [com.zihao.agent-session-state.chat-row :as row]
            [com.zihao.agent-session-state.interface :as state]))

(def user-id row/user)
(def pending-id row/pending)
(def assistant-id row/assistant)
(def tool-id row/tool)
(def origin-id row/from-source)

(defn- shared-round [turn [number round]]
  {:round number :status (:status round) :text (or (get-in round [:result :text]) (:text round))
   :retryable (and (= :paused (:status turn)) (= :failed (:status round))
                   (:retryable? (state/classify-failure (state/public-error (:error round)))))
   :tools (mapv (fn [{:keys [call status output]}]
                  (merge {:tool (:name call) :status status}
                         (select-keys (get-in output [:value :shared]) [:result :diff])))
                (vals (:tools round)))})

(defn shared-conversation
  "Allowlisted conversation for Spaces. Never forward metadata, raw tool I/O or image IDs."
  [thread {:keys [status turns]}]
  {:thread thread :status status
   :turns (mapv (fn [[number turn]]
                  {:turn number :status (:status turn)
                   :messages (mapv :text (:user-messages turn))
                   :rounds (mapv (partial shared-round turn) (sort-by key (:rounds turn)))})
                (sort-by key turns))})

(defn index-source [source]
  (when-let [sender (state/thread-label (state/thread-reference-from-source source))]
    (let [anchor (origin-id source)]
      (cond-> {:thread sender}
        anchor (assoc :anchor-row-id anchor)))))

(defn image-urls [item image-src]
  (update item :images
          (fn [images]
            (mapv #(assoc % :src (if image-src (image-src %) (str "/api/images/" (:id %)))
                            :alt (:name %)
                            :media-type (or (:media-type %) (:media_type %)))
                  images))))

(defn- user-item [id message status]
  (cond-> {:id id :type :user :content (:text message) :images (vec (:images message))}
    (integer? (:time message)) (assoc :time (:time message))
    (seq (:source message)) (assoc :source (:source message))
    (seq (:annotations message)) (assoc :annotations (:annotations message))
    status (assoc :status status)))

(defn- round-items [id turn-id turn round-id round]
  (let [result (:result round)
        calls (if result (:tool-calls result) (vals (:tool-calls round)))
        unresolved (when (= round-id (get-in turn [:cancellation :round-id]))
                     (get-in turn [:cancellation :unresolved-tools]))
        branch? (and result (every? #(or (contains? (get-in round [:tools (:id %)]) :output)
                                        (contains? unresolved (:id %))) calls))
        error (state/public-error (:error round))
        failure (state/classify-failure error)
        actions (cond-> []
                  (and (= :failed (:status round)) (= :paused (:status turn)) (:retryable? failure))
                  (conj :retry)
                  true (conj :regenerate)
                  branch? (conj :branch))
        assistant {:id (row/assistant id turn-id round-id)
                   :type :assistant :turn-id turn-id :round-id round-id
                   :content (if result (:text result) (:text round)) :thinking (:thinking round)
                   :receiving-assistant-output? (= :running (:status round))
                   :error error :error-code (some-> (:kind failure) name)
                   :error-facts (:facts failure) :retryable false :actions actions}]
    (into [assistant]
          (map (fn [{:keys [id name args]}]
                 (let [{:keys [status output]} (get-in round [:tools id])
                       reason (when-not output (get unresolved id))
                       envelope? (state/tool-result? output)
                       value (if envelope? (:value output) output)
                       text (if envelope? (or (:output output) (:message output))
                                (if (map? (:text output)) (:text output) output))]
                   (merge (when (map? value) value)
                          (when (= "ask_user_question" name)
                            {:question-ref {:turn-id turn-id :round-id round-id :tool-id id}
                             :committed? (some? result) :output-present? (some? output)
                             :question-answer (when (state/tool-result-success? output) value)})
                          (when (seq (:annotations output)) {:annotations (:annotations output)})
                          {:id (row/tool (:id assistant) id) :type :tool
                           :tool-use-id id :tool name :arg args
                           :success (state/tool-result-success? output)
                           :images (vec (:media output))
                           :status (or status (when reason (:status turn)) :pending)
                           :result (cond
                                     reason (case reason
                                                 :unknown "本轮异常结束，执行结果未知，请先核实再重试。"
                                                 :skipped "本轮异常结束，工具未执行。"
                                                 :dispatched "本轮已取消，结果未知；工具可能仍在执行。"
                                                 :not-dispatched "本轮已取消，工具未执行。")
                                     (map? text) (or (:output text) (:message text))
                                     :else text)}))))
          calls)))

(defn turn-items [id turn-id turn]
  (into (mapv (fn [n message] (user-item (row/user id turn-id n) message nil))
              (range) (:user-messages turn))
        (if (contains? turn :external-items)
          (map (fn [[item-id {:keys [text final? role call-id name arguments success] :as item}]]
                 (let [row-id (str id ":external:" turn-id ":" item-id)]
                   (case role
                     :user (user-item row-id item nil)
                     :thinking {:id row-id :turn-id turn-id :type :thinking :thinking text}
                     :tool {:id row-id :turn-id turn-id :type :tool :tool-use-id call-id
                            :tool name :arg arguments :result text :success success
                            :status (cond (not final?) :running success :completed :else :failed)}
                     {:id row-id :turn-id turn-id :type :assistant :content text
                      :receiving-assistant-output? (and (= :running (:status turn)) (not final?))})))
               (sort-by (comp :ordinal val) (:external-items turn)))
          (mapcat (fn [[round-id round]] (round-items id turn-id turn round-id round))
                  (sort-by key (:rounds turn))))))

(defn pending-items [id inputs]
  (mapv (fn [n message] (user-item (row/pending id n) message :pending)) (range) inputs))

(defn notes-by-reply [{:keys [turns pending-inputs annotation-drafts]}]
  (let [messages (into (vec pending-inputs) (mapcat :user-messages) (vals turns))
        answers (for [[_ turn] turns [_ round] (:rounds turn) [_ tool] (:tools round)
                      note (:annotations (:output tool))] note)]
    (group-by (juxt :turn-id :round-id)
              (into (vec annotation-drafts) (map #(assoc % :sent? true))
                    (concat (mapcat :annotations messages) answers)))))

(defn display-rows
  "Split thinking from its answer and address each reply before windowing.
   Both a user message and a committed learner answer begin a new reply."
  [items]
  (loop [remaining (seq items) rows [] start nil]
    (if-let [{:keys [type id step-id thinking content question-answer] :as item} (first remaining)]
      (let [body? (and (= :assistant type) (not (:error item)) (not (str/blank? content)))
            start (cond
                    (or (= :user type) (some? question-answer)) nil
                    body? (or start id step-id)
                    :else start)
            split? (and (= :assistant type) (not (str/blank? thinking)))]
        (recur (next remaining)
               (conj (cond-> rows
                       split? (conj {:type :thinking :id (row/thinking (or id step-id)) :thinking thinking}))
                     (cond-> item
                       split? (dissoc :thinking)
                       (and body? start) (assoc :reply-start-id start)))
               start))
      rows)))

(defn visible-row? [item]
  (case (:type item)
    :user (not= :trigger (get-in item [:source :kind]))
    :assistant (or (not (str/blank? (:content item)))
                   (seq (:media item)) (seq (:media_refs item)) (seq (:_auto-media item))
                   (some? (:phase item)) (:error item))
    :thinking (not (str/blank? (:thinking item)))
    true))

(defn tool-like? [type]
  (contains? #{:tool :codex-command :codex-file-change :codex-dynamic-tool
               :codex-code-mode :codex-image-generation} type))

(def ^:private collaboration-tools #{"spawn_thread" "send_message"})

(defn standalone-tool-name? [tool]
  (or (contains? collaboration-tools tool) (= "render_media" tool)))

(defn tool-error? [item]
  (boolean (or (:error item) (:user-error item) (:tool-result-error item)
               (false? (:success item)) (contains? #{:failed "failed"} (:status item)))))

(defn standalone-tool? [{:keys [type images tool-kind question-ref tool status success] :as item}]
  (if (contains? collaboration-tools tool)
    ;; Completed means the call returned, including failure envelopes. Legacy
    ;; rows may carry only the completion status or only a success flag.
    (and (or (contains? #{:completed "completed"} status)
             (and (nil? status) (true? success)))
         (not (tool-error? item)))
    (or (and (not= "view_media" tool) (seq images)) (= :codex-image-generation type) (some? question-ref)
        (contains? #{:learner-answer "learner-answer"} tool-kind)
        (standalone-tool-name? tool))))

(defn groupable-tool? [item]
  (and (tool-like? (:type item)) (not (standalone-tool? item))))

(defn display-runs
  "Partition visible rows into [group? rows] runs for both window and full-session outlines."
  [items]
  (let [member? #(or (= :thinking (:type %)) (groupable-tool? %))]
    ;; Thinking has its own disclosure. Only add an outer group when it holds tools.
    (map (fn [run] [(boolean (some groupable-tool? run)) run]) (partition-by member? items))))

(defn tool-summary [items]
  (let [tools (filterv #(tool-like? (:type %)) items)]
    {:item-count (count items)
     :tool-count (count tools)
     :running-count (count (filter #(contains? #{:running "running"} (:status %)) tools))
     :pending-count (count (filter #(contains? #{:pending "pending" :queued "queued"} (:status %)) tools))
     :error-count (count (filter tool-error? tools))}))

(def default-limit 48)
(def max-window-limit 96)
(def child-window-budget 192)

(defn- valid-range? [{:keys [start limit]}]
  (and (integer? start) (<= 0 start 2147483647) (integer? limit) (<= 1 limit max-window-limit)))

(defn window [value]
  (when (and (map? value)
             (integer? (:limit value)) (<= 1 (:limit value) max-window-limit)
             (or (valid-range? value) (= :tail (:anchor value))
                 (and (string? (:anchor value)) (<= 1 (count (:anchor value)) 1024)))
             (or (not (contains? value :start)) (valid-range? value))
             (contains? #{nil :center :start :end} (:align value))
             (or (nil? (:children value))
                 (and (map? (:children value)) (<= (count (:children value)) 96)
                      (every? #(and (string? %) (<= (count %) 1100)) (keys (:children value)))
                      (every? #(and (map? %) (valid-range? %)) (vals (:children value)))
                      (<= (transduce (map :limit) + (vals (:children value))) child-window-budget))))
    (cond-> (select-keys value [:anchor :limit :align :start :children])
      (:children value) (update :children update-vals #(select-keys % [:start :limit])))))

(defn resolve-window [ordered positions {:keys [anchor limit align start] :as request}]
  (let [n (count ordered)
        position (get positions anchor)
        start (cond
                (some? start) (min start (max 0 (- n limit)))
                (some? position) (max 0 (- position (case align :start 0 :end (dec limit) (quot limit 2))))
                :else (max 0 (- n limit)))
        end (min n (+ start limit))]
    {:keys (into [] (subvec ordered start end)) :before? (pos? start) :after? (< end n)
     :start start :total n :tail? (and (nil? (:start request)) (nil? position))
     :request request}))

(def ^:private streams [:content :thinking])

(defn- splits-codepoint? [s n]
  ;; A provider can split an emoji between chunks. The next transfer must
  ;; replace the field, not send a standalone low surrogate across UTF-8.
  (and (pos? n) (< n (count s))
       (<= 0xD800 #?(:clj (int (.charAt ^String s (dec n))) :cljs (.charCodeAt s (dec n))) 0xDBFF)
       (<= 0xDC00 #?(:clj (int (.charAt ^String s n)) :cljs (.charCodeAt s n)) 0xDFFF)))

(defn publish-row
  "Keep current fields and revision stamps, not a chain of patches. Revisions
   advance across deletion and reuse of the same positional pending-row id."
  [old rev data]
  (if (= (:data old) data)
    old
    (reduce (fn [row k]
              (let [a (get-in old [:data k]) b (get data k)]
                (cond-> (assoc-in row [:changed k] rev)
                  (and (#{:assistant :thinking} (:type data)) (some #{k} streams)
                       (not (and (string? a) (string? b) (str/starts-with? b a))))
                  (assoc-in [:rewrite k] rev))))
            (assoc old :data data :rev rev :born (:born old rev))
            (filter #(not= (find (:data old) %) (find data %))
                    (into (set (keys (:data old))) (keys data))))))

(defn baseline [{:keys [data rev]}]
  (if (#{:assistant :thinking} (:type data))
    [rev (some-> (:content data) count) (some-> (:thinking data) count)]
    rev))

(defn snapshot [{:keys [data rev]}] {:data data :rev rev})

(defn diff [base {:keys [data rev born changed rewrite] :as row}]
  (let [[from cn tn] (if (vector? base) base [base])]
    (cond
      (or (nil? from) (< from born)) [:snapshot (snapshot row)]
      (= from rev) nil
      :else
      (let [ops (into []
                      (comp (filter #(< from (val %)))
                            (map (fn [[k _]]
                                   (let [entry (find data k)
                                         n (case k :content cn :thinking tn nil)]
                                     (cond
                                       (nil? entry) [:unset k]
                                       (and (some? n) (<= (get rewrite k 0) from)
                                            (not (splits-codepoint? (val entry) n)))
                                       [:append k (subs (val entry) n)]
                                       :else [:set k (val entry)])))))
                      changed)]
        [:patch [from rev ops]]))))

(defn apply-patch [{:keys [rev data] :as cached} [from to ops]]
  (cond
    (and rev (<= to rev)) cached
    (not= rev from) (throw (ex-info "Chat row baseline was lost" {:kind :chat/baseline-lost}))
    :else {:rev to :data (reduce (fn [result [op k value]]
                                   (case op
                                     :set (assoc result k value)
                                     :unset (dissoc result k)
                                     :append (update result k str value)))
                                 data ops)}))
