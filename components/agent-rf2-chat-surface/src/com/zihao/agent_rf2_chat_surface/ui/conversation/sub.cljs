(ns com.zihao.agent-rf2-chat-surface.ui.conversation.sub
  (:require
   [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as model]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.paths :as paths]
   [com.zihao.agent-session-state.interface.chat :as chat]
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.command-model :as command]
   [com.zihao.agent-rf2-chat-surface.markdown :as markdown]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.shared :as shared]))

(defn row-ref
  "A reference to one row of the transcript: `[turn-id row-id]`.

   Surface-local and opaque outside this namespace: `outline-id` hands these out
   and the item subscriptions read them back, so a reader goes through
   `ref-turn-id` / `ref-row-id` instead of destructuring the shape."
  [turn-id row-id]
  [turn-id row-id])

(defn ref-turn-id
  [item-ref]
  (nth item-ref 0))

(defn ref-row-id
  "The row address this reference names."
  [item-ref]
  (nth item-ref 1))

(def render-model-id ::render-model)
(def last-intent-id ::last-intent)
(def session-data-id ::session-data)
(def turn-ids-id ::turn-ids)
(def outline-id ::outline)
(def item-id ::item)

(rf/reg-sub
 session-data-id
 (fn [db [_ key]] (session/data db key)))

(rf/reg-sub
 turn-ids-id
 (fn [[_ key]] [[session-data-id key]])
 (fn [[data] [_ key]]
   (if (= :agent/chat (second key)) [] (vec (sort (keys (:turns data)))))))

(rf/reg-sub
 ::turn-raw
 (fn [[_ key]] [[session-data-id key]])
 (fn [[data] [_ _ turn-id]]
   (if (some? turn-id)
     (get-in data [:turns turn-id])
     (:pending-inputs data))))

(rf/reg-sub
 ::turn-items
 (fn [[_ key turn-id]] [[::turn-raw key turn-id]])
 (fn [[turn] [_ key turn-id media-base]]
   (let [id (:session-id (nth key 2))
         image-src (when media-base (fn [image] (str media-base (:id image) "/raw")))
         items (if (some? turn-id)
                 (chat/display-rows (session/turn-items id turn-id turn image-src))
                 (session/pending-items id turn image-src))]
     {:ordered items :by-id (into {} (map (juxt :id identity)) items)})))

(rf/reg-sub
 ::turn-outline
 (fn [[_ key turn-id media-base]] [[::turn-items key turn-id media-base]])
 (fn [[{:keys [ordered]}] [_ _ turn-id]]
   ;; Only grouping inputs cross this boundary, never message or tool bodies.
   ;; Which inputs those are is `shared/outline-fields`, declared beside the rule
   ;; that reads them, so an outline row cannot group differently from a row the
   ;; leaf renders.
   (mapv (fn [item]
           (merge {:id (:id item) :type (:type item) ::turn-id turn-id}
                  (shared/outline-fields item)))
         (filter chat/visible-row? ordered))))

(rf/reg-sub
 outline-id
 (fn [[_ key turn-ids media-base]]
   (mapv (fn [turn-id] [::turn-outline key turn-id media-base]) (conj turn-ids nil)))
 (fn [turns _]
   (let [ref (fn [item] (row-ref (::turn-id item) (:id item)))]
     (->> (into [] cat turns)
          shared/group-consecutive-tool-items
          (mapv (fn [item]
                  (if (shared/tool-group? item)
                    {:group-id (:group-id item)
                     :summary (shared/tool-group-summary item)
                     :members (mapv ref (:items item))}
                    {:item-ref (ref item)})))))))

(rf/reg-sub
 ::item-raw
 (fn [[_ key item-ref media-base]]
   (if (= :agent/chat (second key))
     [[::window-row key (ref-row-id item-ref)]]
     [[::turn-items key (ref-turn-id item-ref) media-base]]))
 (fn [[value] [_ key item-ref media-base]]
   (if (= :agent/chat (second key))
     (when value
       (session/decorate-item (:session-id (nth key 2))
                              (when media-base #(str media-base (:id %) "/raw"))
                              value))
     (get-in value [:by-id (ref-row-id item-ref)]))))

(rf/reg-sub
 ::window-row
 (fn [db [_ key row-id]] (get-in (session/data db key) [:row-cache row-id :data])))

(def window-group-id ::window-group)
(rf/reg-sub
 window-group-id
 (fn [db [_ key id]]
   (let [{:keys [type summary]} (get-in (session/data db key) [:row-cache id :data])]
     (when (= :tool-group type) summary))))

(rf/reg-sub
 item-id
 (fn [[_ key item-ref media-base]] [[::item-raw key item-ref media-base]])
 (fn [[item] _] (markdown/project item)))

(rf/reg-sub ::peek-inputs
 (fn [db [_ path]]
   (let [state (scope/state db path)]
     (if (session/enabled? state)
       (-> (select-keys state [:rf2/host :active-thread-id])
           (assoc :resources (select-keys (:resources state) [session/index-key session/runners-key])
                  :ui (select-keys (:ui state) [:thread-attention :page-hidden?])))
       state))))

(rf/reg-sub ::peeks
 (fn [[_ path]] [[::peek-inputs path]])
 (fn [[state] _] (model/thread-peeks state)))

;; Rows have their own keyed subscriptions. Only a window change, not a
;; streamed body or another Thread's UI, should invalidate this projection.
(rf/reg-sub ::inputs
 (fn [db [_ context]]
   (let [state (scope/state db context)]
     (if (session/resource-surface? state)
       (let [id (:active-thread-id state)
             ;; An administrator surface names the account it is inspecting, so
             ;; the resource key and every image URL belong to that account. The
             ;; resources themselves live at the app-db root: a scoped surface
             ;; only says which key to read.
             key (if (:session-user-id state)
                   (session/session-key id (:session-user-id state))
                   (session/read-key db id))
             resource (session/resource db key)
             data (:data resource)
             status (command/status-path {:action model/truncate-action :thread-id id})]
         [(if (:thread-id context)
            (-> (select-keys state [:active-thread-id :rf2/host :account-preferences])
                (paths/assoc-root (paths/root state))
                (assoc-in status (get-in state status)))
            (-> state (dissoc :resources) (update :ui dissoc :desktop)))
          {:session-key (when id key)
           :media-base (:session-media-base state)
           :window (:window data)
           :has-items? (boolean (or (seq (get-in data [:window :keys]))
                                    (seq (:turns data)) (seq (:pending-inputs data))))
           :loading? (and id (nil? data))
           :error (get-in resource [:error :message])
           :truncate-supported? false}])
       [state nil]))))

(rf/reg-sub render-model-id
 (fn [[_ context]] [[::inputs context] [::peeks (scope/root-path context)]])
 (fn [[[state resource] peeks] _]
   (merge (model/build-render-model state) resource {:thread-peeks peeks})))

(rf/reg-sub
 last-intent-id
 (fn [db [_ context]] (get-in (scope/state db context) paths/last-intent-path)))
