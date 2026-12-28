(ns com.zihao.my-agent-web.rf2.ui.chatgpt-account.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.sub :as app-sub]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.model :as model]))

(def render-model-id ::render-model)

(rf/reg-sub
 render-model-id
 :<- [:rf/resource (model/resource-query)]
 :<- [app-sub/app-db-id]
 (fn [[resource-state db] _query]
   (model/render-model resource-state (get-in db model/ui-path))))
