(ns com.zihao.my-agent-classic-ui.interface.article
  (:require [com.zihao.my-agent-classic-ui.conversation.render :as render]
            [com.zihao.my-agent-classic-ui.tokens :as tokens]
            #?(:cljs [com.zihao.agent-rf2-chat-surface.interface.conversation-runtime])))

(def style (:style (tokens/theme-attrs)))

(defn conversation-diff [diff enhancement context request-key dispatch]
  (render/render-diff diff enhancement context request-key {:dispatch dispatch}))
