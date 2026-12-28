(ns com.zihao.my-agent-web.rf2.ui.appearance.view
  (:require
   [com.zihao.my-agent-web.rf2.ui.appearance.variants :as variants]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.settings.sub :as sub]
   [re-frame.core :as rf]))

(def themed-panel-id ::themed-panel)

(rf/reg-view*
 themed-panel-id
 (fn [{:keys [content]}]
   (let [system @(rf/subscribe [sub/design-system-id])
         dispatch (:dispatch (rf/capture-frame))]
     [ds/theme {:design-system system
                :selections @(rf/subscribe [variants/selections-id system])
                :on-variant #(dispatch [variants/select-id system %1 %2])}
      content])))

(def themed-panel (rf/view themed-panel-id))

(defn settings-panel [model on-select t]
  [ds/appearance-panel (assoc model :on-select on-select :t t :systems ds/design-systems)])
