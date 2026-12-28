(ns my-agent-runner.workspace-changes
  (:require [clojure.string :as str]
            [my-agent-runner.git :as git]
            [my-agent-runner.git-history :as history]
            [my-agent-runner.thread-workdir :as thread-workdir])
  (:import [java.io File FileInputStream]))

(defn- authorized-workdir [directories workdir]
  (when (string? workdir)
    (let [file (File. ^String workdir)
          canonical (.getCanonicalFile file)]
      (when (and (.isAbsolute file) (.isDirectory canonical)
                 (some #(.startsWith (.toPath canonical)
                                     (.toPath (.getCanonicalFile (File. ^String %))))
                       directories))
        canonical))))

(defn- worktree? [directory]
  (try
    (let [{:keys [exit text]} (git/run directory ["rev-parse" "--is-inside-work-tree"])]
      (and (= 0 exit) (= "true" (str/trim text))))
    (catch java.io.IOException _ false)))

(defn- changed-files [directory]
  (let [{:keys [exit text too-large?]}
        (git/run directory ["status" "--porcelain=v1" "-z" "--no-renames" "--untracked-files=all" "--" "."])]
    (cond
      too-large? {:too-large? true}
      (= 0 exit) {:files (mapv (fn [entry] {:status (subs entry 0 2) :path (subs entry 3)})
                               (remove empty? (str/split text #"\u0000")))}
      :else (throw (ex-info "Could not list Git changes" {})))))

(def ^:private patch-options
  ["diff" "--patch" "--full-index" "--no-color" "--no-ext-diff" "--no-textconv" "--no-renames"
   "--submodule=short" "--output-indicator-old=-" "--output-indicator-new=+" "--output-indicator-context= "])

(defn- patch [directory args allowed-exits]
  (let [{:keys [exit text too-large?]} (git/run directory args)]
    (cond
      too-large? {:too-large? true}
      (allowed-exits exit) {:patch text}
      :else (throw (ex-info "Could not read Git diff" {})))))

(defn- revision [directory ref]
  (let [{:keys [exit text]} (git/run directory ["rev-parse" "--verify" "--quiet" ref])]
    (when (= 0 exit) (str/trim text))))

(defn- unpushed-revisions [directory]
  (when-let [head (revision directory "HEAD")]
    ;; Follow the branch's own history across merges. A new branch without an
    ;; upstream stops at the first commit already reachable from any remote.
    (let [exclude (or (revision directory "@{upstream}") "--remotes")
          {:keys [exit text]} (git/run directory ["rev-list" "--first-parent" "--count" head "--not" exclude])]
      (when-not (= 0 exit) (throw (ex-info "Could not read local commits" {})))
      (when-not (= "0" (str/trim text))
        ;; When even the root is local, compare its history to Git's empty tree.
        [(or (revision directory (str head "~" (str/trim text)))
             (str/trim (:text (git/run directory ["hash-object" "-t" "tree" "--stdin"]))))
         head]))))

(defn- unpushed-files [directory]
  (if-let [[base head :as revisions] (unpushed-revisions directory)]
    (let [{:keys [patch too-large?]} (patch directory ["diff" "--name-status" "-z" "--no-renames"
                                                       "--no-relative" base head "--" "."] #{0})]
      (if too-large?
        {:too-large? true}
        {:revisions revisions
         :files (mapv (fn [[status path]] {:status status :path path})
                      (partition 2 (str/split patch #"\u0000")))}))
    {:files []}))

(defn- file-patches [directory {:keys [status path]}]
  (if (= "??" status)
    (let [{:keys [exit text]} (git/run directory ["rev-parse" "--show-toplevel"])
          file (when (= 0 exit) (File. (str/replace text #"\r?\n$" "") ^String path))]
      (if (and file (.isFile file)
               (.startsWith (.toPath (.getCanonicalFile file)) (.toPath directory))
               (not (java.nio.file.Files/isSymbolicLink (.toPath file))))
        (let [empty-file (File/createTempFile "my-agent-diff-" ".empty")]
          (try
            {:unstaged (patch directory (into patch-options ["--no-index" "--" (str empty-file) (str file)]) #{0 1})}
            (finally (.delete empty-file))))
        {:unstaged {:patch ""}}))
    (let [pathspec (str ":(top,literal)" path)]
      (cond-> {}
        (not= \space (first status))
        (assoc :staged (patch directory (into patch-options ["--cached" "--" pathspec]) #{0}))
        (not= \space (second status))
        (assoc :unstaged (patch directory (into patch-options ["--" pathspec]) #{0}))))))

(defn- effective-directory [project store {:keys [tree thread-id workdir]}]
  (cond
    (and tree (not= tree (str project)))
    (if (and (string? tree) (.exists (File. ^File project ".git"))
             (thread-workdir/linked? (str project) tree))
      (File. ^String tree)
      (throw (ex-info "Worktree unavailable" {:code :missing-worktree})))
    (and (not tree) store thread-id)
    (.getCanonicalFile (File. ^String (thread-workdir/resolve-directory store thread-id workdir)))
    :else project))

(defonce ^:private comparisons (atom []))

(defn- compare-files [directory {:keys [base tip ancestor?] :as request}]
  ;; Only resolved pairs can hit the cache. Recheck Runner and worktree access
  ;; on every request, and never cache a branch, index or working directory.
  (let [cached (when (and base tip (not ancestor?))
                 (some (fn [[key result]] (when (= key [directory base tip]) result)) @comparisons))]
    (or cached
        (let [[a b :as pair] (history/revisions directory request)
              result (history/comparison directory pair)
              key [directory a b]]
          (swap! comparisons #(vec (take 4 (cons [key result] (remove (fn [[k]] (= k key)) %)))))
          result))))

(defn- source-text [text]
  (if (str/includes? text "\u0000") {:binary? true} {:text text}))

;; Only enter after resolving the authorized path. Each Git result is capped at
;; 512 KiB; keep at most 32 immutable results, shared by patches and blobs.
(defonce ^:private objects (atom []))

(defn- cached-object [key read!]
  (let [value (or (some (fn [[k v]] (when (= key k) v)) @objects) (read!))]
    (when (or (:text value) (:patch value))
      (swap! objects #(vec (take 32 (cons [key value] (remove (fn [[k]] (= k key)) %))))))
    value))

(defn source [directory path revisions side expected]
  (let [ref (if revisions (case side "base" (first revisions) "tip" (second revisions) nil)
                (case side "head" "HEAD" "index" "" "worktree" :worktree nil))]
    (cond
      (nil? ref) {:missing? true}
      (= :worktree ref)
      (let [{:keys [exit text]} (git/run directory ["rev-parse" "--show-toplevel"])
            root (when (= 0 exit) (str/replace text #"\r?\n$" ""))
            file (when root (File. ^String root ^String path))]
        (if (and file (.isFile file) (= (.getAbsoluteFile file) (.getCanonicalFile file))
                 (.startsWith (.toPath (.getCanonicalFile file)) (.toPath directory)))
          (with-open [in (FileInputStream. file)]
            (let [limit (* 512 1024) bytes (.readNBytes in (inc limit))
                  oid (when (<= (alength bytes) limit)
                        (str/trim (:text (git/run directory ["hash-object" "--no-filters" "--" (str file)]))))]
              (cond
                (> (alength bytes) limit) {:too-large? true}
                (and expected (not= expected oid)) {:stale-source? true}
                :else (assoc (source-text (String. bytes "UTF-8")) :blob oid))))
          {:missing? true}))
      :else
      (let [oid (revision directory (str ref ":" path))]
        (cond
          (nil? oid) {:missing? true}
          (and expected (not= expected oid)) {:stale-source? true}
          :else (cached-object
                 [directory oid]
                 #(let [{:keys [exit text too-large?]} (git/run directory ["cat-file" "blob" oid])]
                    (cond too-large? {:too-large? true}
                          (= 0 exit) (assoc (source-text text) :blob oid)
                          :else {:missing? true}))))))))

(defn- read-file [directory {:keys [range source-side expected-blob]} revisions file]
  (let [path (:path file)]
    (cond
      (nil? file) {:available? true :missing? true}
      source-side (assoc (source directory path revisions source-side expected-blob) :available? true)
      revisions (let [args (conj (into patch-options revisions) "--" (str ":(top,literal)" path))]
                  {:available? true (if (= range "compare") :comparison :unpushed)
                   (cached-object [directory revisions path] #(patch directory args #{0}))})
      :else (assoc (file-patches directory file) :available? true))))

(defn authorized-directory [local-id directories store {:keys [runner-id workdir scope] :as request}]
  (when (and (string? local-id) (not (str/blank? local-id)) (= local-id runner-id))
    (when-let [project (authorized-workdir directories workdir)]
      (let [dir (effective-directory project store request)]
        (when (and (= scope (str dir)) (worktree? dir)) dir)))))

(defn changed-source? [dir {:keys [path source-side base tip]}]
  (let [result (if (#{"tip" "base"} source-side)
                 (compare-files dir {:base base :tip tip})
                 (changed-files dir))]
    (boolean (some #(= path (:path %)) (:files result)))))

(defn review
  "Read changes only for the selected local Runner and an authorized worktree."
  ([local-runner-id directories payload]
   (review local-runner-id directories payload nil))
  ([local-runner-id directories {:keys [runner-id workdir probe? path paths scope range] :as request} store]
   (if-let [project (when (and (string? local-runner-id) (not (str/blank? local-runner-id))
                              (= local-runner-id runner-id))
                      (authorized-workdir directories workdir))]
     (try
       (let [directory (effective-directory project store request)
             current-scope (str directory)]
         (cond
           (and scope (not= scope current-scope)) {:available? true :stale-worktree? true}
           (and paths (not (and (vector? paths) (<= 1 (count paths) 4) (every? string? paths)))) {:available? false}
           (not (worktree? directory)) {:available? false}
           (= range "context") {:available? true :scope current-scope}
           probe? {:available? true}
           (= range "history")
           (assoc (history/history directory request) :available? true :scope current-scope
                  :trees (if (.exists (File. ^File project ".git"))
                           (thread-workdir/worktrees (str project)) [current-scope]))
           :else
           (let [{:keys [files too-large? revisions] :as result}
                 (case range
                   "compare" (compare-files directory request)
                   "unpushed" (unpushed-files directory)
                   (changed-files directory))]
             (if (or too-large? (not (or path paths)))
               (cond-> (assoc result :available? true :scope current-scope :source-reader? true :definitions? true)
                 (and revisions (not (revision directory (str (first revisions) "^{commit}"))))
                 (assoc :empty-base? true))
               (let [by-path (into {} (map (juxt :path identity)) files)
                     read! #(read-file directory request revisions (by-path %))]
                 (if paths {:available? true :patches (mapv read! paths)} (read! path)))))))
       (catch clojure.lang.ExceptionInfo error
         (case (:code (ex-data error))
           :missing-worktree {:available? true :missing-worktree? true}
           :invalid-revision {:available? true :invalid-revision? true}
           :too-large {:available? true :too-large? true}
           (throw error))))
     {:available? false})))
