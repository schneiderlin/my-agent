(ns com.zihao.my-agent-graphite-ui.composer.annotations
  (:require [com.zihao.my-agent-graphite-ui.shared-attrs :refer [recipe-attrs]]
            [com.zihao.re-frame-component.interface :as ui]
            [reagent.core :as r]))

(defn pending [t drafts]
  (r/with-let [open? (r/atom false)
               missing? (r/atom false)
               root (atom nil)
               layer (atom nil)
               close! (fn []
                        (reset! open? false)
                        (when-let [stop (:stop @layer)] (stop))
                        (reset! layer nil))
               dismiss! (fn [reason]
                          (close!)
                          (when (= reason "escape-key")
                            (some-> @root (.querySelector "button") .focus)))
               jump! (fn [id]
                       (if-let [node (.querySelector js/document
                                                     (str "[data-review-note='" (js/CSS.escape id) "']"))]
                         (do (close!) (ui/land! node) (.click node))
                         (reset! missing? true)))]
    [ui/disclosure
     {:open? @open?
      :on-ref #(reset! root %)
      :on-open-change (fn [next?]
                        (close!)
                        (when next?
                          (reset! missing? false)
                          (reset! open? true)
                          (reset! layer (ui/anchor-bind-layer! @root {:onDismiss dismiss!}))))
      :attrs (recipe-attrs :folioAnnotationDock)
      :button-attrs (recipe-attrs :folioAnnotationTrigger)
      :panel-attrs (recipe-attrs :folioAnnotationList)
      :trigger-children
      (list (ui/disclosure-chevron (recipe-attrs :disclosureGlyph))
            [:svg {:aria-hidden true :width 14 :height 14 :viewBox "0 0 16 16"
                   :fill "none" :stroke "currentColor" :stroke-linejoin "round"}
             [:path {:d "M2.5 3.5h11v7h-6l-3 2.5v-2.5h-2zM5 6h6M5 8h4"}]]
            (t :annotation/pending-count (count drafts)))
      :panel-children
      (list [:ul {:style {:margin 0 :padding 0 :list-style "none"}}
             (for [{:keys [id quote comment]} drafts]
               ^{:key id}
               [:li [:button (assoc (recipe-attrs :folioAnnotationItem)
                                    :type "button" :on-click #(jump! id))
                     [:span (recipe-attrs :folioAnnotationQuote) quote]
                     [:span comment]]])]
            (when @missing? [:p {:role "status"} (t :annotation/source-unavailable)]))}]
    (finally (close!))))
