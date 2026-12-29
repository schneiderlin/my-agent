(ns com.zihao.my-agent-missionary.media
  "User-owned immutable images. Raw bytes are durable before an upload returns."
  (:require [clojure.string :as str]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.media-image-cell :as image-cell]
            [com.zihao.cell-missionary.interface :as cell]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.util Base64 UUID]
           [java.security MessageDigest]))

(def ^:private options {:builder-fn rs/as-unqualified-lower-maps})

(def max-image-bytes
  "Raw bytes one upload may carry, owned by the cell that enforces it."
  image-cell/max-image-bytes)

(defn- fail! [status code]
  (throw (ex-info (name code) {:status status :code code})))

(defn- image-bytes [{:keys [name media_type data_base64]}]
  (let [result (try
                 (m/? (cell/task image-cell/cell {} {:name name :media_type media_type
                                                      :data_base64 data_base64}))
                 (catch missionary.Cancelled e (throw e))
                 (catch Exception _ (fail! 500 :image_decode_failed)))]
    (cond
      (:refusal result)
      (fail! (get-in result [:refusal :status]) (get-in result [:refusal :code]))

      (some? (:bytes result)) (:bytes result)

      :else
      (fail! 500 :image_decode_failed))))

(defn- descriptor [row]
  {:id (:id row) :name (:name row) :media_type (:media_type row)})

(defn runner-images
  "Read owned image bytes for an external model request. Keep binary payloads
   out of the conversation store and fit the Runner's 32 MiB JSON frame."
  [read-image user-id images]
  (loop [remaining (seq images) bytes-left max-image-bytes result []]
    (if-let [{:keys [id]} (first remaining)]
      (let [{:keys [name media_type bytes]} (read-image user-id id)
            left (- bytes-left (alength ^bytes bytes))]
        (when (neg? left) (fail! 413 :image_too_large))
        (recur (next remaining) left
               (conj result {:name name :media_type media_type
                             :data_base64 (.encodeToString (Base64/getEncoder) ^bytes bytes)})))
      result)))

