(ns my-agent-runner.update-download
  "Resumable download of the published Runner build into the data directory.

  The release manifest already names exactly one artifact for this platform and
  architecture, so a download never chooses anything: it continues whatever
  bytes are already on disk and verifies the whole file against the manifest's
  `size` and `sha256` before the UI may offer to install it.

  Layout, all under the installation-wide data directory rather than a Server
  profile (an update belongs to the application, not to an account):

    updates/<version>/payload.zip       verified artifact
    updates/<version>/payload.zip.part  bytes so far, kept so a retry resumes
    updates/<version>/meta.edn          version, size and digest of payload.zip

  Nothing here replaces the application. `payload.zip` is what a later install
  step consumes."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [jolt.http-client :as http]
            [my-agent-runner.logging :as log])
  (:import [java.security MessageDigest]))

(def chunk-size
  "Read size for one socket pull and one file write."
  (* 64 1024))

(def report-bytes
  "Progress is reported per this many bytes rather than per chunk, so a fast
   link does not schedule a UI update thousands of times."
  (* 1024 1024))

(defn updates-dir [data-dir]
  ;; A standalone Runner must never discover a Desktop ZIP through pending.
  (if-let [root (:desktop-data-dir data-dir)]
    (fs/path root "desktop-updates")
    (fs/path data-dir "updates")))

(defn version-dir [data-dir version] (fs/path (updates-dir data-dir) version))

(defn payload-path [data-dir version]
  (fs/path (version-dir data-dir version) "payload.zip"))

(defn part-path [data-dir version]
  (fs/path (version-dir data-dir version) "payload.zip.part"))

(defn meta-path [data-dir version]
  (fs/path (version-dir data-dir version) "meta.edn"))

(defn- read-meta [path]
  (when (fs/exists? path)
    (try (read-string (slurp (str path)))
         (catch Exception _ nil))))

(defn resume-offset
  "Bytes already on disk for this version, or 0 when the transfer starts over."
  [data-dir version]
  (let [part (part-path data-dir version)
        size (when (fs/exists? part) (fs/size part))]
    (if (and size (pos? size)) size 0)))

(defn range-headers
  [offset]
  (when (pos? offset)
    {"Range" (str "bytes=" offset "-")}))

