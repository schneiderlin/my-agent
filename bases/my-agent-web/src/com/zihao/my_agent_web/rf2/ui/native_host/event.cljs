(ns com.zihao.my-agent-web.rf2.ui.native-host.event
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
   [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as workspace]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as model]))

(def state-received-id ::state-received)
(def music-playback-received-id ::music-playback-received)

(rf/reg-event
 state-received-id
 (fn [{:keys [db]} [_ state]]
   (let [updated (assoc-in db model/state-path (model/normalize-state state))
         ready (workspace/initialize updated)]
     (cond-> {:db ready}
       (not (identical? updated ready)) (assoc :fx [[:dispatch [connection/sync-id]]])))))
