(ns com.zihao.agent-rf2-chat-surface.ui.tool-result.routes
  (:require
   [com.zihao.agent-rf2-chat-surface.ui.conversation.item :as conversation-item]))

(def scene-route-id :my-agent-web/tool-result)

(def toggle-section-action :tool-result/toggle-section)

(defn item-key
  [item]
  (conversation-item/item-key item))

(defn section-key
  [item section]
  (str (item-key item) "::" (name section)))
