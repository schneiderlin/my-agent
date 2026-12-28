(ns my-agent-runner.search-test
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.protocol :as protocol]
            [my-agent-runner.tools :as tools]))

(defn- call [dir tool args]
  (tools/execute! (protocol/request {:session-id "thread" :workdir (str dir)
                                     :call {:id "search" :name tool :args args}})))

(defn- with-dir [f]
  (let [dir (fs/create-temp-dir)]
    (try (f dir) (finally (fs/delete-tree dir)))))

(deftest recursive-search
  (with-dir (fn [dir]
    (doseq [name ["src/a.clj" "src/sub/b.clj" "src/sub/a.txt" "other/a.clj"
                  ".git/a.clj" "src/node_modules/a.clj"]]
      (let [file (fs/path dir name)]
        (fs/create-dirs (fs/parent file))
        (spit (str file) "zero\r\none\r\n中1\r\nbetween\r\n中2\r\nend\r\n")))
    (is (= #{"src/a.clj" "src/sub/b.clj"}
           (set (str/split-lines (:output (call dir "glob" {"pattern" "src/**/?.clj"}))))))
    (is (= "src/a.clj" (:output (call dir "glob" {:pattern "src/*.clj"}))))
    (is (= (str "src/a.clj:2-one\nsrc/a.clj:3:中1\nsrc/a.clj:4-between\n"
                "src/a.clj:5:中2\nsrc/a.clj:6-end")
           (:output (call dir "grep" {"pattern" "^中[12]$" "path" "src"
                                      "include" "**/a.clj" "context" 1}))))
    (is (= "src/a.clj:2:one" (:output (call dir "grep" {:path "src/a.clj" :pattern "(?i)ONE"}))))
    (let [result (call dir "grep" {:pattern "中" :limit 1})]
      (is (:truncated result))
      (is (str/includes? (:output result) "truncated"))
      (is (not (str/includes? (:output result) "中2")))))))

(deftest binary-and-budgets
  (with-dir (fn [dir]
    (spit (str (fs/path dir "binary")) "hit\n\u0000")
    (fs/write-bytes (fs/path dir "invalid") (byte-array [104 105 116 10 -1]))
    (spit (str (fs/path dir "valid")) "hit")
    (is (= "valid:1:hit" (:output (call dir "grep" {:pattern "hit"}))))
    (spit (str (fs/path dir "long")) (apply str (repeat 20000 "中")))
    (let [{:keys [output truncated]} (call dir "grep" {:pattern "中"})]
      (is truncated)
      (is (<= (alength (.getBytes output "UTF-8")) bounded/tool-return-bytes))
      (is (not (str/includes? output "�"))))
    (is (thrown? Exception (call dir "grep" {:pattern "["})))
    (is (thrown? Exception (call dir "glob" {:pattern "*" :limit 501}))))))

(deftest directory-links
  (with-dir (fn [dir]
    (let [target (fs/create-dirs (fs/path dir "target"))
          link (fs/path dir "link")]
      (spit (str (fs/path target "file")) "hit")
      ;; Windows may require Developer Mode or an elevated token to create links.
      (when (try (fs/create-sym-link link target) true
                 (catch java.io.IOException e (if (fs/windows?) false (throw e))))
        (fs/create-sym-link (fs/path dir "alias") (fs/path target "file"))
        (is (= "target/file" (:output (call dir "glob" {:pattern "*"}))))
        (is (thrown? Exception (call dir "grep" {:path "link/file" :pattern "hit"}))))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.search-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
