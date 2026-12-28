(ns my-agent-runner.update-check-test
  "Release-channel rules that must hold without a socket or a released artifact."
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.update-check :as update-check]))

(def origin "https://agent.example.com:8443")

(defn- manifest [entries]
  {:channel "stable" :releases (vec entries)})

(def ^:private digest (apply str (repeat 64 "a")))

(defn- entry
  ([version platform arch]
   (entry version platform arch (str "runner-" version "-" (name platform) "-" (name arch) ".zip")))
  ([version platform arch url]
   {:version version :platform (name platform) :arch (name arch) :url url
    :size 1024 :sha256 digest}))

(defn- decide [releases & {:keys [current platform arch]
                           :or {current "0.1.0" platform :macos arch :arm64}}]
  (update-check/release-decision
   {:manifest (manifest releases)
    :origin origin
    :current-version current
    :platform platform
    :arch arch}))

(deftest desktop-never-resolves-an-update-against-a-paired-runner-channel
  (let [offer (entry "0.4.0" :windows :x64 (str origin "/desktop-releases/v4.zip"))
        choose #(update-check/desktop-decision {:origin origin :manifest (manifest %)} "0.2.3" :windows :x64)]
    (let [mac (entry "0.3.1" :macos :arm64 (str origin "/desktop/mac.zip"))
          releases [offer mac (assoc mac :version "0.6.0" :arch "x64")]]
      (is (= (:url mac) (:download-url (update-check/desktop-decision
                                         {:origin origin :manifest (manifest releases)} "0.2.3" :macos :arm64)))))
    (is (= "0.4.0" (:version (choose [offer (assoc offer :version "0.5.0" :yanked true)]))))
    (doseq [invalid [{:url "runner.zip"} {:url "https://agent.example.com:8443.evil.invalid/file"}
                     {:platform "macos"} {:arch "universal"} {:version "0.2.3"}
                     {:size 1073741825} {:yanked true}]]
      (is (= :up-to-date (:status (choose [(merge offer invalid)]))) (str invalid)))))

(deftest versions-compare-numerically-not-lexically
  (is (pos? (update-check/compare-versions "0.10.0" "0.9.0")))
  (is (neg? (update-check/compare-versions "0.9.0" "0.10.0")))
  (is (zero? (update-check/compare-versions "1.2" "1.2.0")))
  (is (pos? (update-check/compare-versions "1.2.1" "1.2")))
  (is (nil? (update-check/compare-versions "1.2.0-beta" "1.2.0")))
  (is (nil? (update-check/compare-versions "latest" "1.2.0")))
  (is (nil? (update-check/compare-versions nil "1.2.0"))))

(deftest a-newer-build-for-this-platform-and-architecture-is-offered
  (is (= {:status :available
          :current "0.1.0"
          :version "0.2.0"
          :download-url (str origin update-check/channel-path "/runner-0.2.0-macos-arm64.zip")
          :size 1024
          :sha256 digest}
         (decide [(entry "0.2.0" :macos :arm64)])))
  (testing "absolute same-origin urls are kept, notes are optional"
    (is (= {:status :available
            :current "0.1.0"
            :version "0.2.0"
            :download-url (str origin "/runner-0.2.0-macos-arm64.zip")
            :notes-url (str origin update-check/channel-path "/notes/0.2.0.md")
            :size 1024
            :sha256 digest}
           (decide [(assoc (entry "0.2.0" :macos :arm64
                                  (str origin "/runner-0.2.0-macos-arm64.zip"))
                           :notes_url "notes/0.2.0.md")])))))

(deftest a-manifest-relative-url-resolves-inside-the-channel-directory
  (testing "a bare file name is a sibling of the manifest, not an origin root path"
    (is (= (str origin "/runner-releases/runner-0.2.0-macos-arm64.zip")
           (:download-url (decide [(entry "0.2.0" :macos :arm64 "runner-0.2.0-macos-arm64.zip")])))))
  (testing "an origin-absolute path is taken as written"
    (is (= (str origin "/downloads/runner.zip")
           (:download-url (decide [(entry "0.2.0" :macos :arm64 "/downloads/runner.zip")])))))
  (testing "an absolute url is kept as written when it is same-origin"
    (is (= (str origin "/runner-releases/x.zip")
           (:download-url (decide [(entry "0.2.0" :macos :arm64 (str origin "/runner-releases/x.zip"))]))))))

(deftest other-platforms-architectures-and-yanked-builds-are-ignored
  (is (= {:status :up-to-date :current "0.1.0"}
         (decide [(entry "0.2.0" :windows :x64)])))
  (is (= {:status :up-to-date :current "0.1.0"}
         (decide [(entry "0.2.0" :macos :x64)])))
  (is (= {:status :up-to-date :current "0.1.0"}
         (decide [(assoc (entry "0.2.0" :macos :arm64) :yanked true)])))
  (testing "universal artifacts serve every architecture"
    (is (= "0.2.0" (:version (decide [(entry "0.2.0" :macos :universal)]))))))

(deftest a-build-without-a-verifiable-digest-is-not-offered
  (testing "a download nothing could verify is not an update"
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [(dissoc (entry "0.2.0" :macos :arm64) :sha256)])))
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [(dissoc (entry "0.2.0" :macos :arm64) :size)])))
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [(assoc (entry "0.2.0" :macos :arm64) :sha256 "not-a-digest")]))))
  (testing "size must be a positive byte count the client will accept"
    (doseq [size [0 -1 "1024" nil]]
      (is (= {:status :up-to-date :current "0.1.0"}
             (decide [(assoc (entry "0.2.0" :macos :arm64) :size size)]))
          (pr-str size)))))

