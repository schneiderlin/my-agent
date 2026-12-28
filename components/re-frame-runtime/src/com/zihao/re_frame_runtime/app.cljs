(ns com.zihao.re-frame-runtime.app
  "CLJS bootstrap helpers for re-frame2 Reagent apps."
  (:require
   [re-frame.adapter.reagent :as reagent-adapter]
   [re-frame.core :as rf]))

(def default-adapter
  reagent-adapter/adapter)

(defn dispatch-sync-all!
  [events opts]
  (doseq [event-v events]
    (rf/dispatch-sync event-v opts))
  {:ok? true
   :events (vec events)
   :sync? true})

(defn dispatch-all!
  [events opts]
  (doseq [event-v events]
    (rf/dispatch event-v opts))
  {:ok? true
   :events (vec events)
   :sync? false})

(defn init!
  "Initialize re-frame2 with the Reagent adapter by default.

  Options:

  - `:adapter` overrides the adapter map.
  - `:sync-events` are dispatched with `dispatch-sync`.
  - `:events` are queued with `dispatch`."
  ([] (init! {}))
  ([{:keys [adapter sync-events events dispatch-opts]
     :or {adapter default-adapter
          sync-events []
          events []
          dispatch-opts {}}}]
   (rf/init! adapter)
   (dispatch-sync-all! sync-events dispatch-opts)
   (dispatch-all! events dispatch-opts)
   {:ok? true
    :sync-events (vec sync-events)
    :events (vec events)}))

(defn frame-ids []
  (rf/frame-ids))

(defn frame-db
  [frame-id]
  (rf/app-db-value frame-id))
