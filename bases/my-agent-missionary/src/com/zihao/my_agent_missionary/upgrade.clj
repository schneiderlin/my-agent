(ns com.zihao.my-agent-missionary.upgrade
  "Exclusive instance admission, frozen conversion and recovery."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [datalevin.core :as d])
  (:import [java.nio.channels FileChannel]
           [java.nio.file Files LinkOption StandardOpenOption]
           [java.security DigestInputStream MessageDigest]
           [java.util HexFormat]))

(defn- inventory [root destination]
  (let [base (.toPath (io/file root)) links (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])]
    (with-open [paths (Files/walk base (make-array java.nio.file.FileVisitOption 0))]
      (into (sorted-map)
            (for [path (iterator-seq (.iterator paths))
                  ;; Closing another descriptor for a POSIX lock file can release our lock.
                  :when (not (and (= path (.resolve base "desktop.lock"))
                                  (Files/isRegularFile path links) (zero? (Files/size path))))]
              (let [name (str (.relativize base path))
                    dir? (Files/isDirectory path links)]
              (when-not (or dir? (Files/isRegularFile path links))
                (throw (ex-info "Unsupported snapshot entry" {})))
              (when destination
                (Files/copy path (.resolve destination name) (into-array java.nio.file.CopyOption
                                                              [LinkOption/NOFOLLOW_LINKS java.nio.file.StandardCopyOption/COPY_ATTRIBUTES])))
              [name (if dir? :directory
                      (let [digest (MessageDigest/getInstance "SHA-256")]
                        (with-open [in (DigestInputStream. (io/input-stream (.toFile path)) digest)]
                          (.transferTo in (java.io.OutputStream/nullOutputStream))
                          (.formatHex (HexFormat/of) (.digest digest)))))]))))))

(defn rehearse!
  "Use an already frozen offline copy. The workspace lock does not stop an online writer."
  [source-copy workspace convert!]
  (let [source (.getCanonicalFile (io/file source-copy)) work (.getCanonicalFile (io/file workspace))
        backup (.toPath (io/file work "backup")) restored (.toPath (io/file work "restored"))]
    (when-not (and (.isDirectory source) (.isDirectory work) (empty? (.list work))
                   (not (.startsWith (.toPath work) (.toPath source)))
                   (not (Files/isSymbolicLink (.toPath (io/file source-copy)))))
      (throw (ex-info "Separate empty rehearsal directory required" {})))
    (with-open [channel (FileChannel/open (.toPath (io/file work "rehearsal.lock"))
                          (into-array java.nio.file.OpenOption [StandardOpenOption/CREATE_NEW StandardOpenOption/WRITE]))
                lock (.tryLock channel)]
      (when-not lock (throw (ex-info "Rehearsal busy" {})))
      (let [before (inventory source backup)]
        (when-not (= before (inventory (.toFile backup) restored) (inventory (.toFile restored) nil))
          (throw (ex-info "Snapshot restore mismatch" {})))
        (let [staging (io/file work "unverified")
              result (convert! (.toFile restored) staging)]
          (when-not (= before (inventory source nil) (inventory (.toFile backup) nil))
            (throw (ex-info "Source changed; discard candidate" {})))
          (Files/move (.toPath staging) (.toPath (io/file work "candidate"))
                      (into-array java.nio.file.CopyOption [java.nio.file.StandardCopyOption/ATOMIC_MOVE]))
          result)))))

(defn recovery [root program generation]
  (let [marker (io/file root "datalevin-only.edn")
        path (.toPath marker) no-links (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])]
    (cond
      (Files/notExists path no-links)
      (case program
        :sqlite (if (every? #(Files/notExists (.toPath (io/file root %)) no-links) ["data.mdb" "VERSION"])
                  :legacy :maintenance)
        :datalevin :verify
        :maintenance)
      (not (Files/isRegularFile path no-links)) :maintenance
      :else
      (try
        (let [state (edn/read-string (str "[" (slurp marker) "\n]"))]
          (if (and (= :datalevin program) (uuid? generation)
                   (every? #(let [f (io/file root %)] (and (Files/isRegularFile (.toPath f) no-links) (pos? (.length f))))
                           ["data.mdb" "VERSION"])
                   (= [{:store :datalevin :generation generation}] state))
            :new-only :maintenance))
        (catch Exception _ :maintenance)))))

(defn- sibling [dir suffix] (io/file (str (.getCanonicalPath (io/file dir)) suffix)))

(defn require-legacy! [dir]
  (when-not (and (Files/notExists (.toPath (sibling dir ".cutover")) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))
                 (= :legacy (recovery dir :sqlite nil)))
    (throw (ex-info "Cannot start SQLite on a converted or ambiguous instance" {:code :maintenance}))))

