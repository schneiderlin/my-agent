(ns com.zihao.my-agent-web.rf2.ui.providers.model-list
  (:require [clojure.string :as str]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.providers.model :as providers]
            [com.zihao.my-agent-web.rf2.ui.stylex :as sx]))

(defn- model-row [t model confirm-delete? pending? edit! delete!]
  [:li (sx/merge-attrs {:data-custom-model (:id model)} :customProviderModelRow)
   [:div (sx/attrs :customProviderModelIdentity)
    [:strong (if (str/blank? (:label model)) (:model model) (:label model))]
    [:code (:model model)]
    (when (:reasoning-replay model)
      [:span (sx/attrs :customProviderReplay) (t :providers/reasoning-replay)])]
   [:div (sx/attrs :providerActions)
    (when (and edit! (providers/editable-model? model))
      [ds/button {:label (t :common/edit) :data-action "custom-provider/edit-model"
                  :disabled? pending? :on-click #(edit! model)}])
    [ds/button {:label (t (if confirm-delete?
                            :providers/delete-model-confirm :providers/delete-model))
                :variant :danger :data-action "custom-provider/delete-model" :disabled? pending?
                :on-click #(delete! model)}]]])

(defn render
  [t {:keys [models pending? confirm-delete-model on-add-model on-edit-model on-delete-model]}]
  [:section (sx/attrs :customProviderModels)
   [:div (sx/attrs :customProviderSectionHeading)
    [:div [:h3 (sx/attrs :customProviderSubtitle) (t :providers/models)]
     [:p (sx/attrs :fieldHint) (t :providers/model-count (count models))]]
    (when on-add-model
      [ds/button {:label (t :providers/add-model) :data-action "custom-provider/add-model"
                  :disabled? pending? :on-click on-add-model}])]
   (if (seq models)
     [:ul (sx/attrs :customProviderModelList)
      (for [model models]
        ^{:key (:id model)}
        [model-row t model (= confirm-delete-model (:id model)) pending? on-edit-model on-delete-model])]
     [:p (sx/attrs :customProviderEmptyModels) (t :providers/no-models)])])
