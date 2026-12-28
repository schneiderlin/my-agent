(ns com.zihao.agent-graph.store
  "Account files used by the SQLite server and by the Datalevin migration.
   Serialize access to avoid reading partially appended assertions."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-graph.fold :as fold]
            [com.zihao.agent-graph.merge :as merge]
            [com.zihao.agent-graph.wire :as wire])
  (:import [java.io File]
           [java.nio.charset StandardCharsets]
           [java.nio.file AtomicMoveNotSupportedException CopyOption Files
            OpenOption StandardCopyOption StandardOpenOption]
           [java.nio.file.attribute FileAttribute]))

(def ^:private user-id-pattern
  "Account ids reach this namespace from HTTP identity. The folder name is the
   id, so it must not be able to leave the store root."
  #"[A-Za-z0-9_-]+")

(def ^:private family
  {:nodes "nodes.jsonl"
   :chains "chains.jsonl"
   :coverage "coverage.jsonl"
   :session-checkpoints "sessions.jsonl"
   :sources "sources.json"
   :format "format.json"})

(def ^:private appendable
  "Families that grow by one assertion or entry per line."
  [:nodes :chains :coverage :session-checkpoints])

(defn- fail!
  [code message]
  (throw (ex-info message {:code code})))

(defmacro ^{:private true :clj-kondo/lint-as 'clojure.core/locking} with-lock
  "Run body under the store's single gate.

   One gate per store instance, for readers as well as writers: an append is one
   small write, but a reader can still observe it mid-line."
  [store & body]
  `(let [lock# (:lock ~store)] (locking lock# ~@body)))

(defn- user-id!
  [user-id]
  (when-not (and (string? user-id) (re-matches user-id-pattern user-id))
    (fail! :invalid_user_id "A graph folder needs a plain account id"))
  user-id)

(defn service
  "One store over `root`, the directory that holds every account's folder. The
   caller owns that root; this namespace never creates anything above it."
  [root]
  (when-not (or (instance? File root) (string? root) (instance? java.nio.file.Path root))
    (fail! :invalid_store_root "A graph store needs a root directory"))
  {:root (io/file root) :lock (Object.) :generation (str (random-uuid)) :versions (atom {})})

(defn revision [store user-id]
  (with-lock store
    (str (:generation store) ":" (get @(:versions store) (user-id! user-id) 0))))

(defn- changed! [store user-id]
  (swap! (:versions store) update user-id (fnil inc 0)))

(defn graph-directory
  "The account's `graph` folder. Reading the path has no side effect."
  [store user-id]
  (io/file (:root store) (user-id! user-id) "graph"))

(defn- ensure-directory!
  [store user-id]
  (let [directory (graph-directory store user-id)]
    (when-not (.isDirectory directory)
      (Files/createDirectories (.toPath directory) (make-array FileAttribute 0)))
    directory))

(defn- path
  [store user-id family-key]
  (io/file (graph-directory store user-id) (get family family-key)))

(defn- read-text
  "A family file's text, or nil when it does not exist."
  [^File file]
  (when (.isFile file)
    (String. (Files/readAllBytes (.toPath file)) StandardCharsets/UTF_8)))

(defn- write-atomically!
  "Replace a file with `text` through a sibling temporary file, so a reader never
   sees a half-written document and a crash never truncates the family."
  [^File file ^String text]
  (let [directory (.toPath (.getParentFile file))
        temporary (Files/createTempFile directory ".agent-graph-" ".tmp"
                                       (make-array FileAttribute 0))]
    (try
      (Files/write temporary (.getBytes text StandardCharsets/UTF_8)
                   (into-array OpenOption [StandardOpenOption/TRUNCATE_EXISTING
                                           StandardOpenOption/WRITE]))
      (try
        (Files/move temporary (.toPath file)
                    (into-array CopyOption [StandardCopyOption/REPLACE_EXISTING
                                            StandardCopyOption/ATOMIC_MOVE]))
        (catch AtomicMoveNotSupportedException _
          (Files/move temporary (.toPath file)
                      (into-array CopyOption [StandardCopyOption/REPLACE_EXISTING]))))
      file
      (finally
        (Files/deleteIfExists temporary)))))

(defn- append-line!
  [store user-id family-key value]
  (ensure-directory! store user-id)
  (let [file (path store user-id family-key)]
    (Files/write (.toPath file)
                 (.getBytes (str (wire/encode-line value) "\n") StandardCharsets/UTF_8)
                 (into-array OpenOption [StandardOpenOption/CREATE
                                         StandardOpenOption/APPEND]))
    (when (#{:nodes :chains} family-key) (changed! store user-id))
    value))

(defn- read-family
  [store user-id family-key]
  (with-lock store
    (if (some #{family-key} appendable)
      (wire/decode-lines (read-text (path store user-id family-key)))
      (some-> (read-text (path store user-id family-key)) wire/decode-document))))

(defn nodes
  "Every node assertion, in append order. Repeated ids are not resolved here;
   `data` folds them."
  [store user-id]
  (read-family store user-id :nodes))

(defn chains
  "Every derivation assertion, in append order."
  [store user-id]
  (read-family store user-id :chains))

(defn coverage
  "Coverage entries: which source messages the graph already folded."
  [store user-id]
  (read-family store user-id :coverage))

(defn session-checkpoints
  "Session checkpoints from `sessions.jsonl`."
  [store user-id]
  (read-family store user-id :session-checkpoints))

(defn sources
  "The account's source records, keyed by source id."
  [store user-id]
  (or (read-family store user-id :sources) {}))

(defn data
  "Current graph data: the fold over every node and chain assertion.

   A folder stamped with a newer format is refused here rather than folded: the
   fold would silently misread assertions this brick does not understand."
  [store user-id]
  (with-lock store
    (wire/assert-format! (read-text (path store user-id :format)))
    (fold/fold-lines (nodes store user-id) (chains store user-id))))

(defn snapshot-input [store user-id]
  (with-lock store
    {:data (data store user-id) :sources (sources store user-id)
     :revision (revision store user-id)}))

(defn append-node!
  [store user-id node]
  (with-lock store (append-line! store user-id :nodes node)))

(defn append-chain!
  [store user-id chain]
  (with-lock store (append-line! store user-id :chains chain)))

(defn append-coverage!
  [store user-id entry]
  (with-lock store (append-line! store user-id :coverage entry)))

(defn append-session-checkpoint!
  [store user-id checkpoint]
  (with-lock store (append-line! store user-id :session-checkpoints checkpoint)))

(defn write-sources!
  [store user-id document]
  (with-lock store
    (ensure-directory! store user-id)
    (write-atomically! (path store user-id :sources)
                       (str (wire/encode-document document) "\n"))
    (changed! store user-id)
    document))

(defn upsert-source!
  "Insert or replace one source record, leaving every other source untouched."
  [store user-id source]
  (when-not (and (map? source) (string? (:id source)) (not (str/blank? (:id source))))
    (fail! :invalid_source "A source record needs a stable id"))
  (with-lock store
    (write-sources! store user-id (assoc (sources store user-id) (:id source) source))
    source))

(defn format-version
  [store user-id]
  (with-lock store
    (wire/format-version (read-text (path store user-id :format)))))

(defn ensure-format!
  "Return the graph folder's format version, creating the folder and stamping v1
   on first use. Preserve an existing version stamp."
  [store user-id]
  (with-lock store
    (let [file (path store user-id :format)
          text (read-text file)]
      (cond
        (some? text) (wire/assert-format! text)
        :else (do (ensure-directory! store user-id)
                  (write-atomically! file (str (wire/encode-document {:version 1}) "\n"))
                  1)))))

(defn merge-findings!
  "Apply one source's extraction findings to the account graph.

   Reads, plans and writes under one gate, so two extractors cannot interleave a
   merge. Nothing else in the pipeline writes graph data, which is why the
   format stamp is created here on first use. Returns the merge stats.
   `new-id` supplies fresh line ids from a prefix, so randomness stays with the
   caller and a test can pin every id."
  [store user-id source-id findings verdicts options]
  (with-lock store
    (let [graph (data store user-id)
          {:keys [nodes chains coverage checkpoint stats]}
          (merge/plan graph (assoc options
                                   :source-id source-id
                                   :findings findings
                                   :verdicts verdicts))]
      (ensure-format! store user-id)
      (doseq [node nodes] (append-line! store user-id :nodes node))
      (doseq [chain chains] (append-line! store user-id :chains chain))
      (doseq [entry coverage] (append-line! store user-id :coverage entry))
      (when checkpoint (append-line! store user-id :session-checkpoints checkpoint))
      stats)))
