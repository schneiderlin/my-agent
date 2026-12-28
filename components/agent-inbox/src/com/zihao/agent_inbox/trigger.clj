(ns com.zihao.agent-inbox.trigger
  (:require [com.zihao.agent-async.interface :as async]
            [missionary.core :as m])
  (:import [java.util.logging Level Logger]))

(defn after [delay-ms message]
  (fn [{:keys [emit! complete! fail!]}]
    ((m/sp (m/? (async/task (m/sleep delay-ms)))
           (m/? (m/via (async/executor m/blk) (emit! message))))
     (fn [_] (complete!)) fail!)))

(defn- cleanup! [stop!]
  (when stop!
    (try (stop!)
         (catch Exception e
           (.log (Logger/getLogger "agent-inbox") Level/WARNING "Trigger cleanup failed" e)))))

(defn registry [validate! admit!]
  ;; Serialize revocation with durable admission. Never invoke start or cleanup
  ;; under this lock: either may wait for a callback from another thread.
  (let [entries (atom {})
        gate (Object.)]
    (letfn [(finish! [k run status error]
              (cleanup!
                (locking gate
                  (let [entry (get @entries k)]
                    ;; Host actions target the current entry; callbacks must
                    ;; still own the run that issued them.
                    (when (and entry (or (nil? run) (identical? run (:run entry)))
                               (or (not= :paused status) (:run entry)))
                      (if status
                        (swap! entries assoc k (cond-> (assoc (dissoc entry :run :stop!) :status status)
                                                 error (assoc :error error)))
                        (swap! entries dissoc k))
                      (:stop! entry))))))
            (launch! [k preset]
              (let [run (Object.)
                    definition
                    (locking gate
                      (when-not @entries
                        (throw (ex-info "Trigger registry closed" {:code :registry_closed})))
                      (let [entry (get @entries k)
                            definition (or preset (:definition entry))]
                        (when (if preset entry (not (#{:paused :failed} (:status entry))))
                          (throw (ex-info "Cannot start trigger" {:code :trigger_conflict :key k})))
                        (validate! definition)
                        (swap! entries assoc k {:definition definition :run run :status :running})
                        definition))
                    context {:emit! (fn [message]
                                      (locking gate
                                        (when-not (identical? run (get-in @entries [k :run]))
                                          (throw (ex-info "Trigger stopped" {:code :trigger_stopped})))
                                        (admit! definition message)))
                             :complete! #(finish! k run nil nil)
                             :fail! #(finish! k run :failed %)}]
                (try
                  (let [stop! ((:start! definition) context)]
                    (when-not (ifn? stop!)
                      (throw (ex-info "Trigger must return a stop function" {:key k})))
                    ;; A synchronous trigger can finish before start! returns.
                    (when-not (locking gate
                                (when (identical? run (get-in @entries [k :run]))
                                  (swap! entries assoc-in [k :stop!] stop!)))
                      (cleanup! stop!)))
                  (catch Exception e ((:fail! context) e)))
                (:id definition)))
            (remove-thread! [thread-id]
              (let [removed (locking gate
                              (let [ks (filterv #(= thread-id (first %)) (keys @entries))
                                    removed (select-keys @entries ks)]
                                (when (seq ks) (swap! entries #(apply dissoc % ks)))
                                removed))]
                (doseq [entry (vals removed)] (cleanup! (:stop! entry)))))]
      {:register! (fn [{:keys [thread-id id source start!] :as preset}]
                    (when-not (and thread-id id (keyword? source) (ifn? start!))
                      (throw (ex-info "Invalid trigger preset" {:code :invalid_trigger})))
                    (launch! [thread-id id] (assoc preset :owner :runtime)))
       :list-for (fn [thread-id]
                   (into [] (keep (fn [[[thread _] {:keys [definition] :as entry}]]
                                    (when (= thread thread-id)
                                      (merge (select-keys definition [:id :thread-id :source :owner])
                                             (select-keys entry [:status :error]))))) @entries))
       :pause! (fn [thread-id id] (finish! [thread-id id] nil :paused nil))
       :resume! (fn [thread-id id] (launch! [thread-id id] nil))
       :delete! (fn [thread-id id] (finish! [thread-id id] nil nil nil))
       :remove-thread! remove-thread!
       :shutdown! (fn []
                    (let [[old _] (locking gate (reset-vals! entries nil))]
                      (doseq [entry (vals old)] (cleanup! (:stop! entry)))))})))
