(ns my-agent-runner.apply-patch
  "Codex-style patch core ported from the former agent-tools implementation.
   The parser and text transforms are shared by ordinary and scoped edits."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.files :as files]
            [my-agent-runner.platform :as platform]))

(def ^:private begin-marker "*** Begin Patch")
(def ^:private end-marker "*** End Patch")
(def ^:private add-prefix "*** Add File: ")
(def ^:private delete-prefix "*** Delete File: ")
(def ^:private update-prefix "*** Update File: ")
(def ^:private move-prefix "*** Move to: ")
(def ^:private eof-marker "*** End of File")

(defn- parse-error
  ([message]
   {:ok? false :message message})
  ([message details]
   {:ok? false :message message :details details}))

(defn- valid-path
  [path]
  (when (and (string? path) (not (str/blank? path)))
    path))

(defn- line-at
  [lines idx]
  (when (and (>= idx 0) (< idx (count lines)))
    (nth lines idx)))

(defn- parse-hunk-line
  [line]
  (cond
    (str/starts-with? line " ") {:op :context :text (subs line 1)}
    (str/starts-with? line "+") {:op :add :text (subs line 1)}
    (str/starts-with? line "-") {:op :delete :text (subs line 1)}
    :else nil))

(defn- parse-add-op
  [lines idx end-idx path]
  (loop [j (inc idx)
         add-lines []]
    (let [line (line-at lines j)]
      (cond
        (or (nil? line) (>= j end-idx) (str/starts-with? line "*** "))
        (if (seq add-lines)
          {:ok? true
           :next-idx j
           :op {:type :add-file
                :path path
                :lines add-lines}}
          (parse-error (str "Add File requires at least one '+' line: " path)
                       {:line (inc idx)}))

        (str/starts-with? line "+")
        (recur (inc j) (conj add-lines (subs line 1)))

        :else
        (parse-error "Invalid Add File content: expected '+' line"
                     {:line (inc j) :text line})))))

(defn- parse-hunk
  [lines idx end-idx]
  (let [header (line-at lines idx)]
    (if-not (or (= header "@@") (str/starts-with? header "@@ "))
      (parse-error "Invalid hunk header, expected '@@'"
                   {:line (inc idx) :text header})
      (loop [j (inc idx)
             entries []]
        (let [line (line-at lines j)]
          (cond
            (= line eof-marker)
            (if (seq entries)
              {:ok? true
               :next-idx (inc j)
               :hunk {:header header :lines entries :eof? true}}
              (parse-error "Hunk marked End of File but has no changes"
                           {:line (inc idx)}))

            (or (nil? line) (>= j end-idx) (str/starts-with? line "*** ") (str/starts-with? line "@@"))
            (if (seq entries)
              {:ok? true
               :next-idx j
               :hunk {:header header :lines entries}}
              (parse-error "Hunk must contain at least one change/context line"
                           {:line (inc idx)}))

            :else
            (if-let [entry (parse-hunk-line line)]
              (recur (inc j) (conj entries entry))
              (parse-error "Invalid hunk line prefix, expected one of ' ', '+', '-'"
                           {:line (inc j) :text line}))))))))

(defn- parse-update-op
  [lines idx end-idx path]
  (loop [j (inc idx)
         move-to nil
         hunks []]
    (let [line (line-at lines j)]
      (cond
        (and (= j (inc idx)) (str/starts-with? line move-prefix))
        (let [dest (valid-path (subs line (count move-prefix)))]
          (if dest
            (recur (inc j) dest hunks)
            (parse-error "Move target path cannot be blank"
                         {:line (inc j)})))

        (or (nil? line) (>= j end-idx) (str/starts-with? line "*** "))
        (if (or (seq hunks) move-to)
          {:ok? true
           :next-idx j
           :op (cond-> {:type :update-file
                        :path path
                        :hunks hunks}
                 move-to (assoc :move-to move-to))}
          (parse-error (str "Update File requires at least one hunk: " path)
                       {:line (inc idx)}))

        (str/starts-with? line "@@")
        (let [parsed-hunk (parse-hunk lines j end-idx)]
          (if (:ok? parsed-hunk)
            (recur (:next-idx parsed-hunk) move-to (conj hunks (:hunk parsed-hunk)))
            parsed-hunk))

        :else
        (parse-error "Invalid line in Update File section"
                     {:line (inc j) :text line})))))

