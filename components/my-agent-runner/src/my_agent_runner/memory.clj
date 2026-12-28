(ns my-agent-runner.memory
  "A Runner-owned Markdown file per trusted thread ID. Never uses a workdir."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [my-agent-runner.apply-patch :as patch]
            [my-agent-runner.files :as files]))

(def ^:private max-bytes (* 1024 1024))
(def ^:private max-lines 2000)

(defn open [data-dir]
  ;; Pin the trusted configured root; ordinary platform aliases (e.g. /var on
  ;; macOS) need not be followed again when executing a tool call.
  {:root (fs/real-path data-dir) :monitor (Object.)})

(defn- checked-path [{:keys [root]} thread-id]
  (when-not (and (string? thread-id)
                 ;; Reject case aliases on case-insensitive filesystems.
                 (re-matches #"[a-z0-9_-]{1,128}" thread-id)
                 (not (re-matches #"con|prn|aux|nul|com[0-9]|lpt[0-9]" thread-id)))
    (throw (ex-info "Invalid thread ID for Runner memory" {})))
  (let [dir (fs/path root "router-memory")
        path (fs/path dir (str thread-id ".md"))
        nofollow {:nofollow-links true}]
    (when-not (and (fs/directory? root nofollow) (= root (fs/real-path root)))
      (throw (ex-info "Runner memory data directory is no longer valid" {})))
    (when (or (fs/sym-link? dir)
              (and (fs/exists? dir nofollow)
                   (not (and (fs/directory? dir nofollow) (= dir (fs/real-path dir))))))
      (throw (ex-info "Expected a non-symlink Runner memory directory" {})))
    (when (or (fs/sym-link? path)
              (and (fs/exists? path nofollow)
                   (not (and (fs/regular-file? path nofollow) (= path (fs/real-path path))))))
      (throw (ex-info "Expected a non-symlink Runner memory file" {})))
    path))

(defn- current-text [path]
  (when (fs/exists? path {:nofollow-links true})
    (with-open [input (io/input-stream (str path))]
      (let [bytes (.readNBytes input (inc max-bytes))]
        (when (> (alength bytes) max-bytes)
          (throw (ex-info "Runner memory file exceeds 1 MiB" {})))
        (String. bytes "UTF-8")))))

(defn preview [{:keys [monitor] :as store} thread-id]
  (locking monitor
    (let [path (checked-path store thread-id)]
      (when-some [source (current-text path)]
        {:path (str path) :source source}))))

(defn read-memory [{:keys [monitor] :as store} thread-id {:keys [offset limit] :or {offset 0 limit max-lines} :as args}]
  (when-not (every? #{:offset :limit} (keys args))
    (throw (ex-info "read_memory accepts only offset and limit" {})))
  (when-not (and (integer? offset) (not (neg? offset)) (integer? limit) (not (neg? limit)))
    (throw (ex-info "Memory offset and limit must be nonnegative integers" {})))
  (locking monitor
    (if-let [text (current-text (checked-path store thread-id))]
      (with-open [reader (io/reader (java.io.StringReader. text))]
        (str/join "\n" (take (min limit max-lines) (drop offset (line-seq reader)))))
      "")))

(defn- edit-transform [{:keys [patch old-string new-string replace-all] :as args}]
  (if (contains? args :patch)
    (do
      (when-not (and (= #{:patch} (set (keys args))) (string? patch) (<= (count patch) max-bytes))
        (throw (ex-info "edit_memory patch mode requires only a patch string (up to 1 MiB of characters)" {})))
      (let [[op :as operations] (patch/parse! patch)]
        (when-not (and (= 1 (count operations)) (= "memory.md" (:path op))
                       (#{:add-file :update-file} (:type op)) (not (:move-to op)))
          (throw (ex-info "edit_memory patch must only add or update memory.md, without a move" {})))
        (fn [original]
          (when (and (some? original) (= :add-file (:type op)))
            (throw (ex-info "memory.md already exists; use Update File" {})))
          (patch/patched-text! original op))))
    (do
      (when-not (and (every? #{:old-string :new-string :replace-all} (keys args))
                     (string? old-string) (string? new-string)
                     (or (not (contains? args :replace-all)) (boolean? replace-all)))
        (throw (ex-info "edit_memory requires old_string and new_string, with optional boolean replace_all" {})))
      (fn [original]
        (cond
          (and (nil? original) (empty? old-string)) new-string
          (empty? old-string) (throw (ex-info "Empty old_string is allowed only when creating memory" {}))
          (nil? original) (throw (ex-info "memory.md does not exist" {}))
          :else (:text (files/replacement! original old-string new-string replace-all max-bytes)))))))

(defn edit-memory! [{:keys [monitor] :as store} thread-id args]
  (let [transform (edit-transform args)]
    ;; The runtime's OS singleton lock excludes other Runner processes. Serialize
    ;; reads and the entire read/modify/replace within this one runtime as well.
    (locking monitor
      (let [path (checked-path store thread-id)
            original (current-text path)
            updated (transform original)
            changed? (not= original updated)]
        (when changed?
          (when (or (> (count updated) max-bytes) (> (alength (.getBytes updated "UTF-8")) max-bytes))
            (throw (ex-info "Runner memory file would exceed 1 MiB" {})))
          (let [dir (fs/parent path)]
            (when-not (fs/exists? dir {:nofollow-links true}) (fs/create-dir dir))
            (checked-path store thread-id)
            (let [temp (fs/create-temp-file {:dir dir :prefix ".memory-"})]
              (try
                (spit (str temp) updated :encoding "UTF-8")
                (fs/move temp (checked-path store thread-id) {:replace-existing true :atomic-move true})
                (finally (fs/delete-if-exists temp))))))
        changed?))))
