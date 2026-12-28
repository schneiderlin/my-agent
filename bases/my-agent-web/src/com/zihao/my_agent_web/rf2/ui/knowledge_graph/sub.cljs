(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.sub
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.model :as model]))

(def runtime-model-id ::runtime-model)

(rf/reg-sub
 runtime-model-id
 (fn [db _]
   (model/runtime-model (get-in db model/state-path))))

(rf/reg-sub ::activity
  (fn [db _] (get-in db model/activity-path)))

(rf/reg-sub ::extractions
  :<- [::activity]
  (fn [activity _] (:extractions activity)))

(rf/reg-sub ::panel
  :<- [::activity]
  (fn [activity _] (model/activity-model activity)))

(rf/reg-sub ::active-count
  :<- [::extractions]
  (fn [rows _] (count (filter #(= "running" (:status %)) rows))))

(rf/reg-sub ::thread-run
  :<- [::extractions]
  (fn [rows [_ thread-id]] (model/thread-run rows thread-id)))
