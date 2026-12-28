(ns my-agent-runner.desktop-links-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is testing]]
            [my-agent-runner.desktop-links :as links])
  (:import [java.io FileOutputStream]
           [java.util Base64]
           [java.util.zip ZipEntry ZipOutputStream]))

(defn- failure-code
  [thunk]
  (:code (ex-data (try
                    (thunk)
                    (catch Exception error error)))))

(deftest external-url-allows-only-absolute-http-destinations
  (is (= "https://example.com/report?q=1"
         (links/external-url "https://example.com/report?q=1")))
  (is (= "http://localhost:3000/preview"
         (links/external-url "http://localhost:3000/preview")))
  (doseq [target ["file:///tmp/report.txt"
                  "javascript:alert(1)"
                  "https:relative"
                  "/settings"]]
    (is (= :url-not-allowed
           (failure-code #(links/external-url target)))
        target)))

(deftest workspace-path-resolves-files-anywhere-on-this-machine
  (let [root (fs/create-temp-dir {:prefix "runner-links-"})
        workdir (fs/path root "project")
        outside (fs/path root "outside.md")
        report (fs/path workdir "reports" "result.md")]
    (try
      (fs/create-dirs (fs/parent report))
      (spit (str report) "result")
      (spit (str outside) "outside")
      (testing "a workdir-relative destination resolves against the workdir"
        (is (= {:path (.getCanonicalPath (.toFile report)) :presentation :open}
               (links/workspace-path (str workdir) "reports/result.md"))))
      (testing "a file:// destination carries its own absolute path"
        (is (= {:path (.getCanonicalPath (.toFile report)) :presentation :open}
               (links/workspace-path (str workdir) (str (.toUri report))))))
      (testing "a Thread may link a file it did not create"
        (is (= {:path (.getCanonicalPath (.toFile outside)) :presentation :open}
               (links/workspace-path (str workdir) (str outside)))
            "containment to the workdir is deliberately not required")
        (is (= {:path (.getCanonicalPath (.toFile outside)) :presentation :open}
               (links/workspace-path nil (str outside)))
            "an absolute destination needs no workdir at all"))
      (testing "a relative destination without a workdir cannot be resolved"
        (is (= :invalid-path
               (failure-code #(links/workspace-path nil "reports/result.md")))))
      (testing "missing files fail before the native shell is called"
        (is (= :missing-path
               (failure-code #(links/workspace-path (str workdir) "missing.md")))))
      (finally
        (fs/delete-tree root)))))

(deftest markdown-preview-is-bounded-to-runner-directories
  (let [root (fs/create-temp-dir {:prefix "runner-markdown-"})
        project (fs/path root "project")
        outsider (fs/path root "project-other" "outside.md")
        report (fs/path project "REPORT.MD")
        symlink (fs/path project "outside.md")
        large (fs/path project "large.md")]
    (try
      (fs/create-dirs project)
      (fs/create-dirs (fs/parent outsider))
      (spit (str outsider) "not shared")
      (spit (str report) "# 报告")
      (spit (str large) (apply str (repeat (inc (* 512 1024)) "a")))
      (fs/create-sym-link symlink outsider)
      (let [preview (partial links/read-workspace-markdown [(str project)] (str project))]
        (is (= {:path (.getCanonicalPath (.toFile report)) :title "REPORT.MD" :source "# 报告"}
               (preview "REPORT.MD")))
        (is (= (preview "REPORT.MD") (preview (str (.toUri report)))))
        (doseq [file [outsider symlink large]]
          (is (thrown? clojure.lang.ExceptionInfo (preview (str file))) (str file))))
      (finally
        (fs/delete-tree root)))))

(deftest epub-preview-reads-only-bounded-local-archives
  (let [root (fs/create-temp-dir {:prefix "runner-epub-test-"})
        project (fs/create-dirs (fs/path root "project"))
        book (fs/path project "Sample Book.EPUB")
        outside (fs/path root "Outside.epub")
        symlink (fs/path project "Link.epub")
        read-book (partial links/read-workspace-epub [(str project)] (str project))
        write-book (fn [file mime chapter]
                     (with-open [zip (ZipOutputStream. (FileOutputStream. (.toFile file)))]
                       (doseq [[name content] [["mimetype" mime] ["META-INF/container.xml" "<container/>"]
                                               ["chapter.xhtml" chapter]]]
                         (.putNextEntry zip (ZipEntry. name))
                         (.write zip (.getBytes content "UTF-8"))
                         (.closeEntry zip))))]
    (try
      (write-book book "application/epub+zip" "first edition")
      (fs/copy book outside)
      (fs/create-sym-link symlink outside)
      (let [{:keys [path title book-id data-base64]} (read-book "Sample Book.EPUB")]
        (is (= (.getCanonicalPath (.toFile book)) path))
        (is (= "Sample Book.EPUB" title))
        (is (java.util.Arrays/equals (fs/read-all-bytes book) (.decode (Base64/getDecoder) data-base64)))
        (is (= book-id (:book-id (read-book (str (.toUri book))))))
        (write-book book "application/epub+zip" "second edition")
        (is (not= book-id (:book-id (read-book "Sample Book.EPUB")))))
      (doseq [path [outside symlink]]
        (is (= :outside-preview-scope (failure-code #(read-book (str path))))))
      (write-book book "application/zip" "ordinary archive")
      (is (= :invalid-epub (failure-code #(read-book "Sample Book.EPUB"))))
      (finally
        (fs/delete-tree root)))))

(deftest workspace-path-presents-unvetted-types-through-the-file-manager
  (let [root (fs/create-temp-dir {:prefix "runner-links-"})
        script (fs/path root "install.command")
        archive (fs/path root "bundle.zip")
        extensionless (fs/path root "Makefile")
        document (fs/path root "REPORT.MD")]
    (try
      (doseq [file [script archive extensionless document]]
        (spit (str file) file))
      (testing "document, image, and text types open in the default program"
        (is (= :open (:presentation (links/workspace-path nil (str document))))
            "the extension is matched case-insensitively"))
      (testing "every other type is only revealed, never launched"
        (doseq [file [script archive extensionless]]
          (is (= :reveal (:presentation (links/workspace-path nil (str file))))
              (str file))))
      (finally
        (fs/delete-tree root)))))
