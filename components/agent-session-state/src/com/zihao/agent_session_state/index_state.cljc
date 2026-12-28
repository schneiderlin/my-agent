(ns com.zihao.agent-session-state.index-state
  "Associative row patches. Nil rows are tombstones; nil fields clear fields.
   Session ids are never reused. Tombstones survive aggregation, but never
   appear in a fresh snapshot or reconstructed client state.")

(defn combine [a b]
  (reduce-kv
    (fn [rows id fields]
      (assoc rows id
        (when-not (or (nil? fields)
                      (and (contains? rows id) (nil? (get rows id))))
          (merge (get rows id) fields))))
    (or a {}) (or b {})))

(defn snapshot [rows]
  (into {} (remove (comp nil? val)) rows))

(defn ingest
  "Fold one row-collection payload into a reader's rows.

   `field` is the payload key that carries the row map (`:sessions` for the
   session index, `:runners` for the runner catalogue), so one rule serves both
   streams. A snapshot replaces the rows; a delta merges the patches and then
   drops the tombstones, because a folded reader state is a snapshot by
   definition. `combine` is the aggregating side, so there they survive."
  [rows field value]
  (case (:kind value)
    :snapshot (get value field)
    :delta (snapshot (combine rows (get value field)))))
