(ns com.zihao.my-agent-articles.content-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-articles.content :as content])
  (:import [java.io File]
           [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(deftest scene-markers-preserve-position-among-markdown-blocks
  (let [file (File/createTempFile "article-scenes" ".md")]
    (try
      (spit file (str "---\nslug: replays\ntitle: Replays\ndate: 2026-12-03\n---\n"
                      "{{demo:thread-collaboration-interface-audit}}\n\n"
                      "## Between the replays\n\n"
                      "{{demo:thread-collaboration-map-editor}}\n"))
      (is (= [{:type :demo :id "thread-collaboration-interface-audit"}
              {:type :markdown :hiccup [:div [:h2 "Between the replays"]]}
              {:type :demo :id "thread-collaboration-map-editor"}]
             (:blocks (content/read-article file))))
      (finally (.delete file)))))

(deftest rejects-unregistered-demo
  (let [dir (.toFile (Files/createTempDirectory "articles" (make-array FileAttribute 0)))
        file (java.io.File. dir "bad.md")]
    (spit file (str "---\nslug: bad\ntitle: Bad\ndate: 2026-10-24\n---\n"
                    "{{demo:execute-anything}}"))
    (testing "Markdown cannot name arbitrary executable demos"
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Unknown article demo"
                            (content/read-article file))))))
