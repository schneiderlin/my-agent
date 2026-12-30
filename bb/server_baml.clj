(ns server-baml
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn
                                babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.core :as carte]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [cheshire.core :as json]
            [clojure.string :as str]))

(defn inputs [work paths]
  {:baml (str (fs/canonicalize (or (System/getenv "SYNAPSE_BAML_FORK_ROOT") "../baml")))
   :cargo-target (str (fs/absolutize (fs/path work "cargo")))
   :relay "components/baml-relay/baml_src"
   :jspecify (some #(when (re-matches #"jspecify-.*\.jar" (fs/file-name %)) (str %)) paths)})

(def cli-name (if (fs/windows?) "baml-cli.exe" "baml-cli"))
(def bridge-name (if (fs/windows?) "bridge_java.dll" "libbridge_java.dylib"))

(defrule cargo []
  ;; Cargo owns Rust dependency discovery, including build scripts and include!.
  (let [fork (input :baml) target (input :cargo-target)
        env {"PATH" (str (System/getenv "PATH") java.io.File/pathSeparator (fs/path (fs/home) ".cargo/bin"))
             "RUSTUP_TOOLCHAIN" (or (System/getenv "RUSTUP_TOOLCHAIN") "1.98.0")
             "RUSTFLAGS" (str (when-let [flags (System/getenv "RUSTFLAGS")] (str flags " "))
                              "--remap-path-prefix=" (fs/home) "=/build --remap-path-prefix=" fork "=/baml")}
        start (System/nanoTime)
        {:keys [out]} (process/shell {:extra-env env :out :string}
                        (str (or (fs/which "cargo") (fs/path (fs/home) ".cargo/bin/cargo")))
                        "build" "--locked" "--release" "-p" "baml_cli" "-p" "bridge_java"
                        "--manifest-path" (str (fs/path fork "baml_language/Cargo.toml"))
                        "--target-dir" target "--message-format=json-render-diagnostics")
        ms (/ (- (System/nanoTime) start) 1e6)
        counts (frequencies (for [line (str/split-lines out)
                                  :let [msg (json/parse-string line)]
                                  :when (= "compiler-artifact" (get msg "reason"))]
                              (if (get msg "fresh") :fresh :compiled)))]
    (carte/subbuild
      {:metrics (merge {:cargo-ms ms :fresh 0 :compiled 0} counts)
       :value (tree/directory
                (into {} (for [name [cli-name bridge-name]]
                           [name (rt/file (fs/path target "release" name))])))})))

(defrule artifact [name]
  (get-in (cargo) [:entries name]))

(defrule sdk []
  (let [source (rt/directory (input :relay))
        config (rt/file "projects/my-agent-missionary/baml-java.toml")]
    (fs/with-temp-dir [tmp {}]
      (let [project (fs/path tmp "project") cli (fs/path tmp cli-name)]
        (rt/materialize! (tree/executable (:blob (artifact cli-name))) cli)
        (rt/materialize! (tree/directory {"baml_src" source "baml.toml" config}) project)
        (process/shell (str cli) "generate" "--project-dir" (str project) "--agent-skill-check" "off")
        (rt/import-directory! (fs/path tmp "sdk"))))))

(defrule classes []
  (let [jdk (input :jdk) cp (input :jspecify)
        bridge (fs/path (input :baml) "baml_language/sdks/java/baml_bridge/src/main/java")]
    (rt/file (fs/path jdk "release"))
    (rt/file cp)
    (rt/directory bridge)
    (fs/with-temp-dir [tmp {}]
      (let [src (fs/path tmp "sdk") out (fs/path tmp "classes")]
        (rt/materialize! (sdk) src)
        (let [sources (fs/file tmp "sources.txt")]
          (spit sources (str/join "\n" (for [p (mapcat #(fs/glob % "**.java") [bridge src])]
                                          (pr-str (str/replace (str p) "\\" "/")))))
          (process/shell (str (fs/path jdk "bin/javac")) "--release" "17" "-cp" cp "-d" (str out)
                         (str "@" sources)))
        (rt/import-directory! out)))))

(defrule native []
  (let [lib "libbridge_java.dylib" raw (artifact lib)]
    (fs/with-temp-dir [tmp {}]
      (let [dest (str (fs/path tmp lib))]
        (rt/materialize! raw dest)
        (process/shell "lipo" "-verify_arch" "arm64" dest)
        (process/shell "install_name_tool" "-id" (str "@rpath/" lib) dest)
        (process/shell "codesign" "--force" "--sign" "-" dest)
        (tree/executable (:blob (rt/import-file! dest)))))))
