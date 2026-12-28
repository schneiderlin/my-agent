(ns com.zihao.my-agent-web.rf2.runtime.music-library
  "Owner-driven, one-shot reads of the Runner's local music index."
  (:require [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native]
            [re-frame.core :as rf]))

(def ^:private path [:resources :music/library])
(def query [::entry])
(def acquire-id ::acquire)
(def release-id ::release)
(def refresh-id ::refresh)

(rf/reg-sub ::entry {:doc "Read the cached library without starting a native request."}
 (fn [db _] (get-in db path)))

(rf/reg-fx ::read-index
 {:doc "Internal: request one SQLite snapshot from the local Runner."}
 (fn [_ reply]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (native/request! :workspace-music {:op "list"})
         (.then #(dispatch (conj reply :ready (js->clj % :keywordize-keys true)))
                (fn [_] (dispatch (conj reply :error))))))))

(defn- read-index [db]
  (let [request-id (random-uuid)]
    {:db (update-in db path assoc :status :loading :request-id request-id)
     :fx [[::read-index [::received request-id]]]}))

(rf/reg-event acquire-id
 {:doc "Attach a panel owner and load only if the library has not been loaded in this frame."}
 (fn [{:keys [db]} [_ owner]]
   (let [db (update-in db (conj path :owners) (fnil conj #{}) owner)]
     (if (get-in db (conj path :status))
       {:db db}
       (read-index db)))))

(rf/reg-event release-id
 {:doc "Detach a panel owner; keep the one-shot read and its cache for this frame."}
 (fn [{:keys [db]} [_ owner]]
   (when (contains? (get-in db (conj path :owners)) owner)
     {:db (update-in db (conj path :owners) disj owner)})))

(rf/reg-event refresh-id
 {:doc "Reload SQLite for a mounted owner, sharing any read already in flight."}
 (fn [{:keys [db]} [_ owner]]
   (let [{:keys [owners request-id]} (get-in db path)]
     (when (and (contains? owners owner) (not request-id))
       (read-index db)))))

(rf/reg-event ::received
 {:doc "Internal: settle the matching request, retaining the last snapshot on failure."}
 (fn [{:keys [db]} [_ request-id status tracks]]
   (when (= request-id (get-in db (conj path :request-id)))
     {:db (update-in db path #(cond-> (-> % (dissoc :request-id) (assoc :status status))
                                (= :ready status) (assoc :data tracks)))})))
