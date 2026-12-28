(ns com.zihao.my-agent-web.rf2.ui.providers.custom-view
  (:require [clojure.string :as str]
            [com.zihao.agent-model.interface.compaction-templates :as templates]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.providers.custom-model :as custom]
            [com.zihao.my-agent-web.rf2.ui.providers.model-list :as model-list]
            [com.zihao.my-agent-web.rf2.ui.providers.native-form :as native-form]
            [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
            [reagent.core :as r]))

(defn- protocol-label [t protocol]
  (t (case protocol
       "openai-responses" :providers/protocol-responses
       "anthropic-messages" :providers/protocol-anthropic
       :providers/protocol-chat)))

(defn- field
  [t id name label-key value
   & [{:keys [type placeholder hint disabled? required? min list on-change]}]]
  (let [controlled? (some? on-change)]
    [:label (sx/merge-attrs {:for id} :customProviderField)
     [:span (sx/attrs :customProviderFieldLabel) (t label-key)]
     [:input (sx/merge-attrs
              (cond-> {:id id
                       :name name
                       :type (or type "text")
                       :placeholder placeholder
                       :list list
                       :disabled disabled?
                       :required (boolean required?)
                       :data-provider-field id}
                min (assoc :min min)
                controlled? (assoc :value (str (or value "")) :on-change on-change)
                (not controlled?) (assoc :default-value (str (or value ""))))
              :field)]
     (when hint [:span (sx/attrs :fieldHint) hint])]))

(defn- editor-actions [t {:keys [save-label pending? on-cancel]}]
  [:div (sx/attrs :providerActions)
   [ds/button {:label (t save-label) :variant :primary :loading? pending?
               :disabled? pending?
               :type "submit"
               :data-action "custom-provider/save"}]
   [ds/button {:label (t :common/cancel) :disabled? pending?
               :data-action "custom-provider/cancel-edit"
               :on-click on-cancel}]])

