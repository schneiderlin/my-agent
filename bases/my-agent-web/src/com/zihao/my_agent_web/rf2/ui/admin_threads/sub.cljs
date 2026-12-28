(ns com.zihao.my-agent-web.rf2.ui.admin-threads.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as model]))

(def render-model-id ::render-model)

(rf/reg-sub
 render-model-id
 (fn [db _]
   ;; Items, deltas, Markdown and images come from the shared conversation
   ;; surface: the scoped state declares the inspected account's resource.
   (model/render-model (get-in db model/state-path))))
