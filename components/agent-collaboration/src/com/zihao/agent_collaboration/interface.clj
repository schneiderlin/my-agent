(ns com.zihao.agent-collaboration.interface
  (:refer-clojure :exclude [list read])
  (:require [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.agent-outbox.interface :as outbox]
            [datalevin.core :as d]))

(defn list [db uid visible?]
  (into {} (for [t (directory/owned db uid) :when (visible? t)
                 :let [id (:thread/id t)]]
             [id {:id id :handle (second (:thread/handle-key t)) :title (:thread/title t)
                  :parent-session-id (:thread/parent-id t) :created-at (:thread/created-at t)
                  :activity-at (:thread/activity-at t) :status (or (:thread/status t) (:thread/creation t))
                  :archived? (:thread/archived? t) :forked? (:thread/forked? t) :hidden? (:thread/hidden? t)
                  :tags (mapv :tag/id (sort-by (juxt #(clojure.string/lower-case (:tag/name %)) :tag/name) (:thread/tags t)))}])))

(defn read [db uid handle allowed? readers request]
  (let [t (directory/by-handle db uid handle)]
    (when-not (and t (= uid (:user/id (:thread/owner t))) (allowed? t))
      (throw (ex-info "Unknown Thread" {:code :unknown_thread})))
    (if-let [reader (and (= :ready (:thread/creation t)) (get readers (:thread/provider t)))]
      (reader (:thread/id t) request)
      (throw (ex-info "Thread does not support reading" {:code :thread_unreadable})))))

(defn- submit! [{:keys [conn authorize!]} op {:keys [from call message] :as input} target!]
  (when-not (and (string? from) call message)
    (throw (ex-info "Missing collaboration identity" {:code :invalid_request})))
  (d/with-transaction [tx conn]
    (let [key [from call]]
      (or (outbox/submitted @tx key)
          (let [to (target! tx)
                target (d/entity @tx [:thread/id to])
                request (assoc (select-keys input [:from :message :create :generation :scope])
                               :op op :to to :provider (:thread/provider target))]
            (when-not (and (#{:ready :creating} (:thread/creation target))
                           (authorize! tx request))
              (throw (ex-info "Delivery not authorized" {:code :delivery_not_authorized})))
            (outbox/enqueue! tx key request))))))

(defn spawn! [host {:keys [identity] :as input}]
  (submit! host :spawn input
           (fn [tx] (:id (directory/register! tx (assoc identity :id (str (random-uuid)) :creation :creating))))))

(defn send! [host {:keys [to] :as input}]
  (submit! host :send input (constantly to)))

(defn on-settle! [tx {:keys [op to]} state {:keys [at]}]
  (when (and (= :spawn op) (#{:accepted :rejected} state) (d/entid @tx [:thread/id to]))
    (d/transact! tx [[:db/add [:thread/id to] :thread/creation
                      (if (or (= state :accepted) (= :message at)) :ready :failed)]])))
