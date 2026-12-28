(ns com.zihao.my-agent-web.rf2.ui.providers.go-view
  (:require [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.providers.go-model :as go]
            [com.zihao.my-agent-web.rf2.ui.providers.model-list :as model-list]
            [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
            [reagent.core :as r]))

(defn- model-picker
  [t candidates {:keys [pending? error]} {:keys [on-save-model on-cancel-model]}]
  (r/with-let [selected* (r/atom nil)]
    (let [selected (some #(when (and (= @selected* (:model %)) (go/addable? %)) (:model %)) candidates)
          can-submit? (and selected (not pending?))]
      [:form (sx/merge-attrs {:data-opencode-go-picker true
                             :on-submit (fn [event]
                                          (.preventDefault event)
                                          (when can-submit? (on-save-model selected)))}
                            :customProviderModelEditor)
       [ds/combobox
        {:id "opencode-go-model" :label (t :providers/add-model) :show-label? true :show-trigger? true
         :placeholder (t :providers/go-choose-model) :disabled? pending?
         :value selected :on-select #(reset! selected* %)
         :items (mapv (fn [{:keys [model label restriction] :as candidate}]
                        (let [addable? (go/addable? candidate)]
                          {:value model :disabled (not addable?) :keywords [model]
                           :label (str label
                                       (when-not addable? (str " · " (t :providers/go-unverified)))
                                       (when-let [key ({:training :providers/go-training :global :providers/go-global
                                                       :regions :providers/go-regions :training-and-regions :providers/go-training-regions}
                                                      restriction)]
                                         (str " · " (t key))))}))
                      candidates)}]
       (when error
         [:p (sx/merge-attrs {:role "alert"} :providerError) (t :providers/save-failed)])
       [:div (sx/attrs :providerActions)
        [ds/button {:label (t :providers/add-model) :variant :primary :loading? pending?
                    :disabled? (not can-submit?) :type "submit" :data-action "custom-provider/save"}]
        [ds/button {:label (t :common/cancel) :disabled? pending?
                    :data-action "custom-provider/cancel-edit" :on-click on-cancel-model}]]])))

(defn render
  [t provider key-form key-pending?
   {:keys [model-editor delete-pending? confirm-model detail-error on-edit-model on-delete-model] :as props}]
  (let [candidates (go/candidates provider)
        add? (and (:configured provider) (some go/addable? candidates))
        picker? (and add? (:go? model-editor))
        pending? (or delete-pending? (:pending? model-editor) key-pending?)]
    [:div (sx/merge-attrs {:data-opencode-go-models true} :customProviderDetail :customProviderDetailScroll)
     key-form
     [:div (sx/attrs :customProviderDetail)
      [model-list/render t {:models (:models provider) :pending? pending?
                            :confirm-delete-model confirm-model
                            :on-add-model (when (and add? (not picker?)) #(on-edit-model provider nil))
                            :on-delete-model #(on-delete-model (:catalog-id provider) (:id %))}]
      (when picker?
        [model-picker t candidates (assoc model-editor :pending? pending?) props])
      (when detail-error
        [:p (sx/merge-attrs {:role "alert"} :providerError) (t :providers/delete-failed)])]]))
