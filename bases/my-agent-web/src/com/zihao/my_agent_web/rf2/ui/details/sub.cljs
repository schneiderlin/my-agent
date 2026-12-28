(ns com.zihao.my-agent-web.rf2.ui.details.sub
  (:require
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.rf2.ui.details.model :as model]
   [com.zihao.my-agent-web.rf2.ui.details.paths :as paths]
   [re-frame.core :as rf]))

(def state-id ::state)

(rf/reg-sub
 state-id
 (fn [db _query]
   (let [id (model/active-thread-id db)
         resource (model/session-resource db)]
     (-> (select-keys db [:rf2/host :models :models-loading? :models-error])
         (assoc :active-thread-id id)
         (assoc-in paths/editor-path (get-in db paths/editor-path))
         (assoc-in paths/expanded-sections-path (model/expanded-sections db))
         (assoc-in [:resources session/index-key :data :sessions id] (model/index-row db))
         (assoc-in [:resources (session/read-key db id)]
                   (cond-> (select-keys resource [:status :error])
                     (:data resource) (assoc :data (select-keys (:data resource)
                                                               [:title :metadata :status :statistics :last-usage]))))))))
