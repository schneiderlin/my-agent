(ns com.zihao.re-frame-runtime.flow.runtime
  "Owner-counted Missionary resources. Canceling observation never cancels execution."
  (:require [re-frame.core :as rf]
            [com.zihao.flow-transport.interface.browser :as transport]
            [missionary.core :as m])
  (:import (missionary Cancelled)))

(def acquire-id ::acquire)
(def release-owner-id ::release-owner)
(def connecting-id ::connecting)
(def received-id ::received)
(def failed-id ::failed)
(def sync-fx-id ::sync)
(def set-window-id ::set-window)

(defmulti ingest (fn [[_ resource-id] _old _value] resource-id))

(defn resource [db key] (get-in db [:resources key]))

(defonce ^:private running (atom {}))

(rf/reg-fx
 set-window-id
 {:doc "Internal: send a changed window to the current slot and retain it for reconnect."}
 (fn [context [key window]]
   (when-let [set-window! (:set-window! (get @running [(:frame context) key]))]
     (set-window! window))))

(rf/reg-event
 set-window-id
 {:doc "Update the viewport input on the existing resource slot."}
 (fn [_ [_ key window]] {:fx [[set-window-id [key window]]]}))

(defn- owned? [entry lease]
  (and (seq (:owners entry)) (= lease (:lease entry))))

(rf/reg-event
 acquire-id
 {:doc "Acquire a live resource. Only the first owner starts observation."}
 (fn [{:keys [db]} [_ {:keys [key owner url on-error mode on-value window]}]]
   (let [entry (resource db key)
         mode (when-not (and (= :batched mode) on-value) mode)
         first? (empty? (:owners entry))
         lease (if first? (random-uuid) (:lease entry))]
     {:db (update-in db [:resources key]
                     #(-> (or % {}) (update :owners (fnil conj #{}) owner)
                          (assoc :lease lease :on-error on-error
                                 :mode mode :on-value on-value)))
      :fx (when first? [[sync-fx-id (cond-> {:key key :lease lease :url url}
                                     mode (assoc :mode mode)
                                     window (assoc :window window))]])})))

(rf/reg-event
 release-owner-id
 {:doc "Host-facing: drop one owner share, and release the resource cache entry when its last owner leaves."}
 (fn [{:keys [db]} [_ owner]]
   (reduce-kv
    (fn [{:keys [db fx]} key entry]
      (if-not (contains? (:owners entry) owner)
        {:db db :fx fx}
        (let [owners (disj (:owners entry) owner)]
          {:db (if (seq owners)
                 (assoc-in db [:resources key :owners] owners)
                 (update db :resources dissoc key))
           :fx (cond-> fx (empty? owners) (conj [sync-fx-id {:key key}]))})))
    {:db db :fx []} (:resources db))))

(rf/reg-event
 connecting-id
 {:doc "Internal: mark the current lease generation as awaiting its first snapshot."}
 (fn [{:keys [db]} [_ key lease generation]]
   (let [entry (resource db key)]
     (when (owned? entry lease)
       {:db (update-in db [:resources key] assoc
                       :generation generation
                       :awaiting-snapshot? (not= :events (:mode entry))
                       :status :loading :error nil)}))))

(rf/reg-event
 received-id
 {:doc "Internal: ingest one state value or dispatch one live event for the owning lease generation. An owner that asked to observe the resource hears every ingested value, so a row-shaped resource can fold a projection of it (a read position, a cache) at the moment it changes instead of at the reader's next gesture."}
 (fn [{:keys [db]} [_ key lease generation value]]
   (let [entry (resource db key)]
     (when (and (owned? entry lease) (= generation (:generation entry))
                (or (= :events (:mode entry))
                    (not (:awaiting-snapshot? entry))
                    (= :snapshot (:kind value))))
       (let [ready (assoc entry :status :success :error nil :awaiting-snapshot? false)]
         {:db (assoc-in db [:resources key]
                        (if (= :events (:mode entry)) ready
                            (assoc ready :data (ingest key (:data entry) value))))
          :fx (when-let [observer (:on-value entry)] [[:dispatch [observer value]]])})))))

