(ns com.zihao.my-agent-web.rf2.i18n-messages
  "Loads My Agent Web product copy from `resources/i18n`.

   The resources are the source of truth for translations:

   - `i18n/catalog.edn`            supported locales and their metadata
   - `i18n/messages/<locale>.edn`  every message for one locale

   `catalog` is a macro so both the JVM and the CLJS bundle see the same data:
   the map is read at compile time and inlined into the compiled output. Editing
   a resource therefore requires reloading the namespace that pulls it in (a
   Shadow watch restart for an app build)."
  (:require
   [clojure.edn :as edn]
   [clojure.java.io :as io]))

(def ^:private catalog-resource "i18n/catalog.edn")

(defn- read-resource!
  [path]
  (if-let [resource (io/resource path)]
    (edn/read-string (slurp resource))
    (throw (ex-info "The i18n resource is missing from the classpath"
                    {:resource path}))))

(defn- messages-resource
  [locale]
  (str "i18n/messages/" (name locale) ".edn"))

(defn load-catalog
  "Reads the locale config and every supported locale's messages."
  []
  (let [{:keys [locales] :as config} (read-resource! catalog-resource)]
    (assoc config :messages
           (into {} (map (fn [locale] [locale (read-resource! (messages-resource locale))])) locales))))

(defmacro catalog
  []
  (load-catalog))
