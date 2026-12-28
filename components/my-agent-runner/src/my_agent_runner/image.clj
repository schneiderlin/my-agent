(ns my-agent-runner.image
  "Bounded local image transforms using the desktop OS codecs (Jolt has no AWT)."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [my-agent-runner.platform :as platform]))

(defn read-bytes [path]
  (with-open [input (io/input-stream (str path))]
    (let [limit (* 10 1024 1024)
          bytes (.readNBytes input (inc limit))]
      (when-not (<= 1 (alength bytes) limit)
        (throw (ex-info "Image must be nonempty and at most 10MB" {})))
      bytes)))

(defn geometry [width height {:keys [crop scale] :or {crop [0 0 width height] scale 1}}]
  (when-not (and (<= 1 width 32768) (<= 1 height 32768) (<= (* width height) 32000000))
    (throw (ex-info "Image exceeds 32 megapixels or 32768 pixels per side" {})))
  (when-not (and (vector? crop) (= 4 (count crop)) (every? integer? crop))
    (throw (ex-info "crop must be [x,y,width,height] in integer pixels" {})))
  (when-not (and (number? scale) (< 0 scale) (<= scale 4))
    (throw (ex-info "scale must be positive and at most 4" {})))
  (let [[x y w h] crop]
    (when-not (and (<= 0 x width) (<= 0 y height) (<= 1 w (- width x)) (<= 1 h (- height y)))
      (throw (ex-info (str "crop must fit inside the " width "x" height " image") {})))
    (let [scaled #(max 1 (long (+ 0.5 (* (double scale) %))))
          ow (scaled w) oh (scaled h)]
      (when (or (> ow 8192) (> oh 8192) (> (* ow oh) 16000000))
        (throw (ex-info "Output exceeds 8192 pixels per side or 16 megapixels; reduce crop or scale" {})))
      [x y w h ow oh])))

(defn- run-codec! [dir argv]
  (let [child (process/process argv {:dir (str dir) :in "" :out :string :err :string})]
    (try
      (let [result (deref (future @child) 10000 nil)]
        (when-not result (throw (ex-info "Image conversion timed out" {})))
        (when-not (zero? (:exit result))
          (throw (ex-info "Cannot transform image; check the file and installed image codecs" {})))
        (:out result))
      (finally (when (.isAlive (:proc child)) (process/destroy-tree child))))))

;; WIC reads metadata on demand. Only validated integers enter the script;
;; both codecs operate on the same byte-limited snapshot, never a user path.
(defn- windows! [dir opts]
  (let [ps [(str (fs/path (System/getenv "SystemRoot") "System32" "WindowsPowerShell" "v1.0" "powershell.exe"))
            "-NoProfile" "-NonInteractive" "-Command"]
        open "$ErrorActionPreference='Stop'; Add-Type -AssemblyName PresentationCore;
              $src=[IO.File]::OpenRead('source');
              $frame=[Windows.Media.Imaging.BitmapDecoder]::Create($src,'DelayCreation','OnDemand').Frames[0];"
        probe (run-codec! dir (conj ps (str open "$frame.PixelWidth; $frame.PixelHeight")))
        [width height] (mapv parse-long (str/split-lines probe))
        [x y w h ow oh] (geometry width height opts)]
    (run-codec! dir (conj ps (str open
                            "$rect=[Windows.Int32Rect]::new(" x "," y "," w "," h ");
                             $part=[Windows.Media.Imaging.CroppedBitmap]::new($frame,$rect);
                             $scale=[Windows.Media.ScaleTransform]::new(" ow "/" w "," oh "/" h ");
                             $out=[Windows.Media.Imaging.TransformedBitmap]::new($part,$scale);
                             $encoder=[Windows.Media.Imaging.PngBitmapEncoder]::new();
                             $encoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($out));
                             $file=[IO.File]::Create('result.png'); $encoder.Save($file); $file.Close()")))))

(defn- macos! [dir opts]
  (let [probe (run-codec! dir ["/usr/bin/sips" "-g" "format" "-g" "pixelWidth" "-g" "pixelHeight" "source"])]
    (when-not (re-find #"format: (png|jpeg|gif|webp)\b" probe)
      (throw (ex-info "Unsupported image format for crop or scale" {})))
    (let [width (parse-long (second (re-find #"pixelWidth: (\d+)" probe)))
          height (parse-long (second (re-find #"pixelHeight: (\d+)" probe)))
          [x y w h ow oh] (geometry width height opts)]
      (run-codec! dir ["/usr/bin/sips" "--cropOffset" (str y) (str x) "--cropToHeightWidth" (str h) (str w)
                       "-s" "format" "png" "source" "--out" "result.png"])
      (when (or (not= w ow) (not= h oh))
        (run-codec! dir ["/usr/bin/sips" "--resampleHeightWidth" (str oh) (str ow) "result.png"])))))

(defn transform [bytes opts]
  (let [dir (fs/create-temp-dir {:prefix "my-agent-image-"})]
    (try
      (with-open [out (io/output-stream (str (fs/path dir "source")))] (.write out bytes))
      (cond
        platform/windows? (windows! dir opts)
        (fs/exists? "/usr/bin/sips") (macos! dir opts)
        :else (throw (ex-info "Image crop and scale require Windows or macOS" {})))
      (read-bytes (fs/path dir "result.png"))
      (finally (fs/delete-tree dir)))))
