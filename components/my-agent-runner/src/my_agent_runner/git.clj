(ns my-agent-runner.git
  (:require [clojure.string :as str])
  (:import [java.io File]
           [java.nio.charset StandardCharsets]
           [java.util.concurrent TimeUnit]))

(defn run-bounded [^File directory args limit]
  (let [builder (doto (ProcessBuilder. (into ["git" "--no-pager" "-c" "core.fsmonitor=false"] args))
                  (.directory directory)
                  (.redirectError java.lang.ProcessBuilder$Redirect/DISCARD))
        env (.environment builder)
        _ (.clear env)
        _ (.putAll env (into {"GIT_OPTIONAL_LOCKS" "0"}
                            (remove (fn [[k _]] (str/starts-with? k "GIT_")))
                            (System/getenv)))
        process (.start builder)
        output (future (with-open [stream (.getInputStream process)]
                         (.readNBytes stream (inc limit))))]
    (try
      ;; All queries are non-interactive, including hashing the empty tree on stdin.
      (.close (.getOutputStream process))
      (let [bytes (deref output 3000 nil)]
        (cond
          (nil? bytes) (throw (ex-info "Git timed out" {}))
          (> (alength bytes) limit) {:too-large? true}
          (.waitFor process 1 TimeUnit/SECONDS)
          {:exit (.exitValue process) :text (String. bytes StandardCharsets/UTF_8)}
          :else (throw (ex-info "Git timed out" {}))))
      (finally
        (when (.isAlive process) (.destroyForcibly process))
        (future-cancel output)))))

(defn run [directory args]
  (run-bounded directory args (* 512 1024)))
