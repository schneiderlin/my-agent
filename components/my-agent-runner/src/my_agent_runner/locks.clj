(ns my-agent-runner.locks
  "OS locks. Never unlink a lock file: its identity must remain stable."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [jolt.ffi :as ffi]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.windows :as windows]))

(ffi/load-library)
(ffi/defcfn open-fd "open" [:string :int] :int)
(ffi/defcfn close-fd "close" [:int] :int)
(ffi/defcfn fd-flags "fcntl" [:int :int] :int)
(ffi/defcfn flock "flock" [:int :int] :int)

(defn runner-lock-path []
  (str (fs/path (platform/home-dir) ".my-agent-runner/runner.lock")))

(defn- acquire-posix!
  "Hold descriptor until release!/process exit. Blocking is only for short CLI
   configuration mutations; Runner startup must use nonblocking mode."
  [path blocking?]
  (fs/create-dirs (fs/parent path))
  ;; createNewFile is atomic and does not replace an existing inode. Avoid the
  ;; variadic O_CREAT mode argument: Darwin arm64 uses a different varargs ABI.
  (.createNewFile (io/file path))
  (let [darwin? (str/includes? (str/lower-case (System/getProperty "os.name")) "mac")
        ;; O_RDWR | O_CLOEXEC. Do not use variadic fcntl(F_SETFD) either.
        fd (open-fd (str path) (bit-or 2 (if darwin? 0x01000000 0x00080000)))]
    (when (neg? fd) (throw (ex-info "Cannot open Runner lock" {:path (str path)})))
    (try
      ;; F_GETFD / FD_CLOEXEC: verify, rather than relying on a particular child
      ;; launcher happening to close extra descriptors during exec.
      (let [flags (fd-flags fd 1)]
        (when (or (neg? flags) (zero? (bit-and flags 1)))
          (throw (ex-info "Cannot prevent lock descriptor inheritance" {}))))
      (when (neg? (flock fd (if blocking? 2 6)))
        (throw (ex-info "Runner is already running or lock is unavailable" {:code :locked})))
      fd
      (catch Throwable error (close-fd fd) (throw error)))))

(defn release! [fd]
  (if platform/windows? (windows/close-handle fd) (close-fd fd))
  nil)

(defn acquire! [path blocking?]
  (fs/create-dirs (fs/parent path))
  (if platform/windows?
    (windows/acquire-lock! (str path) blocking?)
    (acquire-posix! path blocking?)))