(defn- protocol-field [t protocol pending?]
  (r/with-let [selected* (r/atom protocol)]
    [:div (sx/attrs :customProviderField)
     [:label (sx/merge-attrs {:for "custom-provider-protocol"} :customProviderFieldLabel)
      (t :providers/protocol)]
     [ds/settings-select {:id "custom-provider-protocol"
                          :label (t :providers/protocol)
                          :value @selected*
                          :options custom/protocols
                          :disabled? pending?
                          :trigger-attrs {:data-provider-field "protocol"}
                          :on-select #(reset! selected* %)}]
     [:input {:type "hidden" :name "protocol" :value @selected* :disabled pending?}]]))

(defn- provider-editor-view
  [t provider {:keys [draft pending? error]}
   {:keys [on-save-provider on-cancel-provider]}]
  [:form (sx/merge-attrs
          {:data-custom-provider-editor true
           :on-submit (fn [event]
                        (.preventDefault event)
                        (let [{:keys [api-key] :as values} (native-form/values event)]
                          (on-save-provider
                           (-> values
                               (dissoc :api-key)
                               (assoc :id (:id draft)
                                      :api-key-present? (not (str/blank? api-key))))
                           api-key)))}
          :customProviderEditor)
   [:div (sx/attrs :customProviderSectionHeading [:customProviderEditorHeading])
    [:div
     [:p (sx/attrs :eyebrow) (t :providers/custom-provider)]
     [:h2 (sx/attrs :customProviderTitle)
      (t (if (:draft? provider) :providers/add-custom :providers/edit-custom))]]
    [ds/button {:label (t :common/close)
                :data-action "custom-provider/close-editor"
                :on-click on-cancel-provider}]]
   [field t "custom-provider-name" "name" :providers/provider-name (:name draft)
    {:placeholder "OpenRouter / Local vLLM" :disabled? pending? :required? true}]
   [field t "custom-provider-base-url" "base-url" :providers/base-url (:base-url draft)
    {:type "url" :placeholder "https://api.example.com/v1"
     :disabled? pending? :required? true}]
   ^{:key (:id draft)} [protocol-field t (:protocol draft) pending?]
   [:label (sx/merge-attrs {:for "custom-provider-api-key"} :customProviderField)
    [:span (sx/attrs :customProviderFieldLabel) (t :providers/new-api-key)]
    [:input (sx/merge-attrs
             {:id "custom-provider-api-key"
              :name "api-key"
              :type "password"
              :default-value ""
              :disabled pending?
              :required (boolean (:draft? provider))
              :data-provider-field "custom-provider-api-key"
              :auto-complete "new-password"}
             :field)]
    (when-not (:draft? provider)
      [:span (sx/attrs :fieldHint) (t :providers/key-unchanged)])]
   (when error
     [:p (sx/merge-attrs {:role "alert"} :providerError)
      (t :providers/save-failed)])
   [editor-actions t {:save-label :providers/save-provider
                      :pending? pending?
                      :on-cancel on-cancel-provider}]])

(def ^:private model-preset-list-id "custom-model-preset-options")
(def ^:private effort-list-id "custom-model-effort-values")

(defn- model-preset-options
  []
  [:datalist {:id model-preset-list-id}
   (for [{:keys [model label]} custom/model-presets]
     ^{:key model} [:option {:value model :label label}])])

(defn- effort-suggestions
  []
  [:datalist {:id effort-list-id}
   (for [effort custom/effort-suggestions]
     ^{:key effort} [:option {:value effort}])])

(defn- default-effort-field
  [t {:keys [draft pending?]} change!]
  (let [options (custom/parse-effort-options (:effort-options draft))
        label (t :providers/default-effort)
        ;; The SDK needs a non-empty option value even when the draft stores "".
        encode #(str "effort:" %)]
    [:div (sx/attrs :customProviderField)
     [:label (sx/merge-attrs {:for "custom-model-default-effort"} :customProviderFieldLabel)
      label]
     [ds/settings-select
      {:id "custom-model-default-effort"
       :label label
       :value (encode (:default-effort draft))
       :options (into [{:value (encode "") :label (t :providers/effort-none)}]
                      (map (fn [effort] {:value (encode effort) :label effort}))
                      options)
       :disabled? (boolean (or pending? (empty? options)))
       :trigger-attrs {:data-provider-field "default-effort"
                       :aria-describedby "custom-model-default-effort-hint"}
       :on-select #(change! :default-effort (subs % (count "effort:")))}]
     [:span (sx/merge-attrs {:id "custom-model-default-effort-hint"} :fieldHint)
      (t :providers/default-effort-hint)]]))

(defn- toggle-field
  [t {:keys [id label-key description-key draft-key pending? draft]} change!]
  [ds/preference-switch
   {:id id
    :title (t label-key)
    :description (when description-key (t description-key))
    :checked? (boolean (get draft draft-key))
    :disabled? pending?
    :on-change #(change! draft-key %)
    :attrs {:data-provider-field draft-key}}])

(defn- model-editor-view
  [t provider {:keys [draft pending? error] :as editor}
   {:keys [on-save-model on-cancel-model on-change-draft missionary?]}]
  (let [change! (or on-change-draft (fn [& _]))]
    [:form (sx/merge-attrs
            {:data-custom-model-editor true
             :on-submit (fn [event]
                          (.preventDefault event)
                          (on-save-model draft))}
            :customProviderModelEditor)
     [:div (sx/attrs :customProviderSectionHeading [:customProviderEditorHeading])
      [:h3 (sx/attrs :customProviderSubtitle) (t :providers/edit-model)]
      [ds/button {:label (t :common/close)
                  :data-action "custom-provider/close-model-editor"
                  :on-click on-cancel-model}]]
     [field t "custom-model-id" "model" :providers/model-id (:model draft)
      {:placeholder "provider/model-name" :disabled? pending? :required? true
       :list model-preset-list-id
       :hint (t :providers/model-id-hint)
       :on-change #(change! :model (.. % -target -value))}]
     [model-preset-options]
     [field t "custom-model-label" "label" :providers/model-name (:label draft)
      {:hint (t :providers/model-name-hint) :disabled? pending?
       :on-change #(change! :label (.. % -target -value))}]
     [field t "custom-model-context-window" "context-window"
      :providers/context-window (:context-window draft)
      {:type "number" :min 1 :disabled? pending? :required? true
       :on-change #(change! :context-window (.. % -target -value))}]
     [field t "custom-model-max-output-tokens" "max-output-tokens"
      :providers/max-output-tokens (:max-output-tokens draft)
      {:type "number" :min 1 :disabled? pending? :required? true
       :on-change #(change! :max-output-tokens (.. % -target -value))}]
     (when missionary?
       [:<>
        [field t "custom-model-effort-options" "effort-options"
         :providers/effort-options (:effort-options draft)
         {:placeholder "low, high, max" :disabled? pending?
          :list effort-list-id
          :hint (t :providers/effort-options-hint)
          :on-change #(change! :effort-options (.. % -target -value))}]
        [effort-suggestions]
        [default-effort-field t editor change!]
        (when-not (custom/effort-valid? draft)
          [:p (sx/merge-attrs {:role "alert"} :providerError)
           (t :providers/effort-invalid)])
        [toggle-field t {:id "custom-model-supports-images"
                         :label-key :providers/supports-images
                         :description-key :providers/supports-images-description
                         :draft-key :supports-images
                         :pending? pending?
                         :draft draft}
         change!]
        [:div (sx/attrs :customProviderField)
         [:label (sx/merge-attrs {:for "custom-model-compaction-template"} :customProviderFieldLabel)
          (t :providers/compaction-template)]
         [ds/settings-select
          {:id "custom-model-compaction-template"
           :label (t :providers/compaction-template)
           :value (or (:compaction-template-id draft) "default")
           :options (mapv (fn [id] {:value id :label (t (keyword "providers" (str "compaction-" id)))})
                          (into ["default"] templates/ids))
           :disabled? pending?
           :trigger-attrs {:data-provider-field "compaction-template-id"
                           :aria-describedby "custom-model-compaction-hint"}
           :on-select #(change! :compaction-template-id (when-not (= "default" %) %))}]
         [:span (sx/merge-attrs {:id "custom-model-compaction-hint"} :fieldHint)
          (t :providers/compaction-template-hint)]]])
     (when (custom/chat-completions? provider)
       [toggle-field t {:id "custom-model-reasoning-replay"
                        :label-key :providers/reasoning-replay
                        :description-key :providers/reasoning-replay-description
                        :draft-key :reasoning-replay
                        :pending? pending?
                        :draft draft}
        change!])
     (when error
       [:p (sx/merge-attrs {:role "alert"} :providerError)
        (t :providers/save-failed)])
     [editor-actions t {:save-label :providers/save-model
                        :pending? pending?
                        :on-cancel on-cancel-model}]]))

(defn- provider-detail
  [t {:keys [provider pending? editing-model? confirm-delete-provider
             on-edit-provider on-delete-provider on-add-model on-edit-model
             on-delete-model confirm-delete-model]}]
  [:<>
   [:header (sx/attrs :customProviderHeader)
    [:div
     [:p (sx/attrs :eyebrow) (protocol-label t (:protocol provider))]
     [:h2 (sx/attrs :customProviderTitle) (:name provider)]
     [:code (sx/attrs :customProviderUrl) (:base-url provider)]]
    [:div (sx/attrs :providerActions)
     [ds/button {:label (t :providers/edit-custom) :data-action "custom-provider/edit"
                 :disabled? pending? :on-click on-edit-provider}]
     [ds/button {:label (t (if confirm-delete-provider
                             :providers/delete-provider-confirm :providers/delete-provider))
                 :variant :danger :data-action "custom-provider/delete"
                 :disabled? pending? :on-click on-delete-provider}]]]
   [model-list/render t {:models (:models provider) :pending? pending?
                         :confirm-delete-model confirm-delete-model
                         :on-add-model (when-not editing-model? on-add-model)
                         :on-edit-model on-edit-model :on-delete-model on-delete-model}]])

(defn render
  [t {:keys [provider provider-editor model-editor delete-pending? detail-error
             confirm-provider confirm-model preview?] :as props}]
  (let [pending? (or delete-pending?
                     (:pending? provider-editor)
                     (:pending? model-editor))]
    [:div (sx/merge-attrs
           (cond-> {:data-custom-provider (:id provider)
                    :data-state (cond provider-editor "editing-provider"
                                      model-editor "editing-model"
                                      :else "ready")}
             preview? (assoc :inert true))
           :customProviderDetail :customProviderDetailScroll)
     (if provider-editor
       [provider-editor-view t provider provider-editor props]
       [provider-detail t {:provider provider
                           :pending? pending?
                           :editing-model? (boolean model-editor)
                           :confirm-delete-provider (= confirm-provider (:id provider))
                           :on-edit-provider (:on-edit-provider props)
                           :on-delete-provider (:on-delete-provider props)
                           :on-add-model (:on-add-model props)
                           :on-edit-model (:on-edit-model props)
                           :confirm-delete-model confirm-model
                           :on-delete-model (:on-delete-model props)}])
     (when model-editor
       [model-editor-view t provider model-editor props])
     (when detail-error
       [:p (sx/merge-attrs {:role "alert"} :providerError)
        (t :providers/delete-failed)])]))