(defn- sha256 [^bytes data]
  (.formatHex (java.util.HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") data)))

(defn tool-image-id
  "Stable asset ID for a tool execution, independent of its image content."
  [user-id execution-key]
  (str "tool-" (sha256 (.getBytes (pr-str [user-id execution-key]) "UTF-8"))))

(defn- save! [tx user-id id name media-type ^bytes data]
  (let [hash (sha256 data)]
    (if-let [blob (jdbc/execute-one! tx
                    ["SELECT bytes FROM product_image_blobs WHERE user_id=? AND sha256=?"
                     user-id hash] options)]
      (when-not (java.util.Arrays/equals data ^bytes (:bytes blob))
        (fail! 409 :image_conflict))
      (jdbc/execute! tx ["INSERT INTO product_image_blobs(user_id,sha256,bytes) VALUES (?,?,?)"
                         user-id hash data]))
    (jdbc/execute! tx
      ["INSERT INTO product_images(id,user_id,name,media_type,sha256) VALUES (?,?,?,?,?)
        ON CONFLICT(id) DO NOTHING" id user-id name media-type hash])
    (let [saved (or (jdbc/execute-one! tx
                      ["SELECT * FROM product_images WHERE id=? AND user_id=?" id user-id] options)
                    (fail! 404 :image_not_found))]
      (when-not (= [name media-type hash] [(:name saved) (:media_type saved) (:sha256 saved)])
        (fail! 409 :image_conflict))
      (descriptor saved))))

(defn- ensure-images! [db]
  (sqlite/with-write-transaction [tx db]
    (let [legacy? (jdbc/execute-one! tx ["SELECT 1 FROM pragma_table_info('product_images') WHERE name='bytes'"])]
      (when legacy?
        (jdbc/execute! tx ["ALTER TABLE product_images RENAME TO product_images_legacy"]))
      (jdbc/execute! tx ["CREATE TABLE IF NOT EXISTS product_image_blobs (
                           user_id TEXT NOT NULL, sha256 TEXT NOT NULL, bytes BLOB NOT NULL,
                           PRIMARY KEY(user_id,sha256))"])
      (jdbc/execute! tx ["CREATE TABLE IF NOT EXISTS product_images (
                           id TEXT PRIMARY KEY NOT NULL, user_id TEXT NOT NULL, name TEXT NOT NULL,
                           media_type TEXT NOT NULL, sha256 TEXT NOT NULL,
                           FOREIGN KEY(user_id,sha256) REFERENCES product_image_blobs(user_id,sha256))"])
      (when legacy?
        ;; Stream the untouched old table one image at a time. A failure rolls
        ;; back the rename along with every new asset and blob.
        (run! (fn [row]
                (save! tx (:user_id row) (:id row) (:name row) (:media_type row) (:bytes row)))
              (jdbc/plan tx ["SELECT * FROM product_images_legacy"] options))
        (jdbc/execute! tx ["DROP TABLE product_images_legacy"])))))

(def ^:private image-query
  "SELECT i.id,i.user_id,i.name,i.media_type,b.bytes FROM product_images i
   JOIN product_image_blobs b USING (user_id,sha256) WHERE i.id=?")

(defn service
  "Owns only its image tables on the supplied datasource. tool-result! is a
   repeatable projection of a durably received Runner result, keyed by execution.
   It does not acknowledge delivery or accept Runner filesystem paths."
  [db]
  (when-not (:images db) (ensure-images! db))
  (letfn [(lookup! [query]
            (or (jdbc/execute-one! db query options)
                (fail! 404 :image_not_found)))
          ;; One owned asset with its stored bytes; the caller decides the
          ;; encoding.
          (authorized [user-id id]
            (dissoc (if-let [read! (get-in db [:images :read!])]
                      (read! user-id id)
                      (lookup! [(str image-query " AND i.user_id=?") id user-id])) :user_id))
          (put! [user-id id image bytes]
            (when-not (and (string? user-id) (seq user-id)) (fail! 400 :user_required))
            (if-let [store! (get-in db [:images :save!])]
              (store! user-id id (:name image) (:media_type image) bytes (sha256 bytes))
              (sqlite/with-write-transaction [tx db]
                (save! tx user-id id (:name image) (:media_type image) bytes))))]
    {:upload! (fn [user-id image] (put! user-id (str (UUID/randomUUID)) image (image-bytes image)))
     :describe! (fn [user-id id]
                  (if-let [read! (get-in db [:images :read!])]
                    (descriptor (read! user-id id))
                    (lookup! ["SELECT id,name,media_type FROM product_images WHERE id=? AND user_id=?" id user-id])))
     :read! (fn [user-id id] (authorized user-id id))
     :read-any!
     (fn [id]
       ;; Administrator read: the caller has already authorized the request.
       ;; The owner comes from the row so an audit or link can name them.
       (let [row (if-let [read! (get-in db [:images :read-any!])] (read! id) (lookup! [image-query id]))]
         (assoc (descriptor row) :user-id (:user_id row) :bytes (:bytes row))))
     ;; The model-facing read hands back the stored bytes rather than an
     ;; encoding: the model adapter owns how one image becomes provider media
     ;; (it may cut a long screenshot into tiles), and `authorized` proves the
     ;; reading session owns the asset.
     :model-image! (fn [user-id id] (authorized user-id id))
     :tool-result!
     (fn [user-id execution-key result]
       (if-let [image (:image result)]
         ;; Already inside the delivery task. Decode synchronously; never nest a
         ;; blocking Missionary run or classify a DB failure as a bad image.
         (let [bytes (try (image-cell/decode image)
                          (catch missionary.Cancelled e (throw e))
                          (catch Exception e
                            (throw (ex-info "Runner finished; image unavailable. Do not repeat the operation."
                                            {:code (or (:code (ex-data e)) :image_decode_failed)
                                             :runner/tool-result true} e))))
               media (put! user-id (tool-image-id user-id execution-key) image bytes)]
           (-> result (dissoc :image) (assoc :media [media])))
         result))}))

(defn project! [db service user-id key result]
  (let [projected ((:tool-result! service) user-id key result)]
    (when (:image result)
      (runner/compact-delivery! db key result projected))
    (runner/machine-value projected)))

(defn asset-view [service user-id {:keys [name args]}]
  (let [path (or (get args "path") (:path args))]
    (when (and (= name "view_media") (string? path) (str/starts-with? path "asset:"))
      (fn []
        (when (some args [:crop :scale "crop" "scale"])
          (throw (ex-info "Crop and scale require a local file path." {:code :invalid_request})))
        {:kind "succeeded" :output path
         :media [((:describe! service) user-id (subs path 6))]}))))
