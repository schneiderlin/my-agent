(ns com.zihao.agent-thread-directory.interface
  (:require [com.zihao.agent-thread-directory.interface.handle :as handle]
            [datalevin.core :as d]))

(def schema
  {:thread/created-at #:db{:valueType :db.type/long}
   :thread/handle-key #:db{:valueType :db.type/tuple, :tupleTypes [:db.type/string :db.type/string], :unique :db.unique/value}
   :thread/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :thread/kind #:db{:valueType :db.type/keyword}
   :thread/owner #:db{:valueType :db.type/ref}
   :thread/parent-id #:db{:valueType :db.type/string}
   :thread/private-parent #:db{:valueType :db.type/ref}
   :thread/title #:db{:valueType :db.type/string}})

(defn owned [db uid]
  (let [user (d/entity db [:user/id uid])]
    (when (:user/active? user)
      (map #(d/entity db (:e %)) (d/datoms db :ave :thread/owner (:db/id user))))))

(defn by-handle [db uid handle]
  (when (and (string? handle) (:user/active? (d/entity db [:user/id uid])))
    (d/entity db [:thread/handle-key [uid handle]])))

(defn allocate [db uid base]
  (handle/allocate base (into #{} (map (comp second :thread/handle-key)) (owned db uid))))