(defn content-total
  "Total artifact size from a response: `content-range` wins over
   `content-length`, which is only the size of this response's body."
  [{:keys [headers]}]
  (let [headers (into {} (map (fn [[k v]] [(str/lower-case (str k)) v]) headers))
        range (get headers "content-range")
        length (get headers "content-length")]
    (or (when range
          (when-let [[_ total] (re-find #"/(\d+)$" (str range))]
            (parse-long total)))
        (when length (parse-long (str length))))))

(defn sha256-file
  [path]
  (let [digest (MessageDigest/getInstance "SHA-256")
        buffer (byte-array chunk-size)]
    (with-open [stream (io/input-stream (str path))]
      (loop []
        (let [read (.read stream buffer)]
          (when (pos? read)
            (.update digest buffer 0 read)
            (recur)))))
    (apply str (map #(format "%02x" (bit-and 0xff %)) (.digest digest)))))

(defn verify
  "Whether a finished payload is exactly the artifact the manifest named."
  [{:keys [path size sha256]}]
  (cond
    (not (and (fs/exists? path) (fs/regular-file? path))) {:ok? false :code :missing}
    (not= size (fs/size path)) {:ok? false :code :size}
    (not= sha256 (sha256-file path)) {:ok? false :code :checksum}
    :else {:ok? true}))

(defn eta-ms
  "Remaining time from the average rate so far, or nil before it is meaningful."
  [received total elapsed-ms]
  (when (and (pos? received) total (< received total) (pos? elapsed-ms))
    (let [rate (/ received elapsed-ms)]
      (when (pos? rate)
        (long (/ (- total received) rate))))))

(defn- report!
  [on-progress received total started-at]
  (when on-progress
    (on-progress {:received received
                  :total total
                  :eta-ms (eta-ms received total (- (System/currentTimeMillis) started-at))})))

(defn- write-body!
  "Pull the response body into `out`, reporting progress as it goes."
  [{:keys [body out total offset on-progress cancelled? size]}]
  (let [buffer (byte-array chunk-size)
        started-at (System/currentTimeMillis)]
    (loop [received offset
           reported offset]
      (cond
        (and cancelled? @cancelled?) {:status :cancelled :received received}
        :else
        (let [read (.read body buffer)]
          (cond
            (neg? read)
            (do (when (pos? received) (report! on-progress received total started-at))
                {:status :streamed :received received})
            (and size (> (+ received read) size)) {:status :error :code :size}
            :else
            (do
              (.write out buffer 0 read)
              (let [received (+ received read)]
                (when (or (zero? reported) (<= report-bytes (- received reported)))
                  (report! on-progress received total started-at))
                (recur received (if (or (zero? reported) (<= report-bytes (- received reported)))
                                  received reported))))))))))

(defn- stream!
  [{:keys [url offset] :as options}]
  (let [response (try
                   (http/get url
                             (cond-> {:as :stream
                                      :throw-exceptions false
                                      :follow-redirects false
                                      :conn-timeout 10000
                                      :socket-timeout 30000}
                               (range-headers offset) (assoc :headers (range-headers offset))))
                   (catch InterruptedException error (throw error))
                   (catch Exception _ ::unreachable))]
    (if (= ::unreachable response)
      {:status :error :code :network}
      (with-open [body (:body response)]
        (case (:status response)
          416 {:status :restart}
          (200 206)
          (let [append? (= 206 (:status response))]
            (with-open [out (io/output-stream (str (:part options)) :append append?)]
              (write-body! (assoc options :body body :out out
                                  :total (or (:size options) (content-total response))
                                  :offset (if append? offset 0)))))
          {:status :error :code :http :http-status (:status response)})))))

(defn- finish!
  [{:keys [data-dir version size sha256]} received]
  (let [part (part-path data-dir version)]
    (cond
      (and size (not= size received)) {:status :error :code :truncated :received received}
      :else (let [verification (verify {:path part :size size :sha256 sha256})]
              (if (:ok? verification)
                (let [payload (payload-path data-dir version)]
                  (fs/move part payload {:replace-existing true :atomic-move true})
                  (spit (str (meta-path data-dir version))
                        (pr-str {:version version :size size :sha256 sha256
                                 :downloaded-at (System/currentTimeMillis)}))
                  {:status :downloaded :version version :size size :received received})
                (do (fs/delete-if-exists part)
                    {:status :error :code (:code verification)}))))))

(defn download!
  "Fetch `url` into the updates directory, resuming an interrupted transfer and
   verifying the result. Returns one of:

     {:status :downloaded :version v :size n :received n}
     {:status :cancelled :received n}                 ; partial bytes kept
     {:status :error :code :network|:http|:truncated|:checksum|:size :received n}

   Never throws for I/O: a failed download is a state the UI renders."
  [{:keys [data-dir version] :as options}]
  (fs/create-dirs (version-dir data-dir version))
  (let [previous (resume-offset data-dir version)
        outcome (stream! (assoc options
                                :offset previous
                                :part (part-path data-dir version)))]
    (case (:status outcome)
      :cancelled (do (log/log! :update-download-cancelled)
                     {:status :cancelled :received (:received outcome)})
      :restart (do (log/log! :update-download-restart)
                   (fs/delete-if-exists (part-path data-dir version))
                   (let [retry (stream! (assoc options
                                               :offset 0
                                               :part (part-path data-dir version)))]
                     (if (= :streamed (:status retry))
                       (finish! options (:received retry))
                       (do (log/log! :update-download-failed {:code (:code retry)})
                           retry))))
      :streamed (finish! options (:received outcome))
      (do (log/log! :update-download-failed {:code (:code outcome)})
          (assoc outcome :received previous)))))

(defn- version-dirs
  [data-dir]
  (let [dir (updates-dir data-dir)]
    (when (fs/exists? dir)
      (->> (fs/list-dir dir)
           (filter fs/directory?)
           (sort-by str)
           reverse))))

(defn pending
  "A payload already downloaded and still matching its recorded size. Metadata
   only: the digest is re-checked before anything installs it."
  [data-dir]
  (some (fn [dir]
          (let [meta (read-meta (fs/path dir "meta.edn"))
                payload (fs/path dir "payload.zip")]
            (when (and (:version meta) (:size meta) (:sha256 meta)
                       (fs/exists? payload)
                       (= (:size meta) (fs/size payload)))
              {:status :downloaded
               :version (:version meta)
               :size (:size meta)
               :sha256 (:sha256 meta)
               :received (:size meta)})))
        (version-dirs data-dir)))

(defn resumable
  "The interrupted transfer a retry would continue, if any."
  [data-dir version]
  (let [offset (resume-offset data-dir version)]
    (when (pos? offset) {:received offset})))

(defn discard!
  "Forget everything downloaded or partial for one version."
  [data-dir version]
  (fs/delete-tree (version-dir data-dir version))
  nil)