(rf/reg-event
 ::received-batch
 {:doc "Commit a contiguous batch atomically. Only the effect after this write releases the next batch."}
 (fn [{:keys [db]} [_ key lease [generation n :as id] values]]
   (let [entry (resource db key)
         result (fn [outcome] {:fx [[::batch-result [key id outcome]]]})]
     (when (owned? entry lease)
       (if (and (= generation (:generation entry))
                (if (:awaiting-snapshot? entry)
                  (and (= 1 n) (= :snapshot (:kind (first values))))
                  (= n (inc (:batch-number entry)))))
         (try
           (let [data (reduce #(ingest key %1 %2) (:data entry) values)]
             (assoc (result :ok) :db
                    (update-in db [:resources key] assoc :status :success :error nil
                               :awaiting-snapshot? false :batch-number n :data data)))
           (catch :default error (result (ex-message error))))
         (result "Missing resource baseline"))))))

;; re-frame clears the remaining queue *after* notifying error listeners. Both
;; an acknowledgement and a retry must start a new drain, never extend this one.
(defn- settle-later! [flight id outcome]
  (when-let [batch (and flight @flight)]
    (when (= id (:id batch))
      (js/queueMicrotask
       #(when (identical? batch @flight) ((:settle! batch) outcome))))))

(rf/reg-fx
 ::batch-result
 (fn [{:keys [frame]} [key id outcome]]
   (settle-later! (:flight (get @running [frame key])) id outcome)))

(rf/register-listener!
 :errors ::dropped-batches
 (fn [{:keys [error frame dropped-event-ids] :as record}]
   ;; Registering an error listener replaces re-frame's development console fallback.
   (when goog.DEBUG (js/console.error (str "[re-frame2] " error) record (:exception record)))
   (when (and (= :rf.error/drain-depth-exceeded error) (some #{::received-batch} dropped-event-ids))
     (doseq [[[owner _] {:keys [flight]}] @running :when (and (= owner frame) flight @flight)]
       (settle-later! flight (:id @flight) :dropped)))))

(defn- receive-batches [source dispatch key lease generation flight ready?]
  (let [pending (array)
        batch-number (volatile! 0)
        restart (m/dfv)]
    (letfn [(send! [values retry?]
              (let [id [generation (if retry? @batch-number (vswap! batch-number inc))]]
                (vreset! flight {:id id :settle! #(settle! values retry? %)})
                (dispatch [::received-batch key lease id values])))
            (settle! [values retry? outcome]
              (cond
                (= :ok outcome)
                (do (vreset! ready? true)
                    (vreset! flight nil)
                    (when (pos? (alength pending))
                      (send! (vec (.splice pending 0 64)) false)))

                (and (= :dropped outcome) (not retry?)) (send! values true)

                :else (restart #(throw (ex-info (if (= :dropped outcome) "Resource batch dropped" outcome)
                                                {:kind ::resync})))))
            (receive! [_ value]
              (cond
                (nil? @flight) (send! [value] false)
                (>= (alength pending) 1024) (throw (ex-info "Resource backlog exceeded" {:kind ::resync}))
                :else (.push pending value)))]
      (m/sp
        (try
          ;; Either a transport failure or a failed fold retires this observation.
          (m/? (m/absolve (m/race (m/attempt (m/reduce receive! nil source)) restart)))
          (finally (vreset! flight nil)))))))

(rf/reg-event
 failed-id
 {:doc "Internal: record a transport failure for the owning lease generation and run the owner's error event."}
 (fn [{:keys [db]} [_ key lease generation message]]
   (let [entry (resource db key)]
     (when (and (owned? entry lease) (= generation (:generation entry)))
       {:db (update-in db [:resources key] assoc
                       :status :error :awaiting-snapshot? true
                       :error {:message message})
        :fx (when (:on-error entry) [[:dispatch (:on-error entry)]])}))))

(rf/reg-fx
 sync-fx-id
 {:doc "Internal: cancel and restart observation for one resource lease, reconnecting with exponential backoff."}
 (fn [context {:keys [key lease url window mode]}]
   (let [frame (:frame context)
         slot [frame key]
         dispatch (fn [event]
                    (rf/dispatch event (cond-> {} frame (assoc :frame frame))))]
     (when-let [cancel (:cancel (get @running slot))] (cancel))
     (swap! running dissoc slot)
     (when lease
       (let [desired (volatile! window)
             sender (volatile! nil)
             flight (when (= :batched mode) (volatile! nil))
             task
             (m/sp
               (loop [delay-ms 1000]
                 (let [generation (random-uuid)
                       ready? (volatile! false)]
                   (dispatch [connecting-id key lease generation])
                   (try
                     (let [wire-key (if-let [window @desired] (assoc-in key [2 :window] window) key)
                           source (transport/remote-flow url wire-key #(vreset! sender %))]
                       (m/? (if flight
                              (receive-batches source dispatch key lease generation flight ready?)
                              (m/reduce (fn [_ value]
                                          (when (or (= :events mode) (= :snapshot (:kind value)))
                                            (vreset! ready? true))
                                          (dispatch [received-id key lease generation value]))
                                        nil source))))
                     (dispatch [failed-id key lease generation "资源连接已结束，正在重新连接。"])
                     (catch Cancelled error (throw error))
                     (catch :default error
                       (dispatch [failed-id key lease generation (ex-message error)]))
                     (finally (vreset! sender nil)))
                   (let [wait-ms (if @ready? 1000 delay-ms)]
                     (m/? (m/sleep wait-ms))
                     (recur (min 30000 (* 2 wait-ms)))))))
             cancel (task (fn [_]) (fn [_]))]
         (swap! running assoc slot {:cancel cancel :flight flight
                                    :set-window! (fn [window]
                                                   (when (not= @desired window)
                                                     (vreset! desired window)
                                                     (when-let [send! @sender] (send! window))))}))))))
