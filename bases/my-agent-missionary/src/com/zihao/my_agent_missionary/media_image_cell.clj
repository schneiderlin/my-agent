(ns com.zihao.my-agent-missionary.media-image-cell
  "One uploaded image, accepted or refused, as a Cell.

   The cell validates an upload's name, media type, base64 and size and decodes
   it. Its whole contract is one request in and one byte array out:

   - nothing here touches the database or the request; the resource list is
     empty, so a hand-written map is a complete test;
   - a refusal carries the HTTP status the upload route answers with, and
     `media` is the one place that turns it into an `ex-info`;
   - the decoded bytes travel in the data map (`:bytes`). They are one array,
     not a copy per step."
  (:require [com.zihao.cell.interface :refer [hint]]
            [missionary.core :as m])
  (:import [java.util Base64]))

(def max-image-bytes
  "Raw bytes one upload may carry; `media/runner-images` budgets with it too."
  (* 10 1024 1024))

(def ^:private image-types #{"image/png" "image/jpeg" "image/gif" "image/webp"})

(def ^:private max-base64-chars
  "The encoded length a payload of `max-image-bytes` can reach, rejected before
   decoding so an oversized body never allocates."
  (* 4 (quot (+ 2 max-image-bytes) 3)))

(defn- fail! [status code]
  (throw (ex-info (name code) {:status status :code code})))

(defn- decode
  "The bytes of one upload, or a refusal for anything the Server will not store."
  [{:keys [name media_type data_base64]}]
  (when-not (and (string? name) (seq name)
                 (contains? image-types media_type)
                 (string? data_base64) (<= (count data_base64) max-base64-chars))
    (fail! 400 :invalid_image))
  (let [bytes (try (.decode (Base64/getDecoder) ^String data_base64)
                   (catch IllegalArgumentException _ (fail! 400 :invalid_image)))]
    (when-not (<= 1 (alength ^bytes bytes) max-image-bytes) (fail! 413 :image_too_large))
    bytes))

(def ^:private refusal-schema
  [:map
   [:code :keyword]
   [:status :int]
   [:message :string]])

(def cell
  {:id :media/image-bytes
   :execution :missionary/task
   :doc "上传图片：检查名称、类型和编码，解码后交付字节或 HTTP 拒绝原因，不写存储。"
   :requires []
   :impl (fn [_ {:keys [name media_type data_base64]}]
           (m/sp
             (try
               (hint "缺名称、类型不支持、编码过长或 Base64 无效返回 400。解码后为空或超过 10 MiB 返回 413。"
                 {:bytes (decode {:name name :media_type media_type :data_base64 data_base64})})
               (catch clojure.lang.ExceptionInfo error
                 (let [{:keys [code status]} (ex-data error)]
                   (if code
                     {:refusal {:code code :status status :message (ex-message error)}}
                     (throw error)))))))
   :schema {:input [:map
                    [:name [:maybe :string]]
                    [:media_type [:maybe :string]]
                    [:data_base64 [:maybe :string]]]
            :output [:or
                     [:map [:bytes [:fn bytes?]]]
                     [:map [:refusal refusal-schema]]]}})
