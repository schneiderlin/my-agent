(ns com.zihao.my-agent-web.rf2.ui.server-account.sub
  (:require
   [com.zihao.my-agent-web.rf2.server-session :as server-session]
   [com.zihao.my-agent-web.rf2.ui.native-host.sub :as native-host]
   [com.zihao.my-agent-web.rf2.ui.server-account.model :as model]
   [re-frame.core :as rf]))

(def gate-model-id ::gate-model)

(rf/reg-sub
 ::ui-state
 (fn [db _query]
   (get-in db model/ui-path)))

(rf/reg-sub
 gate-model-id
 :<- [server-session/session-id]
 :<- [native-host/state-id]
 :<- [::ui-state]
 (fn [[session native-state ui-state] _query]
   (model/gate-model {:session session
                      :native-state native-state
                      :ui-state ui-state})))
