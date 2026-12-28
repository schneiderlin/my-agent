(require '[clojure.java.io :as io] '[clojure.string :as str])

(let [[dest kondo extra-modules] *command-line-args*
      win? (str/starts-with? (System/getProperty "os.name") "Windows")
      exe (if win? ".exe" "")
      run! (fn [& args]
             (let [p (.start (.inheritIO (ProcessBuilder. (mapv str args))))]
               (when-not (zero? (.waitFor p)) (throw (ex-info "Packaging failed" {:args args})))))
      jdk #(io/file (System/getProperty "java.home") "bin" (str % exe))
      jars (filter #(str/ends-with? % ".jar") (str/split (System/getProperty "java.class.path")
                                                          (re-pattern java.io.File/pathSeparator)))
      native (io/file dest (str "clj-kondo" exe))]
  (assert (= "21.0.12.1" (System/getProperty "java.version")) "Use the pinned Corretto 21.0.12.1 JDK")
  (assert (str/includes? (slurp (.getInputStream (.start (ProcessBuilder. [kondo "--version"])))) "2026.08.04"))
  (.mkdirs (io/file dest "lib"))
  (.mkdirs (io/file "classes"))
  (run! (jdk "javac") "-d" "classes" "java/JavaFacts.java")
  (binding [*compile-path* "classes"] (compile 'code-intelligence.main))
  (run! (jdk "jar") "cf" (io/file dest "worker.jar") "-C" "classes" ".")
  (doseq [jar jars] (io/copy (io/file jar) (io/file dest "lib" (.getName (io/file jar)))))
  (io/copy (io/file kondo) native)
  (.setExecutable native true)
  (spit (io/file dest "NOTICE.txt")
        (str "clj-kondo 2026.08.04 (EPL-1.0): https://github.com/clj-kondo/clj-kondo/tree/v2026.08.04\n"
             "Amazon Corretto: see runtime/legal. JVM libraries (original jars with notices):\n"
             (str/join "\n" (map #(.getName (io/file %)) jars))))
  (run! (jdk "jlink") "--add-modules"
        (str "jdk.compiler,java.management,java.sql,java.naming,jdk.unsupported,jdk.zipfs,java.net.http,java.desktop,java.security.jgss"
             (when (seq extra-modules) (str "," extra-modules)))
        "--strip-debug" "--no-header-files" "--no-man-pages" "--output" (io/file dest "runtime")))
(shutdown-agents)
