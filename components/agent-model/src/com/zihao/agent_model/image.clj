(ns com.zihao.agent-model.image
  "Model-facing images: whether one stored asset reaches a model as it is, and
   which media parts it becomes when it does not.

   Storage, HTTP and the browser keep exactly one image per upload — one row,
   one asset id, one picture on screen. Only this conversion is model-specific,
   so a provider's limits are added here and never in the media table or the
   composer.

   DeepSeek documents the numbers we need (`api-docs.deepseek.com/guides/vision`,
   *Limits*): at most 8192 px per side (4096 px once a request carries 15 or more
   images), 32 MiB per image and 48 MiB per request body. It also rescales every
   image to about 1300x1300 equivalent pixels before inference, which is why a
   long screenshot loses legibility long before it stops being accepted: sending
   one 2252x9518 page spends the whole per-image budget on a picture nobody can
   read. The fix is therefore to cut an over-tall image into vertical tiles that
   each spend their own budget, not to shrink the page.

   A model with no entry in `limits` is passed through untouched, so anything
   this namespace does not understand behaves exactly as before: the provider
   stays the authority on what it rejects."
  (:require [com.zihao.agent-model.windows-image :as windows])
  (:import [java.awt Color RenderingHints]
           [java.awt.image BufferedImage]
           [java.io ByteArrayInputStream ByteArrayOutputStream]
           [java.util Base64]
           [javax.imageio ImageIO]))

