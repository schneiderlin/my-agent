(ns my-agent-runner.thread-workdir
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [my-agent-runner.git :as git])
  (:import [java.io File]))

(defn open [path]
  {:path path :lock (Object.)})

(defn- overrides [{:keys [path]}]
  (if (fs/exists? path) (edn/read-string (slurp path)) {}))

(defn snapshot [store]
  (mapv (fn [[[thread-id _project] directory]]
          {:thread-id thread-id :directory directory})
        (overrides store)))

(defn- canonical [path]
  (.getCanonicalPath (File. ^String path)))

(defn- worktree-directory? [directory]
  (and (fs/directory? directory)
       (= directory (canonical directory))
       (fs/exists? (fs/path directory ".git"))))

(defn resolve-directory [store thread-id project]
  (if-let [directory (get (overrides store) [thread-id project])]
    (if (worktree-directory? directory)
      directory
      (throw (ex-info "The current worktree no longer exists. No operation was performed. Use switch_worktree to select another worktree or reset to the project directory."
                      {:code :missing-worktree})))
    project))

(defn- git-common-directory [directory]
  (let [{:keys [exit text]} (git/run (File. ^String directory)
                                    ["rev-parse" "--path-format=absolute" "--git-common-dir"])]
    (when (= 0 exit)
      (canonical (str/replace text #"\r?\n$" "")))))

(defn worktrees [project]
  (let [{:keys [exit text]} (git/run (File. ^String project) ["worktree" "list" "--porcelain" "-z"])]
    (when (= 0 exit)
      (into [] (keep (fn [line]
                       (when (str/starts-with? line "worktree ")
                         (canonical (subs line 9)))))
            (str/split text #"\u0000")))))

(defn linked? [project target]
  (and (worktree-directory? target)
       (some #{target} (worktrees project))
       (when-let [common (git-common-directory project)]
         (= common (git-common-directory target)))))

(defn switch!
  "Set a thread's directory to an existing linked worktree, or reset it with nil."
  [{:keys [path lock] :as store} thread-id project target]
  (let [target (when (some? target)
                 (when-not (and (string? target) (.isAbsolute (File. ^String target)))
                   (throw (ex-info "Use an absolute worktree path or omit path to reset." {})))
                 (canonical target))]
    (when-not (fs/directory? (or target project))
      (throw (ex-info "The requested worktree directory does not exist." {})))
    (when (and target (not (linked? project target)))
      (throw (ex-info "The target is not an existing worktree of this thread's project." {})))
    (locking lock
      (let [key [thread-id project]
            current (overrides store)
            next (if (or (nil? target) (= target (canonical project)))
                   (dissoc current key)
                   (assoc current key target))]
        (when (not= current next)
          (let [temp (fs/create-temp-file {:dir (fs/parent path) :prefix ".thread-worktrees-"})]
            (try
              (spit (str temp) (pr-str next))
              (fs/move temp path {:replace-existing true :atomic-move true})
              (finally (fs/delete-if-exists temp)))))
        (contains? next key)))))
