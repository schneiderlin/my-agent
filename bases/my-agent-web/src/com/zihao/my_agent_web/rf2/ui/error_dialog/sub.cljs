(ns com.zihao.my-agent-web.rf2.ui.error-dialog.sub
  (:require
   [com.zihao.my-agent-web.rf2.ui.error-dialog.model :as model]
   [re-frame.core :as rf]))

(def render-model-id ::render-model)

(rf/reg-sub
 render-model-id
 (fn [db _query]
   (model/build-render-model db)))
