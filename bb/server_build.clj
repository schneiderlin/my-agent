(ns server-build
  {:clj-kondo/config '{:lint-as {carte.rule/defrule clojure.core/defn}}}
  (:require [babashka.fs :as fs]
            [carte.rule :refer [defrule input]]
            [carte.runtime :as rt]
            [carte.tree :as tree]
            [clojure.string :as str]
            [server-aot :as aot]
            [server-assets :as assets]
            [server-baml :as baml]
            [server-cljs :as cljs]
            [server-libs :as libs]))

(defrule jars []
  (tree/merge (libs/libraries) (aot/desktop-aot)))

(defrule desktop []
  (let [cp (cons "lib/desktop.jar" (map-indexed (fn [i _] (str "lib/" i ".jar")) (input :classpath)))
        args (str "-XX:TieredStopAtLevel=1\n-Dmy-agent.desktop-resources=..\n-cp\n"
                  (str/join ":" cp) "\nclojure.main\n-m\ncom.zihao.my-agent-missionary.desktop\n")]
    (tree/directory
      {"libbridge_java.dylib" (baml/native)
       "server" (reduce tree/merge [(jars) (assets/assets)
                                    (tree/directory {"server.args" (rt/text-file args)})])})))

(defn project [work paths]
  {:work work
   :inputs (merge {:classpath (mapv (fn [p] (cond (keyword? p) [:directory p]
                                                (fs/directory? p) [:directory (str p)]
                                                :else [:file (str p)])) paths)
                   :jdk (some-> (fs/which "java") fs/canonicalize fs/parent fs/parent str)}
                  (when (some keyword? paths) (baml/inputs work (remove keyword? paths))))
   :rules {baml/cargo ["bb/server_baml.clj"]
           baml/artifact ["bb/server_baml.clj"]
           baml/sdk ["bb/server_baml.clj"]
           baml/classes ["bb/server_baml.clj"]
           baml/native ["bb/server_baml.clj"]
           libs/component-jar ["bb/server_libs.clj" "../build-a-la-carte/src/carte/archive.clj"]
           libs/libraries ["bb/server_libs.clj"]
           aot/desktop-aot ["bb/server_aot.clj"]
           cljs/source-index ["bb/server_cljs.clj"]
           cljs/release ["bb/server_cljs.clj" "bb/shadow_release.clj"]
           cljs/releases ["bb/server_cljs.clj"]
           assets/static-files ["bb/server_assets.clj"]
           assets/articles ["bb/server_assets.clj"]
           assets/notices ["bb/server_assets.clj" "scripts/package-notices.py"]
           assets/assets ["bb/server_assets.clj"]
           desktop ["bb/server_build.clj"]
           jars ["bb/server_build.clj"]}})

(defn cargo-ms [stats]
  (get-in stats [(baml/cargo) :subbuild :metrics :cargo-ms]))

(defn build! [work paths target]
  (let [p (project work paths)
        k (case target :server/libs (libs/libraries) :server/aot (aot/desktop-aot) :server/jars (jars))
        out (fs/path work "out" (name target))
        {:keys [value stats elapsed-ns storage]} (rt/build! p k {:output out})
        reason #(get-in stats [% :reason])
        cp (:classpath (:inputs p))
        local (for [[kind path] cp :when (= :directory kind)] path)]
    (cond-> {:target target :reason (reason k) :bytes (tree/size value)
             :output (str (if (= target :server/aot) (fs/path out "lib/desktop.jar") out))
             :build-ms (/ elapsed-ns 1e6) :storage storage}
      (reason (baml/sdk)) (assoc :cargo-ms (cargo-ms stats)
                                 :sdk (reason (baml/sdk)) :classes (reason (baml/classes)))
      (reason (aot/desktop-aot)) (assoc :aot (reason (aot/desktop-aot)))
      (reason (libs/libraries)) (assoc :libs (reason (libs/libraries))
                                       :external (- (count cp) (count local)) :local (count local)
                                       :rebuilt (filterv #(not= :verified (reason (libs/component-jar %))) local)))))

(defn build-package! [work target-name id]
  (when (and id (not (and (= "cljs" target-name) (some #{id} cljs/builds))))
    (throw (ex-info "Unknown Desktop release" {:id id :expected cljs/builds})))
  (let [package? (not= target-name "cljs")
        shadow (cljs/inputs work)
        p (update (project work (when package? (libs/classpath))) :inputs merge shadow
                  (when package? (assets/inputs (:shadow-cli shadow))))
        target (case target-name
                 "desktop" (desktop)
                 "assets" (assets/assets)
                 "cljs" (if id (cljs/release id) (cljs/releases)))
        out (fs/path work "out" (or id target-name))
        {:keys [value stats elapsed-ns]} (rt/build! p target {:output out})]
    (cond-> {:target (keyword "server" target-name) :reason (get-in stats [target :reason])
             :output (str out) :bytes (tree/size value)
             :build-ms (/ elapsed-ns 1e6)
             :releases (into {} (for [k (if id [id] cljs/builds)] [k (get stats (cljs/release k))]))}
      (= target-name "desktop") (assoc :aot (get stats (aot/desktop-aot))
                                       :libs (get stats (libs/libraries)))
      package? (assoc :cargo-ms (cargo-ms stats)
                      :baml (into {} (for [rule [baml/cargo baml/sdk baml/classes baml/native]
                                           :let [s (get stats (rule))] :when s] [(second (rule)) s]))
                      :assets (into {} (for [rule [assets/articles assets/static-files assets/notices]]
                                         [(second (rule)) (get stats (rule))]))))))

(defn -main [target & [id]]
  (let [start (System/nanoTime)
        work ".runtime/carte"
        result (if (#{"cljs" "assets" "desktop"} target)
                 (build-package! work target id)
                 (let [paths (libs/classpath) resolved (System/nanoTime)]
                   (assoc (build! work paths (keyword "server" target))
                          :resolve-ms (/ (- resolved start) 1e6))))]
    (prn (assoc result :total-ms (/ (- (System/nanoTime) start) 1e6)))))
