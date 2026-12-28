(ns com.zihao.my-agent-web.rf2.ui.error-dialog.view
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.event :as event]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.model :as model]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [com.zihao.design-system.interface.controls :as primitives]
   [re-frame.core :as rf]
   [re-frame.views]))

(def id ::dialog)

(defn- metadata-item
  [field value]
  (when-let [value* (not-empty (model/attr-value value))]
    [:span (sx/merge-attrs
            {:data-field (model/attr-value field)}
            :errorMetadataItem)
     value*]))

(defn render
  [{:keys [open? message source action op status-key http-status] :as render-model}]
  (let [dispatch (:dispatch (rf/capture-frame))
        delete-busy? (and (= op "threads/delete") (= http-status 409) (= message "session_busy"))
        t (i18n/translator @(rf/subscribe (i18n/locale-query)))]
   (when open?
    [primitives/dialog
     {:title (if delete-busy? (t :thread/delete-busy-title) "Command failed")
      :title-id "rf2-error-dialog-title"
      :close-label "Dismiss"
      :close-content (icons/icon :x {:size 16})
      :on-close #(dispatch [event/dismiss-id render-model])
      :body
      [:<>
       [primitives/notice
        {:tone :danger
         :attrs {:id "rf2-error-dialog-message"}}
        (if delete-busy? (t :thread/delete-busy-message) message)]
       (into
        [:div (sx/merge-attrs
               {:data-region "error-dialog-metadata"}
               :errorMetadata)]
        (remove nil?
                [(metadata-item :source source)
                 (metadata-item :action action)
                 (metadata-item :op op)
                 (metadata-item :http-status http-status)]))]
      :footer
      [primitives/button
       {:label "Dismiss"
        :variant :primary
        :on-click #(dispatch [event/dismiss-id render-model])
        :attrs {:data-action model/dismiss-action}}]
      :overlay-attrs {:data-module "error-dialog"
                      :data-state "open"}
      :panel-attrs {:aria-describedby "rf2-error-dialog-message"
                    :data-state "open"
                    :data-status-key (model/attr-value status-key)}}])))

(rf/reg-view* id {:doc "My Agent Web RF2 command error dialog."} render)

(def view (rf/view id))

(def panel-id ::panel)

(rf/reg-view*
 panel-id
 {:doc "Command error dialog bound to the command error subscription."}
 (fn [_props]
   (let [render-model @(rf/subscribe [sub/render-model-id])]
     [view render-model])))

(def panel (rf/view panel-id))
