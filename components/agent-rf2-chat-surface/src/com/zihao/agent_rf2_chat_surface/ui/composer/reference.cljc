(ns com.zihao.agent-rf2-chat-surface.ui.composer.reference
  (:require [com.zihao.agent-session-state.interface :as session]))

(defn text [handle]
  (str "[Thread: " handle "]"))

(defn token [row]
  (let [{:keys [thread title]} (session/thread-reference row)]
    (when thread
      {:type "thread" :value thread :label (or title thread)})))
