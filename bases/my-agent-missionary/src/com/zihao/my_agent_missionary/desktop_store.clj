(ns com.zihao.my-agent-missionary.desktop-store
  "Desktop holds desktop.lock throughout selection, conversion and publication."
  (:require [clojure.java.io :as io]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.my-agent-missionary.backup :as backup]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [datalevin.core :as d]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files LinkOption StandardCopyOption]))

(defn- copy! [^java.io.File src ^java.io.File dst]
  (let [path (.toPath src) opts (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])]
    (cond
      (Files/isDirectory path opts)
      (do (Files/createDirectory (.toPath dst) (make-array java.nio.file.attribute.FileAttribute 0))
          (with-open [files (Files/newDirectoryStream path)]
            (doseq [^java.nio.file.Path file files] (copy! (.toFile file) (io/file dst (str (.getFileName file)))))))
      (Files/isRegularFile path opts)
      (Files/copy path (.toPath dst) (into-array java.nio.file.CopyOption [LinkOption/NOFOLLOW_LINKS]))
      :else (throw (ex-info "Unsafe Desktop snapshot entry" {})))))

(defn- snapshot! [dir source]
  ;; Copy journals too. SQLite may recover or create shared-memory files only
  ;; on the private copy, never on the user's previous release.
  (let [names (or (.list (io/file dir)) (throw (ex-info "Cannot inspect Desktop data" {})))
        entries (filter #(re-matches #"(?:server|accounts|models)\.sqlite(?:-wal|-journal)?|server-users|import-pending" %) names)]
    (when (seq entries)
      (doseq [name entries] (copy! (io/file dir name) (io/file source name)))
      (backup/recover! source)
      (doseq [name ["server.sqlite" "accounts.sqlite" "models.sqlite"]]
        (let [file (io/file source name)]
          (when-not (and (.isFile file) (pos? (.length file)))
            (throw (ex-info "Incomplete SQLite profile" {:file name})))
          (with-open [db (jdbc/get-connection {:dbtype "sqlite" :dbname (str file)})]
            (when-not (= [["ok"]] (mapv (comp vec vals) (jdbc/execute! db ["PRAGMA quick_check"])))
              (throw (ex-info "SQLite integrity check failed" {:file name}))))))
      source)))

(defn- archive! [source archive existing]
  ;; The v1 portable format is decoded by the SQLite importer in a temporary
  ;; profile. Only the local identity, never credentials from the file, is used.
  (let [{:keys [conn shutdown!]} (candidate/open! {:target (:data-dir existing)})
        [uid rid] (try (upgrade/verify-store! @conn existing)
                       (let [c (:store/local-credential (d/entity @conn [:store/key :main]))]
                         [(:user/id (:credential/user c)) (:runner/id (:credential/runner c))])
                       (finally (shutdown!)))
        host (server/open! {:data-dir source :origin "http://127.0.0.1:1" :store :sqlite})]
    (try
      (account/local-start! (:accounts host))
      (jdbc/with-transaction [tx (:db (:accounts host))]
        (jdbc/execute! tx ["UPDATE account_users SET user_id=?" uid])
        (jdbc/execute! tx ["UPDATE account_runners SET user_id=?,runner_id=?" uid rid])
        (jdbc/execute! tx ["UPDATE account_credentials SET user_id=?,runner_id=?" uid rid])
        (jdbc/execute! tx ["DELETE FROM account_grants"]))
      (finally ((:shutdown! host))))
    (backup/import! source archive)
    (backup/accept! source)
    source))

(defn prepare! [dir archive]
  (let [existing (upgrade/desktop-store dir)]
    (if (and existing (not archive)) existing
      (with-open [_ (upgrade/instance-lock! dir)]
        (when-not (= existing (upgrade/desktop-store dir))
          (throw (ex-info "Desktop store changed during startup" {})))
        (let [generation (random-uuid) parent (io/file dir "dtlv") target (io/file parent (str generation))
              work (.toFile (Files/createTempDirectory (.toPath (io/file dir)) ".prepare-"
                              (make-array java.nio.file.attribute.FileAttribute 0)))
              source (io/file work "source") stage (io/file work "store")]
          (try
            (Files/createDirectory (.toPath source) (make-array java.nio.file.attribute.FileAttribute 0))
            (let [frozen (if archive (archive! source archive existing) (snapshot! dir source))]
              (candidate/prepare-desktop! frozen stage generation))
            (when (.mkdir parent) (spit (io/file parent "unpublished") ""))
            (Files/move (.toPath stage) (.toPath target) (into-array StandardCopyOption [StandardCopyOption/ATOMIC_MOVE]))
            (when-not archive (upgrade/publish! dir generation))
            {:data-dir target :desktop-generation generation}
            (finally (doseq [f (reverse (file-seq work))] (io/delete-file f)))))))))

(defn probe! [dir]
  (let [local (.getParentFile (io/file dir)) trial (io/file local "probe-server")]
    (when-not (and (.isFile (io/file (.getParentFile local) "desktop-update-probe.marker")) (.mkdir trial))
      (throw (ex-info "Expected an isolated update snapshot" {})))
    (let [store (prepare! dir nil)
          {:keys [conn shutdown!]} (candidate/open! {:target (:data-dir store)})]
      (try (upgrade/verify-store! @conn store) (finally (shutdown!))))
    ;; Recover no sessions or timers from the snapshot while testing the new binary.
    (assoc (prepare! trial nil) :desktop-root trial)))
