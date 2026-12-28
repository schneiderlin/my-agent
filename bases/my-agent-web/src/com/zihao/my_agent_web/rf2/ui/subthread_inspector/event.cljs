(ns com.zihao.my-agent-web.rf2.ui.subthread-inspector.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.subthread-inspector.model :as model]
   [re-frame.http.managed]
   [re-frame.resources]))

(def open-id ::open)
(def close-id ::close)
(def resource-owner [::inspector])

(rf/reg-resource
 model/history-resource
 {:doc "The complete conversation projection for an inspected child thread."
  :params-schema [:map [:thread-id :string]]
  :scope :rf.scope/global
  :stale-after-ms 60000
  :gc-after-ms 300000}
 (fn [{:keys [thread-id]} _context]
   {:request {:method :post
              :url "/api/query"
              :body {:op "chat/conversation-history"
                     :input {:thread-id thread-id}}
              :request-content-type :json}
    :decode (fn [body _headers]
              (chat-surface/read-json body))}))

(rf/reg-event
 open-id
 (fn [{:keys [db]} [_ {:keys [thread-id] :as inspection}]]
   (if thread-id
     {:db (model/open db inspection)
      :fx [[:dispatch [:rf.resource/release-owner
                       {:owner resource-owner}]]
           [:dispatch [:rf.resource/ensure
                       (assoc (model/resource-query thread-id)
                              :owner resource-owner
                              :cause [:event open-id])]]]}
     {})))

(rf/reg-event
 close-id
 (fn [{:keys [db]} _]
   {:db (model/close db)
    :fx [[:dispatch [:rf.resource/release-owner
                     {:owner resource-owner}]]]}))
