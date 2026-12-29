(ns windows.release
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [windows.installer :as installer]
            [windows.support :as s :refer [check project sha]]
            [windows.updates :as updates])
  (:import [java.io RandomAccessFile]
           [java.nio.file Files StandardCopyOption]
           [java.util Base64]))

(def root (io/file (System/getenv "USERPROFILE") ".my-agent-release"))
(def history (io/file root "manifest.json"))
(def base "https://my-agent.chat/runner-releases/desktop/")
(def channel ["-DesktopSource" (str base "manifest.json") "-DesktopPublicKey" (io/file root "public.xml")])
(def target (System/getenv "MY_AGENT_RELEASE_SSH_TARGET"))
(def remote "/srv/runner-releases/desktop")
(def options ["-o" "BatchMode=yes" "-o" "StrictHostKeyChecking=yes" "-o" "ConnectTimeout=15"])

(defn- ssh! [cmd]
  (s/run! {:timeout 180} (concat ["ssh.exe" "-n"] options [target cmd])))

(defn- fetch! [dir name]
  (let [file (io/file dir name)]
    (check (= "200" (s/run! {:timeout 920} ["curl.exe" "-fsS" "--max-time" "900" "--retry" "2"
                                            "-w" "%{http_code}" "-o" file (str base name)]))
           (str "Expected direct HTTP 200 for " name))
    file))

(defn- manifest [file]
  (-> (Base64/getDecoder) (.decode ^String (:body (json/read-str (slurp file) :key-fn keyword)))
      (String. "UTF-8") (json/read-str :key-fn keyword)))

(defn- sign! [dir renew?]
  (.mkdirs dir)
  (when (.isFile history) (io/copy history (io/file dir "manifest.json")))
  (apply s/ps! {:cwd project :timeout 600} "-File" "build-desktop-update.ps1"
         "-SigningKey" (io/file root "private.xml") "-OutputDirectory" dir
         (cond-> channel renew? (conj "-Renew"))))

(defn- setup-name [v] (str "MyAgentDesktop-Setup-" v "-windows-x64.exe"))

(defn- artifacts [version release]
  (let [suffix (str version "-windows-x64.zip")]
    (cond-> [(setup-name version) (str "desktop-" suffix)]
      (:delta release) (conj (str "desktop-" version "-from-" (get-in release [:delta :from]) "-windows-x64.zip"))
      (= version (get-in release [:intelligence :version])) (conj (str "intelligence-" suffix)))))

