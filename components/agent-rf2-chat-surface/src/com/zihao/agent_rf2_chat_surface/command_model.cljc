(ns com.zihao.agent-rf2-chat-surface.command-model
  (:require
   [clojure.string :as str]))

(def status-root-path [:ui :command-status])

(defn op-string
  [op]
  (cond
    (keyword? op) (name op)
    (string? op) op
    (nil? op) nil
    :else (str op)))

(defn status-key
  [{:keys [action source op]}]
  (or action
      (when (and source op)
        (str (name source) "/" (op-string op)))
      (op-string op)
      "unknown"))

(defn status-path
  ([intent] (status-path [] intent))
  ([root-path intent]
   (let [key (status-key intent)]
     (into (vec root-path)
           (conj status-root-path (if-let [thread-id (:thread-id intent)]
                                    [thread-id key]
                                    key))))))

(defn valid-intent?
  [intent]
  (not (str/blank? (op-string (:op intent)))))

(defn base-status
  [state intent updated-at-ms]
  (let [key (status-key intent)]
    (cond-> {:state state
             :status-key key
             :op (:op intent)
             :updated-at-ms updated-at-ms}
      (:thread-id intent)
      (assoc :thread-id (:thread-id intent))

      (:command-id intent)
      (assoc :command-id (:command-id intent))

      (:source intent)
      (assoc :source (:source intent))

      (:action intent)
      (assoc :action (:action intent)))))

(defn command-error
  [error]
  (select-keys error [:message :http-status :response-body :response-text]))

(defn mark-pending
  ([db intent updated-at-ms] (mark-pending db [] intent updated-at-ms))
  ([db root-path intent updated-at-ms]
   (assoc-in db (status-path root-path intent)
             (base-status :pending intent updated-at-ms))))

(defn mark-succeeded
  ([db intent updated-at-ms] (mark-succeeded db [] intent updated-at-ms))
  ([db root-path intent updated-at-ms]
   (assoc-in db (status-path root-path intent)
             (base-status :success intent updated-at-ms))))

(defn mark-failed
  ([db intent error updated-at-ms] (mark-failed db [] intent error updated-at-ms))
  ([db root-path intent error updated-at-ms]
   (assoc-in db (status-path root-path intent)
             (assoc (base-status :error intent updated-at-ms)
                    :error (command-error error)))))

(defn latest-error-status
  ([db] (latest-error-status db []))
  ([db root-path]
   (let [state (get-in db root-path)
         thread-id (:active-thread-id state)
         order (juxt #(or (:updated-at-ms %) 0) #(or (:status-key %) ""))]
     (->> (vals (get-in state status-root-path))
          (filter #(or (nil? (:thread-id %)) (= thread-id (:thread-id %))))
          (group-by :thread-id)
          vals
          (map #(last (sort-by order %)))
          (filter #(= :error (:state %)))
          (sort-by order)
          last))))
