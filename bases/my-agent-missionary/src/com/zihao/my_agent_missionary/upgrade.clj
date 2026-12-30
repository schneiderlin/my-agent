(ns com.zihao.my-agent-missionary.upgrade
  "Exclusive instance access and data generation checks, independent of the executable."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [datalevin.core :as d])
  (:import [java.nio.channels FileChannel]
           [java.nio.file Files LinkOption StandardCopyOption StandardOpenOption]))

(defn recovery [root program generation]
  (let [marker (io/file root "datalevin-only.edn")
        path (.toPath marker) no-links (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])]
    (cond
      (Files/notExists path no-links)
      (case program
        :sqlite (if (every? #(Files/notExists (.toPath (io/file root %)) no-links) ["data.mdb" "VERSION" "dtlv"])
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

(defn instance-lock! [dir] (lock! (sibling dir ".instance.lock")))

(defn exclusive-host! [dir start!]
  (let [ch (instance-lock! dir)]
    (try
      (let [host (start!) stop (delay (try ((:shutdown! host)) (finally (.close ch))))]
        (assoc host :shutdown! #(force stop)))
      (catch Throwable e (.close ch) (throw e)))))

(defn require-admission! [{:keys [data-dir generation update-probe?]}]
  (let [work (sibling data-dir ".cutover")
        released (:generation (read-state (io/file work "released.edn")))]
    (ensure! (and (not update-probe?) (or (nil? generation) (= generation released))
                  (= :new-only (recovery data-dir :datalevin released))
                  (Files/notExists (.toPath (io/file work "pending.edn")) (into-array LinkOption [LinkOption/NOFOLLOW_LINKS]))
                  (= released (:generation (read-state (io/file work "committed.edn"))))))
    released))

(defn desktop-store [dir]
  ;; The pointer is the commit point. Old Desktop versions also recognize it
  ;; and refuse to write stale SQLite data after a downgrade.
  (let [nested (io/file dir "dtlv") marker (io/file dir "datalevin-only.edn")
        no-links (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])
        absent? #(Files/notExists (.toPath %) no-links)
        {:keys [generation layout store]} (when-not (absent? marker) (read-state marker))]
    (cond
      (= :dtlv layout)
      (let [target (io/file nested (str generation))]
        (ensure! (and (= :datalevin store) (uuid? generation)
                      (Files/isDirectory (.toPath nested) no-links) (Files/isDirectory (.toPath target) no-links)
                      (every? #(let [p (.toPath (io/file target %))]
                                 (and (Files/isRegularFile p no-links) (pos? (Files/size p)))) ["data.mdb" "VERSION"])))
        {:data-dir target :desktop-generation generation})

      (or (not (absent? marker)) (not (absent? (sibling dir ".cutover")))
          (some #(not (absent? (io/file dir %))) ["data.mdb" "VERSION" "lock.mdb"]))
      {:data-dir dir :generation (require-admission! {:data-dir dir})}

      :else (do (ensure! (or (absent? nested)
                             (and (Files/isDirectory (.toPath nested) no-links)
                                  (Files/isRegularFile (.toPath (io/file nested "unpublished")) no-links))))
                nil))))

(defn publish! [dir generation]
  (let [marker (io/file dir "datalevin-only.edn") tmp (io/file dir (str generation ".tmp"))]
    (with-open [out (java.io.FileOutputStream. tmp)]
      (.write out (.getBytes (pr-str {:store :datalevin :layout :dtlv :generation generation}) "UTF-8"))
      (.sync (.getFD out)))
    (Files/move (.toPath tmp) (.toPath marker)
                (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE StandardCopyOption/REPLACE_EXISTING]))
    (Files/deleteIfExists (.toPath (io/file dir "dtlv" "unpublished")))))

(defn verify-store! [db {:keys [generation desktop-generation]}]
  (let [main (d/entity db [:store/key :main])]
    (if desktop-generation
      (ensure! (= desktop-generation (:store/desktop-generation main)))
      (ensure! (and (uuid? generation) (= generation (get-in main [:store/import-manifest :binding :generation])))))))
