(ns com.zihao.my-agent-web.rf2.ui.details.view
  (:require
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.ui.details.event :as event]
   [com.zihao.my-agent-web.rf2.ui.details.model :as model]
   [com.zihao.my-agent-web.rf2.ui.details.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model-options :as picker]
   [com.zihao.my-agent-web.rf2.ui.triggers.view :as triggers]
   [re-frame.core :as rf]
   [re-frame.views]))

(defn- editor [t {:keys [open? options model-id effort efforts save? pending? failed?
                        loading? load-error?]} dispatch]
  (if-not open?
    [ds/button {:label (t :thread/change-model) :data-action "details/edit-model"
                :on-click #(dispatch [::event/edit-model])}]
    [:<>
     (cond
       loading? [:span {:role "status"} (t :common/loading)]
       load-error? [:span {:role "alert"} (t :thread/model-load-error)]
       (empty? options) [:span (sx/attrs :fieldHint) (t :providers/no-models)]
       :else
       [:<>
        [ds/combobox {:id "details-model" :compact? true :show-label? true
                      :label (t :thread/model-label) :placeholder (t :thread/select-model)
                      :empty-label (t :thread/no-models-match) :disabled? pending?
                      :items (picker/items t options) :value model-id
                      :on-select #(dispatch [::event/select-model % nil])}]
        (when (seq efforts)
          [ds/combobox {:id "details-effort" :compact? true :show-label? true
                        :label (t :thread/reasoning-effort) :disabled? pending?
                        :items (mapv #(hash-map :value % :label (picker/effort-label t %)) efforts)
                        :value effort :on-select #(dispatch [::event/select-model model-id %])}])
        [:span (sx/attrs :fieldHint) (t :thread/model-timing)]])
     (when failed? [:span {:role "alert"} (t :thread/model-save-error)])
     [:div (sx/attrs :providerActions)
      [ds/button {:label (t :common/cancel) :disabled? pending?
                  :on-click #(dispatch [::event/cancel-model])}]
      [ds/button {:label (t :common/save) :disabled? (not save?) :loading? pending?
                  :data-action "details/save-model" :on-click #(dispatch [::event/save-model])}]]]))

(rf/reg-view ^{:rf/id ::view} render
  [{:keys [locale t model-editor preview?] :as model}]
  [ds/thread-details
   (cond-> (assoc model
                  :locale-tag (get-in i18n/catalog [:locale-metadata locale :html-lang])
                  :on-toggle #(dispatch [event/toggle-section-requested-id %]))
     model-editor (assoc-in [:model :editor] [editor t model-editor (if preview? identity dispatch)]))])

(rf/reg-view ^{:rf/id ::panel} panel
  "Thread details panel bound to the details state and session resource."
  [{:keys [compact?]}]
  (let [state @(subscribe [sub/state-id])
        render-model (model/build-render-model state)
        locale @(subscribe (i18n/locale-query))]
    [render (assoc render-model :locale locale :t (i18n/translator locale) :compact? compact?
                   :triggers (when-let [id (:active-thread-id render-model)] [triggers/panel {:scope id}]))]))
