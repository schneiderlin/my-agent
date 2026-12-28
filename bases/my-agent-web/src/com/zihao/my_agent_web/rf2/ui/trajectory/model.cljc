(ns com.zihao.my-agent-web.rf2.ui.trajectory.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.interface.thread :as chat-model]
   [com.zihao.my-agent-web.rf2.ui.trajectory.paths :as paths]))

(def toggle-action "trajectory/toggle")
(def select-segment-action "trajectory/select-segment")

(def lanes
  [{:id :input :label "Input"}
   {:id :model :label "Model"}
   {:id :tools :label "Tools"}
   {:id :runtime :label "Runtime"}])

(def ^:private tool-types
  #{:tool
    :codex-dynamic-tool
    :codex-command
    :codex-code-mode
    :codex-file-change})

(defn normalize-type
  [value]
  (cond
    (keyword? value) value
    (string? value) (keyword value)
    :else :runtime))

(defn item-lane
  [item]
  (let [item-type (normalize-type (:type item))]
    (cond
      (= :user item-type) :input
      (= :assistant item-type) :model
      (contains? tool-types item-type) :tools
      :else :runtime)))

(defn failed?
  [item]
  (let [status (normalize-type (:status item))]
    (or (= :user-error (normalize-type (:type item)))
        (contains? #{:error :failed :cancelled} status)
        (false? (:success item))
        (boolean (:tool-result-error item))
        (boolean (:user-error item))
        (boolean (:error item)))))

(defn running?
  [item]
  (or (true? (:streaming? item))
      (contains? #{:pending :running :in-progress :started}
                 (normalize-type (:status item)))))

(defn segment-tone
  [item]
  (cond
    (failed? item) :error
    (= :input (item-lane item)) :user
    (= :model (item-lane item)) :assistant
    (= :tools (item-lane item)) :tool
    :else :runtime))

(defn- tool-name
  [item]
  (or (:tool item)
      (case (normalize-type (:type item))
        :codex-command "Command"
        :codex-code-mode "Code Mode"
        :codex-file-change "File change"
        :codex-dynamic-tool "Tool"
        nil)))

(defn- segment-label
  [item]
  (let [item-type (normalize-type (:type item))
        status (normalize-type (:status item))]
    (str
     (cond
       (= :user item-type) "User message"
       (= :assistant item-type) "Assistant response"
       (contains? tool-types item-type) (or (tool-name item) "Tool call")
       (= :user-error item-type) "Environment error"
       :else (-> item-type name (str/replace "-" " ")))
     (when (not= :runtime status)
       (str " · " (-> status name (str/replace "-" " "))))
     (when-let [duration-ms (:duration-ms item)]
       (str " · " duration-ms " ms")))))

(defn item->segment
  [idx item]
  (let [item-type (normalize-type (:type item))
        step-id (some-> (:step-id item) str not-empty)
        ;; The row this segment points at, in the identity the conversation
        ;; paints as `data-item-id` — one order for both sides, owned by the
        ;; shared brick.
        item-id (some-> (chat-surface/conversation-item-id item)
                        str
                        not-empty)]
    {:id (str (name item-type) ":" (or item-id idx))
     :item-type item-type
     :step-id step-id
     :anchor-id item-id
     :lane (item-lane item)
     :tone (segment-tone item)
     :running? (running? item)
     :locatable? (boolean item-id)
     :label (segment-label item)}))

(defn expanded?
  [state]
  (true? (get-in state paths/expanded-path)))

(defn toggle-expanded
  [state]
  (assoc-in state paths/expanded-path (not (expanded? state))))

(defn select-segment
  [state segment-id]
  (assoc-in state paths/selected-segment-path segment-id))

(defn build-render-model
  [state]
  (let [items (chat-surface/reorder-conversation-items
               (chat-model/active-conversation-items state))
        segments (mapv item->segment (range) items)
        segments-by-lane (group-by :lane segments)
        visible-lanes (->> lanes
                           (keep (fn [{:keys [id] :as lane}]
                                   (when-let [lane-segments (seq (get segments-by-lane id))]
                                     (assoc lane
                                            :segments (vec lane-segments)
                                            :slots (mapv #(when (= id (:lane %)) %)
                                                         segments)))))
                           vec)
        selected-id (get-in state paths/selected-segment-path)]
    {:expanded? (expanded? state)
     :empty? (empty? segments)
     :segment-count (count segments)
     :selected-segment-id (when (some #(= selected-id (:id %)) segments)
                            selected-id)
     :lanes visible-lanes
     :counts (frequencies (map :tone segments))}))