(defn- promote! [dir files previous]
  ;; Only fixed artifact names go to scp. Never sync the signing directory.
  (let [tmp (str "/tmp/my-agent-" (random-uuid))
        guard (if previous (str "test $(sha256sum manifest.json | cut -c1-64) = " previous) "test ! -e manifest.json")]
    (ssh! (str "mkdir -m 700 " tmp))
    (try
      (doseq [name files]
        (check (re-matches #"[A-Za-z0-9-][A-Za-z0-9.-]*\.(exe|zip|json)" name) "Invalid release filename")
        (let [hash (sha (io/file dir name))]
          (println "Uploading" name hash)
          (s/run! {:cwd dir :timeout 1800} (concat ["scp.exe" "-q"] options [name (str target ":" tmp "/")]))
          (ssh! (str "sudo -n mkdir -p " remote " && sudo -n flock /srv/runner-releases/.publish.lock sh -ec 'cd " remote
                     " && " guard " && test $(sha256sum " tmp "/" name " | cut -c1-64) = " hash " && "
                     (when (not= name "manifest.json")
                       (str "{ test ! -e " name " || test $(sha256sum " name " | cut -c1-64) = " hash "; } && "))
                     "install -m 644 " tmp "/" name " .incoming && mv -T .incoming " name "'"))
          (s/disposable! (fn [scratch] (check (= hash (sha (fetch! scratch name))) (str "Public hash mismatch: " name))))
          (println "Verified public download" name)))
      (finally (ssh! (str "rm -rf -- " tmp))))))

(defn- publish! [dir version]
  (let [file (io/file dir "manifest.json") body (manifest file) latest (last (:releases body))
        old (when (.isFile history) (manifest history))
        files (when version (artifacts version latest))]
    (check (and (= (:source body) (str base "manifest.json"))
                (= (vec (:releases old)) (if version (pop (:releases body)) (:releases body)))
                (if version (= version (:version latest)) (> (:expires body) (:expires old))))
           "Unexpected change to local release history")
    (check (= (:url latest) (str base "desktop-" (:version latest) "-windows-x64.zip")) "Wrong Desktop URL")
    (when version
      (doseq [item (remove nil? [latest (:delta latest) (:intelligence latest)])]
        (let [name (last (str/split (:url item) #"/"))]
          (check (re-matches #"[a-z0-9.-]+\.zip" name) "Unexpected ZIP name")
          (check (= (:sha256 item) (sha (io/file root (or (:version item) version) name))) "Unsigned or changed ZIP"))))
    (promote! dir (concat files ["manifest.json"]) (when old (sha history)))
    (let [next-file (io/file root "next.json")]
      (io/copy file next-file)
      (Files/move (.toPath next-file) (.toPath history) (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE StandardCopyOption/REPLACE_EXISTING])))
    (println "Published" (:version latest) "expires" (str (java.time.Instant/ofEpochSecond (:expires body))))))

(defn- build! [version]
  (let [src (io/file "components/my-agent-runner/src/my_agent_runner/version.clj")
        text (slurp src) pattern #"\(def version \"[0-9.]+\"\)"]
    (check (re-find pattern text) "Missing version literal")
    (spit src (str/replace-first text pattern (str "(def version \"" version "\")"))))
  (s/ps! {:cwd project :timeout 1800} "-File" "build-package.ps1" "-OpenSslDirectory" (io/file project ".runtime/offline/openssl"))
  (s/ps! {:cwd project :timeout 3600} "-File" "build-desktop-server.ps1"))

(defn- release! [version]
  (let [dir (io/file root version) setup (setup-name version)
        prior (last (remove :yanked (:releases (manifest history))))
        previous (io/file root (:version prior) (str "desktop-" (:version prior) "-windows-x64.zip"))
        parts #(mapv parse-long (str/split % #"\."))]
    (check (and (pos? (compare (parts version) (parts (:version prior)))) (not (.exists dir)))
           "Version must be newer and not already staged")
    (s/disposable! (fn [tmp] (check (= (sha history) (sha (fetch! tmp "manifest.json"))) "Local and public histories differ")))
    (check (= (:sha256 prior) (sha previous)) "Previous Desktop ZIP changed")
    (build! version)
    (updates/verify!)
    (s/disposable!
      (fn [tmp]
        (s/run! {:cwd tmp :timeout 240} ["tar.exe" "-xf" previous])
        (installer/verify! {:previous tmp :channel-args channel})))
    (apply s/ps! {:cwd project :timeout 600} "-File" "build-offline-installer.ps1" "-Desktop" "-SkipDependencies" channel)
    (sign! dir false)
    (io/copy (io/file project "dist" setup) (io/file dir setup))
    (s/disposable!
      (fn [tmp]
        (s/run! {:cwd tmp :timeout 240} ["innounp.exe" "-x" "-m" (io/file dir setup)])
        (let [app (io/file tmp "{tmp}/runner-package")
              config (json/read-str (slurp (io/file app "resources/desktop-channel.json")) :key-fn keyword)]
          (check (and (true? (:enabled config)) (false? (:isolated config)) (= version (:version config))
                      (= (:source config) (second channel)) (= (:publicKey config) (str/trim (slurp (last channel)))))
                 "Setup missing production channel")
          (installer/check-package! app)
          (publish! dir version)
          (let [response (s/ps! {:cwd app} "-File" "resources/desktop-update.ps1" "-Check")]
            (check (some #(= version (:version %)) (get-in (json/read-str response :key-fn keyword) [:manifest :releases]))
                   "Published version not visible to Desktop")))))))

(defn -main [& args]
  (try
    (check (not (str/blank? target)) "Set MY_AGENT_RELEASE_SSH_TARGET before publishing")
    (check (.isFile (io/file root "private.xml")) "No local signing key")
    (with-open [lock (RandomAccessFile. (io/file root "publish.lock") "rw")]
      (check (.tryLock (.getChannel lock)) "Publisher already running")
      (cond
        (= ["renew"] args)
        (do (check (.isFile history) "Missing local release history")
            (s/disposable! (fn [dir] (sign! dir true) (publish! dir nil))))
        (and (= 1 (count args)) (re-matches #"(?:0|[1-9]\d{0,3})(?:\.(?:0|[1-9]\d{0,3})){2}" (first args)))
        (release! (first args))
        :else (throw (ex-info "Expected VERSION or renew" {}))))
    (finally (shutdown-agents))))
