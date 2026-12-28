(ns com.zihao.agent-flow.window-delivery
  "Window-scoped delivery over stable keys. Each observation owns its baselines;
   leaving the window pauses delivery without deleting client values."
  (:require [missionary.core :as m]))

(defn- sample [{:keys [baseline diff snapshot max-baselines] :or {snapshot identity}}
               {:keys [baselines recent]} rows window]
  (let [visible (filterv #(contains? rows %) (:keys window))
        recent (into [] (take (max max-baselines (count visible))) (distinct (concat visible recent)))
        {:keys [baselines] :as state}
        (reduce (fn [{:keys [baselines] :as state} key]
                  (let [value (get rows key)]
                    (if-let [[op payload] (if-let [entry (find baselines key)]
                                            (diff (val entry) value)
                                            [:snapshot (snapshot value)])]
                      (-> state
                          (assoc-in [:baselines key] (baseline value))
                          (update :batch conj [op key payload]))
                      state)))
                {:baselines baselines :recent recent :batch []}
                visible)]
    (assoc state :baselines (select-keys baselines recent))))

(defn- encode [rules]
  (fn [emit]
    ;; Each subscription owns this state. Don't retain the last emitted frame:
    ;; it may contain snapshots of large rows which have since changed.
    (let [sent (volatile! nil)]
      (fn
        ([] (emit))
        ([acc] (emit acc))
        ([acc [rows session window]]
         (let [previous @sent
               {:keys [batch recent] :as next} (sample rules previous rows window)
               evicted (into [] (remove (set recent)) (:recent previous))
               initial? (nil? previous)
               window-changed? (not= window (:window previous))
               session-changed? (not= session (:session previous))]
           (vreset! sent (assoc (dissoc next :batch) :session session :window window))
           (if (or initial? window-changed? session-changed? (seq batch))
             (emit acc (cond-> {:kind (if initial? :snapshot :delta)}
                         (or initial? window-changed?) (assoc :window window)
                         (or initial? session-changed?) (assoc :session session)
                         (seq batch) (assoc :batch batch)
                         (seq evicted) (assoc :evicted evicted)))
             acc)))))))

(defn frames
  "Send window membership and row changes atomically, in order. Both inputs
   are initially ready. `select-window` returns ordered distinct `:keys` and
   window metadata. `:baseline`, `:snapshot` and `:diff` own the element's wire
   format; diff returns `[:patch payload]`, `[:snapshot payload]` or nil.
   Keep the current window then recent baselines up to `:max-baselines`;
   eviction means the next visit needs a fresh snapshot."
  [rules select-window index> input>]
  (m/eduction (encode rules)
              (m/latest (fn [index input]
                          [(:rows index) (:session index) (select-window index input)])
                        index> input>)))
