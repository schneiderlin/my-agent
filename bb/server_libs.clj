(ns server-libs
  {:clj-kondo/config '{:lint-as {babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [carte.core :as c]
            [carte.storage :as storage]
            [carte.tree :as tree]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.time LocalDateTime]
           [java.util.zip ZipEntry ZipOutputStream]))

(defn classpath []
  (when-not (and (fs/exists? ".runtime/baml-relay/classes/baml_sdk/Fns.class")
                 (fs/exists? ".runtime/baml-relay/sdk/baml_sdk/inlinedbaml.b64")
                 (zero? (:exit (process/shell {:continue true} "diff -qr components/baml-relay/baml_src .runtime/baml-relay/project/baml_src"))))
    (throw (ex-info "Prepare the matching SDK with projects/my-agent-missionary/build-baml.sh" {})))
  ;; Let tools.deps maintain its own resolution cache and Maven repository.
  (let [project "projects/my-agent-missionary"
        cli (if (fs/which "clojure") ["clojure"] ["mise" "exec" "--" "clojure"])
        cp (:out (apply process/shell {:dir project :out :string}
                        (into cli ["-Sdeps" "{:paths []}" "-Spath" "-M:baml"])))]
    (mapv #(fs/canonicalize (fs/path project %)) (str/split (str/trim cp) #":"))))

(defn- sources [st root]
  (let [bridge? (= root (fs/canonicalize ".runtime/baml-relay/classes"))]
    (into {}
          (for [p (fs/glob root "**" {:hidden true})
                :let [name (str (fs/relativize root p))]
                :when (not (and bridge? (or (= name "native") (str/starts-with? name "native/"))))]
            (if (fs/directory? p)
              [(str name "/") nil]
              [name (storage/register-file! st p)])))))

(defn- pack! [st files]
  (fs/with-temp-dir [dir {}]
    (let [jar (fs/file dir "component.jar")]
      (with-open [zip (ZipOutputStream. (io/output-stream jar))]
        (doseq [[name blob] (sort-by key files)]
          (.putNextEntry zip (doto (ZipEntry. name) (.setTimeLocal (LocalDateTime/of 2000 1 1 0 0))))
          (when blob
            (with-open [in (storage/open-stream st blob)] (io/copy in zip)))
          (.closeEntry zip)))
      (storage/put-file! st jar))))

(defn- libraries [fetch]
  (let [keys (fetch :classpath)]
    (tree/directory
      {"lib" (tree/directory (into {} (map-indexed (fn [i k] [(str i ".jar") (tree/file (fetch k))]) keys)))
       "jvm-libraries.txt" (tree/file (fetch :inventory))})))

(defn- restore [st store local]
  ;; A trace can outlive its CAS object. Invalidate only the missing producer.
  (reduce (fn [acc k]
            (if-let [blob (get-in acc [:values k])]
              (try (with-open [_ (storage/open-stream st blob)] acc)
                   (catch clojure.lang.ExceptionInfo _ (update acc :values dissoc k)))
              acc))
          store local))

(defn- sync! [st dir entries]
  (when (fs/sym-link? dir)
    (throw (ex-info "Refusing to write through a directory symlink" {:dir dir})))
  (fs/create-dirs dir)
  (doseq [[name node] entries :let [dest (fs/path dir name)]]
    (if (= :directory (:type node))
      (sync! st dest (:entries node))
      (when-not (and (not (fs/sym-link? dest)) (fs/regular-file? dest)
                     (= (:blob node) (storage/register-file! st dest)))
        (fs/with-temp-dir [stage {:dir dir}]
          (let [tmp (fs/path stage "file")]
            (storage/materialize! st node tmp)
            (fs/move tmp dest {:replace-existing true :atomic-move true})
            (when-not (= (:blob node) (storage/register-file! st dest))
              (throw (ex-info "Materialized content changed" {:file dest})))))))))

(defn build! [work paths]
  (let [state (fs/path work "store.edn")
        prior (when (fs/exists? state) (edn/read-string (slurp (fs/file state))))
        st (storage/local (fs/path work "objects") (:fingerprints prior {}))
        out (fs/path work "server")
        version [(storage/register-file! st "bb/server_libs.clj") (System/getProperty "babashka.version")]
        keys (mapv (fn [p] [(if (fs/directory? p) :jar :external) (str p)]) paths)
        local (filterv #(= :jar (first %)) keys)
        inventory (apply str (keep-indexed (fn [i [kind path]]
                                             (when (= :external kind)
                                               (str "lib/" i ".jar " (fs/file-name path) "\n"))) keys))
        inputs (into {:classpath keys :inventory (storage/put-bytes! st (.getBytes inventory "UTF-8"))}
                     (for [[kind path :as k] keys]
                       (if (= :jar kind)
                         [[:sources path] (sources st (fs/path path))]
                         [k (storage/register-file! st path)])))
        tasks (into {:server/libs (with-meta libraries {::c/rule-id version})}
                    (for [[_ path :as k] local]
                      [k (with-meta (fn [fetch] (pack! st (fetch [:sources path])))
                           {::c/rule-id version})]))
        {:keys [value store stats elapsed-ns]} (c/build tasks inputs (restore st (:store prior {}) local) :server/libs)
        rebuilt (remove #(= :verified (get-in stats [% :reason])) local)]
    (sync! st out (:entries value))
    (doseq [p (fs/list-dir (fs/path out "lib"))
            :let [name (str (fs/file-name p))]
            :when (and (re-matches #"\d+\.jar" name) (not (get-in value [:entries "lib" :entries name])))]
      (fs/delete p))
    (let [snapshot {:store store :fingerprints (storage/fingerprints st)}]
      (when (not= prior snapshot)
        (fs/with-temp-dir [stage {:dir work}]
          (let [tmp (fs/path stage "store.edn")]
            (spit (fs/file tmp) (pr-str snapshot))
            (fs/move tmp state {:replace-existing true :atomic-move true})))))
    {:target :server/libs :output (str out) :bytes (tree/size value)
     :external (- (count keys) (count local)) :local (count local)
     :rebuilt (mapv second rebuilt) :build-ms (/ elapsed-ns 1e6) :storage (storage/stats st)}))

(defn -main []
  (let [start (System/nanoTime)
        paths (classpath)
        resolved (System/nanoTime)
        result (build! ".runtime/carte/server-libs" paths)]
    (prn (assoc result :resolve-ms (/ (- resolved start) 1e6)
                       :total-ms (/ (- (System/nanoTime) start) 1e6)))))
