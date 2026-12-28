(ns com.zihao.re-frame-runtime.pair2.runtime
  "re-frame2 pair2 runtime preload for Synapse apps."
  (:require
   [clojure.string :as str]
   [re-frame.core :as rf]
   [re-frame.frame :as rf.frame]
   [re-frame.interop :as interop]
   [re-frame.machines :as rf.machines]
   [re-frame.machines.paths :as rf.machines.paths]
   [re-frame.subs.tooling :as subs-tooling]
   [re-frame.trace.tooling :as trace-tooling]))

(def session-id (str (random-uuid)))

(defonce install-global-sentinel!
  (do
    (when (exists? js/globalThis)
      (let [payload (js-obj "session-id" session-id
                            "installed" (js/Date.now)
                            "namespace" "com.zihao.re-frame-runtime.pair2.runtime")]
        (aset js/globalThis "__synapse_re_frame_runtime_pair2" payload)
        (aset js/globalThis "__re_frame_pair2_runtime" payload)))
    true))

(defonce ^:private selected-frame (atom nil))
(defonce ^:private pair-epoch-ids (atom #{}))
(defonce ^:private last-trace-id (atom 0))
(defonce ^:private subscriptions (atom {}))

(def ^:private all-snapshot-slices
  [:app-db :sub-cache :machines :epochs :traces])

(def ^:private default-max-buffered 500)

(defn sentinel []
  {:ok? true
   :session-id session-id
   :namespace 'com.zihao.re-frame-runtime.pair2.runtime
   :installed (js/Date.now)})

(defn select-frame!
  [frame-id]
  (reset! selected-frame frame-id)
  {:ok? true :frame frame-id})

(defn current-frame
  ([] (current-frame nil))
  ([override]
   (or override
       @selected-frame
       (let [fids (rf/frame-ids)]
         (when (= 1 (count fids))
           (first fids))))))

(defn snapshot
  ([] (snapshot (current-frame)))
  ([frame-id]
   (rf/app-db-value frame-id)))

(defn epoch-history
  ([] (epoch-history (current-frame)))
  ([frame-id]
   (vec (rf/epoch-history frame-id))))

(defn epoch-by-id
  ([epoch-id] (epoch-by-id epoch-id (current-frame)))
  ([epoch-id frame-id]
   (some #(when (= epoch-id (:epoch-id %)) %)
         (rf/epoch-history frame-id))))

(defn epochs-since
  ([epoch-id] (epochs-since epoch-id (current-frame)))
  ([epoch-id frame-id]
   (let [history (vec (rf/epoch-history frame-id))
         head-id (some-> history peek :epoch-id)]
     (cond
       (nil? epoch-id)
       {:epochs history :id-aged-out? false :head-id head-id}

       (some #(= epoch-id (:epoch-id %)) history)
       {:epochs (vec (rest (drop-while #(not= epoch-id (:epoch-id %))
                                       history)))
        :id-aged-out? false
        :head-id head-id}

       :else
       {:epochs []
        :id-aged-out? true
        :head-id head-id
        :requested-id epoch-id}))))

(defn- mark-pair!
  [epoch-id]
  (when epoch-id
    (swap! pair-epoch-ids conj epoch-id)))

(defn pair-dispatch!
  ([event-v] (pair-dispatch! event-v {}))
  ([event-v opts]
   (rf/dispatch event-v (merge {:origin :pair} opts))
   {:ok? true
    :queued? true
    :event event-v
    :opts opts}))

(defn pair-dispatch-sync!
  ([event-v] (pair-dispatch-sync! event-v {}))
  ([event-v opts]
   (let [frame-id (or (:frame opts) (current-frame))
         _ (when-not frame-id
             (throw (ex-info "ambiguous frame"
                             {:reason :ambiguous-frame
                              :hint "Pass :frame or call select-frame! first."})))
         before-id (some-> (rf/epoch-history frame-id) peek :epoch-id)]
     (rf/dispatch-sync event-v (merge {:origin :pair} opts))
     (let [after-id (some-> (rf/epoch-history frame-id) peek :epoch-id)]
       (cond
         (and after-id (not= before-id after-id))
         (do
           (mark-pair! after-id)
           {:ok? true
            :epoch-id after-id
            :event event-v
            :frame frame-id})

         (and (nil? before-id) (nil? after-id))
         {:ok? false
          :reason :no-epoch-recorded
          :event event-v
          :frame frame-id
          :hint "epoch-history is empty after dispatch"}

         :else
         {:ok? false
          :reason :no-new-epoch
          :event event-v
          :frame frame-id
          :hint "dispatch-sync returned, but epoch-history head did not advance"})))))

(defn dispatch-and-collect
  ([event-v] (dispatch-and-collect event-v {}))
  ([event-v opts]
   (let [result (pair-dispatch-sync! event-v opts)]
     (if (:ok? result)
       (assoc result :epoch (epoch-by-id (:epoch-id result) (:frame result)))
       result))))

(defn epoch-matches?
  [pred {:keys [event-id sub-runs renders effects trace-events frame
                db-before db-after]}]
  (let [{p-eid :event-id
         p-prefix :event-id-prefix
         p-fx :effects
         p-path :touches-path
         p-sub :sub-ran
         p-render :render
         p-origin :origin
         p-frame :frame} pred]
    (boolean
     (and
      (if p-eid (= p-eid event-id) true)
      (if p-prefix (some-> event-id str (str/starts-with? (str p-prefix))) true)
      (if p-fx (some #(= p-fx (:fx-id %)) effects) true)
      (if p-path (or (some? (get-in db-before p-path))
                     (some? (get-in db-after p-path)))
          true)
      (if p-sub (some #(or (= p-sub (:sub-id %))
                           (= p-sub (first (:query-v %))))
                      sub-runs)
          true)
      (if p-render (some #(= p-render (str (:render-key %))) renders) true)
      (if p-origin (some (fn [t]
                           (and (= :event/dispatched (:operation t))
                                (= p-origin (get-in t [:tags :origin]))))
                         trace-events)
          true)
      (if p-frame (= p-frame frame) true)))))

(defn- machine-snapshots
  "Live machine snapshots for `frame-id` — `{actor-id snapshot}` read from
  the frame's runtime-db partition. Nil for an unknown / destroyed frame."
  [frame-id]
  (when-let [runtime-db (rf.frame/frame-runtime-db-value frame-id)]
    (get-in runtime-db (rf.machines.paths/snapshot-path))))

(defn- snapshot-frame-slice
  [frame-id slice]
  (case slice
    :app-db (rf/app-db-value frame-id)
    :sub-cache (subs-tooling/sub-cache-snapshot frame-id)
    :machines {:ids (vec (rf.machines/machines))
               :state (machine-snapshots frame-id)}
    :epochs (vec (rf/epoch-history frame-id))
    :traces (vec (trace-tooling/trace-buffer frame-id))
    nil))

(defn- snapshot-frame
  [frame-id slices]
  (reduce (fn [m slice]
            (assoc m slice (snapshot-frame-slice frame-id slice)))
          {}
          slices))

(defn snapshot-state
  ([] (snapshot-state {}))
  ([{:keys [frames include]
     :or {frames :all
          include all-snapshot-slices}}]
   (let [registered (vec (rf/frame-ids))
         fids (cond
                (= :all frames) registered
                (sequential? frames) (vec frames)
                :else registered)
         slices (vec include)]
     (reduce (fn [m fid]
               (assoc m fid (snapshot-frame fid slices)))
             {}
             fids))))

(defn- trace-matches?
  [filter-map ev]
  (let [{:keys [operation op-type frame event-id handler-id source origin
                dispatch-id since-ms]} filter-map]
    (boolean
     (and
      (or (nil? operation) (= operation (:operation ev)))
      (or (nil? op-type) (= op-type (:op-type ev)))
      (or (nil? frame) (= frame (or (:frame ev) (get-in ev [:tags :frame]))))
      (or (nil? event-id) (= event-id (get-in ev [:tags :event-id])))
      (or (nil? handler-id) (= handler-id (get-in ev [:tags :handler-id])))
      (or (nil? source) (= source (or (:source ev) (get-in ev [:tags :source]))))
      (or (nil? origin) (= origin (get-in ev [:tags :origin])))
      (or (nil? dispatch-id) (= dispatch-id (get-in ev [:tags :dispatch-id])))
      (or (nil? since-ms) (and (number? (:time ev))
                               (> (:time ev) since-ms)))))))

(defn- topic->base-filter
  [topic]
  (case topic
    :fx {:op-type :fx}
    :error {:op-type :error}
    {}))

(defn- enqueue!
  [sub-state sub-id event]
  (update sub-state sub-id
          (fn [sub]
            (when sub
              (let [q (:queue sub)
                    cap (:max-buffered sub default-max-buffered)]
                (if (>= (count q) cap)
                  (update sub :overflow (fnil inc 0))
                  (update sub :queue conj event)))))))

(defn- dispatch-trace-to-subs!
  [ev]
  (swap! subscriptions
         (fn [m]
           (reduce-kv
            (fn [acc sub-id sub]
              (if (and (contains? #{:trace :fx :error} (:topic sub))
                       (trace-matches? (:compiled-filter sub) ev))
                (enqueue! acc sub-id ev)
                acc))
            m
            m))))

(defn- dispatch-epoch-to-subs!
  [record]
  (swap! subscriptions
         (fn [m]
           (reduce-kv
            (fn [acc sub-id sub]
              (if (and (= :epoch (:topic sub))
                       (epoch-matches? (or (:filter sub) {}) record))
                (enqueue! acc sub-id record)
                acc))
            m
            m))))

(defn- on-trace
  [ev]
  (when-let [id (:id ev)]
    (when (number? id)
      (reset! last-trace-id id)))
  (dispatch-trace-to-subs! ev))

(defn- on-epoch
  [record]
  (dispatch-epoch-to-subs! record))

(defn- ensure-trace-listener! []
  (rf/register-listener! :trace :synapse-re-frame-runtime-pair2 on-trace))

(defn- ensure-epoch-listener! []
  (rf/register-listener! :epoch :synapse-re-frame-runtime-pair2-epoch on-epoch))

(defn subscribe!
  [{:keys [topic filter max-buffered]}]
  (if-not (contains? #{:trace :epoch :fx :error} topic)
    {:ok? false
     :reason :unknown-topic
     :hint "Recognised topics: :trace :epoch :fx :error"
     :given topic}
    (let [sub-id (str (random-uuid))
          compiled (when (#{:trace :fx :error} topic)
                     (merge (topic->base-filter topic) (or filter {})))]
      (ensure-trace-listener!)
      (ensure-epoch-listener!)
      (swap! subscriptions assoc sub-id
             {:id sub-id
              :topic topic
              :filter (or filter {})
              :compiled-filter compiled
              :queue []
              :overflow 0
              :created-at (js/Date.now)
              :max-buffered (or max-buffered default-max-buffered)})
      {:ok? true
       :sub-id sub-id
       :topic topic
       :filter (or filter {})})))

(defn unsubscribe!
  [sub-id]
  (let [existed? (contains? @subscriptions sub-id)]
    (swap! subscriptions dissoc sub-id)
    {:ok? true
     :sub-id sub-id
     :existed? existed?}))

(defn drain-subscription!
  [sub-id]
  (let [snap (atom nil)]
    (swap! subscriptions
           (fn [m]
             (if-let [sub (get m sub-id)]
               (do
                 (reset! snap {:events (:queue sub)
                               :overflow (:overflow sub)})
                 (assoc m sub-id (assoc sub :queue [] :overflow 0)))
               m)))
    (if-let [{:keys [events overflow]} @snap]
      {:ok? true
       :sub-id sub-id
       :events events
       :overflow (or overflow 0)
       :gone? false}
      {:ok? true
       :sub-id sub-id
       :events []
       :overflow 0
       :gone? true})))

(defn- coord-annotation-enabled? []
  (boolean
   (or (some? (.querySelector js/document "[data-rf2-source-coord]"))
       (some? (.querySelector js/document "[data-rc-src]")))))

(defn debug-enabled? []
  (boolean interop/debug-enabled?))

(defn health []
  (ensure-trace-listener!)
  (ensure-epoch-listener!)
  (let [fids (rf/frame-ids)]
    {:ok? true
     :session-id session-id
     :namespace 'com.zihao.re-frame-runtime.pair2.runtime
     :debug-enabled? (debug-enabled?)
     :coord-annotation-enabled? (coord-annotation-enabled?)
     :last-click-capture? false
     :frames (vec fids)
     :selected-frame @selected-frame
     :operating-frame (current-frame)
     :ambiguous-frame? (and (> (count fids) 1)
                            (nil? @selected-frame))
     :epoch-history-depth nil
     :epoch-counts (into {}
                         (map (fn [fid]
                                [fid (count (rf/epoch-history fid))])
                              fids))
     :pair-epoch-count (count @pair-epoch-ids)
     :last-trace-id @last-trace-id}))
