(ns com.zihao.my-agent-web.rf2.event
  (:require [re-frame.core :as rf]
            [com.zihao.my-agent-web.state :as state]))

(def initialize-id ::initialize)

(rf/reg-event initialize-id
              (fn [_ _]
                {:db (assoc state/default-state :server-session {:status :loading})}))
