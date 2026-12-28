(ns com.zihao.agent-rf2-chat-surface.ui.thread-title.sub
  (:require
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as model]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.paths :as paths]
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.session.sub :as session-sub]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]))

(def render-model-id ::render-model)
(def edit-id ::edit)
(def last-intent-id ::last-intent)

(rf/reg-sub
 render-model-id
 (fn [[_ context]] [(session-sub/presentation-query context)])
 (fn [[state] _] (model/build-render-model state)))

(rf/reg-sub
 edit-id
 (fn [db [_ context]] (get-in (scope/state db context) paths/edit-path)))

(rf/reg-sub
 last-intent-id
 (fn [db [_ context]] (get-in (scope/state db context) paths/last-intent-path)))
