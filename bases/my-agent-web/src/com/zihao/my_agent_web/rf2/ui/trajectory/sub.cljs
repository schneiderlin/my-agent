(ns com.zihao.my-agent-web.rf2.ui.trajectory.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.trajectory.model :as model]))

(def render-model-id ::render-model)

(rf/reg-sub
 render-model-id
 (fn [db _query]
   (model/build-render-model db)))