(defn- ensure! [ok]
  (when-not ok (throw (ex-info "Upgrade requires maintenance" {:code :maintenance}))))

(defn- lock! [file]
  (io/make-parents file)
  (let [ch (FileChannel/open (.toPath file) (into-array java.nio.file.OpenOption
                                             [StandardOpenOption/CREATE StandardOpenOption/WRITE LinkOption/NOFOLLOW_LINKS]))]
    (try (ensure! (.tryLock ch)) ch (catch Throwable e (.close ch) (throw e)))))

(defn- read-state [file]
  (ensure! (Files/isRegularFile (.toPath file) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])))
  (let [records (edn/read-string (str "[" (slurp file) "\n]"))]
    (ensure! (= 1 (count records))) (first records)))

(defn- stamp! [file value]
  (let [parent (.getParentFile file) tmp (io/file parent (str (random-uuid) ".tmp"))]
    (with-open [out (java.io.FileOutputStream. tmp)]
      (.write out (.getBytes (pr-str value) "UTF-8")) (.sync (.getFD out)))
    (Files/move (.toPath tmp) (.toPath file) (into-array java.nio.file.CopyOption [java.nio.file.StandardCopyOption/ATOMIC_MOVE]))
    (with-open [dir (FileChannel/open (.toPath parent) (make-array java.nio.file.OpenOption 0))] (.force dir true))))

(defn- fingerprint [file]
  (ensure! (and file (.isDirectory (io/file file)) (seq (.list (io/file file)))))
  (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256")
                                    (.getBytes (pr-str (inventory file nil)) "UTF-8"))))

