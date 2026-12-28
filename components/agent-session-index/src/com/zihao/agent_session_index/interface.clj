(ns com.zihao.agent-session-index.interface
  "Demand-owned per-user summary processes. Notifications carry committed patches."
  (:require [missionary.core :as m]
            [com.zihao.agent-session-state.interface :as state]))

(defn- combine [a b]
  {:ready? (or (:ready? a) (:ready? b))
   :sessions (state/combine-rows (:sessions a) (:sessions b))})

(defn- index-process [query-task user-id]
  (let [gate (Object.)
        pending (atom [])
        deleted (atom #{})
        store (m/store state/combine-rows {})
        initialize! (fn [initial]
                      (locking gate
                        (let [rows (reduce state/combine-rows initial @pending)]
                          (reset! deleted (into #{} (keep (fn [[id row]] (when (nil? row) id))) rows))
                          (store rows))
                        (reset! pending nil)))]
    {:changed! (fn [patch]
                 (locking gate
                   (if (nil? @pending)
                     (let [patch (apply dissoc patch @deleted)]
                       ;; m/signal retains tombstones for fresh snapshots. Also
                       ;; reject late updates BEFORE publication, so a reader
                       ;; that already consumed deletion cannot see resurrection.
                       (swap! deleted into (keep (fn [[id row]] (when (nil? row) id))) patch)
                       (when (seq patch) (store patch)))
                     (swap! pending conj patch))))
     :signal
     (m/signal combine
       (m/ap
         (m/amb {:ready? false :sessions {}}
           (do
             ;; Registration precedes this query. The gate serializes buffered
             ;; patches with the switch to normal publication, without a requery.
             (initialize! (m/? (query-task user-id)))
             {:ready? true :sessions (m/?> store)}))))}))

(defn service
  "Builds the demand-owned per-user session index.

   One process per user id exists only while at least one reader is subscribed; the
   process is created on the first subscriber and dropped with the last one, so
   nothing is queued or queried while no browser or host is watching.

   Parameters:
  - `query-task` — function of `user-id` returning a cold Missionary task that
    yields the complete durable summary map (`{session-id summary}`), archived rows
    included, without loading any runtime. It runs once per new user process and is
    the seed the later patches are folded onto.

  Returns: map with two capabilities.
  - `:signal-for` — function of `user-id` returning a `(notify terminate)` flow
    factory. The first transfer it yields is
    `{:kind :snapshot :sessions rows}` and every later transfer is an aggregated
    `{:kind :delta :sessions patch}`; the snapshot drops tombstoned rows while the
    deltas keep them.
  - `:changed!` — function of `(user-id patch)` where `patch` is
    `{session-id fields-or-nil}`; nil fields clear fields, a nil row is the
    tombstone of a deleted Thread. Call it after a successful commit or tag write.
    Patches for a user with no live reader are dropped, and the next snapshot reads
    storage, so an offline reader cannot miss a change."
  [query-task]
  (let [entries (atom {})]
    (letfn [(acquire! [user-id]
              (when (nil? user-id)
                (throw (ex-info "Session index requires a user id" {})))
              (locking entries
                (let [entry (or (get @entries user-id)
                                (assoc (index-process query-task user-id) :readers 0))]
                  (swap! entries assoc user-id (update entry :readers inc))
                  entry)))
            (release! [user-id entry]
              (locking entries
                (when-let [current (get @entries user-id)]
                  (when (identical? (:signal entry) (:signal current))
                    (swap! entries
                      (if (= 1 (:readers current))
                        #(dissoc % user-id)
                        #(update-in % [user-id :readers] dec)))))))
            (signal-for [user-id]
              (fn [notify terminate]
                (let [entry (acquire! user-id)
                      released? (atom false)
                      first? (volatile! true)
                      release #(when (compare-and-set! released? false true)
                                 (release! user-id entry))]
                  (try
                    ;; Filtering an asynchronous initialization sentinel makes
                    ;; a discrete flow which prefetches one value. Relieve that
                    ;; boundary with the SAME associative patch operation, so
                    ;; a slow transfer still includes every later tombstone.
                    (let [source ((m/relieve combine
                                    (m/eduction (filter :ready?) (:signal entry)))
                                  notify #(do (release) (terminate)))]
                      (reify
                        clojure.lang.IFn
                        (invoke [_] (try (source) (finally (release))))
                        clojure.lang.IDeref
                        (deref [_]
                          (try
                            (let [{:keys [sessions]} @source
                                  snapshot? @first?]
                              (vreset! first? false)
                              {:kind (if snapshot? :snapshot :delta)
                               :sessions (if snapshot? (state/snapshot-rows sessions) sessions)})
                            (catch Throwable error
                              (release)
                              (throw error))))))
                    (catch Throwable error
                      (release)
                      (throw error))))))]
      {:signal-for signal-for
       :changed! (fn [user-id patch]
                   (when-let [entry (get @entries user-id)]
                     ((:changed! entry) patch)))})))
