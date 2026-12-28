(ns com.zihao.agent-rf2-chat-surface.interface.thread
  "Thread projections on the host's already scoped session state."
  (:require [com.zihao.agent-rf2-chat-surface.model :as model]))

(def normalize-thread-id model/normalize-thread-id)
(def current-active-thread-id model/current-active-thread-id)
(def thread-workdir-id model/thread-workdir-id)
(def resolved-active-thread model/resolved-active-thread)
(def active-conversation-items model/active-conversation-items)
(def shell-thread model/shell-thread)