(defn parse-patch
  "Parse Codex apply_patch text into operations.
   Returns {:ok? true :operations [...]} or {:ok? false :message ...}."
  [patch-text]
  (let [text (str/replace (or patch-text "") #"\r\n?" "\n")
        lines (str/split-lines text)
        total (count lines)]
    (cond
      (zero? total)
      (parse-error "Patch is empty")

      (not= begin-marker (first lines))
      (parse-error "The first line of the patch must be '*** Begin Patch'")

      (not= end-marker (last lines))
      (parse-error "The last line of the patch must be '*** End Patch'")

      :else
      (let [end-idx (dec total)]
        (loop [idx 1
               ops []]
          (if (>= idx end-idx)
            (if (seq ops)
              {:ok? true :operations ops}
              (parse-error "Patch must contain at least one file operation"))
            (let [line (line-at lines idx)]
              (cond
                (str/starts-with? line add-prefix)
                (if-let [path (valid-path (subs line (count add-prefix)))]
                  (let [parsed (parse-add-op lines idx end-idx path)]
                    (if (:ok? parsed)
                      (recur (:next-idx parsed) (conj ops (:op parsed)))
                      parsed))
                  (parse-error "Add File path cannot be blank" {:line (inc idx)}))

                (str/starts-with? line delete-prefix)
                (if-let [path (valid-path (subs line (count delete-prefix)))]
                  (recur (inc idx) (conj ops {:type :delete-file :path path}))
                  (parse-error "Delete File path cannot be blank" {:line (inc idx)}))

                (str/starts-with? line update-prefix)
                (if-let [path (valid-path (subs line (count update-prefix)))]
                  (let [parsed (parse-update-op lines idx end-idx path)]
                    (if (:ok? parsed)
                      (recur (:next-idx parsed) (conj ops (:op parsed)))
                      parsed))
                  (parse-error "Update File path cannot be blank" {:line (inc idx)}))

                :else
                (parse-error "Invalid operation header inside patch"
                             {:line (inc idx) :text line})))))))))

(defn- ends-with-newline?
  [s]
  (and (string? s) (str/ends-with? s "\n")))

(defn- text->lines
  [s]
  (if (or (nil? s) (= "" s))
    []
    (let [lines (str/split s #"\r?\n" -1)]
      (if (ends-with-newline? s) (pop lines) lines))))

(defn- lines->text
  [lines trailing-newline?]
  (let [body (str/join "\n" lines)]
    (if trailing-newline?
      (str body "\n")
      body)))

(defn- normalize-punctuation [s]
  (-> s
      (str/replace #"[‐‑‒–—―−]" "-")
      (str/replace #"[‘’‚‛]" "'")
      (str/replace #"[“”„‟]" "\"")
      (str/replace #"[\u00a0\u2002-\u200a\u202f\u205f\u3000]" " ")
      str/trim))

(defn- seek [lines needle cursor eof?]
  ;; Exhaust stronger matches across the entire remaining file before relaxing.
  (let [end (- (count lines) (count needle))
        start (if eof? (max cursor end) cursor)]
    (some (fn [normalize]
            (let [expected (mapv normalize needle)]
              (some (fn [i]
                      (when (every? #(= (nth expected %) (normalize (nth lines (+ i %))))
                                    (range (count needle)))
                        i))
                    (range start (inc end)))))
          [identity str/trimr str/trim normalize-punctuation])))

(defn- apply-hunks [original path hunks]
  (let [source (text->lines original)]
    (loop [cursor 0 output [] remaining hunks]
      (if-let [{:keys [header lines eof?]} (first remaining)]
        (let [anchor (when (str/starts-with? header "@@ ") (subs header 3))
              from (if anchor
                     (if-let [i (seek source [anchor] cursor false)]
                       (inc i)
                       (throw (ex-info (str "Patch verification failed: missing context '" anchor "' in " path) {})))
                     cursor)
              old (mapv :text (remove #(= :add (:op %)) lines))
              start (or (seek source old from eof?)
                        (throw (ex-info (str "Patch verification failed: expected lines not found in " path ":\n"
                                             (:text (bounded/bound (str/join "\n" old))))
                                        {:hunk-header header})))
              ;; Only additions come from the patch. Keep even loosely matched context verbatim.
              [next-cursor updated]
              (reduce (fn [[i out] {:keys [op text]}]
                        (case op
                          :context [(inc i) (conj out (nth source i))]
                          :delete [(inc i) out]
                          :add [i (conj out text)]))
                      [start (into output (subvec source cursor start))] lines)]
          (recur next-cursor updated (rest remaining)))
        (lines->text (into output (subvec source cursor)) (ends-with-newline? original))))))

(defn parse!
  "Validate the complete patch before any caller performs IO."
  [patch]
  (when-not (string? patch)
    (throw (ex-info "Expected patch text in 'patch'" {})))
  (let [{:keys [ok? operations message details]} (parse-patch patch)]
    (if ok? operations (throw (ex-info message (or details {}))))))

(defn patched-text!
  "Calculate a single add/update's new content. Nil original denotes missing."
  [original {:keys [type path lines hunks]}]
  (case type
    :add-file (str/join "\n" lines)
    :update-file (do
                   (when (nil? original)
                     (throw (ex-info (str "File to update not found: " path) {})))
                   (if (empty? hunks)
                     original
                     (apply-hunks original path hunks)))))

(defn- prepare [workdir {:keys [type path move-to] :as op}]
  (let [source (files/resolve-path workdir path)
        target (if move-to (files/resolve-path workdir move-to) source)]
    (when (and (not= type :add-file) (not (fs/regular-file? source)))
      (throw (ex-info (str "Expected existing file: " path) {})))
    (when (fs/directory? target)
      (throw (ex-info (str "Expected file, found directory: " target) {})))
    {:source source :target target
     :text (when-not (= type :delete-file)
             (patched-text! (when (= type :update-file) (slurp source)) op))}))

(defn apply-patch!
  "Apply a normal workspace patch, including add/update/delete and moves.
   Like other workspace tools, paths use the workdir as a default, not a sandbox.
   Preflight every edit before writing. IO failures during writes do not roll back."
  [workdir patch]
  (let [operations (mapv #(prepare workdir %) (parse! patch))
        ;; Keep both spellings of a move: deleting an alias would delete the new file.
        paths (mapcat (fn [{:keys [source target]}] (distinct [source target])) operations)
        path-key (fn [path]
                   (cond
                     (fs/exists? path) (str (fs/real-path path))
                     platform/windows? (str/lower-case path)
                     :else path))]
    (doseq [[_ aliases] (group-by path-key paths) :when (next aliases)]
      (throw (ex-info (str "Multiple operations target " (second aliases)) {})))
    (doseq [{:keys [source target text]} operations]
      (when (some? text)
        (fs/create-dirs (fs/parent target))
        (spit target text))
      (when (or (nil? text) (not= source target))
        (fs/delete source)))
    (count operations)))
