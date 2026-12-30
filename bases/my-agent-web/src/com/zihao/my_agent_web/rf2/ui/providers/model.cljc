(ns com.zihao.my-agent-web.rf2.ui.providers.model
  (:require [com.zihao.my-agent-web.rf2.ui.providers.catalogue :as catalogue]
            [com.zihao.my-agent-web.rf2.ui.providers.custom-model :as custom]
            [com.zihao.my-agent-web.rf2.ui.providers.go-model :as go]))

(def open-providers-action "thread-list/open-providers")
(def back-to-threads-action "providers/back-to-threads")
(def state-path [:ui :providers])

(def initial-state
  {:status :idle
   :model-status nil
   :selected-provider "chatgpt"
   :provider-editor nil
   :model-editor nil
   :key-editors {}
   :confirm-provider nil
   :confirm-model nil
   :detail-error nil})

(defn state
  [db]
  (merge initial-state (get-in db state-path)))

(defn assoc-state
  [db providers-state]
  (assoc-in db state-path providers-state))

(defn loading
  [providers-state]
  (assoc providers-state :status :loading :detail-error nil))

(defn- account-items [status]
  (map (fn [{:keys [id label connected] :as account}]
         {:id (str "chatgpt-plan:" id) :label (str "ChatGPT · " label)
          :account account :kind :subscription :state (if connected :signed_in :signed_out)})
       (:accounts status)))

(defn loaded
  [providers-state model-status]
  (let [selected (:selected-provider providers-state)
        provider-ids (concat (map :id (account-items (:chatgpt model-status)))
                             (map :provider (:providers model-status))
                             (map :id (:custom-providers model-status)))]
    (cond-> (assoc providers-state :status :ready :model-status model-status)
      (and (:missionary? model-status)
           (not-any? #{selected} provider-ids))
      (assoc :selected-provider (first provider-ids)))))

(defn load-failed
  [providers-state]
  (assoc providers-state :status :error
         :model-status (assoc (select-keys (:model-status providers-state) [:missionary?])
                              :error true)))

(defn select-provider
  [providers-state provider-id]
  (assoc providers-state
         :selected-provider provider-id
         :provider-editor nil
         :model-editor nil
         :detail-error nil
         :confirm-provider nil
         :confirm-model nil))

(defn new-provider
  [id]
  {:id id
   :name "New provider"
   :base-url "https://api.example.com/v1"
   :protocol "openai-chat-completions"
   :draft? true
   :models []})

(defn add-custom-provider
  [providers-state id]
  (-> providers-state
      (update :model-status custom/update-provider (new-provider id))
      (assoc :selected-provider id
             :provider-editor {:provider-id id
                               :draft (custom/provider-draft nil)
                               :pending? false
                               :error nil}
             :model-editor nil
             :detail-error nil)))

(defn edit-provider
  [providers-state provider]
  (assoc providers-state
         :provider-editor {:provider-id (:id provider)
                           :draft (custom/provider-draft
                                   (when-not (:draft? provider) provider))
                           :pending? false
                           :error nil}
         :model-editor nil
         :detail-error nil))

(defn provider-save-started
  [providers-state save-id]
  (-> providers-state
      (assoc-in [:provider-editor :save-id] save-id)
      (assoc-in [:provider-editor :pending?] true)
      (assoc-in [:provider-editor :error] nil)))

(defn owns-provider-save?
  [providers-state save-id]
  (= save-id (get-in providers-state [:provider-editor :save-id])))

(defn provider-save-failed
  [providers-state save-id]
  (cond-> providers-state
    (owns-provider-save? providers-state save-id)
    (update :provider-editor #(-> % (dissoc :save-id)
                                  (assoc :pending? false :error :save-failed)))))

(defn provider-saved
  [providers-state provider-id save-id saved]
  (let [existing (custom/provider-by-id (:model-status providers-state) provider-id)
        saved (cond-> saved
                (and (:missionary? (:model-status providers-state)) existing
                     (not (contains? saved :models)))
                (assoc :models (:models existing)))]
    (cond-> providers-state
      (not= provider-id (:id saved)) (update :model-status custom/remove-provider provider-id)
      true (update :model-status custom/update-provider saved)
      (owns-provider-save? providers-state save-id)
      (assoc :selected-provider (:id saved) :provider-editor nil :detail-error nil))))

(defn cancel-provider-edit
  [providers-state]
  (let [provider-id (get-in providers-state [:provider-editor :provider-id])
        provider (custom/provider-by-id (:model-status providers-state) provider-id)]
    (if (:draft? provider)
      (-> providers-state
          (assoc :provider-editor nil
                 :selected-provider (if (:missionary? (:model-status providers-state))
                                      (:provider (first (get-in providers-state [:model-status :providers])))
                                      "chatgpt"))
          (update :model-status custom/remove-provider provider-id))
      (assoc providers-state :provider-editor nil))))

(defn editable-model? [model]
  (empty? (:preset-id model)))

(defn edit-model
  [providers-state provider model]
  (if-not (editable-model? model)
    providers-state
    (let [go? (:go-models? provider)
          provider-id (if go? (:catalog-id provider) (:id provider))]
      (assoc providers-state
             :model-editor (cond-> {:provider-id provider-id :pending? false :error nil}
                             go? (assoc :go? true)
                             (not go?) (assoc :draft (custom/model-draft provider-id model)))
             :provider-editor nil
             :detail-error nil))))

(defn model-save-draft [providers-state input]
  (let [{:keys [go? provider-id]} (:model-editor providers-state)]
    (if go?
      (when-let [provider (some #(when (and (= go/preset-id (:provider %))
                                           (= provider-id (:catalog-id %))) %)
                                (get-in providers-state [:model-status :providers]))]
        (go/model-draft provider input))
      input)))

