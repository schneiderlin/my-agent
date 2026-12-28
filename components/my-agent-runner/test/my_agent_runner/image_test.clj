(ns my-agent-runner.image-test
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.image :as image]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.protocol :as protocol]
            [my-agent-runner.tools :as tools]))

(deftest bounded-transform
  (is (= [0 0 5 1 3 1] (image/geometry 5 1 {:scale 0.5})))
  (is (= [3 0 2 1 2 1] (image/geometry 5 1 {:crop [3 0 2 1]})))
  (doseq [opts [{:scale 0} {:scale 5} {:scale "2"} {:crop [1 2 3]} {:crop [-1 0 1 1]}
                {:crop [1 1 0 1]} {:crop [0 0 1.5 1]} {:crop [3 0 3 1]} {:crop [0 1 1 1]}]]
    (is (thrown? Exception (image/geometry 5 1 opts))))
  (is (thrown? Exception (image/geometry 6000 6000 {:scale 0.1})))
  (is (thrown? Exception (image/geometry 3000 3000 {:scale 2})))
  (is (thrown? Exception (image/geometry 3000 10 {:scale 4}))))

;; 3x2, right column red over blue; all other pixels transparent.
(def fixture "iVBORw0KGgoAAAANSUhEUgAAAAMAAAACCAYAAACddGYaAAAAAXNSR0IArs4c6QAAAARnQU1BAACxjwv8YQUAAAAJcEhZcwAADsMAAA7DAcdvqGQAAAASSURBVBhXY2CAgv9gBAf//wMAIfgD/f36igQAAAAASUVORK5CYII=")

(defn- write-image! [root path data]
  (with-open [out (io/output-stream (str (fs/path root path)))]
    (.write out (.decode (java.util.Base64/getDecoder) data))))

(deftest view-media-pixels
  (let [root (str (fs/create-temp-dir {:prefix "image-test-"}))
        view (fn [opts]
               (:image (tools/execute!
                        (protocol/request {:session-id "s" :workdir root
                                           :call {:id "1" :name "view_media"
                                                  :args (assoc opts "path" "test 'input.png")}}))))]
    (try
      (write-image! root "test 'input.png" fixture)
      (when (or platform/windows? (fs/exists? "/usr/bin/sips"))
        (let [result (view {"crop" [2 0 1 1] "scale" 2})]
          (is (= "image/png" (:media_type result)))
          (write-image! root "check.png" (:data_base64 result))
          (let [cmd (if platform/windows?
                      ["powershell.exe" "-NoProfile" "-Command"
                       "Add-Type -AssemblyName System.Drawing; $b=[Drawing.Bitmap]::new('check.png'); $b.Width; $b.Height; $b.GetPixel(1,1).R"]
                      ["/usr/bin/osascript" "-l" "JavaScript" "-e"
                       "ObjC.import('AppKit'); var b=$.NSBitmapImageRep.imageRepWithData($.NSData.dataWithContentsOfFile('check.png')); [b.pixelsWide,b.pixelsHigh,Math.round(b.colorAtXY(1,1).redComponent*255)].join(' ')"])
                check @(process/process cmd {:dir root :out :string :err :string})]
            (is (= ["2" "2" "255"] (re-seq #"\d+" (:out check))) (:err check)))))
      (is (= fixture (:data_base64 (view {}))))
      (finally (fs/delete-tree root)))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.image-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
