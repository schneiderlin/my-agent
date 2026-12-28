(ns com.zihao.re-frame-runtime.module
  "Pure helpers for planning re-frame2 UI module source shape."
  (:require
   [clojure.string :as str]))

(def canonical-file-kinds
  [:event :sub :view :stories :paths :fixtures :model])

(def default-file-kinds
  [:event :sub :view :stories :paths :fixtures :model])

(def kind->filename
  {:event "event.cljs"
   :sub "sub.cljs"
   :view "view.cljs"
   :stories "stories.cljs"
   :paths "paths.cljs"
   :fixtures "fixtures.cljs"
   :model "model.cljc"})

(def kind->role
  {:event "registered local state transitions"
   :sub "registered local reads and render data"
   :view "registered views and pure render helpers"
   :stories "story variants and workspaces"
   :paths "module app-db path helpers"
   :fixtures "sample state and args"
   :model "pure data shaping"})

(defn- strip-leading-colon [s]
  (cond-> s
    (str/starts-with? s ":") (subs 1)))

(defn normalize-ns-segment
  [value]
  (let [s (-> value name strip-leading-colon str/trim)]
    (when (str/blank? s)
      (throw (ex-info "Namespace segment cannot be blank" {:value value})))
    (-> s
        (str/replace #"_" "-")
        (str/replace #"[^A-Za-z0-9.-]" "-")
        (str/replace #"-+" "-"))))

(defn module-root-ns
  [app-ns module-id]
  (str (normalize-ns-segment app-ns)
       ".ui."
       (normalize-ns-segment module-id)))

(defn module-ns
  [app-ns module-id kind]
  (let [kind (keyword kind)]
    (when-not (contains? kind->filename kind)
      (throw (ex-info "Unknown re-frame2 module file kind" {:kind kind})))
    (str (module-root-ns app-ns module-id)
         "."
         (name kind))))

(defn module-file-plan
  "Return data a generator can use to create a re-frame2 UI module."
  [{:keys [app-ns module-id file-kinds]
    :or {file-kinds default-file-kinds}}]
  (let [kinds (mapv keyword file-kinds)]
    (doseq [kind kinds]
      (when-not (contains? kind->filename kind)
        (throw (ex-info "Unknown re-frame2 module file kind" {:kind kind}))))
    {:app-ns (normalize-ns-segment app-ns)
     :module-id (normalize-ns-segment module-id)
     :root-ns (module-root-ns app-ns module-id)
     :files (mapv (fn [kind]
                    {:kind kind
                     :filename (kind->filename kind)
                     :ns (module-ns app-ns module-id kind)
                     :role (kind->role kind)})
                  kinds)}))
