(ns com.zihao.agent-rf2-chat-surface.session.row
  (:require [com.zihao.agent-session-state.interface.chat :as chat]))

(def user chat/user-id)
(def pending chat/pending-id)
(def assistant chat/assistant-id)
(def tool chat/tool-id)
(def from-source chat/origin-id)
