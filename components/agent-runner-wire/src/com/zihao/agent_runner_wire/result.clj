(ns com.zihao.agent-runner-wire.result
  "Machine results shared by native Runner and Server; no model/UI conversion."
  (:require [clojure.string :as str]))

(def image-media-types #{"image/png" "image/jpeg" "image/gif" "image/webp"})
(def max-image-bytes (* 10 1024 1024))

(def ^:private image-base64-length
  "Character length of `max-image-bytes` as standard base64. Only a cheap
   pre-check: the authoritative bound is the decoded byte count."
  (* 4 (quot (+ max-image-bytes 2) 3)))

(def ^:private base64-characters
  (into #{} (str "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                 "abcdefghijklmnopqrstuvwxyz"
                 "0123456789+/")))

(defn- base64-padding
  "Trailing `=` count of standard base64, capped at two: a longer run is
   malformed and surfaces through the body scan instead of a padding count."
  [text]
  (let [length (count text)
        tail (subs text (max 0 (- length 2)))]
    (cond
      (str/ends-with? tail "==") 2
      (str/ends-with? tail "=") 1
      :else 0)))

(defn base64-byte-length
  "Exact decoded byte count of standard base64 `text`, or nil when it is not
   well-formed standard base64.

   Derived arithmetically on purpose. Decoding a payload only to size it
   allocates the whole image on every host, and the Jolt decoder accumulates
   bignums, so a multi-megabyte image never returns; this stays O(n) time with
   no decoded copy."
  [text]
  (when (string? text)
    (let [length (count text)
          padding (base64-padding text)
          body-length (- length padding)]
      (when (and (pos? length)
                 (zero? (mod length 4))
                 (<= 0 body-length)
                 (every? base64-characters
                         (if (pos? padding) (subs text 0 body-length) text)))
        (- (* 3 (quot length 4)) padding)))))

(defn validate! [result]
  (when-not (and (map? result)
                 (not (contains? result :media))
                 (case (:kind result)
                   "succeeded" (string? (:output result))
                   ("failed" "cancelled") (string? (:message result))
                   false))
    (throw (ex-info "Invalid structured Runner result" {:code :invalid_tool_result})))
  (when (contains? result :image)
    (let [image (:image result)
          {:keys [name media_type data_base64]} (when (map? image) image)
          decoded-bytes (and (string? data_base64)
                             (<= (count data_base64) image-base64-length)
                             (base64-byte-length data_base64))]
      (when-not (and (map? image) (string? name) (seq name)
                     (contains? image-media-types media_type)
                     (some? decoded-bytes) (<= 1 decoded-bytes max-image-bytes))
        (throw (ex-info "Invalid Runner image" {:code :invalid_tool_image})))))
  result)

(defn failure [code message]
  {:kind "failed" :code (name code) :message message :retryable false})