(def ^:private png-format "png")
(def ^:private jpeg-format "jpeg")
(def ^:private jpeg "image/jpeg")
(def ^:private convertible-media-types
  "Formats this namespace may cut or resize and re-encode without losing
   anything: a PNG stays a PNG and a JPEG stays a JPEG. Anything else — an
   animated GIF, a WebP the JDK cannot decode — is passed through, because
   re-encoding it would silently drop what the model was meant to see."
  #{"image/png" "image/jpeg"})

(def limits
  "Remote model name -> the provider's documented image constraints.

   `:max-side` is the hard per-side limit; a model that declares it never sees a
   part taller or wider than this. `:tile-side`, `:tile-ratio`, `:tile-overlap`
   and `:max-tiles` shape the tiles an over-tall image is cut into: only images
   at least `:tile-ratio` times taller than wide are tiled, each tile is at most
   `:tile-side` tall, consecutive tiles share `:tile-overlap` (a fraction of the
   tile height) so a line of text is never cut in half, and past `:max-tiles` the
   tiles grow to `:max-side` before the image is downscaled instead of spending
   unbounded image budget.

   Adding another provider is one entry here plus a round-trip test."
  {"deepseek-v4.1-flash" {:max-side 8192 :tile-side 2048 :tile-ratio 3
                          :tile-overlap 0.02 :max-tiles 8
                          ;; Request-level budget, documented in the same table:
                          ;; at most 600 images per request, and the per-side
                          ;; ceiling drops to 4096 once a request carries 15.
                          :max-parts 600
                          :crowded-from 15
                          :crowded-max-side 4096}})

(defn limits-for
  "The image constraints of one frozen model config, or nil to pass images
   through untouched. A config may carry `:image-limits` to override the table
   for a single session without touching every other session on that model."
  [config]
  (or (:image-limits config) (get limits (:remote-model config))))

;;; Decisions, with no IO at all.

(defn tile-rows
  "The vertical windows covering every pixel of `height`, each at most
   `tile-height` tall. Windows are evenly spaced and the last one is anchored to
   the bottom edge, so tiling never trims or pads the image: the union of the
   windows is exactly [0,height). Consecutive windows overlap by at least
   `overlap` of the tile height, so a line of text that falls on a boundary is
   readable in one of the two neighbours."
  [height tile-height overlap]
  (let [tile-height (long (min tile-height height))
        step (max 1 (- tile-height (long (Math/round (* tile-height (double overlap))))))
        windows (if (<= height tile-height)
                  1
                  (inc (long (Math/ceil (/ (- height tile-height) (double step))))))
        span (- height tile-height)]
    (mapv (fn [k]
            {:y (if (= 1 windows) 0 (long (Math/round (* k (/ (double span) (dec windows))))))
             :height tile-height})
          (range windows))))

(defn plan
  "How one image of `width` x `height` reaches the model, from the image's own
   dimensions only: `{:action :pass}`, `{:action :tile :rows [...]}`, or
   `{:action :scale :max-side n}`.

   Tiling is the only option that keeps resolution, so it is tried first for an
   over-tall image, and only while the width already fits. Everything else that
   does not fit is downscaled: that loses detail but always succeeds."
  [{:keys [max-side tile-side tile-ratio tile-overlap max-tiles]} width height]
  (cond
    (and (<= width max-side) (<= height max-side))
    {:action :pass}

    (and tile-ratio tile-side max-tiles (<= width max-side) (>= height (* tile-ratio (max 1 width))))
    (let [fits (fn [tile-height]
                 ;; A header can declare billions of rows. Reject impossible
                 ;; tile counts before constructing the vector of windows.
                 (when (<= height (* tile-height max-tiles))
                   (let [rows (tile-rows height tile-height tile-overlap)]
                     (when (<= (count rows) max-tiles) rows))))]
      (if-let [rows (or (fits tile-side) (fits max-side))]
        {:action :tile :rows rows}
        {:action :scale :max-side max-side}))

    :else
    {:action :scale :max-side max-side}))

;;; Turning bytes into parts.

(defn- ascii ^String [^bytes b offset length]
  (String. b (int offset) (int length) "US-ASCII"))

(defn- u8 [^bytes b i] (bit-and (aget b (int i)) 0xff))

(defn- u16 [^bytes b i little?]
  (if little?
    (+ (u8 b i) (bit-shift-left (u8 b (inc (int i))) 8))
    (+ (bit-shift-left (u8 b i) 8) (u8 b (inc (int i))))))

(defn- u32 [^bytes b i little?]
  (long (if little?
          (+ (u16 b i true) (bit-shift-left (u16 b (+ (int i) 2) true) 16))
          (+ (bit-shift-left (u16 b i false) 16) (u16 b (+ (int i) 2) false)))))

(defn- ifd-orientation
  "The Orientation tag (0x0112) of one TIFF/Exif block, or 1 when it is absent."
  [^bytes bytes tiff n]
  (let [little? (= "II" (ascii bytes tiff 2))
        ifd (+ tiff (u32 bytes (+ tiff 4) little?))
        tags (u16 bytes ifd little?)]
    (or (loop [k 0]
          (when (and (< k tags) (<= (+ ifd 14) n))
            (let [entry (+ ifd 2 (* k 12))]
              (if (= 0x0112 (u16 bytes entry little?))
                (u16 bytes (+ entry 8) little?)
                (recur (inc k))))))
        1)))

(defn exif-orientation
  "The EXIF orientation stored in a JPEG, or 1 when it has none or cannot be read.

   We only use this to stay away: a rotated JPEG's stored pixels are not the
   pixels a viewer shows, so cutting it by stored height would cut the wrong
   axis. Such an image is passed through unchanged and the provider keeps
   deciding, exactly as it did before this namespace existed."
  [^bytes bytes]
  (try
    (let [n (alength bytes)]
      (loop [i 2]
        (if (> (+ i 4) n)
          1
          (let [marker (u16 bytes i false)
                standalone? (or (= 0xFFDA marker) (and (<= 0xFFD0 marker) (<= marker 0xFFD9)))
                length (when-not standalone? (u16 bytes (+ i 2) false))]
            (cond
              ;; Start of scan: the metadata segments are behind us.
              (= 0xFFDA marker) 1
              ;; Standalone markers carry no length field.
              standalone? (recur (+ i 2))
              (= 0xFFE1 marker)
              (let [start (+ i 4)]
                (if (and (= "Exif" (ascii bytes start 4)) (<= (+ start 14) n))
                  (ifd-orientation bytes (+ start 6) n)
                  (if (<= length 2) 1 (recur (+ i 2 length)))))
              :else (if (<= length 2) 1 (recur (+ i 2 length))))))))
    (catch Exception _ 1)))

(defn dimensions
  "Read PNG IHDR or JPEG SOF without allocating pixels. Unknown headers stay opaque."
  [^bytes b]
  (let [n (alength b)]
    (cond
      (and (>= n 33) (= 0x89504e47 (u32 b 0 false)) (= 0x0d0a1a0a (u32 b 4 false))
           (= 13 (u32 b 8 false)) (= "IHDR" (ascii b 12 4)))
      [(u32 b 16 false) (u32 b 20 false)]

      (and (>= n 4) (= 0xffd8 (u16 b 0 false)))
      (loop [i 2]
        (when (and (<= (+ i 4) n) (= 255 (u8 b i)))
          (let [marker (u8 b (inc i)) size (u16 b (+ i 2) false)]
            (cond
              (= marker 255) (recur (inc i))
              (or (#{0xda 0xd9} marker) (< size 2) (> (+ i 2 size) n)) nil
              (#{0xc0 0xc1 0xc2 0xc3 0xc5 0xc6 0xc7 0xc9 0xca 0xcb 0xcd 0xce 0xcf} marker)
              (when (>= size 8) [(u16 b (+ i 7) false) (u16 b (+ i 5) false)])
              :else (recur (+ i 2 size)))))))))

(defn- flat
  "A white-backed RGB copy: the model-facing flatten for a format that cannot
   carry alpha (JPEG) and for downscaling, which always needs a fresh raster."
  ^BufferedImage [^BufferedImage image ^long width ^long height]
  (let [out (BufferedImage. width height BufferedImage/TYPE_INT_RGB)
        g (.createGraphics out)]
    (try
      (.setRenderingHint g RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_BICUBIC)
      (.setColor g Color/WHITE)
      (.fillRect g 0 0 width height)
      (.drawImage g image 0 0 width height nil)
      (finally (.dispose g)))
    out))

(defn- rendered ^BufferedImage [^BufferedImage image media-type]
  (if (= jpeg media-type)
    (flat image (.getWidth image) (.getHeight image))
    image))

(defn- encode ^bytes [^BufferedImage image media-type]
  (let [^String format (if (= jpeg media-type) jpeg-format png-format)
        out (ByteArrayOutputStream.)]
    (when-not (ImageIO/write image format out)
      (throw (java.io.IOException. "Missing image writer")))
    (.toByteArray out)))

(defn- base64 ^String [^bytes bytes] (.encodeToString (Base64/getEncoder) bytes))

(defn- part [^bytes bytes media-type]
  {:media_type media-type :data_base64 (base64 bytes)})

(defn- unchanged
  "The image as stored: one part, so the provider sees exactly the upload."
  [media-type ^bytes bytes]
  [{:media_type media-type :data_base64 (base64 bytes)}])

(defn- jvm-transform [^bytes bytes media-type rows]
  (let [image (ImageIO/read (ByteArrayInputStream. bytes))]
    (mapv (fn [{:keys [y height width]}]
            (encode (if y
                      (rendered (.getSubimage image 0 (int y) (int width) (int height)) media-type)
                      (flat image width height)) media-type)) rows)))

(defn- transform [bytes media-type width height {:keys [rows max-side]}]
  (let [targets (if rows
                  (mapv #(assoc % :width width) rows)
                  (let [scale (/ (double max-side) (max width height))
                        fit #(max 1 (Math/round (double (* % scale))))]
                    [{:width (fit width) :height (fit height)}]))
        failure (fn [cause] (ex-info "Image processing failed before the model request."
                                     {:code :image_processing_failed :stage :image-preparation
                                      :session/isolated true :business-request-issued? false
                                      :error/trusted {:exception (.getName (class cause))}} cause))]
    ;; This boundary contains only the codec, never storage, delivery or commits.
    (try
      (when (> (*' width height) 100000000)
        (throw (java.io.IOException. "Image exceeds pixel budget")))
      (let [codec (if (.startsWith (System/getProperty "os.name") "Windows")
                    windows/transform jvm-transform)
            outputs (codec bytes media-type targets)]
        (when-not (= (mapv (juxt :width :height) targets) (mapv dimensions outputs))
          (throw (java.io.IOException. "Unexpected image dimensions")))
        (mapv #(part % media-type) outputs))
      (catch LinkageError e (throw (failure e)))
      (catch InterruptedException e (throw e))
      (catch Exception e (throw (failure e))))))

(defn parts
  "The media parts one stored image becomes for a model with `limits`.

   `asset` is one media read: `{:media_type mime :bytes byte-array}`. Returns a
   non-empty vector of `{:media_type :data_base64}` for the journal — the stored
   image unchanged when it fits, or its tiles when the model would otherwise
   reject it or read it unreadably — and nil when there is no asset to read, so
   the caller can report an unavailable image instead of sending nothing."
  [limits {:keys [bytes] :as asset}]
  (when (some? bytes)
    (let [media-type (:media_type asset)
          [w h] (when (and limits (contains? convertible-media-types media-type)) (dimensions bytes))
          action (when (and w (pos? w) (pos? h)) (plan limits w h))]
      (if (or (nil? action) (= :pass (:action action))
              (and (= jpeg media-type) (not= 1 (exif-orientation bytes))))
        (unchanged media-type bytes)
        (transform bytes media-type w h action)))))

;;; What one request's images cost, decided the same way every time.

(defn summarize
  "Deterministic accounting of one request's images under `limits`.

   `rows` describes every image in request order, each
   `{:asset-id :name :media-type :width :height :bytes}` with nil `:width` and
   `:height` when the bytes could not be decoded. Returns the report a reader can
   be shown and the model boundary decides on:

   - `:images` — one row per stored image: its dimensions, source size, the
     action taken (`:pass`, `:tile`, `:scale`) and how many image slots
     (`:parts`) it spends.
   - `:totals` — `:images` and `:parts` for the whole request.
   - `:limits` — the documented ceilings that apply, so a reader can be told
     what it exceeded.
   - `:effective` — the per-side ceiling that applies at this image count, and
     `:because` (`:base` or `:crowded`).
   - `:conflicts` — images that fit at the base ceiling but would have to be
     scaled down because the request is crowded; empty when nothing is lost.
   - `:over?` — whether the request exceeds the provider's image budget at all.

   Pure: dimensions in, decision out, so the same request always reports the same
   numbers."
  [limits rows]
  (when limits
    (let [rows (mapv (fn [{:keys [width height] :as row}]
                       (let [action (when (and width height) (plan limits width height))]
                         (assoc row
                                :action (or (:action action) :pass)
                                :parts (if (= :tile (:action action)) (count (:rows action)) 1))))
                     rows)
          parts (reduce + 0 (map :parts rows))
          crowded? (and (:crowded-from limits) (:crowded-max-side limits)
                        (>= parts (:crowded-from limits)))
          side (if crowded? (:crowded-max-side limits) (:max-side limits))
          conflicts (vec (keep (fn [{:keys [action width height] :as row}]
                                 (when (and (contains? #{:pass :tile} action) width height
                                            (= :scale (:action (plan (assoc limits :max-side side)
                                                                     width height))))
                                   (assoc row :allowed-side side)))
                               rows))
          too-many? (and (:max-parts limits) (> parts (:max-parts limits)))]
      {:limits (select-keys limits [:max-side :crowded-from :crowded-max-side :max-parts])
       :images rows
       :totals {:images (count rows) :parts parts}
       :effective {:max-side side :because (if crowded? :crowded :base)}
       :conflicts conflicts
       :over? (boolean (or too-many? (seq conflicts)))})))

;;; One session's images: the parts the model reads, and the report they cost.

(def ^:private cache-budget
  "Resident budget for already-rendered parts. A journal is rebuilt on every
   round, so re-cutting a 21 MP screenshot each round would cost seconds per
   Turn; the parts must also be byte-identical across rounds to keep provider
   prompt caching effective."
  (* 64 1024 1024))

(defn- part-size [parts] (reduce + 0 (map (comp count :data_base64) parts)))

(defn pipeline
  "One session's model-facing images, created once per session runtime.

   Returns
   - `:report` — function of `asset-ids` returning `summarize`'s report, or nil
     for a model that declares no image limits.
   - `:reader` — function of a report returning the `journal->java` reader
     (`asset-id` -> parts) that renders at the report's effective ceiling, so a
     crowded request is not sent at a ceiling it no longer has.

   Header analysis is cached per asset and rendering per `[asset-id max-side]`,
   because assets are immutable. Raw bytes are never
   retained: the cache keeps dimensions and rendered parts only. Eviction bounds
   memory, never correctness."
  [read-image limits]
  (let [cache (atom {:order [] :entries {} :held 0})
        remember (fn [asset-id k v]
                   (swap! cache assoc-in [:entries asset-id k] v)
                   v)
        cached (fn [asset-id k] (get-in @cache [:entries asset-id k]))
        ;; Raw bytes are read on demand and dropped: the cache keeps dimensions
        ;; and rendered parts only, so a session cannot hold megabytes per image.
        asset-of read-image
        analysis (fn [asset-id]
                   (or (cached asset-id :analysis)
                       (when-some [{:keys [bytes] :as asset} (asset-of asset-id)]
                         (let [[width height] (when (and limits (contains? convertible-media-types
                                                                           (:media_type asset)))
                                                (dimensions bytes))]
                           (remember asset-id :analysis
                                     {:asset-id asset-id
                                      :name (:name asset)
                                      :media-type (:media_type asset)
                                      :width width :height height
                                      :bytes (alength ^bytes bytes)})))))
        rendered (fn [asset-id max-side]
                   (or (cached asset-id [:parts max-side])
                       (let [parts (parts (cond-> limits max-side (assoc :max-side max-side))
                                          (asset-of asset-id))
                             entry-size (part-size parts)]
                         ;; One oversized image is still served; it just is not
                         ;; kept, and a missing asset is never cached at all.
                         (when (and (seq parts) (<= entry-size cache-budget))
                           (remember asset-id [:size max-side] entry-size)
                           (swap! cache
                                  (fn [{:keys [entries held] :as state}]
                                    (loop [order (conj (:order state) [asset-id max-side])
                                           entries (assoc-in entries [asset-id [:parts max-side]] parts)
                                           held (+ held entry-size)]
                                      (if (or (<= held cache-budget) (<= (count order) 1))
                                        (assoc state :order order :entries entries :held held)
                                        (let [[evicted-id evicted-side] (first order)
                                              size (get-in entries [evicted-id [:size evicted-side]] 0)]
                                          (recur (subvec order 1)
                                                 (update-in entries [evicted-id] dissoc [:parts evicted-side])
                                                 (- held size))))))))
                         parts)))]
    {:limits limits
     :report (fn [asset-ids]
               (when limits
                 (summarize limits (into [] (keep analysis) asset-ids))))
     :reader (fn [report]
               (fn [asset-id]
                 (rendered asset-id (or (some-> report :effective :max-side)
                                        (:max-side limits)))))}))
