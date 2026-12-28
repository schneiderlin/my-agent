(ns com.zihao.agent-rf2-chat-surface.link-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.link :as link]))

(deftest external-destinations-need-a-complete-http-url
  (doseq [destination ["https://example.com/report?q=1"
                       "http://example.com"
                       "HTTPS://Example.COM/Path"]]
    (is (= :external (link/destination-kind destination)) destination))
  (testing "a bare host is a file-shaped destination, not a URL"
    (is (= :workspace-file (link/destination-kind "example.com/report")))))

(deftest only-the-loopback-interface-is-a-local-service
  (doseq [destination ["http://localhost:3000/"
                       "https://localhost/preview"
                       "http://127.0.0.1:8080"
                       "https://127.0.0.1"
                       "http://[::1]:9000"]]
    (is (= :local-service (link/destination-kind destination)) destination))
  (testing "a loopback-looking hostname is an ordinary external destination"
    (doseq [destination ["http://localhost.evil.example/x"
                         "https://127.0.0.1.example.com/x"]]
      (is (= :external (link/destination-kind destination)) destination))))

(deftest root-paths-belong-to-the-application
  (doseq [destination ["/settings/agent" "/" "/admin/threads?x=1"]]
    (is (= :app-route (link/destination-kind destination)) destination))
  (testing "a protocol-relative destination belongs to the page origin"
    (is (= :unknown (link/destination-kind "//example.com/x"))))
  (testing "an absolute POSIX path stays reserved rather than opening a file"
    (is (= :app-route (link/destination-kind "/Users/demo/project/report.html")))))

(deftest path-destinations-stay-machine-local
  (doseq [destination ["result.zip"
                       "outputs/report.html"
                       "./report.html"
                       "../shared/data.csv"
                       "file:///tmp/report.txt"
                       "file:/tmp/report.txt"
                       "E:\\reports\\result.zip"
                       "C:/reports/result.zip"]]
    (is (= :workspace-file (link/destination-kind destination)) destination)))

(deftest anchors-and-addresses-stay-browser-destinations
  (is (= :anchor (link/destination-kind "#result")))
  (is (= :anchor (link/destination-kind "#section-2")))
  (is (= :mailto (link/destination-kind "mailto:someone@example.com")))
  (is (= :mailto (link/destination-kind "MAILTO:someone@example.com"))))

(deftest every-other-scheme-is-refused
  (doseq [destination ["javascript:alert(1)"
                       "vscode://file/tmp/x.clj"
                       "tel:+8613800000000"
                       "data:text/html,hello"
                       "C:relative-drive-path"]]
    (is (= :unknown (link/destination-kind destination)) destination)))

(deftest unusable-destinations-are-unknown
  (doseq [destination [nil "" "   "]]
    (is (= :unknown (link/destination-kind destination)) (pr-str destination))))

(deftest surrounding-whitespace-does-not-change-the-kind
  (is (= :external (link/destination-kind " https://example.com/x ")))
  (is (= :workspace-file (link/destination-kind " outputs/report.html "))))
