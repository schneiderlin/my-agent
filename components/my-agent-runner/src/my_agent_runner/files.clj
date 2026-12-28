(ns my-agent-runner.files
  "Machine-local file operations. Paths are defaults, not a filesystem sandbox."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [my-agent-runner.image :as image]))

(defn resolve-path [workdir path]
  (str (fs/normalize (if (fs/absolute? path) (fs/path path) (fs/path workdir path)))))

(defn read-file
  "Read a zero-based line range. Missing/invalid paths throw ordinary tool errors."
  [workdir path {:keys [offset limit] :or {offset 0 limit 2000}}]
  (when (or (neg? offset) (neg? limit))
    (throw (ex-info "Line offset and limit must be nonnegative" {})))
  (with-open [reader (io/reader (resolve-path workdir path))]
    (str/join "\n" (take limit (drop offset (line-seq reader))))))

(defn write-file! [workdir path content]
  (spit (resolve-path workdir path) content)
  {:status :written})

(defn read-image
  "Preserve original bytes unless view_media requests a transformed PNG."
  [workdir path & [opts]]
  (let [resolved (resolve-path workdir path)
        media-type (cond
                     (re-find #"(?i)\.png$" path) "image/png"
                     (re-find #"(?i)\.jpe?g$" path) "image/jpeg"
                     (re-find #"(?i)\.gif$" path) "image/gif"
                     (re-find #"(?i)\.webp$" path) "image/webp")]
    (when-not media-type
      (throw (ex-info "view_media supports PNG, JPEG, GIF, and WebP images" {})))
    (let [transform? (or (contains? opts :crop) (contains? opts :scale))
          bytes (image/read-bytes resolved)
          name (fs/file-name resolved)]
      {:name (if transform? (str/replace name #"\.[^.]+$" ".png") name)
       :media_type (if transform? "image/png" media-type)
       :data_base64 (.encodeToString (java.util.Base64/getEncoder)
                                     (if transform? (image/transform bytes opts) bytes))})))

(defn- occurrences [text needle]
  (loop [from 0 matched 0]
    (let [at (str/index-of text needle (long from))]
      (if (nil? at) matched (recur (+ (long at) (count needle)) (inc matched))))))

(defn replacement!
  "Compute the exact replacement for an already validated nonempty old string.
   When set, max-chars rejects oversized output before allocating it."
  ([old old-string new-string replace-all?]
   (replacement! old old-string new-string replace-all? nil))
  ([old old-string new-string replace-all? max-chars]
   (let [at (str/index-of old old-string)]
     (when (nil? at)
       (throw (ex-info "old string not found in file" {:code :edit-match-count :matches 0})))
     (let [second-at (str/index-of old old-string (inc (long at)))
           matches (if second-at (occurrences old old-string) 1)]
       (when (and second-at (not replace-all?))
         (throw (ex-info (str "old string must match exactly once but matched " matches
                              " times; set replace_all to replace every occurrence")
                         {:code :edit-match-count :matches matches})))
       (when (and max-chars (> (+ (count old) (* matches (- (count new-string) (count old-string)))) max-chars))
         (throw (ex-info "Replacement would exceed the memory file size limit" {})))
       (let [new ((if replace-all? str/replace str/replace-first) old old-string new-string)
             changed? (not= old new)]
         {:text new :changed? changed? :replacements (if changed? matches 0)})))))

(defn edit!
  "Replace exact text in an existing file. Without `replace-all?` the old string
   must occur exactly once, so a duplicated span fails instead of silently
   editing the first match. Returns the change summary only: file content never
   crosses this boundary, because callers either discard it or present a diff
   somewhere other than model context."
  [workdir path old-string new-string replace-all?]
  (when-not (and (string? path) (seq path))
    (throw (ex-info "edit! requires a file path" {:code :invalid-edit})))
  (when-not (and (string? old-string) (seq old-string) (string? new-string))
    (throw (ex-info "edit! requires a nonempty old-string and a new-string" {:code :invalid-edit})))
  (let [resolved (resolve-path workdir path)
        {:keys [text changed? replacements]} (replacement! (slurp resolved) old-string new-string replace-all?)]
    (when changed? (spit resolved text))
    {:status :edited :path resolved :changed? changed? :replacements replacements}))
