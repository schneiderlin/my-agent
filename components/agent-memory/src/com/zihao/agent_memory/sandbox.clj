(ns com.zihao.agent-memory.sandbox
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io])
  (:import (java.lang ProcessBuilder$Redirect ProcessHandle)
           (java.util.concurrent Semaphore)))

(def ^:private ^Semaphore slots (Semaphore. 3))

(defn- start! ^Process []
  ;; Native Desktop has neither a JVM nor a runtime classpath. Run the same
  ;; single-request worker in a separate, heap-limited copy of the image.
  (let [command (if (= "runtime" (System/getProperty "org.graalvm.nativeimage.imagecode"))
                  [(.. (ProcessHandle/current) info command orElseThrow) "-Xmx96m" "--memory-worker"]
                  [(str (io/file (System/getProperty "java.home") "bin" "java"))
                   "-Xmx96m" "-XX:TieredStopAtLevel=1" "-Dfile.encoding=UTF-8"
                   "-cp" (System/getProperty "java.class.path") "clojure.main"
                   "-m" "com.zihao.agent-memory.worker"])
        builder (ProcessBuilder. ^java.util.List command)]
    (.clear (.environment builder))
    (.redirectError builder ProcessBuilder$Redirect/DISCARD)
    (.start builder)))

(defn- exchange [^Process process ops code]
  (with-open [^java.io.Writer out (io/writer (.getOutputStream process) :encoding "UTF-8")
              ^java.io.BufferedReader in (io/reader (.getInputStream process) :encoding "UTF-8")]
    (letfn [(reply [data]
              (let [s (pr-str data)]
                (when (> (count s) 262144) (throw (ex-info "Narrow the query result" {})))
                (.write out (str s "\n")) (.flush out)))]
      (reply [code (keys ops)])
      (loop [remaining 32]
        (let [[kind value args] (some-> (.readLine in) edn/read-string)]
          (case kind
            :result (subs value 0 (min 24000 (count value)))
            :error (throw (ex-info value {}))
            :call (do (when-not (and (pos? remaining) (.isAlive process) (contains? ops value))
                        (throw (ex-info "Memory call limit or unknown operation" {})))
                      (reply (apply (ops value) args))
                      (recur (dec remaining)))
            (throw (ex-info "Memory worker exited or exceeded its resource budget" {}))))))))

(defn evaluate [ops code]
  (when-not (and (string? code) (<= 1 (count code) 16384))
    (throw (ex-info "Expected 1 to 16384 characters of SCI code" {})))
  (when-not (.tryAcquire slots) (throw (ex-info "Memory busy; retry later" {})))
  (try
    (let [p (start!)
          watchdog (future (when-not (.waitFor p 15 java.util.concurrent.TimeUnit/SECONDS)
                             (.destroyForcibly p)))]
      (try (exchange p ops code)
           (finally (.destroyForcibly p) (future-cancel watchdog))))
    (finally (.release slots))))
