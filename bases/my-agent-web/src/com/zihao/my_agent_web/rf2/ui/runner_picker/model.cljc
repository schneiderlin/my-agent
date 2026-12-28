(ns com.zihao.my-agent-web.rf2.ui.runner-picker.model)

(defn selectable?
  [runner]
  (true? (:online? runner)))

(defn short-id
  [runner-id]
  (let [runner-id (str (or runner-id ""))]
    (if (> (count runner-id) 10)
      (str "…" (subs runner-id (- (count runner-id) 8)))
      runner-id)))

(defn selected-runner
  [runners selected-id]
  (some #(when (= selected-id (:id %)) %) runners))

(defn first-selectable-id
  [runners]
  (some #(when (selectable? %) (:id %)) runners))

(defn selectable-index
  [runners selected-id]
  (or (some (fn [[index runner]]
              (when (and (= selected-id (:id runner))
                         (selectable? runner))
                index))
            (map-indexed vector runners))
      (some (fn [[index runner]]
              (when (selectable? runner) index))
            (map-indexed vector runners))))

(defn move-index
  [runners current-index step]
  (let [runners (vec runners)
        runner-count (count runners)]
    (when (pos? runner-count)
      (loop [attempt 1]
        (when (<= attempt runner-count)
          (let [index (mod (+ (or current-index (if (pos? step) -1 0))
                              (* attempt step))
                           runner-count)]
            (if (selectable? (nth runners index))
              index
              (recur (inc attempt)))))))))
