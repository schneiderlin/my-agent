(ns com.zihao.my-agent-articles.export-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-articles.export :as export])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(deftest exports-hydratable-index-and-article
  (let [root (.toFile (Files/createTempDirectory "article-export" (make-array FileAttribute 0)))
        output (java.io.File. root "public")
        js-root (java.io.File. root "js")]
    (.mkdirs js-root)
    (spit (java.io.File. js-root "main.js") "// fixture")
    (export/export! output "../../content/my-agent/articles" js-root "https://example.test")
    (let [index (slurp (java.io.File. output "articles/index.html"))
          detail (slurp (java.io.File. output "articles/interactive-diffs/index.html"))]
      (is (str/includes? index "href=\"/articles/interactive-diffs\""))
      (is (str/includes? index "rel=\"canonical\" href=\"https://example.test/\""))
      (is (str/includes? detail "id=\"__rf_payload\""))
      (is (str/includes? detail "data-diff-render=\"difftastic\""))
      (is (str/includes? detail "src=\"/articles-assets/main.js\""))
      (is (not (str/includes? detail "/articles-assets/dev-reload.js")))
      (is (str/includes? detail "rel=\"canonical\""))
      (is (str/includes? (slurp (java.io.File. output "articles/feed.xml"))
                         "<link>https://example.test/articles/interactive-diffs</link>"))
      (is (str/includes? (slurp (java.io.File. output "articles/sitemap.xml"))
                         "<lastmod>2026-10-24</lastmod>")))))
