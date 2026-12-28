(ns com.zihao.agent-rf2-chat-surface.model
  (:require
   [clojure.string :as str]))

(defn normalize-thread-id
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    :else nil))

(defn current-active-thread-id
  [state]
  (normalize-thread-id (:active-thread-id state)))

(defn thread-workdir-id
  [thread]
  (or (:workdir-id thread)
      (get-in thread [:metadata :workdir-id])))

(defn- thread-skill-context-summary
  [thread]
  (or (:skill-context-summary thread)
      (get-in thread [:metadata :skill-context-summary])))

(defn- normalize-backend-key
  [backend]
  (cond
    (keyword? backend) backend
    (string? backend) (keyword backend)
    :else nil))

(defn- thread-provider-visible-backend
  [thread]
  (or (:provider-visible-backend thread)
      (get-in thread [:metadata :provider-visible :backend])))

(defn- codex-app-server-thread?
  [thread]
  (= :codex-app-server
     (normalize-backend-key (thread-provider-visible-backend thread))))

(defn- thread-provider-visible-tools
  [thread]
  (or (:provider-visible-tools thread)
      (:display-tools thread)
      (get-in thread [:metadata :provider-visible :tools])))

(defn- thread-display-tools
  [thread]
  (if (codex-app-server-thread? thread)
    (vec (or (thread-provider-visible-tools thread) []))
    (vec (or (:effective-tools thread)
             (:tools thread)
             []))))

(defn- find-workdir
  [workdirs workdir-id]
  (some #(when (= (:id %) workdir-id) %) (vec (or workdirs []))))

(defn- merge-non-nil
  [& maps]
  (reduce (fn [acc m]
            (reduce-kv (fn [acc* k v]
                         (if (nil? v)
                           acc*
                           (assoc acc* k v)))
                       acc
                       (or m {})))
          {}
          maps))

(defn- canonical-active-thread
  [active-thread-id indexed-thread detailed-thread workdirs]
  (when active-thread-id
    (let [raw-thread (merge-non-nil indexed-thread detailed-thread)
          workdir-id (thread-workdir-id raw-thread)
          workdir (find-workdir workdirs workdir-id)
          metadata (cond-> (or (:metadata raw-thread) {})
                     workdir-id (assoc :workdir-id workdir-id))]
      (assoc raw-thread
             :id (or (:id raw-thread) active-thread-id)
             :tags (vec (or (:tags raw-thread) []))
             :metadata metadata
             :workdir workdir
             :workdir-id workdir-id
             :workdir-path (or (:path workdir)
                               (:workdir-path raw-thread))
             :skill-context-summary (thread-skill-context-summary raw-thread)
             :system-prompt (or (:provider-visible-system-prompt raw-thread)
                                (:display-system-prompt raw-thread)
                                (:system-prompt raw-thread))
             :tools (thread-display-tools raw-thread)))))

(defn resolved-active-thread
  [state]
  (let [active-thread-id (current-active-thread-id state)
        indexed-thread (some #(when (= (:id %) active-thread-id) %)
                             (vec (or (:threads state) [])))
        detailed-thread (get (or (:thread-details-by-id state) {}) active-thread-id)
        workdirs (vec (or (:workdirs state) []))]
    (canonical-active-thread active-thread-id indexed-thread detailed-thread workdirs)))

(defn active-conversation-items
  ([state] (active-conversation-items state (current-active-thread-id state)))
  ([state thread-id]
   (let [items (or (:items state)
                   (:active-items state)
                   (get (:conversation-items-by-thread-id state) thread-id)
                   [])]
     (if (vector? items) items (vec items)))))

(defn effective-running-thread-ids
  [state]
  (let [active-thread-id (current-active-thread-id state)
        submitting? (boolean (or (:submitting? state)
                                 (get-in state [:ui :submitting?])))]
    (cond-> (set (or (:running-thread-ids state) #{}))
      (and submitting? active-thread-id)
      (conj active-thread-id))))

(defn shell-thread
  [state]
  (let [id (current-active-thread-id state)
        thread (resolved-active-thread state)]
    {:active-thread-id id
     :active-thread thread
     :active-thread-title (:title thread)
     :running? (contains? (effective-running-thread-ids state) id)}))

(defn apply-thread-title
  [state thread-id title]
  (let [thread-id (normalize-thread-id thread-id)]
    (if (or (str/blank? thread-id)
            (not (string? title)))
      state
      (cond-> (-> state
                  (update :threads
                          (fn [threads]
                            (mapv (fn [thread]
                                    (if (= (:id thread) thread-id)
                                      (assoc thread :title title)
                                      thread))
                                  (vec (or threads [])))))
                  (update :thread-details-by-id
                          (fn [threads-by-id]
                            (cond-> (or threads-by-id {})
                              (contains? (or threads-by-id {}) thread-id)
                              (update thread-id assoc :title title)))))
        (= thread-id (current-active-thread-id state))
        (update :active-thread
                (fn [thread]
                  (cond-> thread
                    (map? thread) (assoc :title title))))))))
