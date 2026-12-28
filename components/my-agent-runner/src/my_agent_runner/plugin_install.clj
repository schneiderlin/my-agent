(ns my-agent-runner.plugin-install
  "Install protocol-1 packages without running their executables."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [jolt.http-client :as http]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.plugins :as plugins]
            [my-agent-runner.update-download :as download])
  (:import [java.util.zip ZipFile]))

(def ^:private archive-limit (* 32 1024 1024))
(def ^:private installing? (atom false))

(defn status [root]
  (let [root (fs/normalize (fs/absolutize root))
        os-name (str/lower-case (System/getProperty "os.name"))]
    {:os (cond platform/windows? "windows"
               (str/starts-with? os-name "mac") "macos"
               (str/starts-with? os-name "linux") "linux")
     :arch (some-> platform/arch name)
     :installed (if (and (fs/directory? root {:nofollow-links true}) (= root (fs/real-path root)))
                  (into [] (keep (fn [dir]
                                   (when-let [{:keys [plugin_id version]} (first (plugins/package-tools dir))]
                                     {:id plugin_id :version version})))
                        (sort-by str (fs/list-dir root)))
                  [])}))

(defn- fail! [code message]
  (throw (ex-info message {:code code})))

(defn- copy-bounded! [in target limit]
  (let [buffer (byte-array 65536)]
    (with-open [out (io/output-stream (str target))]
      (loop [size 0]
        (let [n (.read in buffer)]
          (if (neg? n)
            size
            (let [next-size (+ size n)]
              (when (> next-size limit)
                (fail! :plugin_package_invalid "Plugin package exceeded its size limit."))
              (.write out buffer 0 n)
              (recur next-size))))))))

(defn- download! [server archive {:keys [url size sha256]}]
  (let [response (try (http/get (str (credentials/server-url server) url)
                               {:as :stream :follow-redirects false :throw-exceptions false
                                :conn-timeout 5000 :socket-timeout 10000})
                      (catch Exception _ (fail! :plugin_download_failed "Could not download the plugin package.")))]
    (with-open [body (:body response)]
      (when-not (= 200 (:status response))
        (fail! :plugin_download_failed "Could not download the plugin package."))
      (when-not (and (= size (copy-bounded! body archive size)) (= sha256 (download/sha256-file archive)))
        (fail! :plugin_package_invalid "Plugin package did not match its published size and checksum.")))))

