(ns com.zihao.my-agent-web.rf2.ui.agent-config.sub
  (:require
   [re-frame.core :as rf]))

(def state-id ::state)

(rf/reg-sub
 state-id
 (fn [db _query]
   db))
