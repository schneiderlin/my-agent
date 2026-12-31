(ns com.zihao.agent-collaboration.interface
  (:refer-clojure :exclude [list read])
  (:require [com.zihao.agent-thread-directory.interface :as directory]))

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
