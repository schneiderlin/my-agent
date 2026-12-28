(ns com.zihao.my-agent-web.rf2.ui.native-host.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as model]))

(def state-id ::state)

(rf/reg-sub
 state-id
 (fn [db _query]
   (model/native-state db)))
