(ns com.zihao.my-agent-missionary.embedding-worker
  "One local, host-owned stdio process. No model paths or commands come from HTTP."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io])
  (:import [java.io DataInputStream DataOutputStream]
           [java.lang ProcessBuilder$Redirect]
           [java.lang.management ManagementFactory]
           [java.security MessageDigest Signature]
           [java.security.interfaces RSAPublicKey]
           [java.util Base64 Collections HexFormat LinkedHashMap]
           [java.util.concurrent TimeUnit]))

(defn- pmset [& args]
  (let [p (.start (ProcessBuilder. ^java.util.List (into ["/usr/bin/pmset" "-g"] args)))]
    (try
      (when (and (.waitFor p 1 TimeUnit/SECONDS) (zero? (.exitValue p)))
        (slurp (.getInputStream p)))
      (finally (.destroyForcibly p)))))

(defn- history-pause []
  (let [cpu (ManagementFactory/getOperatingSystemMXBean)
        sample (atom nil)]
    (fn []
      (let [now (System/nanoTime) previous @sample]
        (when (or (nil? previous) (> (- now (:at previous)) 15000000000))
          ;; No platform signal means no speculative history indexing. Live work still runs.
          (let [allow? (and (= "Mac OS X" (System/getProperty "os.name"))
                            (re-find #"'AC Power'" (or (pmset "batt") ""))
                            (re-find #"(?m)^\s*lowpowermode\s+0\s*$" (or (pmset) ""))
                            (re-find #"No thermal warning level" (or (pmset "therm") "")))]
            (reset! sample {:at now :paused? (not allow?)})))
        (or (:paused? @sample) (>= (.getCpuLoad ^com.sun.management.OperatingSystemMXBean cpu) 0.8))))))

(defn- launch! [directory home command]
  (let [builder (doto (ProcessBuilder. ^java.util.List command)
                  (.directory (io/file directory))
                  (.redirectError ProcessBuilder$Redirect/DISCARD))
        env (.environment builder)
        _ (doseq [k (vec (.keySet env)) :when (not (#{"SystemRoot" "WINDIR"} k))] (.remove env k))
        _ (doseq [k ["HOME" "TMPDIR" "TEMP" "TMP" "LOCALAPPDATA" "APPDATA" "USERPROFILE"]]
            (.put env k (.getAbsolutePath (io/file home))))
        process (.start builder)
        in (DataInputStream. (.getInputStream process))
        out (DataOutputStream. (.getOutputStream process))
        ;; Keep counts only. Neither user text nor authorization survives in the cache.
        counts (Collections/synchronizedMap
                 (proxy [LinkedHashMap] [256 0.75 true]
                   (removeEldestEntry [_] (> (.size ^LinkedHashMap this) 32768))))
        stop! (fn []
                ;; EOF lets a bundled runtime remove its unpacked libraries before exiting.
                (let [closing (future (try (.close out) (catch java.io.IOException _ nil)))]
                  (when-not (.waitFor process 2 TimeUnit/SECONDS)
                    (with-open [children (.descendants process)]
                      (doseq [child (iterator-seq (.iterator children))] (.destroyForcibly ^java.lang.ProcessHandle child)))
                    (.destroyForcibly process) (.waitFor process 2 TimeUnit/SECONDS))
                  (future-cancel closing) (.clear counts)))
        exchange (fn [op text]
                   (let [id (str (random-uuid))
                         payload (.getBytes (json/write-str {:protocol 1 :id id :op op :text text} :escape-unicode false) "UTF-8")]
                     (when (> (alength payload) 4194304) (throw (ex-info "Embedding request too large" {})))
                     (.writeInt out (alength payload)) (.write out payload) (.flush out)
                     (let [size (.readInt in)]
                       (when-not (<= 1 size 32768) (throw (ex-info "Bad embedding frame" {})))
                       (let [buffer (byte-array size)
                             _ (.readFully in buffer)
                             reply (json/read-str (String. buffer "UTF-8"))
                             value (get reply "value")]
                         (when-not (and (= id (get reply "id")) (= 1 (get reply "protocol"))
                                        (case op
                                          :hello (= "granite-311m-r2:4439955993:cls384" value)
                                          :count (pos-int? value)
                                          :encode (and (vector? value) (= 384 (count value)) (every? number? value))))
                           (throw (ex-info "Incompatible embedding response" {})))
                         value))))
        request (fn [op text]
                  (locking process
                    (when-not (.isAlive process) (throw (ex-info "Embedding worker unavailable" {})))
                    (let [task (future (exchange op text))]
                      (try (or (deref task (if (= :hello op) 60000 10000) nil)
                               (throw (ex-info "Embedding worker timed out" {})))
                           (catch Throwable e (stop!) (future-cancel task) (throw e))))))]
    {:generation (str (request :hello "") ":chunks-v1")
     :paused? (history-pause)
     :token-count (fn [^String text]
                    (let [key (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") (.getBytes text "UTF-8")))]
                      (or (.get counts key)
                          (let [n (request :count text)] (.put counts key n) n))))
     :encode (partial request :encode) :stop! stop!}))

(defn verify! [^RSAPublicKey public-key in signature]
  (let [verifier (doto (Signature/getInstance "SHA256withRSA") (.initVerify public-key))
        buf (byte-array 65536)]
    (with-open [stream (io/input-stream in)]
      (loop []
        (let [n (.read stream buf)]
          (when (pos? n) (.update verifier buf 0 n) (recur)))))
    (when-not (.verify verifier (.decode (Base64/getDecoder) ^String signature))
      (throw (ex-info "Invalid component signature" {})))))

(defn release [{:keys [mode confirmed? public-key source version platform arch]} envelope]
  (when-not (and (= mode :local) (true? confirmed?) (instance? RSAPublicKey public-key)
                 (>= (.bitLength (.getModulus ^RSAPublicKey public-key)) 3072)
                 (every? string? [source version platform arch]))
    (throw (ex-info "Local confirmed component required" {})))
  (let [body (.decode (Base64/getDecoder) ^String (:body envelope))
        _ (verify! public-key body (:signature envelope))
        manifest (json/read-str (String. ^bytes body "UTF-8") :key-fn keyword)
        now (quot (System/currentTimeMillis) 1000)
        matches (filter #(= [version platform arch] ((juxt :version :platform :arch) %)) (:releases manifest))
        release (first matches) item (:embedding release)]
    (when-not (and (= ["my-agent-desktop" "stable" source] ((juxt :product :channel :source) manifest))
                   (< now (:expires manifest) (inc (+ now (* 31 86400))))
                   (= 1 (count matches)) (boolean? (:yanked release)) (= 1 (:protocol item))
                   (re-matches #"[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}" (or (:version item) ""))
                   (pos-int? (:size item)) (re-matches #"[a-f0-9]{64}" (or (:sha256 item) "")))
      (throw (ex-info "Component does not match this host" {})))
    (when (:yanked release)
      (throw (ex-info "Component withdrawn" {:code :component_withdrawn :sha256 (:sha256 item)})))
    item))

(defn open!
  "The rehearsal interpreter runs the exact verified script bytes."
  [{:keys [directory python public-key] :as host} envelope ^bytes script]
  (let [item (release host envelope)]
    (when-not (and (.isAbsolute (io/file python)) (<= 1 (alength script) 16384)
                   (= (alength script) (:size item))
                   (= (:sha256 item) (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") script))))
      (throw (ex-info "Unexpected script" {})))
    (verify! public-key script (:signature item))
    (update (launch! directory directory [python "-IB" "-c" (String. script "UTF-8")])
            :generation str ":" (:sha256 item))))

(defn open-bundle! [dir home executable digest]
  (update (launch! dir home [(.getAbsolutePath (io/file dir executable))]) :generation str ":" digest))