(defn assoc-model-draft
  [providers-state field value]
  (update-in providers-state [:model-editor :draft] custom/update-draft field value))

(defn model-save-started
  [providers-state]
  (-> providers-state
      (assoc-in [:model-editor :pending?] true)
      (assoc-in [:model-editor :error] nil)))

(defn model-save-failed
  [providers-state]
  (-> providers-state
      (assoc-in [:model-editor :pending?] false)
      (assoc-in [:model-editor :error] :save-failed)))

(defn model-saved
  [providers-state saved]
  (let [editor-provider-id (get-in providers-state [:model-editor :provider-id])
        provider-id (or (:provider-id saved) editor-provider-id)]
    (cond-> (update providers-state :model-status catalogue/update-model provider-id saved)
      (= provider-id editor-provider-id) (assoc :model-editor nil :detail-error nil))))

(defn cancel-model-edit
  [providers-state]
  (assoc providers-state :model-editor nil))

(defn confirm-provider-delete
  [providers-state provider-id]
  (assoc providers-state :confirm-provider provider-id :detail-error nil))

(defn confirm-model-delete
  [providers-state model-id]
  (assoc providers-state :confirm-model model-id :detail-error nil))

(defn delete-started
  [providers-state]
  (assoc providers-state :delete-pending? true :detail-error nil))

(defn delete-failed
  [providers-state]
  (assoc providers-state :delete-pending? false :detail-error :delete-failed))

(defn provider-deleted
  [providers-state provider-id]
  (-> providers-state
      (update :model-status custom/remove-provider provider-id)
      (assoc :selected-provider (if (:missionary? (:model-status providers-state))
                                  (:provider (first (get-in providers-state [:model-status :providers])))
                                  "chatgpt")
             :delete-pending? false
             :confirm-provider nil
             :detail-error nil)))

(defn model-deleted
  [providers-state provider-id model-id]
  (-> providers-state
      (update :model-status catalogue/remove-model provider-id model-id)
      (assoc :delete-pending? false
             :confirm-model nil
             :detail-error nil)))

(def ^:private provider-labels
  {"kimi" "Kimi"
   "minimax" "MiniMax"
   "deepseek" "DeepSeek"
   go/preset-id "OpenCode Go"})

(defn provider-label
  [provider-id]
  (get provider-labels provider-id provider-id))

(defn provider-items
  [chatgpt model-status]
  (let [builtins
        (map (fn [{:keys [provider configured key-suffix catalog-id] :as status}]
               (assoc status
                      :id provider
                      :kind :api-key
                      :go-models? (and (:missionary? model-status) (= go/preset-id provider) (some? catalog-id))
                      :label (provider-label provider)
                      :state (if configured :configured :unconfigured)
                      :key-suffix key-suffix))
             (:providers model-status))
        customs
        (map (fn [{:keys [name protocol models] :as provider}]
               (assoc provider
                      :kind :custom
                      :label name
                      :state (if (seq models) :configured :unconfigured)
                      :model-count (count models)
                      :protocol protocol))
             (:custom-providers model-status))]
    (vec
     (concat
      (when-not (:missionary? model-status)
        [{:id "chatgpt"
          :kind :account
          :label "ChatGPT"
          :state (:state chatgpt)}])
      (account-items (:chatgpt model-status))
      builtins
      customs))))

(defn replace-provider-status
  [model-status status]
  (update model-status :providers
          (fn [providers]
            (mapv #(if (= (:provider %) (:provider status))
                     (if (and (contains? % :models)
                              (some? (:catalog-id status))
                              (= (:catalog-id %) (:catalog-id status))
                              (not (contains? status :models)))
                       (assoc status :models (:models %))
                       status)
                     %)
                  providers))))

(defn provider-status-changed
  [providers-state status]
  (update providers-state :model-status replace-provider-status status))

(defn key-editor
  [providers-state {:keys [provider configured editing]}]
  (merge {:editing? (or editing (not configured))
          :pending? false
          :error nil}
         (get-in providers-state [:key-editors provider])))

(defn edit-provider-key
  [providers-state provider-id]
  (assoc-in providers-state [:key-editors provider-id]
            {:editing? true :pending? false :error nil}))

(defn provider-key-save-started
  [providers-state provider-id]
  (-> providers-state
      (assoc-in [:key-editors provider-id :pending?] true)
      (assoc-in [:key-editors provider-id :error] nil)))

(defn provider-key-saved
  [providers-state provider-id status]
  (-> providers-state
      (provider-status-changed status)
      (assoc-in [:key-editors provider-id]
                {:editing? (not (:configured status))
                 :pending? false
                 :error nil})))

(defn provider-key-save-failed
  [providers-state provider-id]
  (-> providers-state
      (assoc-in [:key-editors provider-id :pending?] false)
      (assoc-in [:key-editors provider-id :error] :save-failed)))

(defn cancel-provider-key
  [providers-state provider-id]
  (assoc-in providers-state [:key-editors provider-id]
            {:editing? false :pending? false :error nil}))
