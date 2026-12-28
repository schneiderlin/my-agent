(ns my-agent-runner.kernel-socket
  "Private loopback IPC. stdout/stderr are never a protocol channel."
  (:require [clojure.edn :as edn]
            [jolt.ffi :as ffi]
            [jolt.http.net :as net]
            [my-agent-runner.platform :as platform]))

(ffi/defcfn bind-socket "bind" [:int :pointer :int] :int)
(ffi/defcfn listen-socket "listen" [:int :int] :int)
(ffi/defcfn accept-socket "accept" [:int :pointer :pointer] :int :blocking)
(ffi/defcfn socket-name "getsockname" [:int :pointer :pointer] :int)
(ffi/defcfn shutdown-socket "shutdown" [:int :int] :int)
(ffi/defcfn descriptor-flags "fcntl" [:int :int :varargs :int] :int)
(ffi/defcfn handle-flags "SetHandleInformation" [:long :int :int] :int)

(defn- no-inherit! [fd]
  (if platform/windows?
    (handle-flags fd 1 0)
    (descriptor-flags fd 2 1))
  fd)

(ffi/defcfn module-path "GetModuleFileNameW" [:pointer :pointer :int] :int)
(ffi/defcfn mac-path "_NSGetExecutablePath" [:pointer :pointer] :int)
(ffi/defcfn read-link "readlink" [:string :pointer :size_t] :ssize_t)

(defn executable-path []
  (let [buffer (ffi/alloc 65536) size (ffi/alloc 4)]
    (try
      (cond
        platform/windows?
        (let [n (module-path 0 buffer 32768)]
          (when (or (zero? n) (>= n 32768)) (throw (ex-info "Cannot locate Runner executable" {})))
          (String. (ffi/read-array buffer (* 2 n)) "UTF-16LE"))
        (= "Mac OS X" (System/getProperty "os.name"))
        (do (ffi/write size :uint 65536 0)
            (when-not (zero? (mac-path buffer size)) (throw (ex-info "Cannot locate Runner executable" {})))
            (ffi/ptr->string buffer))
        :else
        (let [n (read-link "/proc/self/exe" buffer 65535)]
          (when (neg? n) (throw (ex-info "Cannot locate Runner executable" {})))
          (String. (ffi/read-array buffer n) "UTF-8")))
      (finally (ffi/free buffer) (ffi/free size)))))

(defn close! [fd]
  (when fd
    (try (shutdown-socket fd (if platform/windows? 2 2)) (catch Throwable _))
    (try (net/c-close fd) (catch Throwable _))))

(defn listener! []
  (when platform/windows?
    (ffi/load-library ["ws2_32.dll" "ws2_32"])
    (let [data (ffi/alloc 512)]
      (try
        (when-not (zero? (net/c-wsa-startup 0x0202 data))
          (throw (ex-info "Cannot initialize private kernel socket" {})))
        (finally (ffi/free data)))))
  (let [fd (no-inherit! (net/c-socket 2 1 0))
        address (ffi/alloc 16) size (ffi/alloc 4)]
    (try
      (when (neg? fd) (throw (ex-info "Cannot create private kernel socket" {})))
      (dotimes [i 16] (ffi/write address :uint8 0 i))
      (if (= "Mac OS X" (System/getProperty "os.name"))
        (do (ffi/write address :uint8 16 0) (ffi/write address :uint8 2 1))
        (ffi/write address :uint16 2 0))
      (ffi/write address :uint8 127 4)
      (ffi/write address :uint8 1 7)
      (when (or (neg? (bind-socket fd address 16)) (neg? (listen-socket fd 1)))
        (throw (ex-info "Cannot bind private kernel socket" {})))
      (ffi/write size :int 16 0)
      (when (neg? (socket-name fd address size))
        (throw (ex-info "Cannot inspect private kernel socket" {})))
      {:fd fd :port (+ (* 256 (ffi/read address :uint8 2)) (ffi/read address :uint8 3))}
      (catch Throwable error (close! fd) (throw error))
      (finally (ffi/free address) (ffi/free size)))))

(defn accept! [listener]
  (let [fd (accept-socket (:fd listener) 0 0)]
    (when (neg? fd) (throw (ex-info "Kernel socket accept failed" {})))
    (no-inherit! fd)
    {:fd fd :write-gate (Object.) :pending (atom (byte-array 0))}))

(defn set-read-timeout! [peer ms]
  (net/set-read-timeout! (:fd peer) ms))

(defn send! [{:keys [fd write-gate]} message]
  (locking write-gate
    (binding [*print-length* nil *print-level* nil *print-meta* false
              *print-readably* true *print-dup* false]
      (let [bytes (.getBytes (str (pr-str message) "\n") "UTF-8")]
        (when (> (alength bytes) (* 4 1024 1024))
          (throw (ex-info "Kernel reply exceeds IPC limit" {:code :reply-limit})))
        (net/send-bytes fd bytes)))))

(defn read! [{:keys [fd pending]}]
  ;; Buffer bytes, not chunks decoded independently: UTF-8 can span recv calls.
  (loop []
    (let [bytes @pending n (alength bytes)
          newline (loop [i 0] (cond (= i n) nil (= 10 (aget bytes i)) i :else (recur (inc i))))]
      (if newline
        (let [line (String. bytes 0 (int newline) "UTF-8")]
          (reset! pending (java.util.Arrays/copyOfRange bytes (inc newline) n))
          (edn/read-string {:readers {} :default (fn [_ _] (throw (ex-info "Unsupported IPC tag" {})))} line))
        (when-let [chunk (net/recv-bytes fd)]
          (when (> (+ n (alength chunk)) (* 4 1024 1024))
            (throw (ex-info "Kernel IPC frame exceeds limit" {})))
          (let [all (byte-array (+ n (alength chunk)))]
            (System/arraycopy bytes 0 all 0 n)
            (System/arraycopy chunk 0 all n (alength chunk))
            (reset! pending all))
          (recur))))))
