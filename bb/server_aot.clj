(ns server-aot
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn
                                babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [clojure.string :as str]
            [server-baml :as baml]))

(defrule desktop-aot []
  (let [jdk (input :jdk)
        cp (input :classpath)]
    (rt/file (fs/path jdk "release"))
    (fs/with-temp-dir [tmp {}]
      (let [resolve-entry (fn [[kind path]]
                            (if (keyword? path)
                              (let [dest (fs/path tmp (name path))]
                                (rt/materialize! (case path :classes (baml/classes) :sdk (baml/sdk)) dest)
                                dest)
                              (do (case kind :directory (rt/directory path) :file (rt/file path)) path)))
            classes (fs/create-dirs (fs/path (fs/absolutize tmp) "aot"))
            jar (fs/path tmp "desktop.jar")
            ;; Macro expansion initializes the BAML runtime during compilation.
            bridge (when (some #{[:directory :classes]} cp)
                     (let [dest (fs/path tmp "libbridge_java.dylib")]
                       (rt/materialize! (baml/native) dest)
                       (str "-Dbaml.bridge.lib=" dest)))]
        (apply process/shell {:dir "projects/my-agent-missionary"}
               (str (fs/path jdk "bin/java")) "-XX:TieredStopAtLevel=1"
               (str "-Dclojure.compile.path=" classes)
               (concat (when bridge [bridge])
                       ["-cp" (str/join ":" (cons classes (map resolve-entry cp)))
                        "clojure.lang.Compile" "com.zihao.my-agent-missionary.desktop"]))
        ;; Clojure loads __init.class only when newer than the matching source.
        (process/shell (str (fs/path jdk "bin/jar")) "cf" (str jar) "-C" (str classes) ".")
        (tree/directory {"lib" (tree/directory {"desktop.jar" (rt/import-file! jar)})})))))