(defn running-program! [root]
  ;; Verify the launcher, not a caller-supplied path to an unrelated release.
  (ensure! root)
  (let [base (.toPath (.getCanonicalFile (io/file root)))
        entries (if (= "runtime" (System/getProperty "org.graalvm.nativeimage.imagecode"))
                  [(.. (java.lang.ProcessHandle/current) info command orElseThrow)]
                  (.split (System/getProperty "java.class.path") java.io.File/pathSeparator))]
    (ensure! (and (seq entries) (every? #(.startsWith (.toPath (.getCanonicalFile (io/file %))) base) entries)))
    (.toFile base)))

(defn exclusive-host! [dir start!]
  (let [ch (lock! (sibling dir ".instance.lock"))]
    (try
      (let [host (start!) stop (delay (try ((:shutdown! host)) (finally (.close ch))))]
        (assoc host :shutdown! #(force stop)))
      (catch Throwable e (.close ch) (throw e)))))

(defn admission [dir]
  (read-state (io/file (sibling dir ".cutover") "released.edn")))

(defn- prepared! [work {:keys [program-dir] :as config}]
  (let [{:keys [path binding] :as record} (read-state (io/file work "prepared.edn"))
        generation (:generation binding)]
    (ensure! (and program-dir (= path (.getCanonicalPath (io/file program-dir)))
                  (uuid? generation) (= generation (get config :generation generation))))
    record))

(defn- require-committed! [work {:keys [data-dir program-dir update-probe?]} binding]
  (ensure! (and (not update-probe?) (= :new-only (recovery data-dir :datalevin (:generation binding)))
                (Files/notExists (.toPath (io/file work "pending.edn")) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))
                (= binding (read-state (io/file work "committed.edn"))
                   {:generation (:generation binding) :program (fingerprint program-dir)}))))

(defn require-admission! [{:keys [data-dir generation] :as config}]
  (let [work (sibling data-dir ".cutover") binding (:binding (prepared! work config))]
    (ensure! (and generation (= binding (admission data-dir))))
    (require-committed! work config binding)
    binding))

(defn verify-store! [db binding]
  (ensure! (= binding (:binding (:store/import-manifest (d/entity db [:store/key :main]))))))

(defn- move! [from to]
  (ensure! (Files/notExists (.toPath to) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])))
  (Files/move (.toPath from) (.toPath to) (into-array java.nio.file.CopyOption [java.nio.file.StandardCopyOption/ATOMIC_MOVE]))
  (doseq [parent (distinct (map #(.getParentFile %) [from to]))]
    (with-open [ch (FileChannel/open (.toPath parent) (make-array java.nio.file.OpenOption 0))] (.force ch true))))

(defn- copy! [src dst]
  (let [hashes (inventory src (.toPath dst))]
    (ensure! (= hashes (inventory dst nil))) hashes))

(defn- independent! [source target]
  (doseq [file (.listFiles source)
          :when (not (re-matches #"(?:(?:server|accounts|models)\.sqlite(?:-wal|-shm|-journal)?|desktop\.lock)" (.getName file)))]
    (copy! file (io/file target (.getName file)))))

(defn convert!
  "With both hosts stopped, keep the old release and data intact until the last verified rename."
  [{:keys [data-dir program-dir next-program]}]
  (let [[data program next] (mapv #(.getCanonicalFile (io/file %)) [data-dir program-dir next-program])
        work (sibling data ".cutover") generation (random-uuid)
        binding {:generation generation :program (fingerprint next)}
        restored (io/file work "restored") stage (io/file work "stage")]
    (doseq [a [data program next work] b [data program next work] :when (not (identical? a b))]
      (ensure! (not (.startsWith (.toPath a) (.toPath b)))))
    (ensure! (and (.isDirectory data) (.isDirectory program) (not (.exists (io/file data "import-pending")))))
    (with-open [_instance (lock! (sibling data ".instance.lock"))
                _desktop (let [file (io/file data "desktop.lock")]
                           (if (.exists file)
                             (do (ensure! (zero? (.length file))) (lock! file))
                             (reify java.io.Closeable (close [_]))))]
      (require-legacy! data)
      (ensure! (seq (.list program)))
      (let [backup (io/file work "backup") old (io/file work "program-backup")
            hashes (inventory data nil) build (inventory program nil)
            record {:binding binding :data hashes :program build :path (str program)}]
        (ensure! (.mkdir work))
        (stamp! (io/file work "prepared.edn") record)
        (stamp! (io/file work "pending.edn") binding)
        (ensure! (= hashes (copy! data backup)))
        (ensure! (= build (copy! program old)))
        (ensure! (= hashes (copy! backup restored)))
        (ensure! (= build (copy! old (io/file work "restored-program"))))
        (let [result ((requiring-resolve 'com.zihao.my-agent-missionary.candidate/convert!) restored stage binding)]
          (when (seq (:blockers result)) (throw (ex-info "Unsettled work" {:blockers (:blockers result)}))))
        (independent! backup stage)
        (stamp! (io/file stage "datalevin-only.edn") {:store :datalevin :generation generation})
        (copy! next (io/file work "next"))
        (ensure! (and (= hashes (inventory data nil) (inventory backup nil)) (= build (inventory program nil))
                      (= (:program binding) (fingerprint (io/file work "next")))))
        (move! program (io/file work "previous-program"))
        (move! (io/file work "next") program)
        (move! data (io/file work "previous"))
        (move! stage data)
        (ensure! (and (= hashes (inventory (io/file work "previous") nil))
                      (= build (inventory (io/file work "previous-program") nil))
                      (= (:program binding) (fingerprint program))
                      (= :new-only (recovery data :datalevin generation))))
        ;; Committing consumes the only proof that rollback is still safe.
        (ensure! (= binding (read-state (io/file work "pending.edn"))))
        (move! (io/file work "pending.edn") (io/file work "committed.edn"))
        (stamp! (io/file work "released.edn") binding)
        binding))))

(defn recover! [{:keys [data-dir program-dir] :as config}]
  (let [data (.getCanonicalFile (io/file data-dir)) program (.getCanonicalFile (io/file program-dir))
        work (sibling data ".cutover")]
    (with-open [_instance (lock! (sibling data ".instance.lock"))]
      (let [{:keys [binding] :as record} (prepared! work config)]
        (if (every? #(Files/notExists (.toPath (io/file work %)) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))
                    ["committed.edn" "released.edn"])
          (do
            (ensure! (= binding (read-state (io/file work "pending.edn"))))
            (doseq [[current previous hashes] [[data "previous" (:data record)] [program "previous-program" (:program record)]]
                    :let [prior (io/file work previous)]]
              (ensure! (= hashes (inventory (if (.exists prior) prior current) nil)))
              (when (.exists prior)
                (when (.exists current) (move! current (io/file work (str previous "-rejected"))))
                (move! prior current)))
            (move! work (sibling data (str ".aborted-" (:generation binding)))) :legacy)
          (let [release (io/file work "released.edn")
                missing? (Files/notExists (.toPath release) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))]
            (require-committed! work config binding)
            (when-not missing? (ensure! (= binding (admission data))))
            ;; A release marker cannot prove which store is now in the data directory.
            (let [store ((requiring-resolve 'com.zihao.my-agent-missionary.candidate/open!) {:target data})]
              (try (verify-store! @(:conn store) binding)
                   (finally ((:shutdown! store)))))
            (when missing? (stamp! release binding))
            :new-only))))))

(defn -main [action config-file]
  (let [config (read-state (io/file config-file))]
    (try (prn (case action "convert" (do (running-program! (:next-program config)) (convert! config))
                           "recover" (recover! config)))
         (finally (shutdown-agents)))))
