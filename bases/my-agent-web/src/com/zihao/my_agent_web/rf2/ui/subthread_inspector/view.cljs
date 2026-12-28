(ns com.zihao.my-agent-web.rf2.ui.subthread-inspector.view
  (:require
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.sub :as app-sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.event :as event]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.model :as model]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.paths :as paths]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [com.zihao.re-frame-component.interface :as rf-component]))

(defn- close!
  [dispatch]
  (dispatch [event/close-id]))

(rf/reg-view render
  "Sub-thread inspector popup content and its conversation."
  [{:keys [thread-id tool items status error]}]
  (rf-component/popup-frame
   (list
    [:header (sx/attrs :subthreadInspectorHeader)
     [:div (sx/attrs :subthreadInspectorHeading)
      [:div (sx/attrs :subthreadInspectorKicker) "Embedded agent run"]
      [:h2#subthread-inspector-title (sx/attrs :subthreadInspectorTitle)
       (or tool "Subagent activity")]]
     [:div (sx/attrs :subthreadInspectorControls)
      [:span (sx/attrs :subthreadInspectorShortcut) "Esc"]
      [:button
       (sx/merge-attrs
        {:type "button"
         :title "Close"
         :aria-label "Close subagent activity"
         :data-action model/close-action
         :on-click #(close! dispatch)}
        :subthreadInspectorClose)
       (icons/icon :x {:size 17})]]]
    [:div (sx/attrs :subthreadInspectorBody)
     (when (and (= :loading status) (empty? items))
       [:div (sx/merge-attrs {:role "status"} :subthreadInspectorState)
        "Loading activity…"])
     (when (and (= :error status) (empty? items))
       [:div (sx/merge-attrs {:role "alert"} :subthreadInspectorState :subthreadInspectorError)
        (or (:message error) "Unable to load this run")])
     (when (or (seq items)
               (contains? #{:success :idle} status))
       [ds/conversation-render
        {:active-thread-id thread-id
         :items items
         :empty-message "No activity yet."
         :dispatch dispatch}])])
   :on-dismiss #(close! dispatch)
   :overlay-attrs (sx/merge-attrs
                   {:data-module "subthread-inspector"
                    :data-state "open"
                    :on-click #(close! dispatch)}
                   :subthreadInspectorBackdrop)
   :panel-attrs (sx/merge-attrs
                 {:aria-labelledby "subthread-inspector-title"
                  :data-thread-id thread-id
                  :on-click #(.stopPropagation %)}
                 :subthreadInspectorPanel)))

(rf/reg-view ^{:rf/id ::panel} panel
  "Sub-thread inspection popup bound to the inspected thread and its resource."
  [_props]
  (let [db @(subscribe [app-sub/app-db-id])
        {:keys [thread-id] :as inspection} (get-in db paths/root-path)
        resource-state (when thread-id
                         @(subscribe [:rf/resource
                                      (model/resource-query thread-id)]))
        live-items (get-in db [:conversation-items-by-thread-id thread-id])
        render-model (model/render-model inspection resource-state live-items)]
    (when (:open? render-model)
      [render render-model])))
