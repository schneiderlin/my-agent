(ns com.zihao.agent-model.image-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [com.zihao.agent-model.image :as image])
  (:import [java.awt.image BufferedImage]
           [java.io ByteArrayInputStream ByteArrayOutputStream]
           [java.util Base64]
           [javax.imageio ImageIO]))

(def limits (get image/limits "deepseek-v4.1-flash"))

(defn- picture
  "A PNG whose every row carries its own colour, so a tile's pixels say which
   rows of the original it came from."
  ^bytes [width height]
  (let [picture (BufferedImage. width height BufferedImage/TYPE_INT_RGB)]
    (dotimes [y height]
      (dotimes [x width]
        (.setRGB picture x y (bit-or (bit-shift-left (mod y 256) 16)
                                     (bit-shift-left (mod (quot y 256) 256) 8)
                                     7))))
    (let [out (ByteArrayOutputStream.)]
      (ImageIO/write picture "png" out)
      (.toByteArray out))))

(defn- decode ^BufferedImage [^bytes bytes]
  (ImageIO/read (ByteArrayInputStream. bytes)))

(defn- base64 ^String [^bytes bytes] (.encodeToString (Base64/getEncoder) bytes))

(defspec image-plans-cover-the-source-within-provider-limits 400
  (prop/for-all [side (gen/elements [4096 8192])
                 w (gen/choose 1 10000) h (gen/choose 1 80000)]
    (let [{:keys [action rows max-side]} (image/plan (assoc limits :max-side side) w h)]
      (case action
        :pass (<= (max w h) side)
        :scale (and (> (max w h) side) (= side max-side))
        :tile (and (<= w side) (> h side) (<= 2 (count rows) 8)
                   (zero? (:y (first rows))) (= h (+ (:y (peek rows)) (:height (peek rows))))
                   (every? #(<= 1 (:height %) side) rows)
                   (every? (fn [[a b]] (< (:y a) (:y b) (+ (:y a) (:height a))))
                           (partition 2 1 rows)))))))

(deftest jpeg-header-and-scaling
  (let [out (ByteArrayOutputStream.)
        _ (ImageIO/write (BufferedImage. 129 33 BufferedImage/TYPE_INT_RGB) "jpeg" out)
        bytes (.toByteArray out)
        [part] (image/parts (assoc limits :max-side 64) {:media_type "image/jpeg" :bytes bytes})
        scaled (decode (.decode (Base64/getDecoder) ^String (:data_base64 part)))]
    (is (= [129 33] (image/dimensions bytes)))
    (is (= "image/jpeg" (:media_type part)))
    (is (= [64 16] [(.getWidth scaled) (.getHeight scaled)]))))

(deftest only-declared-models-get-model-specific-images
  (is (= limits (image/limits-for {:remote-model "deepseek-v4.1-flash"})))
  (testing "an undeclared model passes through, unless the session overrides it"
    (is (nil? (image/limits-for {:remote-model "k3.1-pro"})))
    (is (nil? (image/limits-for {})))
    (is (= {:max-side 4096} (image/limits-for {:remote-model "k3.1-pro"
                                               :image-limits {:max-side 4096}})))))

(deftest plan-keeps-what-fits-and-tiles-what-is-tall
  (is (= {:action :pass} (image/plan limits 2252 2048)))
  (is (= {:action :pass} (image/plan limits 8192 8192)))
  (testing "a long screenshot is tiled instead of shrunk"
    (let [{:keys [action rows]} (image/plan limits 2252 9518)]
      (is (= :tile action))
      (is (= 5 (count rows)))
      (is (every? #(<= (:height %) 2048) rows))
      (testing "every pixel is covered, in order, with at least the decided overlap"
        (is (= 0 (:y (first rows))))
        (is (= 9518 (+ (:y (last rows)) (:height (last rows)))))
        (is (apply < (map :y rows)))
        (doseq [[a b] (partition 2 1 rows)]
          (is (>= (- (+ (:y a) (:height a)) (:y b))
                  (long (Math/round (* 2048 (:tile-overlap limits))))))))))
  (testing "a wide image cannot be fixed by cutting it in rows"
    (is (= {:action :scale :max-side 8192} (image/plan limits 12000 3000))))
  (testing "past the tile budget the tiles grow, then the image is downscaled"
    (let [{:keys [action rows]} (image/plan (assoc limits :max-tiles 3) 1000 20000)]
      (is (= :tile action))
      (is (= 3 (count rows)))
      (is (= 8192 (:height (first rows)))))
    (is (= :scale (:action (image/plan (assoc limits :max-tiles 2) 1000 20000))))))

(deftest a-fitted-image-reaches-the-provider-unchanged
  (let [bytes (picture 40 40)]
    (is (= [{:media_type "image/png" :data_base64 (base64 bytes)}]
           (image/parts limits {:media_type "image/png" :bytes bytes})))
    (testing "an undeclared model is never re-encoded, even past a limit"
      (let [tall (picture 20 9000)]
        (is (= [{:media_type "image/png" :data_base64 (base64 tall)}]
               (image/parts nil {:media_type "image/png" :bytes tall})))))))

(deftest tiled-parts-are-readably-sized-and-keep-the-whole-picture
  (let [bytes (picture 100 9000)
        original (decode bytes)
        parts (image/parts limits {:media_type "image/png" :bytes bytes})
        tile (fn [part] (decode (.decode (Base64/getDecoder) ^String (:data_base64 part))))]
    (is (= 5 (count parts)))
    (is (every? #(= "image/png" (:media_type %)) parts))
    (doseq [part parts]
      (is (= 100 (.getWidth (tile part))))
      (is (<= (.getHeight (tile part)) 2048)))
    (testing "the first and last rows of the original survive, so nothing is trimmed"
      (is (= (.getRGB original 0 0) (.getRGB (tile (first parts)) 0 0)))
      (is (= (.getRGB original 0 (dec (.getHeight original)))
             (.getRGB (tile (last parts)) 0 (dec (.getHeight (tile (last parts))))))))))

(deftest a-missing-asset-is-not-a-part
  (testing "the reader reports absence so the adapter can fail the round"
    (let [pipeline (image/pipeline (fn [_] nil) limits)
          reader ((:reader pipeline) nil)
          report ((:report pipeline) ["gone"])]
      (is (nil? (image/parts limits nil)))
      (is (nil? (reader "gone")))
      (testing "and it spends no image slot, because there is nothing to send"
        (is (= [] (:images report)))
        (is (false? (:over? report)))))))

(defn- row [name width height]
  {:asset-id name :name (str name ".png") :media-type "image/png"
   :width width :height height :bytes 1000})

(deftest report-counts-what-each-image-spends
  (let [report (image/summarize limits [(row "a" 2252 9518) (row "b" 1242 1660)])]
    (is (= 2 (get-in report [:totals :images])))
    (is (= 6 (get-in report [:totals :parts])) "the long screenshot spends 5 slots")
    (is (= [5 1] (mapv :parts (:images report))))
    (is (= [:tile :pass] (mapv :action (:images report))))
    (is (= {:max-side 8192 :because :base} (:effective report)))
    (is (false? (:over? report)))
    (is (= {:max-side 8192 :crowded-from 15 :crowded-max-side 4096 :max-parts 600}
           (:limits report)))))

(deftest a-crowded-request-says-which-image-loses-resolution
  (let [small (mapv #(row (str "s" %) 800 600) (range 14))
        wide (row "wide" 6000 3000)
        report (image/summarize limits (conj small wide))]
    (testing "15 images drop every side to 4096, so the 6000px one no longer fits"
      (is (= {:max-side 4096 :because :crowded} (:effective report)))
      (is (true? (:over? report)))
      (is (= ["wide"] (mapv :asset-id (:conflicts report))))
      (is (= 4096 (:allowed-side (first (:conflicts report))))))
    (testing "an image that is already scaled, or still fits, is not a conflict"
      (let [still-fits (image/summarize limits (conj small (row "small" 800 600)))]
        (is (= [] (:conflicts still-fits)))
        (is (false? (:over? still-fits)))))))

(deftest a-request-past-the-image-count-is-over-budget
  (let [rows (mapv #(row (str "i" %) 200 200) (range 601))]
    (is (true? (:over? (image/summarize limits rows))))
    (is (= [] (:conflicts (image/summarize limits rows))) "count is the problem, not sides")))

(deftest a-model-without-declared-limits-has-no-budget
  (is (nil? (image/summarize nil [(row "a" 9000 9000)]))))

(deftest unusable-and-unreadable-assets-stay-with-the-provider
  (testing "bytes this code cannot decode are passed through, not failed"
    (let [bytes (.getBytes "not an image" "UTF-8")]
      (is (= [{:media_type "image/png" :data_base64 (base64 bytes)}]
             (image/parts limits {:media_type "image/png" :bytes bytes})))))
  (testing "a format ImageIO cannot read is passed through"
    (let [bytes (.getBytes "RIFF0000WEBPVP8 " "UTF-8")]
      (is (= 1 (count (image/parts limits {:media_type "image/webp" :bytes bytes})))))))

(deftest exif-orientation-is-read-so-rotated-photos-are-not-cut-blindly
  (is (= 1 (image/exif-orientation (picture 8 8))))
  (let [tiff (byte-array [0x4d 0x4d 0x00 0x2a 0x00 0x00 0x00 0x08 ; big-endian TIFF, IFD0 at 8
                          0x00 0x01                             ; one tag
                          0x01 0x12 0x00 0x03 0x00 0x00 0x00 0x01 0x00 0x06 0x00 0x00
                          0x00 0x00 0x00 0x00])                 ; no next IFD
        payload (byte-array (concat (.getBytes "Exif" "US-ASCII") [0 0] (vec tiff)))
        length (+ 2 (alength payload))
        jpeg (byte-array (concat [0xff 0xd8 0xff 0xe1 (bit-and (bit-shift-right length 8) 0xff)
                                 (bit-and length 0xff)]
                                (vec payload) (vec (picture 8 8))))]
    (is (= 6 (image/exif-orientation jpeg)))
    (testing "a rotated photo is handed to the provider instead of cut by stored height"
      (is (= 1 (count (image/parts limits {:media_type "image/jpeg" :bytes jpeg})))))))
