(ns com.zihao.my-agent-missionary.static-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-missionary.static :as static])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(deftest public-home-and-article-routes
  (let [root (.toFile (Files/createTempDirectory "my-agent-site" (make-array FileAttribute 0)))
        site {:roots [root] :signed-in? :signed-in?}
        request (fn [uri signed-in?]
                  (static/response site {:request-method :get :uri uri :signed-in? signed-in?}))]
    (try
      (doseq [[path body] {"index.html" "workspace"
                           "manifest.webmanifest" "{}"
                           "articles/index.html" "article index"
                           "articles/example/index.html" "article detail"
                           "articles/404/index.html" "missing article"}]
        (let [f (io/file root path)]
          (io/make-parents f)
          (spit f body)))
      (let [anonymous (request "/" false)
            authenticated (request "/" true)]
        (is (= "article index" (slurp (:body anonymous))))
        (is (= "workspace" (slurp (:body authenticated))))
        (is (= ["Cookie" "Cookie"] (mapv #(get-in % [:headers "vary"]) [anonymous authenticated]))))
      (is (= "workspace" (slurp (:body (request "/login" false)))))
      (is (= "workspace" (slurp (:body (request "/app" false)))))
      (let [manifest (request "/manifest.webmanifest" false)]
        (is (= 200 (:status manifest)))
        (is (= "application/manifest+json" (get-in manifest [:headers "content-type"]))))
      (is (= "article index" (slurp (:body (request "/articles" true)))))
      (is (= "article detail" (slurp (:body (request "/articles/example" false)))))
      (let [missing (request "/articles/missing" false)]
        (is (= 404 (:status missing)))
        (is (= "missing article" (slurp (:body missing)))))
      (finally
        (doseq [file (reverse (file-seq root))]
          (io/delete-file file))))))

(deftest byte-ranges-resume-partial-downloads
  (let [root (.toFile (Files/createTempDirectory "my-agent-range" (make-array FileAttribute 0)))
        site {:roots [root] :signed-in? :signed-in?}
        payload (apply str (map char (range 97 123)))          ; "abc…z", 26 bytes
        request (fn [method header]
                  (static/response site (cond-> {:request-method method
                                                 :uri "/release.zip"
                                                 :signed-in? false}
                                          header (assoc-in [:headers "range"] header))))]
    (try
      (spit (io/file root "release.zip") payload)
      (let [whole (request :get nil)]
        (is (= 200 (:status whole)))
        (is (= "bytes" (get-in whole [:headers "accept-ranges"])))
        (is (= payload (slurp (:body whole)))))
      ;; A Runner resuming a cancelled download asks for bytes=N-.
      (let [resumed (request :get "bytes=5-")]
        (is (= 206 (:status resumed)))
        (is (= "bytes 5-25/26" (get-in resumed [:headers "content-range"])))
        (with-open [body (:body resumed)]
          (is (= "fghijklmnopqrstuvwxyz" (slurp body)))))
      (let [bounded (request :get "bytes=5-9")]
        (is (= "bytes 5-9/26" (get-in bounded [:headers "content-range"])))
        (is (= "5" (get-in bounded [:headers "content-length"])))
        (with-open [body (:body bounded)]
          (is (= "fghij" (slurp body)))))
      (let [suffix (request :get "bytes=-3")]
        (is (= "bytes 23-25/26" (get-in suffix [:headers "content-range"])))
        (with-open [body (:body suffix)]
          (is (= "xyz" (slurp body)))))
      (is (= "bytes 0-25/26" (get-in (request :get "bytes=0-999") [:headers "content-range"])))
      ;; Past the end is the one case a downloader must hear about, so it can
      ;; start over instead of treating the empty body as a finished file.
      (let [unsatisfiable (request :get "bytes=26-30")]
        (is (= 416 (:status unsatisfiable)))
        (is (= "bytes */26" (get-in unsatisfiable [:headers "content-range"]))))
      ;; Anything unparseable is answered with the whole file.
      (doseq [header ["bytes=abc" "bytes=5-9,12-14" "items=0-1"]]
        (is (= 200 (:status (request :get header))) header))
      (is (= 200 (:status (request :head "bytes=5-9"))))
      (finally
        (doseq [file (reverse (file-seq root))]
          (io/delete-file file))))))
