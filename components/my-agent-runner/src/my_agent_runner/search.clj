(ns my-agent-runner.search
  "Read-only machine searches. No shell, PATH dependency or platform glob syntax."
  (:require [babashka.fs :as fs]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.files :as files]))

(def ^:private file-bytes (* 1024 1024))
(def ^:private scan-bytes (* 64 file-bytes))
(def ^:private max-entries 50000)

(defn- glob-filter [root pattern]
  (let [pattern (str/replace pattern "\\" "/")
        basename? (not (str/includes? pattern "/"))
        regex (re-pattern
               (apply str (for [token (re-seq #"\*\*/|\*\*|\*|\?|[^*?]+" pattern)]
                            (case token
                              "**/" "(?:.*/)?"
                              "**" ".*"
                              "*" "[^/]*"
                              "?" "[^/]"
                              (java.util.regex.Pattern/quote token)))))]
    (fn [file]
      (re-matches regex (if (or basename? (= file root))
                          (fs/file-name file)
                          (fs/unixify (fs/relativize root file)))))))

(defn- ignored? [path]
  ;; Windows Jolt can report target attributes even with :follow-links false.
  (or (#{".git" "node_modules"} (some-> (fs/file-name path) str/lower-case))
      (fs/sym-link? path)))

(defn- check-root! [base root]
  ;; A no-follow walk alone would still accept `path` through a linked parent.
  (loop [p root]
    (when (ignored? p)
      (throw (ex-info (str "Excluded search path: " p) {})))
    (when (and (not= p base) (fs/parent p)) (recur (fs/parent p))))
  (when-not (fs/exists? root)
    (throw (ex-info (str "Search path does not exist: " root) {}))))

(defn- read-text [file bytes]
  ;; Decode strictly before emitting anything, even if the first lines match.
  (with-open [in (io/input-stream (str file))]
    (let [data (.readNBytes in (inc file-bytes))]
      (swap! bytes + (alength data))
      (when (<= (alength data) file-bytes)
        (try
          (let [decoder (.newDecoder java.nio.charset.StandardCharsets/UTF_8)
                text (str (.decode decoder (java.nio.ByteBuffer/wrap data)))]
            (when-not (str/includes? text "\u0000") text))
          (catch java.nio.charset.CharacterCodingException _ nil))))))

(defn- grep! [text label regex context hit! emit!]
  (with-open [reader (java.io.BufferedReader. (java.io.StringReader. text))]
    ;; Only buffer lines not yet printed, so overlapping windows never repeat.
    (loop [n 1 before [] after 0]
      (when-let [line (.readLine reader)]
        (cond
          (re-find regex line)
          (when (hit!)
            (doseq [[i s] before] (emit! (str label ":" i "-" s)))
            (emit! (str label ":" n ":" line))
            (recur (inc n) [] context))

          (pos? after)
          (do (emit! (str label ":" n "-" line))
              (recur (inc n) [] (dec after)))

          :else
          (recur (inc n) (if (zero? context) []
                           (vec (take-last context (conj before [n line])))) 0))))))

(defn run [workdir {:keys [kind path pattern include context limit]
                    :or {limit 100 context 0}}]
  (when-not (and (string? pattern) (seq pattern)
                 (or (nil? include) (and (string? include) (seq include))))
    (throw (ex-info "pattern and optional include must be nonempty strings" {})))
  (when-not (and (integer? limit) (<= 1 limit 500) (integer? context) (<= 0 context 10))
    (throw (ex-info "Expected limit 1..500 and context 0..10" {})))
  (let [base (fs/normalize (fs/absolutize workdir))
        root (fs/path (files/resolve-path base (or path ".")))
        regex (when (= :grep kind) (re-pattern pattern))
        matches? (if-let [glob (if regex include pattern)] (glob-filter root glob) (constantly true))
        sink (bounded/collector bounded/tool-return-bytes)
        emit! (fn [s] (when (pos? (:total-bytes @sink)) (bounded/append! sink "\n"))
                (bounded/append! sink s))
        hits (atom 0)
        hit! #(<= (swap! hits inc) limit)
        entries (atom 0)
        scanned (atom 0)
        skipped (atom 0)
        partial? #(or (> @hits limit) (> @entries max-entries) (> @scanned scan-bytes))
        stop? #(do (swap! entries inc) (or (:truncated @sink) (partial?)))]
    (check-root! base root)
    (fs/walk-file-tree
     root
     {:follow-links false
      :pre-visit-dir (fn [dir _] (cond (stop?) :terminate (ignored? dir) :skip-subtree :else :continue))
      :visit-file-failed (fn [_ _] (swap! skipped inc) (if (stop?) :terminate :continue))
      :visit-file
      (fn [file attrs]
        (if (stop?) :terminate
          (do
            (when (and (.isRegularFile attrs) (not (ignored? file)) (matches? file))
              (let [label (fs/unixify (if (fs/starts-with? file base) (fs/relativize base file) file))]
                (cond
                  (not regex) (when (hit!) (emit! label))
                  (> (.size attrs) file-bytes) (swap! skipped inc)
                  :else (when-let [text (try (read-text file scanned)
                                             (catch java.io.IOException _ (swap! skipped inc) nil))]
                          (grep! text label regex context hit! emit!)))))
            :continue)))})
    (when (and (zero? @hits) (not (partial?))) (emit! "No matches."))
    (when (pos? @skipped) (emit! (str "[skipped " @skipped " oversized or unreadable entries]")))
    (when (partial?) (emit! "[truncated: search limit reached; narrow the search]"))
    (let [{:keys [text truncated dropped-bytes]} (bounded/snapshot sink)]
      {:output text :truncated (or (partial?) truncated) :dropped-bytes dropped-bytes})))
