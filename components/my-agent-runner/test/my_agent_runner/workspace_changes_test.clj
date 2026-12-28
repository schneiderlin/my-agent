(ns my-agent-runner.workspace-changes-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is]]
            [my-agent-runner.code-worker :as worker]
            [my-agent-runner.definitions :as definitions]
            [my-agent-runner.thread-workdir :as thread-workdir]
            [my-agent-runner.workspace-changes :as changes]))

(defn- git! [directory & args]
  (let [process (.start (doto (ProcessBuilder. (into ["git"] args))
                         (.directory (fs/file directory))))]
    (assert (zero? (.waitFor process)) (str args))))

(deftest definition-handles-cannot-widen-or-outlive-source-access
  (let [repo (fs/create-temp-dir) folder (fs/create-dir (fs/path repo "src"))
        scope (str (fs/canonicalize folder)) grants (atom [scope])
        caller (str (fs/path folder "X.java")) target (str (fs/path folder "A.java"))
        request {:runner-id "r" :scope scope :workdir scope :path "src/X.java" :source-side "worktree"}
        navigate (fn [q] (definitions/navigate! #(changes/authorized-directory "r" @grants nil q) (constantly true) q))]
    (try
      (git! repo "init" "-q")
      (spit caller "class X {}") (spit target "class A {}")
      (spit (str (fs/path repo "A.java")) "class A {}")
      (git! repo "add" ".")
      (git! repo "-c" "user.name=Test" "-c" "user.email=test@example.com" "commit" "-qm" "initial")
      (spit caller "class X extends A {}")
      (let [q (assoc request :expected-blob (:blob (changes/review "r" @grants request)) :line 1 :column 17)]
        (with-redefs [worker/query! (fn [{:keys [discover files]}]
                                      (if discover {:need ["A.java"]}
                                          {:status "resolved" :targets (mapv #(select-keys % [:path]) (rest files))}))]
          (let [answer (navigate q) {:keys [path blob handle]} (first (:targets answer))
                open (assoc request :handle handle :path path :expected-blob blob)]
            (is (= ["src/A.java"] (mapv :path (:targets answer))))
            (is (:missing? (changes/review "r" @grants open)))
            (is (= "class A {}" (:text (navigate open))))
            (is (= "stale" (:status (navigate (assoc open :path "src/../A.java")))))
            (is (= "denied" (:status (navigate (dissoc open :handle)))))
            (spit target "class A { int changed; }")
            (is (= "stale" (:status (navigate open))))
            (reset! grants [])
            (is (= "denied" (:status (navigate q))))
            (is (= "denied" (:status (navigate open)))))))
      (finally (fs/delete-tree repo)))))

(deftest unpushed-is-the-net-committed-diff-in-the-thread-folder
  (let [repo (fs/create-temp-dir)
        dir (fs/create-dir (fs/path repo "scope"))
        file (str (fs/path dir "a b.txt"))
        commit! (fn [text]
                  (spit file (str text "\n"))
                  (spit (str (fs/path repo "outside")) text)
                  (git! repo "add" ".")
                  (git! repo "-c" "user.name=Test" "-c" "user.email=test@example.com" "commit" "-qm" text))
        review #(changes/review "local" [(str repo)]
                                {:runner-id "local" :workdir (str dir) :range "unpushed" :path %})]
    (try
      (git! repo "init" "-q" "-b" "topic")
      (is (= [] (:files (review nil))))
      (commit! "base")
      (is (= [{:path "scope/a b.txt" :status "A"}] (:files (review nil))))
      (git! repo "remote" "add" "origin" ".")
      (git! repo "update-ref" "refs/remotes/origin/trunk" "HEAD")
      (commit! "middle")
      (commit! "final")
      (spit file "staged\n")
      (git! repo "add" ".")
      (spit file "working\n")
      (is (= [{:path "scope/a b.txt" :status "M"}] (:files (review nil))))
      (is (:missing? (review "outside")))
      (let [[a b] (:revisions (review nil))
            read! #(changes/review "local" [(str repo)]
                                   (merge {:runner-id "local" :workdir (str dir) :range "compare"
                                           :base a :tip b :path "scope/a b.txt"} %))]
        (is (= "base\n" (:text (read! {:source-side "base"}))))
        (is (= "final\n" (:text (read! {:source-side "tip"}))))
        (is (:missing? (read! {:source-side "tip" :path "outside"})))
        (is (:missing? (read! {:source-side "worktree"})))
        (let [[denied ok] (:patches (read! {:paths ["outside" "scope/a b.txt"]}))]
          (is (:missing? denied))
          (is (re-find #"\+final" (get-in ok [:comparison :patch]))))
        (is (:stale-worktree? (read! {:scope "elsewhere" :paths ["scope/a b.txt"]}))))
      (is (re-find #"(?m)^-base\n\+final$" (get-in (review "scope/a b.txt") [:unpushed :patch])))
      (git! repo "update-ref" "refs/remotes/origin/other" "HEAD")
      (is (= [] (:files (review nil))))
      (git! repo "branch" "--set-upstream-to=origin/trunk" "topic")
      (is (= 1 (count (:files (review nil)))))
      (git! repo "update-ref" "refs/remotes/origin/trunk" "HEAD")
      (is (= [] (:files (review nil))))
      (finally (fs/delete-tree repo)))))

(deftest comparing-divergent-refs-excludes-base-only-changes-when-requested
  (let [repo (fs/create-temp-dir)
        review #(changes/review "local" [(str repo)]
                                (merge {:runner-id "local" :workdir (str repo) :range "compare"} %))
        commit! (fn [name]
                  (spit (str (fs/path repo name)) "one\ntwo\n")
                  (git! repo "add" ".")
                  (git! repo "-c" "user.name=Test" "-c" "user.email=test@example.com" "commit" "-qm" name))]
    (try
      (git! repo "init" "-q" "-b" "main")
      (commit! "shared")
      (git! repo "branch" "topic")
      (commit! "upstream")
      (git! repo "checkout" "-q" "topic")
      (commit! "local file")
      (let [history (review {:range "history"})
            query {:base "refs/heads/main" :tip (:head history)}
            branch (assoc query :ancestor? true)]
        (is (= ["local file" "shared"] (mapv :title (:commits history))))
        (is (= ["local file" "upstream"] (mapv :path (:files (review query)))))
        (is (= [{:status "A" :path "local file" :added 2 :deleted 0}] (:files (review branch))))
        (is (re-find #"\+two" (get-in (review (assoc branch :path "local file")) [:comparison :patch])))
        (is (:invalid-revision? (review {:tip "--all"})))
        (is (:missing? (review (assoc branch :path "upstream")))))
      (finally (fs/delete-tree repo)))))

(deftest only-local-authorized-thread-directory-is-reviewed
  (let [repo (fs/create-temp-dir {:prefix "runner-changes-"})
        outside (fs/create-temp-dir {:prefix "runner-no-repo-"})
        dir (fs/path repo "scope")
        file (str (fs/path dir "a b.txt"))
        payload {:runner-id "local" :workdir (str dir)}
        review #(changes/review "local" [(str repo)] (merge payload %))]
    (try
      (fs/create-dirs dir)
      (git! repo "init" "-q")
      (spit file "original\n")
      (spit (str (fs/path repo "outside.txt")) "original\n")
      (git! repo "add" ".")
      (git! repo "-c" "user.name=Test" "-c" "user.email=test@example.com" "commit" "-qm" "initial")
      (spit file "staged text\n")
      (git! repo "add" "scope/a b.txt")
      (spit file "working text\n")
      (spit (str (fs/path repo "outside.txt")) "not in thread folder\n")
      (spit (str (fs/path dir "new.txt")) "untracked text\n")
      (is (= {:available? false} (review {:runner-id "remote"})))
      (is (= {:available? false} (changes/review "local" [(str outside)] payload)))
      (is (= {:available? false} (changes/review "local" [(str outside)] (assoc payload :workdir (str outside)))))
      (is (= {:available? true} (review {:probe? true})))
      (is (= [{:path "scope/a b.txt" :status "MM"} {:path "scope/new.txt" :status "??"}]
             (:files (review {}))))
      (is (:missing? (review {:path "outside.txt"})))
      (let [result (review {:path "scope/a b.txt"})]
        (is (re-find #"(?m)^\+staged text$" (get-in result [:staged :patch])))
        (is (re-find #"(?m)^-staged text\n\+working text$" (get-in result [:unstaged :patch]))))
      (is (re-find #"(?m)^\+untracked text$" (get-in (review {:path "scope/new.txt"}) [:unstaged :patch])))
      (let [read! #(review {:path "scope/a b.txt" :source-side %})]
        (is (= ["original\n" "staged text\n" "working text\n"] (mapv (comp :text read!) ["head" "index" "worktree"])))
        (is (:stale-source? (review {:path "scope/a b.txt" :source-side "index" :expected-blob "obsolete"})))
        (is (:missing? (review {:path "outside.txt" :source-side "worktree"})))
        (is (:missing? (review {:path "scope/../outside.txt" :source-side "worktree"})))
        (is (= "untracked text\n" (:text (review {:path "scope/new.txt" :source-side "worktree"})))))
      (let [path "scope/a b.txt"
            diff (get-in (review {:path path}) [:unstaged :patch])
            oid (second (re-find #"(?m)^index [0-9a-f]+\.\.([0-9a-f]+)" diff))
            read! #(review {:path path :source-side "worktree" :expected-blob oid})]
        (is (= "working text\n" (:text (read!))))
        (spit file "changed again")
        (is (:stale-source? (read!)))
        (spit file "a\u0000b")
        (is (:binary? (review {:path path :source-side "worktree"})))
        (spit file (apply str (repeat 524289 "x")))
        (is (:too-large? (review {:path path :source-side "worktree"})))
        (when-not (fs/windows?)
          (fs/create-sym-link (fs/path dir "link") (fs/path repo "outside.txt"))
          (is (:missing? (review {:path "scope/link" :source-side "worktree"})))))
      (finally
        (fs/delete-tree repo)
        (fs/delete-tree outside)))))

(deftest changes-follow-the-persisted-thread-worktree
  (let [root (fs/create-temp-dir {:prefix "runner-worktree-"})
        project (str (fs/path root "project"))
        sibling (str (fs/path root "sibling"))
        unrelated (str (fs/path root "unrelated"))
        store-path (str (fs/path root "overrides.edn"))
        payload {:runner-id "local" :workdir project :thread-id "one"}]
    (try
      (fs/create-dirs project)
      (fs/create-dirs unrelated)
      (git! unrelated "init" "-q")
      (git! project "init" "-q")
      (spit (str (fs/path project "shared.txt")) "base\n")
      (git! project "add" ".")
      (git! project "-c" "user.name=Test" "-c" "user.email=test@example.com" "commit" "-qm" "initial")
      (git! project "worktree" "add" "-q" "--detach" sibling "HEAD")
      (spit (str (fs/path project "shared.txt")) "original folder\n")
      (spit (str (fs/path sibling "shared.txt")) "switched folder\n")
      (let [store (thread-workdir/open store-path)
            original (changes/review "local" [project] payload store)]
        (is (thread-workdir/switch! store "one" project sibling))
        (is (thrown? clojure.lang.ExceptionInfo (thread-workdir/switch! store "one" project unrelated)))
        (let [reopened (thread-workdir/open store-path)
              review #(changes/review "local" [project] (merge payload %) reopened)]
          (is (:missing-worktree? (review {:tree unrelated})))
          (is (= (:scope original) (:scope (review {:tree (:scope original)}))))
          (is (:stale-worktree? (review {:path "shared.txt" :scope (:scope original)})))
          (is (= "switched folder\n" (:text (review {:path "shared.txt" :source-side "worktree"}))))
          (is (re-find #"(?m)^\+switched folder$" (get-in (review {:path "shared.txt"}) [:unstaged :patch])))
          (is (re-find #"(?m)^\+original folder$"
                       (get-in (review {:thread-id "two" :path "shared.txt"}) [:unstaged :patch])))
          (is (= {:available? false} (review {:runner-id "remote"})))
          (git! project "worktree" "remove" "--force" sibling)
          (is (= {:available? true :missing-worktree? true} (review {})))
          (is (false? (thread-workdir/switch! reopened "one" project nil)))
          (is (= original (review {})))))
      (finally (fs/delete-tree root)))))
