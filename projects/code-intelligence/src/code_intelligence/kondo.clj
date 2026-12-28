(ns code-intelligence.kondo
  (:require [clojure.string :as str]))

(defn by-file [analysis]
  (let [files (update-vals (select-keys analysis [:locals :local-usages :var-definitions :var-usages])
                           #(group-by (fn [row] (str/replace (:filename row) "\\" "/")) %))]
    (into {} (for [path (distinct (mapcat keys (vals files)))]
               [path (update-vals files #(get % path))]))))

(defn- qualified [ns-name var-name]
  (when (and ns-name var-name) (symbol (str ns-name) (str var-name))))

(defn variants
  "One file's clj-kondo JSON (worker) or EDN (batch). Binding IDs are local
  to a file and language. Keep distinct uses even at identical coordinates."
  [path analysis]
  (for [lang (cond (str/ends-with? path ".cljc") [:clj :cljs]
                   (str/ends-with? path ".cljs") [:cljs]
                   :else [:clj])
        :let [rows (fn [k] (filter #(or (nil? (:lang %)) (= lang (keyword (:lang %)))) (get analysis k)))]]
    {:lang lang
     :locals (into {} (map (juxt :id identity) (rows :locals)))
     :local-usages (rows :local-usages)
     :var-definitions (for [{:keys [ns name] :as d} (rows :var-definitions)]
                        (assoc d :target (qualified ns name) :path path))
     :var-usages (for [{:keys [to name] :as u} (rows :var-usages)]
                   (assoc u :target (qualified to name)))}))

(defn var-targets [{:keys [var-usages]}]
  (into {} (for [{:keys [name-row name-col target]} var-usages :when (and name-row target)]
             [[name-row name-col] target])))

(defn local-refs [{:keys [locals local-usages]}]
  {:bindings (into {} (map (juxt (juxt :row :col) :id) (vals locals)))
   :names (update-vals locals :name)
   :uses (into {} (for [{:keys [name-row name-col id]} local-usages :when name-row]
                    [[name-row name-col] id]))})
