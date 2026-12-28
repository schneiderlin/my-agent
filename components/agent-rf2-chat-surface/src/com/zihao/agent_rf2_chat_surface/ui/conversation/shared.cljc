(ns com.zihao.agent-rf2-chat-surface.ui.conversation.shared
  (:require
   [com.zihao.agent-rf2-chat-surface.ui.conversation.item :as conversation-item]
   [com.zihao.agent-session-state.interface.chat :as chat]))

(def tool-group-type ::tool-group)

(def tool-like-type? chat/tool-like?)

(def default-display-reorder-rules
  {:remove-empty-assistant-placeholders? true
   :move-assistant-after-tool-segment? false})

(defn- apply-move-assistant-after-tool-segment
  [items]
  (let [v (vec items)
        n (count v)]
    (if (< n 2)
      v
      (loop [i 0
             result []]
        (if (>= i n)
          result
          (let [item (nth v i)]
            (if (and (= :assistant (:type item))
                     (< (inc i) n)
                     (tool-like-type? (:type (nth v (inc i)))))
              (let [tool-end (loop [j (inc i)]
                               (if (and (< j n)
                                        (tool-like-type? (:type (nth v j))))
                                 (recur (inc j))
                                 j))]
                (recur tool-end
                       (into result (conj (subvec v (inc i) tool-end) item))))
              (recur (inc i)
                     (conj result item)))))))))

(defn reorder-items-for-display
  "Apply display reordering rules to conversation items.

   Options:
   - `:remove-empty-assistant-placeholders?` (default true)
   - `:move-assistant-after-tool-segment?` (default false)"
  ([items]
   (reorder-items-for-display items nil))
  ([items opts]
   (let [{:keys [remove-empty-assistant-placeholders?
                 move-assistant-after-tool-segment?]}
         (merge default-display-reorder-rules opts)]
     (cond->> (chat/display-rows items)
       remove-empty-assistant-placeholders?
       (filterv chat/visible-row?)
       move-assistant-after-tool-segment?
       apply-move-assistant-after-tool-segment))))

(defn tool-group?
  [item]
  (= tool-group-type (:type item)))

(def tool-item-error? chat/tool-error?)
(def standalone-tool-item? chat/standalone-tool?)

(defn outline-fields
  "The grouping inputs an outline row carries — and nothing else. A browser (or
   any incremental host) re-runs `group-consecutive-tool-items` over these rows,
   so the fields live beside the decision: a grouping input missing here is a row
   that groups one way in the host's outline and another in the rendered leaf."
  [item]
  (if (tool-like-type? (:type item))
    {:status (:status item)
     :success (:success item)
     :tool-kind (:tool-kind item)
     :question-ref (:question-ref item)
     ;; Which tool this is decides whether its row stands alone, so the name is a
     ;; grouping input like the others, not presentation detail.
     :tool (:tool item)
     :images (when (seq (:images item)) [true])
     :error (tool-item-error? item)}
    {}))

(defn group-consecutive-tool-items
  "Fold each run of thinking and ordinary tools, keeping replies and standalone rows visible."
  [items]
  (reduce (fn [result [group? run]]
            (if group?
              (conj result {:type tool-group-type
                            :group-id (str "tool-group::" (conversation-item/item-key (first run)))
                            :items (vec run)})
              (into result run)))
          [] (chat/display-runs items)))

(defn tool-group-summary
  [{:keys [items]}]
  (chat/tool-summary items))
