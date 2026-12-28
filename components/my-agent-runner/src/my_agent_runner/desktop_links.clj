(ns my-agent-runner.desktop-links
  "Validates user-clicked local links before handing them to the native shell."
  (:require [babashka.fs :as fs]
            [clojure.string :as str])
  (:import [java.io File FileInputStream FileOutputStream]
           [java.net URI]
           [java.security MessageDigest]
           [java.util Base64]
           [java.util.zip ZipFile]))

(def ^:private default-program-extensions
  "Document, image, and text types the Runner hands to the system default
   program. Every other type is only revealed in the file manager: a `.command`,
   `.app`, or `.terminal` handed to the shell runs instead of opening, so the
   list is the capability and the fallback is the safe one."
  #{"adoc" "bmp" "cfg" "conf" "csv" "doc" "docx" "edn" "gif" "htm" "html"
    "ico" "ini" "jpeg" "jpg" "json" "jsonl" "log" "markdown" "md" "ods" "odt"
    "org" "pdf" "png" "ppt" "pptx" "rst" "rtf" "svg" "toml" "tsv" "txt"
    "webp" "xls" "xlsx" "xml" "yaml" "yml"})

(defn- target-file
  [workdir target]
  (if (str/starts-with? (str/lower-case target) "file:")
    (File. (URI. target))
    (let [path (fs/path target)]
      (.toFile (if (fs/absolute? path)
                 path
                 (do
                   (when-not (and (string? workdir) (not (str/blank? workdir)))
                     (throw (ex-info "A relative target needs a workdir"
                                     {:code :invalid-path})))
                   (fs/path workdir path)))))))

(defn- presentation
  "How the Runner presents one existing canonical path."
  [path]
  (let [file (File. ^String path)]
    (if (and (not (.isDirectory file))
             (contains? default-program-extensions
                        (some-> (fs/extension path) str/lower-case)))
      :open
      :reveal)))

(defn external-url
  "Returns a browser-safe HTTP(S) URL. The native command boundary validates
   this independently of the Markdown projection and Web UI."
  [target]
  (when-not (and (string? target) (not (str/blank? target)))
    (throw (ex-info "An external URL is required" {:code :invalid-url})))
  (let [uri (try
              (URI. target)
              (catch Exception _
                (throw (ex-info "External URL is invalid" {:code :invalid-url}))))
        scheme (some-> (.getScheme uri) str/lower-case)]
    (when-not (and (contains? #{"http" "https"} scheme)
                   (some? (.getHost uri)))
      (throw (ex-info "Only HTTP(S) external URLs are allowed"
                      {:code :url-not-allowed})))
    (.toASCIIString uri)))

(defn workspace-path
  "Resolves one machine-local destination to its canonical existing path and the
   presentation the Runner uses for it.

   A destination may name any file on this machine. It is deliberately not
   contained to the active Thread workdir: the model links files a Thread did
   not create, and a person who clicks one is asking to see that file. The
   capability therefore never includes running it - `:open` hands document,
   image, and text types to the system default program, and `:reveal` shows
   anything else in the file manager."
  [workdir target]
  (when-not (and (string? target) (not (str/blank? target)))
    (throw (ex-info "A target path is required" {:code :invalid-path})))
  (let [file (target-file workdir target)]
    (when-not (.exists file)
      (throw (ex-info "Linked file does not exist" {:code :missing-path})))
    (let [path (.getCanonicalPath file)]
      {:path path :presentation (presentation path)})))

(defn- preview-file [directories workdir target extensions kind]
  (let [file (.getCanonicalFile (target-file workdir target))
        path (.toPath file)]
    (when-not (and (.isFile file)
                   (extensions (some-> (fs/extension (str path)) str/lower-case))
                   (some (fn [directory]
                           (.startsWith path (.toPath (.getCanonicalFile (File. ^String directory)))))
                         directories))
      (throw (ex-info (str kind " preview requires a file in a Runner directory") {:code :outside-preview-scope})))
    file))

(defn- preview-bytes [file limit kind]
  (with-open [stream (FileInputStream. file)]
    (let [bytes (.readNBytes stream (inc limit))]
      (when (> (alength bytes) limit)
        (throw (ex-info (str kind " document is too large to preview") {:code :preview-too-large})))
      bytes)))

(defn read-workspace-markdown
  "Reads a bounded UTF-8 Markdown document within a Runner-managed directory."
  [directories workdir target]
  (let [file (preview-file directories workdir target #{"md" "markdown"} "Markdown")
        bytes (preview-bytes file (* 512 1024) "Markdown")
        source (String. bytes "UTF-8")]
    (when-not (java.util.Arrays/equals bytes (.getBytes source "UTF-8"))
      (throw (ex-info "Markdown document is not UTF-8" {})))
    {:path (str file) :title (.getName file) :source source}))

(defn- validate-epub! [bytes]
  ;; Inspect the same snapshot sent to WebKit, using ZIP's central directory.
  ;; Never extract entries onto the filesystem or trust advertised sizes alone.
  (let [path (fs/create-temp-file {:prefix "runner-epub-"})
        file (.toFile path)
        expanded-limit (* 96 1024 1024)
        buffer (byte-array 8192)]
    (try
      (with-open [stream (FileOutputStream. file)] (.write stream bytes))
      (with-open [zip (ZipFile. file)]
        (when (> (.size zip) 4096)
          (throw (ex-info "EPUB has too many ZIP entries" {:code :preview-too-large})))
        (let [entries (vec (enumeration-seq (.entries zip)))
              names (mapv #(.getName %) entries)]
          (when-not (and (= (count names) (count (set names)))
                         (.getEntry zip "META-INF/container.xml")
                         (some->> (.getEntry zip "mimetype")
                                  (.getInputStream zip)
                                  (#(with-open [stream %]
                                      (= "application/epub+zip" (String. (.readNBytes stream 21) "UTF-8"))))))
            (throw (ex-info "Invalid EPUB archive" {:code :invalid-epub})))
          (when (> (reduce + (map #(.getSize %) entries)) expanded-limit)
            (throw (ex-info "Expanded EPUB is too large" {:code :preview-too-large})))
          (reduce (fn [total entry]
                    (with-open [stream (.getInputStream zip entry)]
                      (loop [size 0]
                        (let [n (.read stream buffer)]
                          (if (neg? n)
                            (+ total size)
                            (let [size (+ size n)]
                              (when (or (> (+ total size) expanded-limit)
                                        (> size (.getSize entry)))
                                (throw (ex-info "Expanded EPUB exceeds its limit" {:code :preview-too-large})))
                              (recur size)))))))
                  0 entries)))
      (finally (fs/delete-if-exists path)))))

(defn read-workspace-epub
  "Reads a bounded local EPUB for the desktop reader, without exposing a URL."
  [directories workdir target]
  (let [file (preview-file directories workdir target #{"epub"} "EPUB")
        bytes (preview-bytes file (* 24 1024 1024) "EPUB")
        encoder (Base64/getEncoder)]
    (validate-epub! bytes)
    {:path (str file) :title (.getName file)
     :book-id (.encodeToString encoder (.digest (MessageDigest/getInstance "SHA-256") bytes))
     :data-base64 (.encodeToString encoder bytes)}))
