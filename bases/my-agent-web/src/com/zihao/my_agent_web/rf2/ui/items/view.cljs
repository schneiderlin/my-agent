(ns com.zihao.my-agent-web.rf2.ui.items.view
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.ui.items.event :as event]
            [com.zihao.my-agent-web.rf2.ui.items.model :as model]
            [com.zihao.my-agent-web.rf2.ui.spaces.source :as spaces]
            [com.zihao.my-agent-web.rf2.ui.triggers.view :as triggers]
            [com.zihao.re-frame-runtime.interface.flow :as flow]
            [re-frame.core :as rf]))

(defmethod flow/ingest :items/list [_ _ v] v)
(defmethod flow/ingest :items/detail [_ _ v] v)
(defmethod flow/ingest :items/needs [_ _ v] v)
(defmethod flow/ingest :items/count [_ _ v] v)

(rf/reg-event ::model/title
  (fn [{:keys [db]} [_ {:keys [item]}]]
    (when item {:db (assoc-in db (conj model/root :titles (:id item)) (:title item))})))

(rf/reg-sub ::titles (fn [db _] (get-in db (conj model/root :titles))))
(rf/reg-sub ::page (fn [db _] (model/route-page db)))
(rf/reg-sub ::enabled (fn [db _] (chat/capability? db :items)))
(rf/reg-sub ::total (fn [db _] (let [r (flow/resource db model/count-key)]
                                 (when (= :success (:status r)) (get-in r [:data :total])))))

(rf/reg-sub ::state
  (fn [db [_ page]]
    (let [local (get-in db (conj model/root page))
          {:keys [status data]} (flow/resource db (model/page-key db page))
          rows (when (= status :success) (:rows data))
          linking? (= "link" (get-in local [:editor :op]))]
      (merge (when (= status :success) data) local
             {:page page :load status
              :threads (when linking? (vals (:threads (spaces/directory db))))
              :targets (when linking? (get-in (flow/resource db (model/page-key db :items)) [:data :rows]))}
             (when (= page :items)
               {:rows (model/filter-rows rows local) :labels (sort (set (mapcat :labels rows)))})))))

(rf/reg-view navigation [_]
  (when @(subscribe [::enabled])
    [minimal/items-navigation {:total @(subscribe [::total]) :page @(subscribe [::page])
                               :triggers? @(subscribe [::triggers/enabled])
                               :emit #(dispatch [::event/action nil %])}]))

(rf/reg-view panel [{:keys [page mobile?]}]
  (let [emit (fn [[op :as intent]]
               (dispatch [::event/action page (cond-> intent (= op :submit) (conj (str (random-uuid))))]))]
    (if (= :triggers page)
      [triggers/panel {:mobile? mobile?}]
      [minimal/items-workspace (assoc (when page @(subscribe [::state page]))
                                      :mobile? mobile? :emit emit :total @(subscribe [::total]))])))

(def renderers (zipmap [:items :needs :ticket :triggers] (repeat (fn [{:keys [item-page]}] [panel {:page item-page}]))))
