(ns my-agent-runner.definitions
  (:require [clojure.string :as str]
            [my-agent-runner.code-worker :as worker]
            [my-agent-runner.git :as git]
            [my-agent-runner.workspace-changes :as changes]))

(defonce ^:private locations (atom []))
(defonce ^:private manifests (atom []))
(defonce ^:private immutable-inputs (atom []))
(defonce ^:private answers (atom []))

(defn- manifest [dir version]
  (let [key [(str dir) version]
        fixed? (not (#{"head" "worktree" "index"} version))]
    (or (when fixed? (some (fn [[k paths]] (when (= k key) paths)) @manifests))
        (let [args (case version
                     "worktree" ["ls-files" "--full-name" "--cached" "--others" "--exclude-standard" "-z" "--" "."]
                     "index" ["ls-files" "--full-name" "--stage" "-z" "--" "."]
                     ["ls-tree" "--full-name" "-rz" (if (= "head" version) "HEAD" version) "--" "."])
              {:keys [text exit]} (git/run-bounded dir args 8388608)]
          (when-not (= exit 0) (throw (ex-info "Incomplete manifest" {})))
          (let [paths (into #{} (keep (fn [entry]
                                        (let [path (if (= version "worktree") entry
                                                       (when (str/starts-with? entry "100")
                                                         (second (str/split entry #"\t" 2))))]
                                          (when (and path (re-find #"\.(java|clj[cs]?)$" path)
                                                     (not (re-find #"[\\:\r\n]|(^|/)\.\.?/" path))) path))))
                            (str/split text #"\u0000"))]
            (when fixed? (swap! manifests #(vec (take 4 (cons [key paths] %)))))
            paths)))))

(defn- candidates [paths caller need]
  (let [by-name (group-by #(last (str/split % #"/")) need)]
    (sort (for [path paths :when (and (not= caller path)
                                      (some #(or (= path %) (str/ends-with? path (str "/" %)))
                                            (by-name (last (str/split path #"/")))))] path))))

(defn- issue! [context files target]
  (when-let [file (some #(when (= (:path %) (:path target)) %) files)]
    (let [handle (str (random-uuid))
          record {:context context :path (:path file) :blob (:blob file) :handle handle}]
      (swap! locations #(vec (take 128 (cons record %))))
      (assoc target :handle handle :blob (:blob file)))))

(defn- inputs [key read! path need paths]
  (or (when key (some (fn [[k files]] (when (= k [key need]) files)) @immutable-inputs))
      (let [matching (candidates paths path need)]
        (when (<= (count matching) 24)
          (let [files (mapv #(read! % nil) matching)]
            (when (and key (every? :text files))
              (swap! immutable-inputs #(vec (take 4 (cons [[key need] files] %)))))
            files)))))

(defn navigate! [authorize! allow! {:keys [source-side path handle expected-blob line column base tip scope runner-id] :as request}]
  (let [dir (authorize!)
        version (case source-side "tip" tip "base" base ("head" "index" "worktree") source-side nil)
        fixed? (and (#{"base" "tip"} source-side) (string? version) (re-matches #"[0-9a-f]{40,64}" version))
        context [runner-id scope version source-side]
        location (when handle (some #(when (= handle (:handle %)) %) @locations))
        revisions (when fixed? [base tip])
        key (when (and fixed? line) [context path expected-blob line column])
        cached (when key (some (fn [[k answer]] (when (= k key) answer)) @answers))
        read! (fn [p oid] (assoc (changes/source dir p revisions source-side oid) :path p))]
    (cond
      (not (and dir (or fixed? (#{"head" "index" "worktree"} source-side)))) {:status "denied"}
      (and handle (not= [context path expected-blob] ((juxt :context :path :blob) location))) {:status "stale"}
      (not (and (string? expected-blob) (string? path))) {:status "stale"}
      (and (not handle) (not (changes/changed-source? dir request))) {:status "denied"}
      (not (allow! scope)) {:status "denied"}
      (not (contains? (manifest dir version) path)) {:status "stale"}
      (and cached (every? (fn [target] (some #(= (:handle target) (:handle %)) @locations)) (:targets cached))) cached
      :else
      (let [caller (read! path expected-blob)]
        (cond
          (not (:text caller)) {:status "stale"}
          (and location (not line)) (if (= dir (authorize!)) (assoc caller :status "opened") {:status "denied"})
          (not (and (pos-int? line) (pos-int? column))) {:status "denied"}
          :else
          (let [query {:scope scope :snapshot version :path path :line line :column column :files [caller]}
                {:keys [need]} (worker/query! (assoc query :discover true))
                dependencies (when need (inputs (when fixed? [context path]) read! path need (manifest dir version)))]
            (if (nil? dependencies) {:status "unavailable"}
              (let [files (into [caller] dependencies)
                    answer (if (every? :text files) (worker/query! (assoc query :files files))
                               {:status "unresolved" :reason "incomplete"})]
                (cond
                  (not= dir (authorize!)) {:status "denied"}
                  (and (not fixed?) (or (not= (map :path dependencies) (candidates (manifest dir version) path need))
                                        (not-every? #(= (:blob %) (:blob (read! (:path %) nil))) files))) {:status "stale"}
                  (:targets answer)
                  (let [result (update answer :targets #(mapv (partial issue! context files) %))]
                    (when key (swap! answers #(vec (take 64 (cons [key result] %)))))
                    result)
                  :else answer)))))))))
