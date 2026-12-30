(ns server-libs
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.archive :as archive]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [server-baml :as baml]))

(defn classpath []
  ;; Let tools.deps maintain its own resolution cache and Maven repository.
  (let [project "projects/my-agent-missionary"
        deps (edn/read-string (slurp (fs/file project "deps.edn")))
        alias (dissoc (get-in deps [:aliases :baml]) :extra-paths)
        cli (if (fs/which "clojure") ["clojure"] ["mise" "exec" "--" "clojure"])
        cp (:out (apply process/shell {:dir project :out :string}
                        (into cli ["-Sdeps" (pr-str {:paths [] :aliases {:carte alias}}) "-Spath" "-M:carte"])))]
    (into [:classes :sdk] (map #(fs/canonicalize (fs/path project %)))
          (str/split (str/trim cp) (re-pattern java.io.File/pathSeparator)))))

(defrule component-jar [path]
  (archive/jar (case path :classes (baml/classes) :sdk (baml/sdk) (rt/directory path))))

(defn- inventory [cp]
  (apply str (keep-indexed (fn [i [kind path]]
                             (when (= :file kind)
                               (str "lib/" i ".jar " (fs/file-name path) "\n"))) cp)))

(defrule libraries []
  (let [cp (input :classpath)
        jar (fn [i [kind path]]
              [(str i ".jar")
               (case kind
                 :directory (component-jar path)
                 :file (rt/file path))])]
    (tree/directory
      {"lib" (tree/directory (into {} (map-indexed jar cp)))
       "jvm-libraries.txt" (rt/text-file (inventory cp))})))
