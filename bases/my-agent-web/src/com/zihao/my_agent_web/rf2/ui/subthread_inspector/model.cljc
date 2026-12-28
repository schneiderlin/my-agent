(ns com.zihao.my-agent-web.rf2.ui.subthread-inspector.model
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.paths :as paths]))

(def inspect-action "subthread-inspector/open")
(def close-action "subthread-inspector/close")
(def history-resource ::history)

(defn resource-query
  [thread-id]
  {:resource history-resource
   :params {:thread-id thread-id}})

(defn item-id
  "The id one history item keeps across the snapshot and the live stream.

   The shared surface owns the order (it is the id an upsert merges on, and the
   one painted as `data-item-id`), so this reads it instead of repeating it."
  [item]
  (chat-surface/conversation-item-id item))

(defn open
  [db inspection]
  (assoc-in db paths/root-path inspection))

(defn close
  [db]
  (assoc-in db paths/root-path nil))

(defn merge-history-items
  "Merges an HTTP history snapshot with items already received from the live
   stream. Existing items win by stable id so a delayed response cannot roll a
   child run back to an older streaming state."
  [history-items live-items]
  (let [live-by-id (into {}
                         (keep (fn [item]
                                 (when-let [id (item-id item)]
                                   [id item])))
                         live-items)
        history-ids (into #{} (keep item-id) history-items)]
    (into (mapv (fn [item]
                  (if-let [id (item-id item)]
                    (get live-by-id id item)
                    item))
                history-items)
          (remove (fn [item]
                    (contains? history-ids (item-id item))))
          live-items)))

(defn render-model
  [inspection resource-state live-items]
  (let [thread-id (:thread-id inspection)
        response (:data resource-state)
        history-items (when (= thread-id (:thread-id response))
                        (:items response))
        items (merge-history-items history-items live-items)
        native-status (:status resource-state)
        status (case native-status
                 :loaded :success
                 :fetching :loading
                 :loading :loading
                 :error :error
                 :idle)]
    (merge inspection
           {:open? (boolean thread-id)
            :items items
            :status status
            :error (or (:error resource-state)
                       (:refresh-error resource-state))})))
