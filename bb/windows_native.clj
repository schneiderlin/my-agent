(ns windows-native
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [server-baml :as baml]
            [server-libs :as libs]))

(def source "projects/my-agent-runner-windows/native-image")

(defrule image []
  (rt/directory source #{"__pycache__"})
  (rt/file (fs/path (input :graal) "release"))
  (input :toolchain)
  (let [jars (get-in (libs/libraries) [:entries "lib" :entries])
        bridge (baml/artifact baml/bridge-name)]
    (fs/with-temp-dir [tmp {}]
      (let [stage (fs/create-dir (fs/path tmp "staging"))
            public (fs/path stage "public")]
        ;; build.py sorts the classpath lexically. Preserve tools.deps order.
        (rt/materialize! (tree/directory (into {} (for [i (range (count jars))]
                                                    [(format "%04d.jar" i) (jars (str i ".jar"))])))
                         (fs/path tmp "cp"))
        (rt/materialize! bridge (fs/path stage baml/bridge-name))
        ;; HTTP fixtures for tracing only. Graal has no public assets on its
        ;; classpath. The final smoke checks the actual bundle on every build.
        (fs/copy-tree (input :smoke-public) public)
        (process/shell "python" "-B" (str (fs/path source "build.py")) (str tmp))
        (fs/delete-tree public)
        (rt/import-directory! stage)))))
