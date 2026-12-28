(ns com.zihao.agent-runner-wire.result-test
  "The image size bound is the one contract check that runs on every host. These
   tests pin the arithmetic sizing so no host ever has to decode a payload just
   to measure it."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-runner-wire.result :as result])
  (:import [java.util Base64]))

(def ^:private png-1x1
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+y4xQAAAAASUVORK5CYII=")

(defn- encode-base64 [n]
  (.encodeToString (Base64/getEncoder)
                   (byte-array (map (fn [i] (unchecked-byte (mod (* 37 i) 256))) (range n)))))

(defn- image-result [image]
  {:kind "succeeded" :output "image" :image image})

(defn- png [data-base64]
  {:name "shot.png" :media_type "image/png" :data_base64 data-base64})

(deftest base64-byte-length-matches-the-jvm-decoder
  (doseq [n (range 1 10)]
    (let [encoded (encode-base64 n)]
      (is (= (alength (.decode (Base64/getDecoder) ^String encoded))
             (result/base64-byte-length encoded))
          (str "decoded length of " n " bytes of base64"))))
  (is (nil? (result/base64-byte-length nil)))
  (is (nil? (result/base64-byte-length "")))
  (is (= 1 (result/base64-byte-length "AA==")))
  (is (= 2 (result/base64-byte-length "AAA=")))
  (is (= 3 (result/base64-byte-length "AAAA")))
  (is (= 4 (result/base64-byte-length "AAAAAA==")))
  (is (= 5 (result/base64-byte-length "AAAAAAA="))))

(deftest malformed-base64-sizes-to-nil
  (testing "the JVM decoder rejects these; sizing must not accept them either"
    (doseq [text ["A" "AAAAA" "A===" "AA===" "AAA===" "AB=C" "????" "AA A" "AA\nAA"]]
      (is (nil? (result/base64-byte-length text)) (pr-str text)))))

(deftest validate-accepts-supported-images
  (doseq [media-type ["image/png" "image/jpeg" "image/gif" "image/webp"]]
    (let [image {:name "shot.png" :media_type media-type :data_base64 png-1x1}
          value (image-result image)]
      (is (= value (result/validate! value))))))

(deftest validate-rejects-invalid-images
  (testing "only the host may introduce a stored asset reference"
    (is (thrown? Exception (result/validate! {:kind "succeeded" :output "ok" :media [{:id "private"}]}))))
  (doseq [image [nil
                 "invalid"
                 {:name "" :media_type "image/png" :data_base64 png-1x1}
                 {:name "shot.png" :media_type "video/mp4" :data_base64 png-1x1}
                 {:name "shot.png" :media_type "image/png" :data_base64 ""}
                 {:name "shot.png" :media_type "image/png" :data_base64 "???"}
                 {:name "shot.png" :media_type "image/png" :data_base64 "AQI"}]]
    (is (thrown? Exception (result/validate! (image-result image))) (pr-str image))))

(deftest validate-bounds-the-decoded-size-not-the-character-count
  (let [max-length (* 4 (quot (+ result/max-image-bytes 2) 3))
        at-limit (str (.repeat "A" (- max-length 2)) "==")
        over-limit (str (.repeat "A" (dec max-length)) "=")]
    (is (= result/max-image-bytes (result/base64-byte-length at-limit)))
    (is (= (inc result/max-image-bytes) (result/base64-byte-length over-limit)))
    (is (= (image-result (png at-limit))
           (result/validate! (image-result (png at-limit)))))
    (is (thrown? Exception (result/validate! (image-result (png over-limit)))))))
