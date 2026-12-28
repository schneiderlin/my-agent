(ns com.zihao.my-agent-missionary.literal-search
  "Literal evidence over authorized fields. Offsets are UTF-16, end exclusive."
  (:require [clojure.string :as str])
  (:import [java.util Locale]))

(defn- lower [^String s] (.toLowerCase s Locale/ROOT))

(defn field [kind text]
  (when-not (str/blank? text)
    {:field kind :text text :folded (lower text)}))

(defn terms [query]
  (->> (re-seq #"\"([^\"]*)\"|[^\s\"]+" (or query ""))
       (map (fn [[token phrase]] (lower (or phrase token))))
       (remove str/blank?) distinct vec))

(defn- window [^String text words]
  ;; Advance the leftmost occurrence until a term runs out. A later, tighter
  ;; window matters for long answers with repeated occurrences.
  (loop [starts (mapv #(.indexOf text ^String %) words) best nil]
    (if (some neg? starts) best
        (let [lo (reduce min starts)
              ends (mapv #(+ %1 (count %2)) starts words)
              width (- (reduce max ends) lo)
              i (.indexOf ^java.util.List starts lo)
              candidate (if (or (nil? best) (< width (:width best)))
                          {:width width :ranges (mapv vector starts ends)} best)]
          (if (= 1 (count words)) candidate
              (recur (assoc starts i (.indexOf text ^String (words i) (int (inc lo)))) candidate))))))

(defn match-field [words mode {:keys [field text folded]}]
  (when (seq words)
    (let [phrase (str/join " " words)
          pos (.indexOf ^String folded ^String phrase)
          continuous? (not (neg? pos))]
      (when-let [{:keys [width ranges]} (if continuous?
                                         {:width (count phrase) :ranges [[pos (+ pos (count phrase))]]}
                                         (when (> (count words) 1) (window folded words)))]
        (let [nav? (#{:name :title :alias} field)
              exact? (and nav? (= phrase folded))
              ;; Unicode lowercasing can expand one code point (e.g. İ).
              offset (fn [n] (if (= (count text) (count folded)) n
                                (loop [i 0]
                                  (if (>= (count (lower (subs text 0 i))) n) i
                                      (recur (.offsetByCodePoints ^String text i 1))))))]
          {:field field :text text :ranges (mapv #(mapv offset %) (sort ranges))
           :rank (if (= mode :quick)
                   [(cond exact? 0 (and nav? (zero? pos)) 1 (and nav? continuous?) 2 nav? 3 continuous? 4 :else 5) width]
                   [(cond exact? 0 continuous? 1 :else 2) width (if nav? 0 1)])})))))

(defn- copies [hits]
  (let [ordered (sort-by (juxt #(not= (:origin %) (:message %)) :id :message) hits)]
    (vary-meta (first ordered) assoc :copies (vec (rest ordered)))))

(defn surviving-hit [ranked visible?]
  ;; Only a fresh search may promote a copy: its Thread may already have a row.
  (let [rows (filter visible? ranked)]
    (when-let [primary (first rows)]
      (cond-> (dissoc primary :rank :origin)
        (:message primary)
        (assoc :locations (mapv #(select-keys % [:id :message :space])
                                (filter visible? (:copies (meta primary)))))
        (= :thread (:type primary))
        (assoc :messages (into [] (keep :message) rows))))))

(defn results [visible words {:keys [mode limit offset] :or {limit 30 offset 0}}]
  (let [hits (keep (fn [{:keys [fields] :as doc}]
                     (when-let [hit (first (sort-by :rank (keep #(match-field words mode %) fields)))]
                       (merge (dissoc doc :fields) hit))) visible)
        groups (group-by #(when (:message %) [(:origin %) (:text %)]) hits)
        ranked (sort-by (juxt :rank #(- (or (:time %) 0)) :type :id :message)
                        (concat (get groups nil) (map copies (vals (dissoc groups nil)))))
        by-object (group-by (juxt :type :id) ranked)]
    (mapv (fn [k]
            (let [rows (by-object k)]
              (vary-meta (surviving-hit rows (constantly true)) assoc :ranked rows)))
          (take limit (drop offset (distinct (map (juxt :type :id) ranked)))))))
