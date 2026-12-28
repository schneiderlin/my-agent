(ns com.zihao.agent-rf2-chat-surface.ui.thread-selector.sub
  (:require [re-frame.core :as rf]
            [com.zihao.agent-rf2-chat-surface.session.sub :as session-sub]
            [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as model]))
(def render-model-id ::render-model)
(rf/reg-sub render-model-id
  (fn [[_ context]] [(session-sub/presentation-query context)])
  (fn [[state] [_ _ bot-names private]]
    (model/render-model (assoc state :directory-bot-names bot-names :directory-private private))))
