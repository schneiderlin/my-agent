(ns my-agent-runner.git-history
  (:require [clojure.string :as str]
            [my-agent-runner.git :as git]))

(defn- output [dir args]
  (let [{:keys [exit text too-large?]} (git/run dir args)]
    (if (= 0 exit) text
        (throw (ex-info "Cannot read Git history" {:code (if too-large? :too-large :invalid-revision)})))))

(defn- commit-id [dir ref]
  (when-not (and (string? ref)
                 (re-matches #"HEAD|[a-fA-F0-9]{4,64}|refs/(heads|remotes|tags)/[^\s~^:?*\[\\]+" ref)
                 (not (str/includes? ref "..")) (not (str/includes? ref "@{")))
    (throw (ex-info "Expected a commit or ref" {:code :invalid-revision})))
  (str/trim (output dir ["rev-parse" "--verify" "--end-of-options" (str ref "^{commit}")])))

(defn history [dir {:keys [start offset]}]
  (let [page 100
        head (git/run dir ["rev-parse" "--verify" "HEAD"])
        refs (output dir ["for-each-ref" "--format=%(refname)%09%(objectname)%09%(*objectname)" "refs/heads" "refs/remotes" "refs/tags"])
        tip (if (and start (not= start "HEAD")) (commit-id dir start)
                (when (= 0 (:exit head)) (str/trim (:text head))))
        log (when tip (output dir ["log" "--topo-order" "--no-show-signature" "--no-notes"
                                   "--format=%H%x00%P%x00%an%x00%as%x00%s"
                                   (str "--skip=" (if (and (integer? offset) (<= 0 offset)) offset 0))
                                   (str "-" (inc page)) tip "--"]))
        rows (remove str/blank? (str/split-lines (or log "")))]
    {:head (some-> (:text head) str/trim not-empty)
     :branch (some-> (:text (git/run dir ["symbolic-ref" "--quiet" "HEAD"])) str/trim not-empty)
     :refs (mapv (fn [line]
                   (let [[ref sha peeled] (str/split line #"\t")]
                     {:ref ref :sha (or peeled sha)}))
                 (remove str/blank? (str/split-lines refs)))
     :more? (> (count rows) page)
     :commits (mapv (fn [line]
                      (let [[sha parents author date title] (str/split line #"\u0000" 5)]
                        {:sha sha :parents (if (str/blank? parents) [] (str/split parents #" "))
                         :author author :date date :title title}))
                    (take page rows))}))

(defn- empty-tree [dir]
  (str/trim (output dir ["hash-object" "-t" "tree" "--stdin"])))

(defn revisions [dir {:keys [base tip ancestor?]}]
  (let [b (commit-id dir tip)
        a (case base
            "empty-tree" (empty-tree dir)
            nil (or (second (str/split (str/trim (output dir ["rev-list" "--parents" "-1" b])) #" "))
                    (empty-tree dir))
            (commit-id dir base))]
    [(if (and base ancestor?) (str/trim (output dir ["merge-base" a b])) a) b]))

(defn comparison [dir [a b :as revisions]]
  ;; With renames disabled, raw records and numstat entries have identical order.
  (let [text (output dir ["diff" "--no-ext-diff" "--no-textconv" "--raw" "--numstat" "-z"
                          "--no-renames" "--no-relative" a b "--" "."])
        entries (if (empty? text) [] (str/split text #"\u0000"))
        [raw stats] (split-at (* 2 (quot (count entries) 3)) entries)]
    {:revisions revisions
     :files (mapv (fn [[info path] stat]
                    (let [[added deleted] (str/split stat #"\t" 3)]
                      (cond-> {:path path :status (str (last info))}
                        (not= added "-") (assoc :added (parse-long added) :deleted (parse-long deleted)))))
                  (partition 2 raw) stats)}))
