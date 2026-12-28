(ns com.zihao.my-agent-web.rf2.ui.thread-list.sub
  (:require
   [com.zihao.my-agent-web.rf2.ui.spaces.source :as spaces]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model :as model]
   [com.zihao.agent-rf2-chat-surface.session.sub :as session-sub]
   [re-frame.core :as rf]))

(def render-model-id ::render-model)

;; The shared session presentation deliberately keeps only session-index data.
;; Spaces is a separate resource, so read it as an explicit input instead of
;; asking the presentation projection to reconstruct it from its trimmed db.
(def spaces-directory-id ::spaces-directory)

(rf/reg-sub spaces-directory-id
  (fn [db _] (spaces/directory db)))

(rf/reg-sub
 render-model-id
 :<- [::session-sub/presentation []]
 :<- [spaces-directory-id]
 (fn [[presentation space-directory] _query]
   (model/build-render-model (assoc presentation :space-directory space-directory))))
