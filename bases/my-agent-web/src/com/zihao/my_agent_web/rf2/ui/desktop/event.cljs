(ns com.zihao.my-agent-web.rf2.ui.desktop.event
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.desktop.model :as model]))

(def open-details-id ::open-details)
(def close-details-id ::close-details)
(def set-rail-width-id ::set-rail-width)
(def restore-rail-width-id ::restore-rail-width)
(def persist-rail-width-fx-id ::persist-rail-width)

(rf/reg-event
 open-details-id
 (fn [{:keys [db]} _event]
   {:db (model/open-details db)}))

(rf/reg-event
 close-details-id
 (fn [{:keys [db]} _event]
   {:db (model/close-details db)}))

(rf/reg-event
 set-rail-width-id
 (fn [{:keys [db]} [_ width]]
   {:db (model/set-rail-width db width)
    :fx [[persist-rail-width-fx-id (model/clamp-rail-width width)]]}))

(rf/reg-event
 restore-rail-width-id
 (fn [{:keys [db]} [_ width]]
   {:db (model/set-rail-width db width)}))

(defn read-persisted-rail-width
  "Return the rail width stored by a previous session, or nil when the browser
   has no usable value (first run, cleared storage, privacy mode)."
  []
  (try
    (let [stored (.getItem js/localStorage model/rail-width-storage-key)]
      (when (some? stored)
        (let [value (js/Number stored)]
          (when-not (js/isNaN value) value))))
    (catch :default _ nil)))

(rf/reg-fx
 persist-rail-width-fx-id
 (fn [_context width]
   (try
     (.setItem js/localStorage model/rail-width-storage-key (str width))
     (catch :default _ nil))))
