(ns my-agent-evidence (:require [clojure.string :as str]))

(defn clip
  "Bound one value for printing: a 40 kB file body inside tool args buries the
   evidence the caller came for. `depth` keeps recursion finite."
  [value chars depth]
  (cond
    (and (string? value) (> (count value) chars))
    (str (subs value 0 chars) "…(+" (- (count value) chars) " chars)")

    (and (map? value) (< depth 6))
    (reduce-kv (fn [m k v] (assoc m k (clip v chars (inc depth)))) (array-map) value)

    (and (vector? value) (< depth 6))
    (mapv #(clip % chars (inc depth)) value)

    :else value))

(defn print-rows
  "One row per line as EDN. `:full` removes the guards that keep a runaway row
   from swallowing the output."
  [rows {:keys [full]}]
  (binding [*print-length* (when-not full 40)
            *print-level* (when-not full 8)]
    (doseq [row rows] (prn row)))
  (binding [*out* *err*] (println (str ";; " (count rows) " rows")))
  (flush))

(defn- stamp [ms]
  (when ms
    (str (java.time.LocalDateTime/ofInstant (java.time.Instant/ofEpochMilli (long ms))
                                            (java.time.ZoneId/systemDefault)))))

(defn session-row
  "The one-line shape a caller scans when choosing a Thread."
  [summary]
  (cond-> (array-map :handle (:handle summary)
                     :title (:title summary)
                     :model (:model-label summary)
                     :status (:status summary)
                     :workdir (:workdir summary)
                     :at (stamp (:activity-at summary)))
    (:parent-session-id summary) (assoc :parent (:parent-session-id summary))
    (:archived? summary) (assoc :archived? true)))

(defn resolve-session
  "One Thread by handle, full id, id prefix, or — when exactly one matches — title
   substring. Ambiguity is an error naming the candidates rather than a guess."
  [candidates selector]
  (let [selector (str/lower-case (str/trim (str selector)))
        handle (filter #(= selector (str/lower-case (str (:handle %)))) candidates)
        prefix (filter #(str/starts-with? (str (:id %)) selector) candidates)
        titled (filter #(str/includes? (str/lower-case (str (:title %))) selector) candidates)
        matches (or (seq handle) (seq prefix) titled)]
    (or (when (and (not (str/blank? selector)) (= 1 (count matches))) (first matches))
        (throw (ex-info (str "No single Thread matches '" selector "'"
                             (when (< 1 (count matches)) (str " (" (count matches) " matches)"))
                             (when (empty? matches) " — nothing matches that handle, id prefix or title"))
                        {:candidates (mapv session-row (take 5 (if (seq matches) matches candidates)))})))))
