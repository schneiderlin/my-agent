(ns my-agent-runner.platform
  (:require [babashka.fs :as fs]
            [clojure.string :as str]))

(def windows? (str/starts-with? (str/lower-case (System/getProperty "os.name")) "windows"))

(def desktop-platform
  (if windows? :windows :macos))

(defn normalize-arch
  "Release-channel architecture name for this build: `:arm64`, `:x64`, or the
   raw lowercase `os.arch` value when it is neither."
  [value]
  (let [value (some-> value str/trim str/lower-case)]
    (cond
      (contains? #{"aarch64" "arm64"} value) :arm64
      (contains? #{"x86_64" "amd64" "x64"} value) :x64
      (not (str/blank? value)) (keyword value))))

(def arch
  (normalize-arch (System/getProperty "os.arch")))

(defn home-dir
  ([] (home-dir windows? (System/getenv) (System/getProperty "user.home")))
  ([windows? env jvm-home]
   (if windows?
     (or (not-empty (get env "USERPROFILE"))
         (throw (ex-info "Windows user profile directory is unavailable" {})))
     jvm-home)))

(defn desktop-data-dir
  []
  (if windows?
    (str (fs/path (or (System/getenv "LOCALAPPDATA")
                     (str (fs/path (home-dir) "AppData" "Local")))
                  "My Agent Runner"))
    (str (fs/path (home-dir)
                  "Library" "Application Support" "My Agent Runner"))))

(defn device-name
  []
  (or (not-empty (System/getenv "COMPUTERNAME"))
      (not-empty (System/getenv "HOSTNAME"))
      (try
        (not-empty (.getHostName (java.net.InetAddress/getLocalHost)))
        (catch Exception _ nil))))

;; All Runner-owned launch paths share this with the Win32 pipe setup window.
;; jolt.process otherwise could inherit a temporary child pipe handle.
(def process-launch-lock (Object.))
