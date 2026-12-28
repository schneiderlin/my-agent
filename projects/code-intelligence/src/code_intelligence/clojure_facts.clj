(ns code-intelligence.clojure-facts
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [code-intelligence.kondo :as kondo])
  (:import [java.nio.file Files]))

(def ^:private isolated
  (delay (doto (.toFile (Files/createTempDirectory "ci-kondo" (make-array java.nio.file.attribute.FileAttribute 0)))
           (.deleteOnExit))))

(defn- analyze [path text]
  (let [ext (last (str/split path #"\."))
        dir @isolated
        pb (doto (ProcessBuilder. [(System/getProperty "ci.kondo" "clj-kondo")
                                   "--config-dir" (str dir) "--cache" "false" "--lint" "-"
                                   "--filename" (str "input." ext) "--config"
                                   "{:output {:format :json :analysis {:locals true}}}"])
             (.directory dir) (.redirectError java.lang.ProcessBuilder$Redirect/DISCARD))
        _ (.put (.environment pb) "HOME" (str dir))
        p (.start pb)]
    (try
      (with-open [out (.getOutputStream p)] (.write out (.getBytes ^String text "UTF-8")))
      (let [bytes (.readNBytes (.getInputStream p) 8388609)]
        (when (> (alength bytes) 8388608) (throw (ex-info "Analysis too large" {})))
        (let [analysis (:analysis (json/read-str (String. bytes "UTF-8") :key-fn keyword))]
          (when-not analysis (throw (ex-info "No analysis" {})))
          (vec (kondo/variants path analysis))))
      (finally (.destroyForcibly p)))))

(defonce ^:private recent (atom []))

(defn facts [profile {:keys [path text]}]
  (let [key [profile path text]]
    (or (some (fn [[k v]] (when (= k key) v)) @recent)
        (let [analysis (analyze path text)]
          (swap! recent #(vec (take 8 (cons [key analysis] %))))
          analysis))))

(defn uses [variants line column]
  (for [{:keys [lang var-usages]} variants
        {:keys [name-row name-col name-end-col] :as use} var-usages
        :when (and (= line name-row) name-col name-end-col (<= name-col column (dec name-end-col)))]
    (assoc use :lang lang)))

(defn requests [refs]
  (for [{:keys [to lang]} refs :when to
        ext (case lang :cljs ["cljs" "cljc"] :clj ["clj" "cljc"])]
    (str (-> to (str/replace "-" "_") (str/replace "." "/")) "." ext)))

(defn resolutions [profile [caller & dependencies]]
  (let [variants (facts profile caller)
        vars (group-by (juxt :lang :target)
                       (for [file (cons caller dependencies)
                             {:keys [lang var-definitions]} (facts profile file)
                             d var-definitions :when (:target d)]
                         (assoc d :lang lang)))]
    (for [{:keys [lang locals local-usages var-usages]} variants
          {:keys [id target name-row name-col name-end-col] :as use} (concat local-usages var-usages)
          :when (and name-row name-col name-end-col)
          d (if id [(locals id)] (vars [lang target])) :when d
          :let [path (if id (:path caller) (:path d))]]
      {:row name-row :col name-col :end name-end-col
       :path path :line (or (:name-row d) (:row d)) :column (or (:name-col d) (:col d))
       :signature (str (if id (:name use) target)) :variant (name lang)
       :evidence (if id "binding" "var")})))
