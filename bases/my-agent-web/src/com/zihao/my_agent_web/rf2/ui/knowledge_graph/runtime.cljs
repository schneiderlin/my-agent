(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.runtime
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.event :as event]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.view :as view]
   [com.zihao.my-agent-web.rf2.ui.thread-reference :as reference]
   [reagent.core :as r]))

(def panel-id ::panel)

(defn observe [dispatch owner]
  (r/with-let [_ (dispatch [::event/observe owner true])]
    nil
    (finally (dispatch [::event/observe owner false]))))

(rf/reg-view activity-panel [close!]
  (let [activity @(subscribe [::sub/panel])]
    [view/extractions-panel activity close!
     #(dispatch [::event/command :cancel %])
     #(dispatch [::event/command :retry %])]))

(rf/reg-view*
 panel-id
 {:doc "Knowledge graph workspace: polls extraction status and renders the graph."}
 (fn [{:keys [mobile? embedded? visible? display-mode] :or {visible? true}}]
   (let [{:keys [dispatch]} (rf/capture-frame)
         {:keys [state snapshot error]} @(rf/subscribe [sub/runtime-model-id])]
         [:<>
          (case state
           :ready [view/workspace
                   {:snapshot snapshot
                    :locale @(rf/subscribe (i18n/locale-query))
                    :on-open-source #(dispatch [reference/open-by-id (assoc % :new-tab? true)])
                    :embedded? embedded? :display-mode display-mode
                    :mobile? mobile?
                    :active-count (if visible? @(rf/subscribe [::sub/active-count]) 0)
                    :activity-panel (when visible? activity-panel)}]
           :error [:section {:data-knowledge-graph-runtime "error" :role "alert"}
                   (when-not embedded? [:h1 "Knowledge graph"])
                   [:p (or (:message error) "The knowledge graph could not be loaded.")]
                   [ds/button {:label "Retry" :on-click #(dispatch [event/reload-id])}]]
           [:section {:data-knowledge-graph-runtime "loading" :aria-busy true}
            (when-not embedded? [:h1 "Knowledge graph"])
            [:p "Loading knowledge graph…"]])
          (when visible? [observe dispatch :graph])])))

(def panel (rf/view panel-id))