(deftest the-channel-answers-from-the-newest-matching-release-only
  (is (= "0.3.0"
         (:version (decide [(entry "0.2.0" :macos :arm64)
                            (entry "0.3.0" :macos :arm64)
                            (entry "0.1.5" :macos :arm64)]))))
  (testing "a published release that is not newer than this build is not an update"
    (is (= {:status :up-to-date :current "0.3.0"}
           (decide [(entry "0.3.0" :macos :arm64)] :current "0.3.0")))
    (is (= {:status :up-to-date :current "0.3.1"}
           (decide [(entry "0.3.0" :macos :arm64)] :current "0.3.1"))))
  (testing "an empty channel is not an error"
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [])))))

(deftest a-manifest-cannot-redirect-this-runner-off-its-own-server
  (testing "foreign or non-http urls drop the entry instead of the whole check"
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [(entry "0.2.0" :macos :arm64 "https://downloads.example.net/runner.zip")])))
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [(entry "0.2.0" :macos :arm64 "file:///tmp/runner.zip")])))
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [(entry "0.2.0" :macos :arm64 "https://agent.example.com:8443.evil.test/x.zip")]))))
  (testing "a valid sibling entry still decides the answer"
    (is (= "0.1.9"
           (:version (decide [(entry "0.2.0" :macos :arm64 "https://downloads.example.net/x.zip")
                              (entry "0.1.9" :macos :arm64)]))))))

(deftest malformed-manifests-and-builds-are-rejected-explicitly
  (is (= {:status :error :code :manifest-invalid}
         (update-check/release-decision {:manifest nil :origin origin
                                         :current-version "0.1.0"
                                         :platform :macos :arch :arm64})))
  (is (= {:status :error :code :invalid-build}
         (decide [(entry "0.2.0" :macos :arm64)] :current "0.1.0.0.0")))
  (testing "entries are validated one by one"
    (is (= {:status :up-to-date :current "0.1.0"}
           (decide [{:version "0.2.0" :platform "plan9" :arch "arm64" :url "x.zip"}
                    (assoc (entry "0.3.0" :macos :arm64) :version "latest")]))))
  (testing "parse rejects non-objects and broken json"
    (is (nil? (update-check/parse-manifest "not json")))
    (is (nil? (update-check/parse-manifest "[]")))
    (is (nil? (update-check/parse-manifest "{\"releases\":{}}")))
    (is (= 1 (count (:releases (update-check/parse-manifest "{\"releases\":[{}]}")))))))

(deftest http-outcomes-become-statuses-the-settings-page-can-render
  (let [build {:origin origin :current-version "0.1.0"
               :platform :macos :arch :arm64}]
    (testing "an unpublished channel is distinct from an unreachable Server"
      (is (= {:status :error :code :not-published}
             (update-check/response-decision {:status 404 :body ""} build)))
      (is (= {:status :error :code :unreachable}
             (update-check/response-decision {:status 502 :body ""} build))))
    (testing "a 200 with an unusable body is a manifest problem, not a release"
      (is (= {:status :error :code :manifest-invalid}
             (update-check/response-decision {:status 200 :body "<html>"} build)))
      (is (= {:status :available :current "0.1.0" :version "0.2.0"
              :download-url (str origin update-check/channel-path "/runner-0.2.0-macos-arm64.zip")
              :size 1024 :sha256 digest}
             (update-check/response-decision
              {:status 200
               :body (json/write-str (manifest [(entry "0.2.0" :macos :arm64)]))}
              build))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.update-check-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
