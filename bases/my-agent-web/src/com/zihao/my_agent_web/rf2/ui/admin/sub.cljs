(ns com.zihao.my-agent-web.rf2.ui.admin.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.admin.model :as model]))

(def render-model-id ::render-model)

(rf/reg-sub
 render-model-id
 (fn [db _]
   (model/render-model (get-in db model/state-path))))
