(ns my-agent-runner.update-download-test
  "Download bookkeeping that must hold without a network: ranges, resume,
   verification and what counts as a pending install."
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.update-download :as download]))

(def ^:private data-dir :unused)

(defn- temp-dir []
  (fs/create-temp-dir {:prefix "runner-download-"}))

(deftest a-range-request-only-exists-for-bytes-already-on-disk
  (is (nil? (download/range-headers 0)))
  (is (= {"Range" "bytes=1024-"} (download/range-headers 1024))))

(deftest total-size-comes-from-the-response-that-answers-the-range
  (testing "a partial response carries the whole artifact size"
    (is (= 81139619 (download/content-total
                     {:headers {"content-range" "bytes 1024-2047/81139619"}}))))
  (testing "a full response falls back to content-length"
    (is (= 2048 (download/content-total {:headers {"content-length" "2048"}}))))
  (testing "a chunked response has no total"
    (is (nil? (download/content-total {:headers {}})))))

(deftest verification-rejects-a-short-or-corrupted-payload
  (let [dir (temp-dir)
        path (fs/path dir "payload.zip")]
    (try
      (spit (str path) "payload")
      (let [digest (download/sha256-file path)]
        (is (= {:ok? true} (download/verify {:path path :size 7 :sha256 digest})))
        (is (= {:ok? false :code :size} (download/verify {:path path :size 8 :sha256 digest})))
        (is (= {:ok? false :code :checksum}
               (download/verify {:path path :size 7 :sha256 (apply str (repeat 64 "0"))}))))
      (is (= {:ok? false :code :missing}
             (download/verify {:path (fs/path dir "absent.zip") :size 1 :sha256 ""})))
      (finally (fs/delete-tree dir)))))

(deftest a-resumed-transfer-starts-where-the-partial-file-ends
  (let [dir (temp-dir)]
    (try
      (is (zero? (download/resume-offset dir "0.2.0")))
      (is (nil? (download/resumable dir "0.2.0")))
      (fs/create-dirs (download/version-dir dir "0.2.0"))
      (spit (str (download/part-path dir "0.2.0")) "half")
      (is (= 4 (download/resume-offset dir "0.2.0")))
      (is (= {:received 4} (download/resumable dir "0.2.0")))
      (finally (fs/delete-tree dir)))))

(deftest desktop-and-standalone-artifacts-never-share-resume-or-discard-state
  (fs/with-temp-dir [dir {}]
    (let [desktop {:desktop-data-dir dir} v "0.3.0"]
      (fs/create-dirs (download/version-dir desktop v))
      (spit (str (download/part-path desktop v)) "partial")
      (is (zero? (download/resume-offset dir v)))
      (download/discard! dir v)
      (is (= 7 (download/resume-offset desktop v))))))

(deftest only-a-complete-payload-is-a-pending-install
  (let [dir (temp-dir)]
    (try
      (is (nil? (download/pending dir)))
      (fs/create-dirs (download/version-dir dir "0.2.0"))
      (let [payload (download/payload-path dir "0.2.0")]
        (spit (str payload) "payload")
        (spit (str (download/meta-path dir "0.2.0"))
              (pr-str {:version "0.2.0" :size 7 :sha256 "abc"}))
        (is (= {:status :downloaded :version "0.2.0" :size 7
                :sha256 "abc" :received 7}
               (download/pending dir)))
        (testing "a payload whose size no longer matches its record is not offered"
          (spit (str payload) "payload-and-more")
          (is (nil? (download/pending dir))))
        (testing "a half-written .part never counts"
          (fs/delete-if-exists payload)
          (spit (str (download/part-path dir "0.2.0")) "half")
          (is (nil? (download/pending dir)))))
      (finally (fs/delete-tree dir)))))

(deftest discarding-removes-every-byte-for-one-version-only
  (let [dir (temp-dir)]
    (try
      (doseq [version ["0.2.0" "0.3.0"]]
        (fs/create-dirs (download/version-dir dir version))
        (spit (str (download/part-path dir version)) "x"))
      (download/discard! dir "0.2.0")
      (is (not (fs/exists? (download/version-dir dir "0.2.0"))))
      (is (fs/exists? (download/version-dir dir "0.3.0")))
      (finally (fs/delete-tree dir)))))

(deftest remaining-time-needs-both-a-rate-and-a-total
  (is (nil? (download/eta-ms 0 100 1000)))
  (is (nil? (download/eta-ms 100 100 1000)))
  (is (= 1000 (download/eta-ms 500 1000 1000)))
  (is (nil? (download/eta-ms 500 1000 0))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.update-download-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
