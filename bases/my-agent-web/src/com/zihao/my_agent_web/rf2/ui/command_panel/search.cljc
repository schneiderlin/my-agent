(ns com.zihao.my-agent-web.rf2.ui.command-panel.search
  (:require [clojure.string :as str]))

(def schemas
  {:com.zihao.my-agent-web.rf2.ui.command-panel/search-item
   [:map
    [:kind [:enum :command :thread]]
    [:value :string]
    [:label :string]
    [:keywords {:optional true} [:vector :string]]]})

(defn build-search-items [{:keys [locale commands threads]}]
  {:items (into (mapv (fn [{:keys [names] :as command}]
                        (-> command
                            (dissoc :names)
                            (assoc :kind :command
                                   :label (get names locale)
                                   :keywords [(get names (if (= locale :zh) :en :zh))])))
                      commands)
                (keep (fn [{:keys [id title]}]
                        (when (and id (not (str/blank? title)))
                          {:kind :thread :value (str "thread:" id) :label title :thread-id id})))
                threads)})

(defn parse-query [{:keys [raw-query]}]
  (let [commands? (str/starts-with? raw-query ">")]
    {:scope (if commands? :commands :all)
     :term (str/trim (if commands? (subs raw-query 1) raw-query))}))

(defn start [state options extra selected ticket]
  (cond
    (:offset extra) (assoc state :page-ticket ticket)
    (:locate extra) (-> state (dissoc :preview)
                        (assoc :options options :revision (:revision extra) :selected selected
                               :selected-message (get-in extra [:locate :message])
                               :preview-ticket ticket :status :loading))
    :else {:options options :ticket ticket :selected selected :status :loading}))

(defn receive [state ticket response]
  (if-let [slot (some #(when (= ticket (get state %)) %) [:ticket :preview-ticket :page-ticket])]
    (let [state (dissoc state slot)]
      (case (:status response)
        "ready" (case slot
                  :page-ticket (-> state (update :rows into (:rows response)) (assoc :next (:next response)))
                  :preview-ticket (assoc state :preview (:preview response) :status :ready)
                  (merge state (select-keys response [:revision :next :coverage :rows]) {:status :ready}))
        "empty" {:options (:options state) :status :ready :rows []}
        "unavailable" (assoc state :status :unavailable)
        {:options (:options state) :status :unavailable}))
    state))

(defn excerpt [{:keys [text ranges]}]
  (let [start (max 0 (- (or (ffirst ranges) 0) 34)) end (min (count text) (+ start 130))]
    (str (when (pos? start) "…") (subs text start end) (when (< end (count text)) "…"))))

(defn- fold [text]
  (str/lower-case
   (str/replace #?(:clj (java.text.Normalizer/normalize text java.text.Normalizer$Form/NFD)
                   :cljs (.normalize text "NFD"))
                #"[\u0300-\u036f]" "")))

(defn match-search-items [{:keys [items scope term]}]
  (let [term (fold term)]
    {:results (filterv (fn [{:keys [kind label keywords]}]
                         (and (or (= scope :all) (= kind :command))
                              (or (empty? term)
                                  (some #(str/includes? (fold %) term) (cons label keywords)))))
                       items)}))
