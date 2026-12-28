(ns com.zihao.my-agent-missionary.media.datalevin
  (:require [datalevin.core :as d]))

(defn- read-image [db uid id]
  (let [image (d/entity db [:image/id id]) blob (:image/blob image)
        owner (:image/owner image)]
    (when-not (and image blob (:user/id owner) (= uid (:user/id owner) (:user/id (:blob/owner blob))))
      (throw (ex-info "Missing image" {:status 404 :code :image_not_found})))
    {:id id :user_id uid :name (:image/name image) :media_type (:image/media-type image)
     :bytes (aclone ^bytes (:blob/bytes blob))}))

(defn storage [conn]
  {:read! #(read-image @conn %1 %2)
   :read-any! (fn [id]
                (let [db @conn]
                  (read-image db (:user/id (:image/owner (d/entity db [:image/id id]))) id)))
   :save!
   (fn [uid id name media-type data hash]
     (d/with-transaction [tx conn]
       (let [db @tx user (d/entity db [:user/id uid]) owner (:db/id user)
             blob (when owner (d/entity db [:blob/key [owner hash]]))
             prior (d/entity db [:image/id id])]
         (when-not (:user/active? user) (throw (ex-info "Inactive account" {:status 403 :code :account_disabled})))
         (when (or (and blob (not (java.util.Arrays/equals ^bytes data ^bytes (:blob/bytes blob))))
                   (and prior (not= [uid name media-type hash]
                                    [(:user/id (:image/owner prior)) (:image/name prior)
                                     (:image/media-type prior) (:blob/sha256 (:image/blob prior))])))
           (throw (ex-info "Image conflict" {:status 409 :code :image_conflict})))
         (when-not prior
           (d/transact! tx (cond-> [{:image/id id :image/owner owner :image/name name
                                     :image/media-type media-type :image/blob (or (:db/id blob) "new-blob")}]
                             (not blob) (conj {:db/id "new-blob" :blob/owner owner :blob/sha256 hash :blob/bytes data}))))
         {:id id :name name :media_type media-type})))})
