(ns desktop-main
  (:require [com.zihao.agent-memory.worker :as memory-worker]
            [com.zihao.my-agent-missionary.candidate]
            [com.zihao.my-agent-missionary.desktop :as desktop])
  (:import [java.lang ProcessHandle])
  (:gen-class))

(defn -main [& args]
  ;; Windows Desktop uses the host's runtime allowlist, not the dev launcher.
  (when-not (System/getProperty "my-agent.dev.external-runtimes")
    (System/setProperty "my-agent.dev.external-runtimes" "dsh,agy"))
  ;; Windows Native Image can lose non-ASCII characters in -D arguments.
  ;; Anchor the library to the executable, never to a caller-controlled cwd.
  (when (= "runtime" (System/getProperty "org.graalvm.nativeimage.imagecode"))
    (let [exe (.. (ProcessHandle/current) info command orElseThrow)]
      (System/setProperty "my-agent.desktop-resources" (.getParent (.getParentFile (java.io.File. ^String exe))))
      (System/setProperty "baml.bridge.lib"
                          (str (.resolveSibling (.toPath (java.io.File. ^String exe)) "bridge_java.dll")))))
  (cond
    (= ["--memory-worker"] args) (memory-worker/-main)
    (= ["--check-baml"] args)
    (do
      (baml_sdk.Baml/ensure)
      (let [panic (baml_bridge.TypeRegistry/constructClass "baml.panics.SdkPanic" {"message" "probe"})]
        (when-not (= "probe" (.message ^baml_sdk.baml.panics.SdkPanic panic))
          (throw (IllegalStateException. "BAML panic decode failed")))))
    :else (apply desktop/-main args)))
