(ns com.zihao.re-frame-i18n.event
  (:require
   [com.zihao.re-frame-i18n.runtime :as runtime]
   [re-frame.core :as rf]))

(defn- stored-locale
  [storage-key]
  (try
    (.getItem js/localStorage storage-key)
    (catch :default _ nil)))

(defn- browser-locale
  []
  (or (.-language js/navigator)
      (some-> (.-languages js/navigator) first)))

(defn register!
  [{:keys [ids storage-key] :as config}]
  (rf/reg-cofx
   (:preferences ids)
   {:doc "Persisted and browser locale preferences."}
   (fn []
     {:stored-locale (stored-locale storage-key)
      :browser-locale (browser-locale)}))

  (rf/reg-fx
   (:persist ids)
   (fn [_ctx {:keys [storage-key locale]}]
     (try
       (.setItem js/localStorage storage-key (name locale))
       (catch :default _ nil))))

  (rf/reg-fx
   (:apply-document ids)
   (fn [_ctx {:keys [lang title]}]
     (.setAttribute (.-documentElement js/document) "lang" lang)
     (when (some? title)
       (set! (.-title js/document) title))))

  (rf/reg-event
   (:initialize ids)
   {:rf.cofx/requires [(:preferences ids)]}
   (fn [{:keys [db] :as cofx} _event]
     (runtime/initialize-plan config db (get cofx (:preferences ids)))))

  (rf/reg-event
   (:set-locale ids)
   (fn [{:keys [db]} [_ locale-value]]
     (runtime/set-locale-plan config db locale-value)))

  (rf/reg-sub
   (:locale ids)
   (fn [db _query]
     (runtime/locale config db)))

  {:ok? true
   :runtime-id (:id config)
   :ids ids})
