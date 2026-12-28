(ns com.zihao.agent-skill.catalog-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-skill.catalog :as catalog])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn- temp-dir []
  (.toFile (Files/createTempDirectory "agent-skill-catalog" (make-array FileAttribute 0))))

(defn- write! [dir path content]
  (let [file (io/file dir path)]
    (io/make-parents file)
    (spit file content)))

(defn- package! [root package name description]
  (write! (io/file root package) "SKILL.md"
          (str "---\nname: " name "\ndescription: " description "\n---\n\nbody of " name "\n")))

(defn- with-root [f]
  (let [dir (temp-dir)]
    (try (f (io/file dir "server-skills"))
         (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file true))))))

(deftest header-reads-the-runner-frontmatter-subset
  (is (= {:name "alpha" :description "Alpha skill"}
         (catalog/header "---\nname: alpha\ndescription: Alpha skill\n---\nbody")))
  (testing "quotes are stripped and the first occurrence wins"
    (is (= {:name "quoted" :description "second"}
           (catalog/header "---\nname: \"quoted\"\nname: ignored\ndescription: 'second'\ndescription: ignored\n---\n"))))
  (testing "lines outside the fence are body, not metadata"
    (is (= {:name "alpha" :description "Alpha"}
           (catalog/header "---\nname: alpha\ndescription: Alpha\n---\nname: not-metadata\ndescription: not-metadata"))))
  (testing "a package without usable frontmatter has no row"
    (doseq [body [nil "" "plain body without frontmatter"
                  "---\nname: alpha\n---"                       ; no description
                  "---\ndescription: only\n---"                 ; no name
                  "---\nname: \"  \"\ndescription: blank\n---"]] ; blank name
      (is (nil? (catalog/header body))))))

(deftest catalog-scans-packages-by-directory-order
  (with-root
    (fn [root]
      (package! root "zeta" "zeta-skill" "Zeta skill")
      (package! root "alpha" "alpha-skill" "Alpha skill")
      (is (= [{:name "alpha-skill" :description "Alpha skill" :package "alpha"
               :scope "server" :source "server-skills"}
              {:name "zeta-skill" :description "Zeta skill" :package "zeta"
               :scope "server" :source "server-skills"}]
             (catalog/catalog root))))))

(deftest catalog-skips-unusable-packages-without-failing
  (with-root
    (fn [root]
      (package! root "usable" "usable-skill" "Usable skill")
      (write! root "no-skill-md/notes.md" "stray")
      (write! root "no-fence/SKILL.md" "plain body without frontmatter")
      (write! root "no-description/SKILL.md" "---\nname: lonely\n---\n")
      (write! root "stray.md" "not a package")
      (is (= ["usable-skill"] (mapv :name (catalog/catalog root))))
      (testing "an absent root is the feature being absent"
        (is (empty? (catalog/catalog (io/file root "missing"))))
        (is (empty? (catalog/catalog nil)))
        (is (empty? (catalog/catalog "  ")))))))

(deftest catalog-keeps-the-first-package-per-skill-name
  (with-root
    (fn [root]
      (package! root "a-first" "duplicate" "First")
      (package! root "b-second" "duplicate" "Second")
      (package! root "c-other" "other" "Other")
      (is (= [["duplicate" "a-first"] ["other" "c-other"]]
             (mapv (juxt :name :package) (catalog/catalog root)))))))

(deftest merge-keeps-runner-order-and-drops-shadowed-server-rows
  (let [runner [{:name "shared" :description "Runner" :path "/repo/SKILL.md"
                 :scope "repo" :source "repo-agents-skills"}
                {:name "repo-only" :description "Repo" :path "/repo/other/SKILL.md"
                 :scope "repo" :source "repo-agents-skills"}]
        server [{:name "shared" :description "Server" :package "shared"
                 :scope "server" :source "server-skills"}
                {:name "server-only" :description "Server" :package "server-only"
                 :scope "server" :source "server-skills"}]]
    (is (= ["shared" "repo-only" "server-only"] (mapv :name (catalog/merge-catalog runner server))))
    (testing "the Runner row, not a merged copy, keeps the colliding name"
      (is (= "/repo/SKILL.md" (:path (first (catalog/merge-catalog runner server))))))
    (testing "no server skills leaves the runner catalog untouched"
      (is (= runner (catalog/merge-catalog runner []))))
    (testing "no skills at all"
      (is (empty? (catalog/merge-catalog nil nil))))))

(deftest server-rows-read-the-frozen-config
  (let [config {:creation-context
                {:skills [{:name "runner" :scope "repo" :source "repo-agents-skills"}
                          {:name "server" :scope "server" :source "server-skills"
                           :package "server"}]}}]
    (is (= ["server"] (mapv :name (catalog/server-rows config))))
    (is (empty? (catalog/server-rows {:creation-context {}})))))
