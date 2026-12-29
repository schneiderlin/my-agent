(ns com.zihao.agent-model.windows-image
  "One isolated WIC process per source image, including all its tiles."
  (:require [clojure.data.json :as json])
  (:import [java.lang ProcessBuilder$Redirect]
           [java.nio.file Files OpenOption]
           [java.nio.file.attribute FileAttribute]
           [java.util.concurrent TimeUnit]))

(def ^:private script
  "$ErrorActionPreference='Stop'
   Add-Type -AssemblyName PresentationCore
   $job=Get-Content -Raw job.json | ConvertFrom-Json
   $src=[IO.File]::OpenRead('source')
   $frame=[Windows.Media.Imaging.BitmapDecoder]::Create($src,'DelayCreation','OnDemand').Frames[0]
   $i=0
   foreach ($r in $job.rows) {
     if ($null -ne $r.y) {
       $rect=[Windows.Int32Rect]::new(0,$r.y,$r.width,$r.height)
       $part=[Windows.Media.Imaging.CroppedBitmap]::new($frame,$rect)
     } else {
       $scale=[Windows.Media.ScaleTransform]::new($r.width/$frame.PixelWidth,$r.height/$frame.PixelHeight)
       $part=[Windows.Media.Imaging.TransformedBitmap]::new($frame,$scale)
     }
     $encoder=if ($job.jpeg) { [Windows.Media.Imaging.JpegBitmapEncoder]::new() }
              else { [Windows.Media.Imaging.PngBitmapEncoder]::new() }
     $encoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($part))
     $out=[IO.File]::Create([string]$i++)
     try { $encoder.Save($out) } finally { $out.Close() }
   }")

(defn transform [^bytes bytes media-type rows]
  (let [dir (Files/createTempDirectory "agent-codec-" (make-array FileAttribute 0))
        source (.resolve dir "source") job (.resolve dir "job.json")
        outputs (mapv #(.resolve dir (str %)) (range (count rows)))
        ps (str (System/getenv "SystemRoot") "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe")]
    (try
      (Files/write source bytes (make-array OpenOption 0))
      (spit (.toFile job) (json/write-str {:jpeg (= media-type "image/jpeg") :rows rows}))
      (let [p (-> (ProcessBuilder. ^java.util.List [ps "-NoProfile" "-NonInteractive" "-Command" script])
                  (.directory (.toFile dir)) (.redirectErrorStream true)
                  (.redirectOutput ProcessBuilder$Redirect/DISCARD) .start)]
        (try
          (when-not (and (.waitFor p 30 TimeUnit/SECONDS) (zero? (.exitValue p)))
            (throw (java.io.IOException. "Windows image conversion failed or timed out")))
          (finally (when (.isAlive p) (.waitFor (.destroyForcibly p))))))
      (when (> (reduce + (map #(Files/size %) outputs)) (* 32 1024 1024))
        (throw (java.io.IOException. "Encoded image exceeds output budget")))
      (mapv #(Files/readAllBytes %) outputs)
      (finally
        (doseq [path (concat outputs [source job dir])] (Files/deleteIfExists path))))))
