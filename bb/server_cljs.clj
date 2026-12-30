(ns server-cljs
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn
                                babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.core :as carte]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def builds ["my-agent-web-rf2" "my-agent-articles"])

(defn inputs [work]
  (let [cli (if (fs/which "clojure") ["clojure"] ["mise" "exec" "--" "clojure"])
        cp (:out (apply process/shell {:out :string} (into cli ["-Spath" "-M:dev"])))]
    {:shadow-cli cli
     :shadow-cache (str (fs/absolutize (fs/path work "shadow")))
     :shadow-cp (into [] (for [path (str/split (str/trim cp) (re-pattern java.io.File/pathSeparator)) :when (fs/exists? path)]
                           [(if (fs/directory? path) :directory :file) path]))}))

(defrule source-index [root]
  ;; A new file or renamed namespace can change resolution without touching
  ;; anything in the previous release. Only elide bodies of plain .cljs files.
  (letfn [(index [path node]
            (if (= :directory (:type node))
              (into {} (for [[name child] (:entries node)]
                         [name (index (fs/path path name) child)]))
              (or (when (str/ends-with? (str path) ".cljs")
                    (second (re-find #"^\s*\(ns\s+([a-zA-Z0-9._-]+)(?:\s|\))" (slurp (fs/file path)))))
                  (:digest (:blob node)))))]
    (index root (rt/directory root))))

(defrule release [id]
  (let [cli (input :shadow-cli)
        cache (input :shadow-cache)]
    (doseq [file ["deps.edn" "shadow-cljs.edn" "package.json" "package-lock.json"
                  "node_modules/.package-lock.json"]]
      (rt/file file))
    (rt/file (fs/path (input :jdk) "release"))
    (doseq [[kind path] (input :shadow-cp)]
      (case kind
        :file (rt/file path)
        ;; Public files are assembled separately, including the live watch output.
        :directory (if (= "src" (fs/file-name path))
                     (source-index path)
                     (rt/directory path (if (= "resources" (fs/file-name path)) #{"public"} #{})))))
    (fs/with-temp-dir [out {}]
      (apply process/shell (into cli ["-M:dev" "bb/shadow_release.clj" id cache (str out)]))
      (let [main (fs/file out "main.js") manifest (fs/file out "manifest.edn")
            {:keys [files metrics]} (edn/read-string (slurp (fs/file out "release-inputs.edn")))]
        (when-not (pos? (.length main))
          (throw (ex-info "Shadow produced no main.js" {:build id})))
        (carte/subbuild
          {:value (tree/directory {"main.js" (rt/import-file! main)
                                   "manifest.edn" (rt/import-file! manifest)})
           :inputs (when files
                     (mapv (fn [[path digest size]]
                             [[::rt/file path] (tree/file (tree/blob-ref digest size))]) files))
           :metrics metrics})))))

(defrule releases []
  (tree/directory (into {} (for [id builds] [id (release id)]))))
