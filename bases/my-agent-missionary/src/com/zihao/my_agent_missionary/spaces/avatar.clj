(ns com.zihao.my-agent-missionary.spaces.avatar
  (:require [com.zihao.my-agent-missionary.spaces.store :as store])
  (:import [java.io ByteArrayInputStream ByteArrayOutputStream IOException]
           [java.util Base64]
           [javax.imageio ImageIO]
           [javax.imageio.stream MemoryCacheImageInputStream]))

(defn encode [png]
  ;; Only accept the square canvas export. Check dimensions before allocating pixels.
  (store/require! (and (string? png) (<= (count png) 1500000)) :invalid_avatar)
  (let [reader (.next (ImageIO/getImageReadersByFormatName "png"))
        image (try
                (with-open [in (MemoryCacheImageInputStream.
                                (ByteArrayInputStream. (.decode (Base64/getDecoder) ^String png)))]
                  (.setInput reader in true true)
                  (let [side (.getWidth reader 0)]
                    (store/require! (and (= side (.getHeight reader 0)) (<= 1 side 512)) :invalid_avatar))
                  (.read reader 0))
                (catch IOException _ (store/reject! :invalid_avatar))
                (catch IllegalArgumentException _ (store/reject! :invalid_avatar))
                (finally (.dispose reader)))
        out (ByteArrayOutputStream.)]
    (when-not (ImageIO/write image "webp" out)
      (throw (IllegalStateException. "WebP encoder unavailable")))
    (.toByteArray out)))

(defn save! [tx uid kind id image]
  (case kind
    "bot" (store/owned! tx uid id)
    "space" (store/admin! tx id uid)
    (store/reject! :invalid_request))
  (if image
    (store/one tx "INSERT OR REPLACE INTO space_avatars(kind,target,version,image) VALUES (?,?,?,?)"
               kind id (store/new-id) image)
    (store/one tx "DELETE FROM space_avatars WHERE kind=? AND target=?" kind id)))

(defn read-image [db uid version]
  (:image (store/one db "SELECT image FROM space_avatars a WHERE version=? AND
            ((kind='space' AND EXISTS (SELECT 1 FROM space_members WHERE space=a.target AND member=?))
             OR (kind='bot' AND (EXISTS (SELECT 1 FROM space_bots WHERE id=a.target AND owner=?)
               OR EXISTS (SELECT 1 FROM space_subscriptions s JOIN space_members m ON m.space=s.space
                          WHERE s.bot=a.target AND s.generation IS NOT NULL AND m.member=?))))"
                     version uid uid uid)))