(defn- unpack! [archive target version]
  (with-open [zip (ZipFile. (io/file (str archive)))]
    (let [entries (vec (take 19 (enumeration-seq (.entries zip))))
          names (mapv #(.getName %) entries)
          files (remove plugins/skill-name names)
          executable (first (remove #{"plugin.json"} files))]
      (when-not (and (<= 2 (count entries) 18) (apply distinct? (map str/lower-case names))
                     (= 2 (count files)) (some #{"plugin.json"} files)
                     (string? executable) (re-matches #"[A-Za-z0-9][A-Za-z0-9_.-]{0,127}" executable)
                     (or (not platform/windows?)
                         (not-any? #(re-find #"(?i)(?:^|/)(?:con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|/|$)" %) names))
                     (not-any? #(.isDirectory %) entries))
        (fail! :plugin_package_invalid "Expected plugin.json, one executable and up to 16 skills/<name>/SKILL.md files."))
      (doseq [entry entries
              :let [name (.getName entry) path (fs/path target name)]]
        (when (plugins/skill-name name) (fs/create-dirs (fs/parent path)))
        (with-open [body (.getInputStream zip entry)]
          (copy-bounded! body path (if (= name executable) archive-limit 65536))))
      (doseq [id (keep plugins/skill-name names)]
        (when-not (plugins/package-skill target id)
          (fail! :plugin_package_invalid "Skill requires a matching name and nonempty description.")))
      (let [program (fs/path target executable)
            tools (plugins/package-tools target)]
        (when-not (and (seq tools) (= version (:version (first tools)))
                       (= (str program) (:executable (first tools)))
                       (or (not platform/windows?) (str/ends-with? executable ".exe")))
          (fail! :plugin_package_invalid "Plugin manifest did not match the published package."))
        (when-not platform/windows? (fs/set-posix-file-permissions program "rwx------"))))))

(defn- package-id? [id]
  (and (string? id) (re-matches #"[a-z0-9][a-z0-9_-]{0,63}" id)
       (not (re-matches #"(?:con|prn|aux|nul|com[1-9]|lpt[1-9])" id))))

(defn- local-identity [archive]
  (with-open [zip (ZipFile. (io/file (str archive)))
              in (.getInputStream zip (.getEntry zip "plugin.json"))]
    (let [bytes (.readNBytes in 65537)
          {:strs [id version]} (when (<= (alength bytes) 65536)
                                 (json/read-str (String. bytes "UTF-8")))]
      (when-not (and (package-id? id) (string? version) (re-matches #"[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}" version))
        (fail! :plugin_package_invalid "Invalid local plugin identity."))
      [id version])))

(defn- plugin-root [profile enabled?]
  (fs/path profile (if enabled? "plugins" "plugins-disabled")))

(defn local-packages [profile]
  (for [enabled? [true false]
        :let [root (plugin-root profile enabled?)]
        :when (and (fs/directory? root {:nofollow-links true}) (= root (fs/real-path root)))
        dir (sort-by str (fs/list-dir root))
        :when (fs/regular-file? (fs/path dir ".desktop-installed") {:nofollow-links true})
        :let [tools (plugins/package-tools dir) {:keys [plugin_id version]} (first tools)]
        :when (package-id? plugin_id)]
    {:id plugin_id :version version :enabled? enabled? :tools (mapv :name tools)}))

(defn- activate! [profile dir enabled? confirm!]
  (let [root (plugin-root profile enabled?)
        tools (plugins/package-tools dir)
        {:keys [plugin_id version]} (first tools)
        names (mapv :name tools)]
    (fs/create-dirs root)
    (when-not (and (= root (fs/real-path root)) (package-id? plugin_id)
                   (not (fs/exists? (fs/path root plugin_id) {:nofollow-links true}))
                   (or (not enabled?)
                       (and (= (count names) (count (set names)))
                            (not-any? (set names) (map :name (mapcat plugins/package-tools (fs/list-dir root)))))))
      (fail! :plugin_install_conflict "Plugin or tool already exists."))
    (when (confirm! {:id plugin_id :version version :tools names})
      (fs/move dir (fs/path root plugin_id) {:atomic-move true})
      true)))

(defn install-local! [profile path confirm!]
  (when-not (compare-and-set! installing? false true)
    (fail! :plugin_install_busy "Installation in progress."))
  (try
    (let [stage (fs/create-temp-dir {:dir profile :prefix ".plugin-install-"})]
      (try
        (let [archive (fs/path stage "payload.zip")]
          (with-open [in (io/input-stream (fs/file path))] (copy-bounded! in archive archive-limit))
          (let [[id version] (local-identity archive)
                dir (fs/create-dir (fs/path stage id))]
            (when (fs/exists? (fs/path (plugin-root profile false) id) {:nofollow-links true})
              (fail! :plugin_install_conflict "Disabled plugin already exists."))
            (unpack! archive dir version)
            (fs/create-file (fs/path dir ".desktop-installed"))
            (activate! profile dir true confirm!)))
        (finally (fs/delete-tree stage))))
    (finally (reset! installing? false))))

(defn change-local! [profile package action confirm!]
  (when-not (compare-and-set! installing? false true)
    (fail! :plugin_install_busy "Installation in progress."))
  (try
    (when-let [{:keys [id enabled?]} (some #{package} (local-packages profile))]
      (let [dir (fs/path (plugin-root profile enabled?) id)]
        (case action
          :toggle (activate! profile dir (not enabled?) confirm!)
          :remove (when (confirm! package) (fs/delete-tree dir) true))))
    (finally (reset! installing? false))))

(defn install! [root server {:keys [id version packages]}]
  (when-not (and (string? id) (re-matches #"[a-z0-9][a-z0-9_-]{0,63}" id)
                 (string? version) (re-matches #"[0-9]+\.[0-9]+\.[0-9]+" version))
    (fail! :plugin_package_invalid "Invalid published plugin identity."))
  (let [{:keys [os arch]} (status root)
        {:keys [url size sha256] :as package} (some #(when (= [os arch] ((juxt :os :arch) %)) %) packages)
        root (fs/normalize (fs/absolutize root))
        target (fs/path root id)]
    (when-not (and os arch (= url (str "/runner-plugins/" id "-" version "-" os "-" arch ".zip"))
                   (integer? size) (<= 1 size archive-limit) (string? sha256) (re-matches #"[0-9a-f]{64}" sha256))
      (fail! :plugin_platform_unsupported "No matching official package for this Runner."))
    (when-not (compare-and-set! installing? false true)
      (fail! :plugin_install_busy "Another plugin installation is in progress."))
    (try
      (cond
        (fs/exists? (fs/path (fs/parent root) "plugins-disabled" id) {:nofollow-links true})
        (fail! :plugin_install_conflict "Enable or remove the disabled plugin in Desktop first.")
        (= version (:version (first (plugins/package-tools target)))) {:id id :version version}
        (fs/exists? target {:nofollow-links true}) (fail! :plugin_install_conflict "A plugin directory already exists; this installer does not replace it.")
        :else
        (do
          (fs/create-dirs root)
          (when-not (= root (fs/real-path root))
            (fail! :plugin_install_conflict "Runner plugin directory must not be a symlink."))
          ;; The staging directory is outside discovery and on the same filesystem.
          (let [stage (fs/create-temp-dir {:dir (fs/parent root) :prefix ".plugin-install-"})]
            (try
              (let [archive (fs/path stage "payload.zip")
                    unpacked (fs/create-dir (fs/path stage id))]
                (download! server archive package)
                (unpack! archive unpacked version)
                (fs/move unpacked target {:atomic-move true})
                {:id id :version version})
              (finally (fs/delete-tree stage))))))
      (finally (reset! installing? false)))))
