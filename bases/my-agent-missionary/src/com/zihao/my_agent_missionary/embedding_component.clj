(ns com.zihao.my-agent-missionary.embedding-component
  "Desktop-owned local component. No HTTP route accepts a channel, path or command."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [com.zihao.my-agent-missionary.embedding-worker :as worker])
  (:import [java.io ByteArrayOutputStream File InputStream OutputStream]
           [java.net HttpURLConnection URI]
           [java.nio.channels FileChannel]
           [java.nio.file Files LinkOption StandardCopyOption StandardOpenOption]
           [java.security DigestInputStream KeyFactory MessageDigest]
           [java.security.spec RSAPublicKeySpec X509EncodedKeySpec]
           [java.util Base64 HexFormat]
           [java.util.zip ZipInputStream]))

(defn- check [ok]
  (when-not ok (throw (ex-info "Invalid or unavailable embedding package" {:code :invalid_component}))))

(defn channel
  "Only the Desktop launcher supplies the installed resources and data roots."
  [resources data]
  (let [{:keys [enabled isolated publicKey publicKeySpki version source]}
        (json/read-str (slurp (io/file resources "desktop-channel.json") :encoding "UTF-8") :key-fn keyword)
        mac? (= "Mac OS X" (System/getProperty "os.name"))
        decode #(.decode (Base64/getDecoder) ^String %)
        _ (check (and (true? enabled) (boolean? isolated)
                      (if mac? (= "aarch64" (System/getProperty "os.arch"))
                        (and (.startsWith (System/getProperty "os.name") "Windows")
                             (= "amd64" (System/getProperty "os.arch"))))))
        spec (if mac? (X509EncodedKeySpec. (decode publicKeySpki))
               (let [[_ modulus exponent] (re-matches #"<RSAKeyValue><Modulus>([^<]+)</Modulus><Exponent>([^<]+)</Exponent></RSAKeyValue>" publicKey)]
                 (RSAPublicKeySpec. (BigInteger. 1 (decode modulus)) (BigInteger. 1 (decode exponent)))))]
    {:mode :local :isolated? isolated :source source :version version :directory (io/file data "components")
     :public-key (.generatePublic (KeyFactory/getInstance "RSA") spec)
     :platform (if mac? "macos" "windows") :arch (if mac? "arm64" "x64")}))

(defn- copy! [^InputStream in ^OutputStream out limit]
  (let [buffer (byte-array 65536)]
    (loop [total 0]
      (let [n (.read in buffer)]
        (if (neg? n) total
          (do (check (<= (+ total n) limit)) (.write out buffer 0 n) (recur (+ total n))))))))

(defn- fetch! [^URI uri out limit]
  (let [^HttpURLConnection c (.openConnection (.toURL uri))]
    (try
      (.setInstanceFollowRedirects c false)
      (.setConnectTimeout c 10000) (.setReadTimeout c 30000)
      (.setUseCaches c false) (.setRequestProperty c "Cache-Control" "no-store")
      (check (= 200 (.getResponseCode c)))
      (with-open [in (.getInputStream c)] (copy! in out limit))
      (finally (.disconnect c)))))

(defn- manifest [host]
  (let [out (ByteArrayOutputStream.)]
    (fetch! (URI/create (:source host)) out 1048576)
    (json/read-str (.toString out "UTF-8") :key-fn keyword)))

(defn- sha [file]
  (let [digest (MessageDigest/getInstance "SHA-256")]
    (with-open [in (DigestInputStream. (io/input-stream file) digest)]
      (.transferTo in (OutputStream/nullOutputStream)))
    (.formatHex (HexFormat/of) (.digest digest))))

(defn- executable [host] (if (= "windows" (:platform host)) "embedding-worker.exe" "embedding-worker"))

(defn- remove-tree! [^File root]
  (when (Files/exists (.toPath root) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))
    (with-open [paths (Files/walk (.toPath root) (make-array java.nio.file.FileVisitOption 0))]
      (doseq [path (reverse (iterator-seq (.iterator paths)))] (Files/delete path)))))

(defn- launch! [host dir item]
  (let [exe (executable host) names #{exe "model.onnx" "tokenizer.json"}]
    (check (and (not (Files/isSymbolicLink (.toPath (io/file dir))))
                (= names (set (.list (io/file dir))))))
    (doseq [file names]
      (let [f (io/file dir file)]
        (check (and (Files/isRegularFile (.toPath f) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))
                    (= (get-in item [:files (keyword file)]) (sha f))))))
    (let [home (io/file (.getParentFile (io/file dir)) (str "stage-" (random-uuid)))]
      (check (.mkdir home))
      (try
        (let [encoder (worker/open-bundle! dir home exe (:sha256 item))]
          (assoc encoder :stop! #(try ((:stop! encoder)) (finally (remove-tree! home)))))
        (catch Throwable t (remove-tree! home) (throw t))))))

(defn- active [pointer]
  (when (.isFile pointer)
    (check (and (not (Files/isSymbolicLink (.toPath pointer))) (<= (.length pointer) (+ 1048576 256))))
    (json/read-str (slurp pointer :encoding "UTF-8") :key-fn keyword)))

(defn- install! [{:keys [source platform arch public-key] :as host} root pointer]
  (let [item (worker/release host (manifest host))
        url (.resolve (URI/create source) (str "embedding-" (:version item) "-" platform "-" arch ".zip"))
        stage (io/file root (str "stage-" (random-uuid))) payload (io/file stage "bundle.zip")
        dir (io/file stage "worker") destination (io/file root (:sha256 item))
        exe (executable host)]
    (check (and (= (str url) (:url item)) (<= (:size item) (* 2 1024 1024 1024)) (.mkdir stage)))
    (try
      (when-not (.exists destination)
        (with-open [out (io/output-stream payload)]
          (check (= (:size item) (fetch! url out (:size item)))))
        (check (= (:sha256 item) (sha payload)))
        (worker/verify! public-key payload (:signature item))
        (check (.mkdir dir))
        (with-open [zip (ZipInputStream. (io/input-stream payload))]
          (loop [left #{exe "model.onnx" "tokenizer.json"} budget (* 3 1024 1024 1024)]
            (if-let [entry (.getNextEntry zip)]
              (let [name (.getName entry)]
                (check (contains? left name))
                (let [n (with-open [out (io/output-stream (io/file dir name))] (copy! zip out budget))]
                  (check (pos? n)) (recur (disj left name) (- budget n))))
              (check (empty? left)))))
        (when-not (= platform "windows") (check (.setExecutable (io/file dir exe) true true))))
      (let [new? (.exists dir) probe (launch! host (if new? dir destination) item)]
        ((:stop! probe))
        (let [latest (manifest host) next (io/file stage "active.json")]
          (check (= item (worker/release host latest)))
          (spit next (json/write-str {:envelope latest :version (:version host) :sha256 (:sha256 item)})
                :encoding "UTF-8")
          (when new? (Files/move (.toPath dir) (.toPath destination)
                                 (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE])))
          (Files/move (.toPath next) (.toPath pointer)
                      (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE StandardCopyOption/REPLACE_EXISTING]))
          (:version item)))
      (finally (remove-tree! stage)))))

(defn manage!
  "The host owns the component directory. An open Worker holds the installation lock until stop."
  [{:keys [mode confirmed? directory source isolated? platform arch] :as host} action]
  (check (and (= mode :local) (true? confirmed?) (#{["macos" "arm64"] ["windows" "x64"]} [platform arch])
              (#{:install :open :remove} action) (.isAbsolute (io/file directory))))
  (let [uri (URI/create source) root (io/file directory "embedding-v1") pointer (io/file root "active.json")]
    (check (and (.getHost uri) (nil? (.getUserInfo uri)) (nil? (.getQuery uri)) (nil? (.getFragment uri))
                (.endsWith (.getPath uri) "/manifest.json")
                (or (= "https" (.getScheme uri))
                    (and (true? isolated?) (= "127.0.0.1" (.getHost uri)) (= "http" (.getScheme uri))))
                (= (.getCanonicalFile root) (.getAbsoluteFile root))))
    (when (or (= action :install) (.isDirectory root))
      (when (= action :install) (.mkdirs root))
      (let [ch (FileChannel/open (.toPath (io/file root "install.lock"))
                                 (into-array java.nio.file.OpenOption [StandardOpenOption/CREATE StandardOpenOption/WRITE LinkOption/NOFOLLOW_LINKS]))
            held (volatile! false)]
        (try
          (check (.tryLock ch))
          (case action
            :install (try (install! host root pointer)
                          (catch clojure.lang.ExceptionInfo e
                            (when (= :component_withdrawn (:code (ex-data e)))
                              (let [{:keys [version sha256]} (active pointer)]
                                (when (and (= version (:version host)) (= sha256 (:sha256 (ex-data e))))
                                  (Files/deleteIfExists (.toPath pointer)))))
                            (throw e)))
            :remove (do (Files/deleteIfExists (.toPath pointer))
                        (doseq [f (.listFiles root) :when (re-matches #"[a-f0-9]{64}|stage-[a-f0-9-]{36}" (.getName f))]
                          (remove-tree! f)))
            :open (when-let [{:keys [envelope version sha256]} (active pointer)]
                    (let [item (worker/release host envelope)
                          _ (check (and (= version (:version host)) (= sha256 (:sha256 item))))
                          encoder (launch! host (io/file root (:sha256 item)) item)]
                      (vreset! held true)
                      (assoc encoder :stop! #(try ((:stop! encoder)) (finally (.close ch)))))))
          (finally (when-not @held (.close ch))))))))
