(ns com.zihao.my-agent-web.rf2.ui.error-dialog.event
  (:require
   [com.zihao.my-agent-web.rf2.ui.error-dialog.model :as model]
   [re-frame.core :as rf]))

(def dismiss-id ::dismiss)

(rf/reg-event
 dismiss-id
 (fn [{:keys [db]} [_ error-dialog]]
   {:db (model/dismiss db error-dialog)}))
