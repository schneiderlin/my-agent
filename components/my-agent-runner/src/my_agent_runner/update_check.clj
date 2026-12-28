(ns my-agent-runner.update-check
  "Optional release-channel check: read one manifest from the paired Server and
   decide whether a newer build of this Runner exists.

   The manifest is data owned by the release channel, not by this Runner, so it
   is treated as untrusted input: the result of a check is a closed decision map
   (status, one version string, and same-origin HTTP(S) URLs). No manifest field
   is forwarded to the UI or the native host verbatim, and no manifest value can
   cause anything to be downloaded, executed or replaced. Installing a newer
   build is a separate concern; this namespace only answers \"is there one?\".

   `release-decision` and `parse-manifest` are pure so the interesting rules can
   be tested without a socket, a clock, or a released artifact."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [jolt.http-client :as http]
            [jolt.process :as process]
            [my-agent-runner.platform :as platform]))

(def channel-path
  "Absolute path of the release channel directory on the Server origin. A
   manifest-relative URL is resolved inside it, never against the origin root."
  "/runner-releases")

(def manifest-path
  "Absolute path of the release manifest on the Server origin. The artifact
   files a manifest points at live beside it and are served as static files."
  (str channel-path "/manifest.json"))

(def ^:private platforms #{"macos" "windows" "linux"})

(def ^:private arches #{"arm64" "x64" "universal"})

(def ^:private version-pattern #"^\d{1,4}(\.\d{1,4}){0,3}$")

(def ^:private max-url-length 2048)

(def ^:private sha256-pattern #"^[0-9a-f]{64}$")

(def ^:private max-artifact-size (* 1024 1024 1024))

(defn- version-parts
  "Dotted release components, or nil when the value is not a version string."
  [value]
  (when (and (string? value) (re-matches version-pattern value))
    (str/split value #"\.")))

(defn- compare-parts
  [a b]
  (cond
    (and (empty? a) (empty? b)) 0
    ;; A missing component counts as zero, so 1.2 = 1.2.0 and 1.2.1 > 1.2.
    (empty? a) (if (zero? (parse-long (first b))) (recur a (rest b)) -1)
    (empty? b) (if (zero? (parse-long (first a))) (recur (rest a) b) 1)
    :else (let [left (parse-long (first a))
                right (parse-long (first b))]
            (if (= left right)
              (recur (rest a) (rest b))
              (if (< left right) -1 1)))))

(defn compare-versions
  "Compare two release versions numerically, or nil when either is not one."
  [a b]
  (let [a (version-parts a)
        b (version-parts b)]
    (when (and a b)
      (compare-parts a b))))

(defn- yanked? [value]
  (or (true? value) (= "true" value)))

(defn- resolve-url
  "Same-origin absolute URL for a manifest-relative or absolute value, or nil.
   An origin prefix check is what keeps a manifest from turning the Runner into
   a launcher for an unrelated host."
  [origin value]
  (when (and (string? value)
             (not (str/blank? value))
             (<= (count value) max-url-length)
             (not (re-find #"[\s\x00-\x1f]" value)))
    (let [scheme (re-find #"^[A-Za-z][A-Za-z0-9+.-]*:" value)
          ;; A value carrying any other scheme is a different target, not a
          ;; path on this Server, so it is dropped instead of rewritten.
          url (cond
                (and scheme (not (re-find #"^[Hh][Tt][Tt][Pp][Ss]?://" value))) nil
                scheme value
                ;; An origin-absolute path is taken as written.
                (str/starts-with? value "/") (str origin value)
                ;; A bare file name is a sibling of the manifest, which is what
                ;; every published manifest uses: runner-0.2.0-macos-arm64.zip
                ;; lives at <origin>/runner-releases/, not at the origin root.
                :else (str origin channel-path "/" value))]
      (when (and url (str/starts-with? url (str origin "/"))) url))))

(defn- release-entry
  "One usable release entry, or nil. Invalid entries are dropped rather than
   failing the whole check: a broken line for another platform, or one artifact
   with a foreign URL, must not hide an otherwise valid update."
  [origin entry]
  (when (map? entry)
    (let [version (:version entry)
          release-platform (some-> (:platform entry) str/lower-case)
          release-arch (some-> (:arch entry) str/lower-case)
          url (resolve-url origin (:url entry))
          notes-url (resolve-url origin (or (:notes_url entry) (:notes-url entry)))]
      (when (and (version-parts version)
                 (contains? platforms release-platform)
                 (contains? arches release-arch)
                 (not (yanked? (:yanked entry)))
                 url)
        ;; A build with no digest or size is not offered: it could only produce a
        ;; download nothing could verify.
        (let [size (:size entry)
              digest (some-> (:sha256 entry) str/lower-case)]
          (when (and (integer? size) (pos? size) (<= size max-artifact-size)
                     (string? digest) (re-matches sha256-pattern digest))
            (cond-> {:version version
                     :platform release-platform
                     :arch release-arch
                     :url url
                     :size size
                     :sha256 digest}
              notes-url (assoc :notes-url notes-url))))))))

(defn parse-manifest
  "Parse a manifest body into a map, or nil when it is not a JSON object with a
   `releases` vector."
  [body]
  (when (and (string? body) (not (str/blank? body)))
    (let [manifest (try (json/read-str body :key-fn keyword)
                        (catch Exception _ nil))]
      (when (and (map? manifest) (vector? (:releases manifest)))
        manifest))))

(defn release-decision
  "Pure decision for one Runner build.

   `:manifest` is a parsed manifest, `:origin` the paired Server origin,
   `:current-version` this build's version, and `:platform`/`:arch` this build's
   release names. The newest non-yanked entry that matches this platform and
   either this architecture or `universal` decides the answer."
  [{:keys [manifest origin current-version platform arch]}]
  (let [origin (some-> origin (str/replace #"/+$" ""))
        current (when (version-parts current-version) current-version)
        release-platform (some-> platform name)
        release-arch (some-> arch name)]
    (cond
      (nil? current)
      {:status :error :code :invalid-build}

      (or (nil? manifest) (str/blank? origin)
          (nil? release-platform) (nil? release-arch))
      {:status :error :code :manifest-invalid}

      :else
      (let [best (->> (:releases manifest)
                      (keep #(release-entry origin %))
                      (filter #(and (= release-platform (:platform %))
                                    (contains? #{release-arch "universal"} (:arch %))))
                      (reduce (fn [best entry]
                                (if (or (nil? best)
                                        (pos? (compare-versions (:version entry)
                                                               (:version best))))
                                  entry
                                  best))
                              nil))]
        (if (and best (pos? (compare-versions (:version best) current)))
          (cond-> {:status :available
                   :current current
                   :version (:version best)
                   :download-url (:url best)
                   :size (:size best)
                   :sha256 (:sha256 best)}
            (:notes-url best) (assoc :notes-url (:notes-url best)))
          {:status :up-to-date :current current})))))

(defn desktop-decision
  "Only the packaged verifier supplies this envelope. Never resolve relative
   Desktop URLs against the standalone Runner's release directory."
  [{:keys [origin manifest]} current-version target arch]
  (if (and (= "stable" (:channel manifest)) (vector? (:releases manifest))
           (string? origin) (re-matches #"(?:https://[^/\s]+|http://127\.0\.0\.1:\d+)" origin))
    (let [eligible? (fn [{:keys [url version] :as entry}]
                      (and (= (name target) (:platform entry)) (= (name arch) (:arch entry))
                           (string? version) (re-matches #"\d{1,4}\.\d{1,4}\.\d{1,4}" version)
                           (string? url) (str/starts-with? url (str origin "/"))))]
      (release-decision {:origin origin :current-version current-version :platform target :arch arch
                         :manifest {:releases (filterv eligible? (:releases manifest))}}))
    {:status :error :code :manifest-invalid}))

(defn check-desktop! [script current-version]
  (let [ps (str (System/getenv "SystemRoot") "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        command (if platform/windows?
                  [ps "-NoProfile" "-NonInteractive" "-ExecutionPolicy" "Bypass" "-File" (str script) "-Check"]
                  [(str script) "check"])
        child (process/process command {:in "" :out :string :err :string})]
    (try
      (let [result (deref (future @child) 30000 nil)]
        (if (= 0 (:exit result))
          (desktop-decision (json/read-str (:out result) :key-fn keyword) current-version
                            platform/desktop-platform platform/arch)
          {:status :error :code :unverified}))
      (finally (when (.isAlive (:proc child)) (process/destroy-tree child))))))

(defn response-decision
  "Decision for one HTTP response from the manifest path. Split from `check!` so
   the status mapping is testable without a socket."
  [{:keys [status body]} build]
  (cond
    (= 404 status) {:status :error :code :not-published}
    (not= 200 status) {:status :error :code :unreachable}
    :else (let [manifest (parse-manifest body)]
            (if (nil? manifest)
              {:status :error :code :manifest-invalid}
              (release-decision (assoc build :manifest manifest))))))

(defn check!
  "Fetch this Server's release manifest and decide. Never throws: an unreachable
   Server, an unpublished channel and an unusable manifest are statuses, because
   the caller only renders a line on the settings page."
  [{:keys [server] :as build}]
  (let [origin (some-> server (str/replace #"/+$" ""))
        response (if (str/blank? origin)
                   ::unreachable
                   (try
                   (http/get (str origin manifest-path)
                             {:headers {"Accept" "application/json"}
                              :throw-exceptions false
                              :follow-redirects false
                              :conn-timeout 5000
                              :socket-timeout 10000})
                     (catch InterruptedException error (throw error))
                     (catch Exception _ ::unreachable)))]
    (if (= ::unreachable response)
      {:status :error :code :unreachable}
      (response-decision response (assoc build :origin origin)))))
