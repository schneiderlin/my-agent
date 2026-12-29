(ns windows.support
  (:refer-clojure :exclude [run!])
  (:require [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.nio.file Files LinkOption]
           [java.security MessageDigest]
           [java.util HexFormat]
           [java.util.concurrent TimeUnit]))

(def project (.getCanonicalFile (io/file "projects/my-agent-runner-windows")))
(def powershell (str (io/file (System/getenv "SystemRoot") "System32/WindowsPowerShell/v1.0/powershell.exe")))

(defn check [ok message]
  (when-not ok (throw (ex-info message {}))))

(defn sha [file]
  (let [digest (MessageDigest/getInstance "SHA-256")]
    (with-open [in (java.security.DigestInputStream. (io/input-stream file) digest)]
      (.transferTo in (java.io.OutputStream/nullOutputStream)))
    (.formatHex (HexFormat/of) (.digest digest))))

(defn put! [file text]
  (io/make-parents file)
  (spit file text :encoding "UTF-8"))

(defn- delete-tree! [^java.io.File file]
  ;; Windows creates protected junctions such as INetCache/Content.IE5.
  ;; Never descend into a reparse point, even if Java sees a directory.
  (try
    (let [attrs (Files/getAttribute (.toPath file) "dos:attributes"
                                    (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))]
      (when (= 0x10 (bit-and attrs 0x410))
        (doseq [child (.listFiles file)] (delete-tree! child))))
    (catch java.io.IOException _ nil))
  (.delete file))

(defn disposable! [f]
  (let [dir (.toFile (Files/createTempDirectory "agent-test-" (make-array java.nio.file.attribute.FileAttribute 0)))]
    (try (f dir)
         (finally
           (loop [attempt 0]
             (delete-tree! dir)
             ;; WebView2 can keep profile files open briefly after the host exits.
             (when (and (.exists dir) (< attempt 3))
               (Thread/sleep 400) (recur (inc attempt))))
           (when (.exists dir) (println "Locked test files remain:" (str dir)))))))

(defn start! [{:keys [cwd env]} args]
  (let [pb (doto (ProcessBuilder. ^java.util.List (mapv str args))
             (.directory cwd) (.redirectErrorStream true))]
    (when env (doto (.environment pb) (.clear) (.putAll env)))
    (.start pb)))

(defn run! [{:keys [timeout failure] :or {timeout 60} :as ctx} args]
  (let [p (start! ctx args)
        output (future (slurp (.getInputStream p) :encoding "UTF-8"))]
    (when-not (.waitFor p timeout TimeUnit/SECONDS)
      (.destroyForcibly p)
      (throw (ex-info (str "Timed out: " (first args)) {})))
    (let [out (deref output 5000 nil) code (.exitValue p)]
      (check (and out (if failure (and (not (zero? code)) (str/includes? out failure)) (zero? code)))
             (str (first args) " exited " code (when failure (str "; expected " failure)) "\n" out))
      (str/trim out))))

(defn ps! [ctx & args]
  (run! ctx (into [powershell "-NoProfile" "-NonInteractive" "-ExecutionPolicy" "Bypass"] args)))
