(ns com.zihao.my-agent-web.rf2.ui.settings.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.settings.event :as event]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as model]))

(def render-model-id ::render-model)
(def design-system-id ::design-system)

(rf/reg-sub design-system-id (fn [db _] (model/design-system db)))

(rf/reg-sub
 render-model-id
 (fn [db _query]
   (assoc (model/render-model db) :knowledge (get-in db event/knowledge-path))))
