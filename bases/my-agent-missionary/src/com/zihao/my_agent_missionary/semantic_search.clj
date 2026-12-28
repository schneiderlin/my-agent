(ns com.zihao.my-agent-missionary.semantic-search
  "Optional local encoder. The caller supplies only currently visible fields."
  (:require [clojure.string :as str]
            [datalevin.core :as d])
  (:import [java.nio ByteBuffer ByteOrder]
           [java.security MessageDigest]
           [java.util HexFormat]
           [java.util.concurrent Executors ThreadFactory TimeUnit]))

(defn chunks
  ([text token-count] (mapv #(subvec % 0 2) (chunks text token-count nil true)))
  ([^String text token-count context reply?]
  (when-not (or (str/blank? text) (and reply? (= "继续" (str/trim text))))
    (loop [start 0 out []]
      (if (= start (count text)) out
        (let [remaining (subs text start)
              heading (when (and (pos? start) (not (re-find #"^#{1,6} " remaining)))
                        (->> (re-seq #"(?m)^(#{1,6}) +([^\r\n]+)" (subs text 0 start))
                             (reduce (fn [path [_ marks title]]
                                       (assoc (into (sorted-map) (subseq path < (count marks))) (count marks) title))
                                     (sorted-map)) vals (str/join " / ") not-empty))
              label (str/join "\n" (remove nil? [context heading]))
              pre (if (and (seq label) (<= (token-count (str label "\n")) 96)) (str label "\n") "")
              hard (if (and (<= (count remaining) 2048) (<= (token-count (str pre remaining)) 384))
                     (count remaining)
                     (loop [lo 0 hi (.codePointCount remaining 0 (min 32768 (count remaining)))]
                       (if (= lo hi) (.offsetByCodePoints remaining 0 lo)
                         (let [mid (quot (+ lo hi 1) 2)]
                           (if (<= (token-count (str pre (subs remaining 0 (.offsetByCodePoints remaining 0 mid)))) 384)
                             (recur mid hi) (recur lo (dec mid)))))))
              prefix (subs remaining 0 hard)
              length (if (= hard (count remaining)) hard
                       (or (some (fn [pattern]
                                   (let [matcher (re-matcher pattern prefix)
                                         cut (loop [best nil] (if (.find matcher) (recur (.end matcher)) best))]
                                     ;; Subword merges can change at the preferred break.
                                     (when (and cut (<= (token-count (str pre (subs remaining 0 cut))) 384)) cut)))
                                 [#"\n\n+" #"\n(?=#{1,6} )" #"\n" #"[。！？.!?]"]) hard))]
          (when (zero? length) (throw (ex-info "Encoder cannot fit one character" {})))
          (recur (+ start length) (conj out [start (+ start length) pre]))))))))

(defn- normalized [cls]
  (let [v (double-array (take 384 cls)) norm (Math/sqrt (reduce + 0.0 (map #(* % %) v)))]
    (when-not (and (= 384 (alength v)) (Double/isFinite norm) (pos? norm))
      (throw (ex-info "Invalid embedding" {})))
    (let [buffer (.order (ByteBuffer/allocate 1536) ByteOrder/LITTLE_ENDIAN)]
      (dotimes [i 384] (.putFloat buffer (float (/ (aget v i) norm))))
      (.array buffer))))

(defn- cosine [^bytes a ^bytes b]
  (when (and (= 1536 (alength a)) (= 1536 (alength b)))
    (let [x (.order (ByteBuffer/wrap a) ByteOrder/LITTLE_ENDIAN)
          y (.order (ByteBuffer/wrap b) ByteOrder/LITTLE_ENDIAN)]
      (loop [i 0 score 0.0]
        (if (= i 384) score (recur (inc i) (+ score (* (.getFloat x) (.getFloat y)))))))))

(defn- fingerprint [^String s]
  (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") (.getBytes s "UTF-8"))))

(defn- segments [docs {:keys [generation token-count]}]
  (for [{:keys [fields space] :as doc} docs :when (not space)
        {:keys [field text]} fields :when (not= :label field)
        :let [context (when (#{:description :statement :comment} field) (:prefix (meta doc)))]
        [i [a b pre]] (map-indexed vector (chunks text token-count context (:message doc)))
        :let [s (subs text a b) input (str pre s)] :when (not (str/blank? s))]
    {:key [(:eid (meta doc)) field i generation] :start a :end b :input input :text s :fp (fingerprint input) :doc doc}))

(defn- ready [db {:keys [key start end fp]}]
  (let [e (d/entity db [:chunk/key key])]
    (when (and (= :ready (:chunk/status e)) (= fp (:chunk/fingerprint e))
               (= start (:chunk/start e)) (= end (:chunk/end e))) (:chunk/vector e))))

(defn foreground [worker uid run]
  (if-let [{:keys [queries] :as encoder} (let [e @worker]
                                          (when (or (nil? (:local-owner e)) (= uid (:local-owner e))) e))]
    (let [ticket (Object.)
          current? #(and (identical? encoder @worker) (identical? ticket (get @queries uid)))]
      (swap! queries assoc uid ticket)
      (try
        (let [result (run encoder current?)]
          (if (current?) result {:status :stale}))
        (finally
          (swap! queries #(if (identical? ticket (get % uid)) (dissoc % uid) %))
          (locking encoder (.notifyAll encoder)))))
    (run nil (constantly true))))

(defn backfill! [conn worker visible limit]
  (let [snapshot @conn encoder @worker]
    (when encoder
      (let [jobs (take limit (remove #(ready snapshot %) (segments (visible snapshot) encoder)))
            encoded (mapv (fn [job]
                            (locking encoder
                              (while (and (identical? encoder @worker) (seq @(:queries encoder)))
                                (.wait encoder))
                              (when (identical? encoder @worker)
                                (assoc job :vector (normalized ((:encode encoder) (:input job))))))) jobs)]
        (when (seq encoded)
          (d/with-transaction [tx conn]
            ;; Even a delete/recreate with identical text invalidates this batch.
            (when (and (identical? @worker encoder) (= (:max-tx snapshot) (:max-tx @tx)))
              (d/transact! tx
                (mapv (fn [{:keys [key start end fp vector]}]
                        (let [[eid field i generation] key old (d/entid @tx [:chunk/key key])]
                          (cond-> {:chunk/target eid :chunk/field field :chunk/ordinal i :chunk/generation generation
                                   :chunk/start start :chunk/end end :chunk/fingerprint fp :chunk/status :ready :chunk/vector vector}
                            old (assoc :db/id old)))) encoded))
              (count encoded))))))))

(defn start-index! [conn worker visible paused?]
  ;; Explicit opt-in only. Keep IDs, never text or a captured authorization snapshot.
  (let [pending (atom #{})
        history (atom (Object.))
        gate (or (:index-gate @worker) (atom :idle))
        executor (Executors/newSingleThreadScheduledExecutor
                  (reify ThreadFactory
                    (newThread [_ task] (doto (Thread. task "candidate-embedding") (.setDaemon true)))))
        step (fn []
               (try
                 (when @worker
                   (let [ids @pending ticket @history]
                     (cond
                       (seq ids)
                       (let [snapshot @conn
                             fresh (fn [db] (filter #(ids (:eid (meta %))) (visible db)))]
                         (when (and (not (backfill! conn worker fresh 4)) (identical? snapshot @conn))
                           (compare-and-set! pending ids #{})))
                       (and ticket (not (paused?)))
                       (let [snapshot @conn]
                         (when (and (not (backfill! conn worker visible 4)) (identical? snapshot @conn))
                           (compare-and-set! history ticket nil))))))
                 (catch Exception e
                   (when-let [report (:on-error @worker)] (report (class e))))))]
    (d/listen! conn ::index
      (fn [{:keys [tx-data]}]
        (let [ids (into #{} (keep #(when (#{"thread" "message" "item" "activity" "concept" "proposition" "wording" "user"}
                                           (namespace (:a %))) (:e %))) tx-data)]
          (when (seq ids)
            (swap! pending #(into ids %))
            (reset! history (Object.))))))
    (.scheduleWithFixedDelay executor
      ^Runnable (fn []
                  (when (compare-and-set! gate :idle :writing)
                    (try (step) (finally (reset! gate :idle)))))
      0 250 TimeUnit/MILLISECONDS)
    (fn []
      (d/unlisten! conn ::index)
      (.shutdownNow executor)
      (when-not (.awaitTermination executor 5 TimeUnit/SECONDS)
        (throw (ex-info "Encoder did not stop" {}))))))

(defn remove! [conn worker]
  (when-let [encoder (first (reset-vals! worker nil))]
    (locking encoder (.notifyAll encoder)))
  (d/with-transaction [tx conn]
    (d/transact! tx (mapv #(vector :db/retractEntity (:e %)) (d/datoms @tx :ave :chunk/generation)))))

(defn supplement [db encoder query docs literal rank? current?]
  (let [jobs (mapv #(assoc % :vector (ready db %)) (segments docs encoder))
        indexed (filterv :vector jobs)
        q (when (and rank? (seq indexed) (current?))
            (locking encoder (when (current?) (normalized ((:encode encoder) query)))))
        object (juxt :type :id) exclude (set (map object literal))
        candidates (for [{:keys [doc key text vector]} indexed
                         :when (and q (not (exclude (object doc))))
                         :let [score (cosine q vector)]
                         :when (and score (>= score (:minimum-score encoder 0.87)))]
                     (assoc (dissoc doc :fields) :semantic true :field (second key) :text text :score score))
        ranked (sort-by (juxt (comp - :score) :type :id :message) candidates)
        floor (- (or (:score (first ranked)) 1.0) (:score-gap encoder 0.025))]
    (select-keys (reduce (fn [{:keys [seen] :as acc} hit]
                     (let [k (object hit) copy (when (:message hit) [(:origin hit) (:text hit)])]
                       (if (or (seen k) (and copy (seen copy))) acc
                         (-> acc (update :seen conj k copy) (update :rows conj (dissoc hit :origin))))))
                   {:rows [] :seen #{} :coverage {:ready (count indexed) :total (count jobs)}}
                   (take-while #(>= (:score %) floor) ranked)) [:rows :coverage])))
