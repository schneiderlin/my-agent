(ns com.zihao.my-agent-web.rf2.ui.mobile.sub
  (:require
   [com.zihao.my-agent-web.rf2.ui.mobile.model :as model]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [re-frame.core :as rf]))

(def render-model-id ::render-model)

(rf/reg-sub
 render-model-id
 (fn [db _query]
   (model/build-render-model (session/presentation-state db))))
