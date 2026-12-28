(ns com.zihao.agent-skill.load-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-skill.catalog :as catalog]
            [com.zihao.agent-skill.load :as load])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn- temp-dir []
  (.toFile (Files/createTempDirectory "agent-skill-load" (make-array FileAttribute 0))))

(defn- write! [dir path content]
  (let [file (io/file dir path)]
    (io/make-parents file)
    (spit file content)))

(defn- package! [root package name description body]
  (write! (io/file root package) "SKILL.md"
          (str "---\nname: " name "\ndescription: " description "\n---\n\n" body)))

(defn- await! [task]
  (let [done (promise)
        cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))
        [status value] (deref done 5000 [:timeout nil])]
    (case status
      :ok value
      :error (throw value)
      (do (cancel) (throw (ex-info "task timed out" {}))))))

(defn- failure-code [thunk]
  (try (thunk) nil (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))

(defn- with-root [f]
  (let [dir (temp-dir)]
    (try (f (io/file dir "server-skills"))
         (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file true))))))

(defn- call [name file]
  {:id "call-1" :name catalog/load-skill-tool
   :args (cond-> {"name" name} (some? file) (assoc "file" file))})

(deftest tool-tasks-resolve-only-frozen-server-rows
  (with-root
    (fn [root]
      (package! root "alpha" "alpha" "Alpha skill" "alpha body")
      (let [server (catalog/catalog root)
            config {:creation-context {:skills (catalog/merge-catalog [] server)}}
            tool-tasks (load/tool-tasks {:root root :config config})]
        (is (= {} (load/tool-tasks {:root root :config {:creation-context {:skills []}}})))
        (let [selected (load/tool-tasks {:root root :config {:agent-definition {:tools [load/tool-definition]}}})]
          (is (= :unknown_skill (failure-code #(await! ((get selected catalog/load-skill-tool)
                                                        {} (call "alpha" nil)))))
              "an explicitly selected tool handles empty catalogues locally without scanning again"))
        (is (= #{catalog/load-skill-tool} (into #{} (keys tool-tasks))))
        (let [payload (await! ((get tool-tasks catalog/load-skill-tool)
                               {} (call "alpha" nil)))]
          (is (= {"name" "alpha" "scope" "server"
                  "body" "---\nname: alpha\ndescription: Alpha skill\n---\n\nalpha body"
                  "files" ["SKILL.md"]}
                 payload)))))))

(deftest load-returns-the-package-body-and-its-files
  (with-root
    (fn [root]
      (package! root "alpha" "alpha" "Alpha skill" "alpha body\n")
      (write! (io/file root "alpha") "references/notes.md" "alpha reference")
      (write! (io/file root "alpha") "references/nested/deep.md" "not listable")
      (let [rows (catalog/catalog root)]
        ;; The body is the whole package file, frontmatter included, exactly as
        ;; a Runner skill is read; only the catalog rows drop the header.
        (is (= {"name" "alpha" "scope" "server"
                "body" "---\nname: alpha\ndescription: Alpha skill\n---\n\nalpha body\n"
                "files" ["SKILL.md" "references/notes.md"]}
               (load/load-value root rows (call "alpha" nil))))
        (is (= {"name" "alpha" "scope" "server" "file" "SKILL.md"
                "content" "---\nname: alpha\ndescription: Alpha skill\n---\n\nalpha body\n"}
               (load/load-value root rows (call "alpha" "SKILL.md"))))
        (is (= {"name" "alpha" "scope" "server" "file" "references/notes.md"
                "content" "alpha reference"}
               (load/load-value root rows (call "alpha" "references/notes.md"))))
        (testing "content outside the listed package files is never resolved"
          (doseq [file ["references/nested/deep.md" "../outside.md" "/etc/passwd"
                        "./references/notes.md" "references"]]
            (is (= :skill_file_missing
                   (failure-code #(load/load-value root rows (call "alpha" file))))
                file)))
        (testing "an unknown file names the files that do exist"
          (is (str/includes? (try (load/load-value root rows (call "alpha" "missing.md"))
                                  (catch clojure.lang.ExceptionInfo error (ex-message error)))
                             "Package files: SKILL.md, references/notes.md")))))))

(deftest load-failures-name-the-catalog-instead-of-ending-the-turn
  (with-root
    (fn [root]
      (package! root "alpha" "alpha" "Alpha skill" "alpha body")
      (let [rows (catalog/merge-catalog
                   [{:name "repo-skill" :description "Repo" :path "/repo/SKILL.md"
                     :scope "repo" :source "repo-agents-skills"}]
                   (catalog/catalog root))]
        (is (= :invalid_skill_call (failure-code #(load/load-value root rows (call "  " nil)))))
        (is (= :unknown_skill (failure-code #(load/load-value root rows (call "nope" nil)))))
        (is (str/includes? (try (load/load-value root rows (call "nope" nil))
                                (catch clojure.lang.ExceptionInfo error (ex-message error)))
                           "This session's server skills: alpha"))
        (testing "a runner skill points back at its readable path"
          (is (= :runner_scope_skill
                 (failure-code #(load/load-value root rows (call "repo-skill" nil))))))
        (testing "a package removed after the session froze fails loudly"
          (doseq [file (reverse (file-seq (io/file root "alpha")))] (io/delete-file file true))
          (is (= :skill_not_installed
                 (failure-code #(load/load-value root rows (call "alpha" nil))))))
        (testing "a tampered package name cannot escape the catalog root"
          (let [tampered [{:name "evil" :scope "server" :source "server-skills"
                           :package "../outside"}]]
            (is (= :skill_not_installed
                   (failure-code #(load/load-value root tampered (call "evil" nil)))))))))))

(deftest oversized-bodies-truncate-on-a-character-boundary
  (with-root
    (fn [root]
      (let [body (apply str (repeat 20000 "中"))]
        (package! root "big" "big" "Big skill" body)
        (let [payload (load/load-value root (catalog/catalog root) (call "big" nil))
              text (get payload "body")]
          (is (true? (get payload "truncated")))
          (is (str/ends-with? text load/truncated-marker))
          (let [cut (subs text 0 (- (count text) (count load/truncated-marker)))]
            (is (<= (alength (.getBytes ^String cut "UTF-8")) load/output-byte-limit))
            (is (not (str/includes? cut "\ufffd")))
            (is (= cut (String. (.getBytes ^String cut "UTF-8") "UTF-8")))))))))
