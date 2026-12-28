(ns com.zihao.agent-memory.interface-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-memory.interface :as memory]))

(deftest exclusive-owner
  (let [root (.toFile (java.nio.file.Files/createTempDirectory "memory-lock" (make-array java.nio.file.attribute.FileAttribute 0)))
        owner (memory/service root)]
    (try
      (is (thrown-with-msg? Exception #"already in use" (memory/service root)))
      ((:shutdown! owner))
      (is (thrown-with-msg? Exception #"closed" ((:pinned owner) "alice")))
      ((:shutdown! (memory/service root)))
      (finally ((:shutdown! owner)) (doseq [f (reverse (file-seq root))] (.delete f))))))

(deftest scoped-evaluation
  (let [root (.toFile (java.nio.file.Files/createTempDirectory "memory-test" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [snapshot evaluate shutdown!]} (memory/service root)
        agent {:tools [memory/tool-definition] :prompt "prompt"}
        write-and-read (java.util.concurrent.FutureTask.
                         ^java.util.concurrent.Callable
                         #(evaluate "alice" {}
                            "(do (mem/transact! [{:memory/id \"note\" :memory/content \"private fact\" :memory/pinned? true}])
                                 (->> (mem/q '[:find ?s :where [?e :memory/id \"note\"] [?e :memory/content ?s]]) (mapv first)))"))]
    (try
      ;; A blocking worker created from a native callback can inherit no loader.
      (doto (Thread. write-and-read) (.setContextClassLoader nil) (.start))
      (is (= "[\"private fact\"]" (.get write-and-read)))
      (is (re-find #"private fact" (:prompt (snapshot "alice" agent))))
      (is (not (re-find #"private fact" (:prompt (snapshot "bob" agent)))))
      (is (thrown-with-msg? Exception #"(not allowed|resolve symbol)" (evaluate "alice" {} "(slurp \"x\")")))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (.delete f))))))
