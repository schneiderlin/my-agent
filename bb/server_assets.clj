(ns server-assets
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn
                                babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [clojure.string :as str]
            [server-cljs :as cljs]
            [server-libs :as libs]))

(def article-project "projects/my-agent-articles")

(defn inputs [cli]
  (let [cp (:out (apply process/shell {:dir article-project :out :string}
                        (into cli ["-Spath" "-M"])))
        fork (or (System/getenv "SYNAPSE_BAML_FORK_ROOT") "../baml")]
    {:content "content/my-agent/articles"
     :article-cp (into [] (for [entry (str/split (str/trim cp) (re-pattern java.io.File/pathSeparator))
                                :let [p (fs/path article-project entry)] :when (fs/exists? p)]
                            [(if (fs/directory? p) :directory :file) (str (fs/canonicalize p))]))
     :baml (str (fs/canonicalize fork))
     :cargo-home (or (System/getenv "CARGO_HOME") (str (fs/path (fs/home) ".cargo")))}))

(defrule static-files []
  (let [roots ["bases/my-agent-web" "components/my-agent-classic-ui"
               "components/my-agent-graphite-ui" "components/my-agent-minimal-ui"
               "components/re-frame-component" "components/re-frame-playbook"
               "components/re-frame-workspace" "components/math-rendering"]
        public (reduce tree/merge
                       (tree/directory {"mermaid.min.js" (rt/file "node_modules/mermaid/dist/mermaid.min.js")})
                       (for [root roots]
                         (rt/directory (fs/path root "resources/public") #{"js" "articles" "articles-assets"})))]
    (when-not (str/includes? (slurp "bases/my-agent-web/resources/public/styles/my-agent-stylex.js")
                             "globalThis.MyAgentStylex = bridge")
      (throw (ex-info "Run npm run assets to prepare the StyleX bridge" {})))
    public))

(defrule articles []
  (let [content (input :content) cli (input :shadow-cli)
        js (cljs/release "my-agent-articles")]
    (rt/directory content)
    (rt/file (fs/path (input :jdk) "release"))
    (rt/file (fs/path article-project "deps.edn"))
    (doseq [[kind path] (input :article-cp)]
      (case kind :directory (rt/directory path) :file (rt/file path)))
    (fs/with-temp-dir [tmp {}]
      (let [out (fs/path tmp "public") bundle (fs/path tmp "bundle")]
        (rt/materialize! js bundle)
        (apply process/shell {:dir article-project}
               (into cli ["-M" "-m" "com.zihao.my-agent-articles.export"
                          (str out) (str (fs/absolutize content)) (str bundle)]))
        ;; The notices tool owns the final portable copy of main.js.
        (tree/directory {"articles" (rt/import-directory! (fs/path out "articles"))
                         "articles-assets" (tree/directory
                                             {"styles.css" (rt/import-file! (fs/path out "articles-assets/styles.css"))})})))))

(defrule notices []
  (let [fork (input :baml) cargo (input :cargo-home)
        web (cljs/release "my-agent-web-rf2") article (cljs/release "my-agent-articles")
        libraries (libs/libraries)]
    (doseq [p ["package-lock.json" "node_modules/.package-lock.json"
               (fs/path fork "baml_language/Cargo.toml") (fs/path fork "baml_language/Cargo.lock")]]
      (rt/file p))
    (rt/directory "third_party")
    (fs/with-temp-dir [tmp {}]
      (let [base (if (fs/windows?) (fs/create-dir (fs/path tmp "server")) tmp)
            licenses (fs/path base "licenses") main (fs/path tmp "web.js") site (fs/path tmp "articles.js")]
        ;; package-notices.py reads the numbered external JARs and rewrites both bundles.
        (rt/materialize! (get-in libraries [:entries "jvm-libraries.txt"]) (fs/path base "jvm-libraries.txt"))
        (fs/create-dirs (fs/path tmp "lib"))
        (doseq [[i [kind p]] (map-indexed vector (input :classpath)) :when (= kind :file)]
          (let [dest (fs/path tmp "lib" (str i ".jar"))]
            (if (fs/windows?) (fs/copy p dest) (fs/create-sym-link dest (fs/absolutize p)))))
        (rt/materialize! (get-in web [:entries "main.js"]) main)
        (rt/materialize! (get-in article [:entries "main.js"]) site)
        (apply process/shell {:extra-env {"PATH" (str (System/getenv "PATH") java.io.File/pathSeparator cargo "/bin")}}
               (concat [(if (fs/windows?) "python" "python3") "scripts/package-notices.py" "--desktop"]
                       (when (fs/windows?) ["--native-image"]) (map str [licenses main site])))
        (tree/directory
          {"licenses" (rt/import-directory! licenses)
           "public" (tree/directory
                      {"js" (tree/directory {"my-agent-web-rf2" (assoc-in web [:entries "main.js"] (rt/import-file! main))})
                       "articles-assets" (tree/directory {"main.js" (rt/import-file! site)})})})))))

(defrule assets []
  (tree/merge (notices)
              (tree/directory {"BAML-LICENSE" (rt/file (fs/path (input :baml) "LICENSE"))
                               "public" (tree/merge (static-files) (articles))})))
