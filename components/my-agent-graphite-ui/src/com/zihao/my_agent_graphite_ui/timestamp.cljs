(ns com.zihao.my-agent-graphite-ui.timestamp
  "One display rule for Thread timestamps.

   Hosts publish Thread times as epoch milliseconds (`:created-at`,
   `:activity-at`, `:updated-at`), so the shared UI formats milliseconds and
   never slices time text. Any other value renders as nothing instead of
   dumping a raw number into the surface.")

(defn- pad
  [n]
  (if (< n 10) (str "0" n) (str n)))

(defn display
  "Local wall-clock label for epoch `millis`, e.g. `2026-11-13 02:01`.

   Returns nil when `millis` is not a usable millisecond timestamp."
  [millis]
  (when (and (number? millis) (js/isFinite millis))
    (let [date (js/Date. millis)]
      (when-not (js/isNaN (.getTime date))
        (str (.getFullYear date)
             "-" (pad (inc (.getMonth date)))
             "-" (pad (.getDate date))
             " " (pad (.getHours date))
             ":" (pad (.getMinutes date)))))))
