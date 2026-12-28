(ns com.zihao.agent-rf2-chat-surface.interface.thread-title
  (:require [com.zihao.agent-rf2-chat-surface.ui.thread-title.event :as event]
            [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as model]
            [com.zihao.agent-rf2-chat-surface.ui.thread-title.sub :as sub]))

(def state sub/render-model-id)
(def start-edit event/start-edit-id)
(def set-draft event/set-draft-id)
(def submit-edit event/submit-edit-id)
(def cancel-edit event/cancel-edit-id)
(def unarchive event/unarchive-id)
(def generate-title event/generate-title-requested-id)

(def start-edit-action model/start-edit-action)
(def set-draft-action model/set-draft-action)
(def submit-edit-action model/submit-edit-action)
(def cancel-edit-action model/cancel-edit-action)
(def unarchive-action model/unarchive-action)
(def generate-title-action model/generate-title-action)
