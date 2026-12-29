(require '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[shadow.cljs.devtools.api :as shadow]
         '[shadow.cljs.devtools.config :as config])

(defn fingerprint [{:keys [file cache-key]}]
  ;; Shadow 3.2.1 puts the source checksum in the cache key. Don't certify
  ;; bytes that changed while Closure was optimizing an earlier version.
  (let [bytes (java.nio.file.Files/readAllBytes (.toPath file))
        digest (fn [alg] (.formatHex (java.util.HexFormat/of)
                                     (.digest (java.security.MessageDigest/getInstance alg) bytes)))]
    (when-not (some #{(digest "SHA-1")} cache-key)
      (throw (ex-info "Source does not match Shadow's cache key" {:file file})))
    [(str file) (str "sha256:" (digest "SHA-256")) (alength bytes)]))

;; A separate JVM keeps the repository's working directory and npm resolution.
;; Shadow's CLI --config-merge only changes the build, not the runtime cache root.
(let [[id cache out] *command-line-args*
      build (keyword id)
      cfg (-> (config/load-cljs-edn!)
              (assoc :cache-root cache :user-config {})
              (assoc-in [:builds build :output-dir] out))]
  (try
    (with-redefs [config/load-cljs-edn! (constantly cfg)]
      ;; :compiled only lists cache misses. Keep the whole resolved source set.
      (let [{:keys [sources build-sources] :as state} (shadow/release! build)
            {:keys [compiled compile-start compile-complete flush-complete timings]}
            (:shadow.build/build-info state)
            files (for [{:keys [resource-name file] :as src} (vals sources)
                        :when (and file (or (str/ends-with? resource-name ".cljs")
                                            (str/starts-with? resource-name "node_modules/")))]
                    src)
            complete? (and (seq build-sources)
                           (every? (fn [id]
                                     (let [{:keys [resource-name file from-jar]} (sources id)]
                                       (and resource-name (or file from-jar (not (str/ends-with? resource-name ".cljs"))))))
                                   build-sources))
            report {:files (when complete? (mapv fingerprint (sort-by :file files)))
                    :metrics {:sources (count build-sources) :compiled-cljs (count compiled)
                              :compile-ms (- compile-complete compile-start)
                              :optimize-ms (- (get-in timings [:optimize-finish :exit])
                                              (get-in timings [:optimize-prepare :enter]))
                              :flush-ms (- flush-complete (get-in timings [:flush :enter]))}}]
        (spit (io/file out "release-inputs.edn") (pr-str report))))
    (finally (shutdown-agents))))
