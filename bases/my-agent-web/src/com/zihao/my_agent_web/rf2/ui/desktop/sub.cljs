(ns com.zihao.my-agent-web.rf2.ui.desktop.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.sub :as app-sub]
   [com.zihao.my-agent-web.rf2.ui.desktop.model :as model]
   [com.zihao.my-agent-web.rf2.ui.desktop.paths :as paths]))

(def details-open-id ::details-open?)
(def rail-width-id ::rail-width)

(rf/reg-sub
 details-open-id
 :<- [app-sub/app-db-id]
 (fn [db _query]
   (boolean (get-in db paths/details-open-path))))

(rf/reg-sub
 rail-width-id
 :<- [app-sub/app-db-id]
 (fn [db _query]
   (model/rail-width db)))
