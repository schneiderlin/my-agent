(ns com.zihao.my-agent-web.rf2.ui.admin-thread-index.model
  (:require
   [clojure.string :as str]))

(def state-path [:ui :admin-thread-index])

(def default-filters
  {:query ""
   :user-id ""
   :created-from ""
   :created-to ""
   :updated-from ""
   :updated-to ""
   :archive "active"
   ;; Selected tags narrow the page: every one of them must be present.
   :tag-ids []})

(defn- tag-ids
  "A normalized tag id vector from either a query string or a filter value."
  [value]
  (cond
    (string? value) (->> (str/split value #",") (map str/trim) (remove str/blank?) vec)
    (sequential? value) (->> value (map str) (remove str/blank?) distinct vec)
    :else []))

(defn- tags-query-value [tag-ids]
  (when (seq tag-ids) (str/join "," tag-ids)))

(defn filters-from-query
  [query]
  (merge default-filters
         {:query (or (:q query) "")
          :user-id (or (:account query) "")
          :created-from (or (:created-from query) "")
          :created-to (or (:created-to query) "")
          :updated-from (or (:updated-from query) "")
          :updated-to (or (:updated-to query) "")
          :archive (or (:archive query) "active")
          :tag-ids (tag-ids (:tags query))}))

(defn cursor-from-query
  [query]
  (when (and (not (str/blank? (:cursor-updated-at query)))
             (not (str/blank? (:cursor-thread-id query))))
    {:updated-at (:cursor-updated-at query)
     :thread-id (:cursor-thread-id query)
     :direction (or (:cursor-direction query) "next")}))

(defn request-payload
  [filters cursor]
  (cond-> {:query (:query filters)
           :user-id (:user-id filters)
           :created-from (:created-from filters)
           :created-to (:created-to filters)
           :updated-from (:updated-from filters)
           :updated-to (:updated-to filters)
           :archive (:archive filters)}
    cursor (assoc :cursor-updated-at (:updated-at cursor)
                  :cursor-thread-id (:thread-id cursor)
                  :cursor-direction (:direction cursor))))

(defn route-query
  ([filters] (route-query filters nil))
  ([filters cursor]
   (->> (cond-> {:q (:query filters)
                 :account (:user-id filters)
                 :created-from (:created-from filters)
                 :created-to (:created-to filters)
                 :updated-from (:updated-from filters)
                 :updated-to (:updated-to filters)
                 :archive (when-not (= "active" (:archive filters)) (:archive filters))
                 :tags (tags-query-value (:tag-ids filters))}
          cursor (assoc :cursor-updated-at (:updated-at cursor)
                        :cursor-thread-id (:thread-id cursor)
                        :cursor-direction (:direction cursor)))
        (remove (fn [[_ value]] (or (nil? value) (str/blank? (str value)))))
        (into {}))))

(defn loading
  [query request-id]
  {:status :loading
   :filters (filters-from-query query)
   :cursor (cursor-from-query query)
   :request-id request-id
   :threads []
   :accounts []})

(defn loaded
  [state response]
  (assoc state
         :status (if (seq (:threads response)) :ready :empty)
         :threads (vec (:threads response))
         :accounts (vec (:accounts response))
         :next-cursor (:next-cursor response)
         :previous-cursor (:previous-cursor response)
         ;; Every tag that appears on any Thread the console can page through.
         :tag-catalogue (vec (:tag_catalogue response))))

(defn failed
  [state http-status]
  (assoc state :status (if (= 403 http-status) :forbidden :error)))

(defn request-current?
  [state request-id]
  (= request-id (:request-id state)))

(defn account-label
  [{:keys [admin-label identity-value]}]
  (if (str/blank? admin-label) identity-value admin-label))

(defn render-model
  [state]
  (merge {:status :loading
          :filters default-filters
          :threads []
          :accounts []
          :tag-catalogue []}
         state))
