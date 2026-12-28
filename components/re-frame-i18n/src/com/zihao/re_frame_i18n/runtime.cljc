(ns com.zihao.re-frame-i18n.runtime
  (:require
   [com.zihao.re-frame-i18n.catalog :as catalog]
   [com.zihao.re-frame-i18n.model :as model]))

(defn- id-namespace
  [id]
  (if-let [id-ns (namespace id)]
    (str id-ns "." (name id))
    (name id)))

(defn- runtime-ids
  [id]
  (let [id-ns (id-namespace id)]
    {:initialize (keyword id-ns "initialize")
     :set-locale (keyword id-ns "set-locale")
     :locale (keyword id-ns "locale")
     :preferences (keyword id-ns "preferences")
     :persist (keyword id-ns "persist")
     :apply-document (keyword id-ns "apply-document")}))

(defn runtime
  [{:keys [id module-path storage-key catalog document-title-key] :as config}]
  (when-not (keyword? id)
    (throw (ex-info "Runtime id must be a keyword" {:id id})))
  (when-not (vector? module-path)
    (throw (ex-info "Runtime module path must be a vector"
                    {:module-path module-path})))
  (when-not (and (string? storage-key) (seq storage-key))
    (throw (ex-info "Runtime storage key must be a non-empty string"
                    {:storage-key storage-key})))
  (when-not (map? catalog)
    (throw (ex-info "Runtime catalog is required" {})))
  (assoc config
         :id id
         :module-path module-path
         :storage-key storage-key
         :catalog catalog
         :document-title-key document-title-key
         :ids (runtime-ids id)))

(defn event-id [runtime event-name]
  (get-in runtime [:ids event-name]))

(defn initialize-event
  [runtime]
  [(event-id runtime :initialize)])

(defn set-locale-event
  [runtime locale]
  [(event-id runtime :set-locale) locale])

(defn locale-query
  [runtime]
  [(event-id runtime :locale)])

(defn locale
  [{:keys [catalog module-path]} db]
  (model/ensure-locale catalog (get-in db (conj module-path :locale))))

(defn- document-data
  [{:keys [catalog document-title-key]} locale]
  (cond-> {:lang (model/html-lang catalog locale)}
    document-title-key
    (assoc :title (catalog/tr catalog locale document-title-key))))

(defn initialize-plan
  [{:keys [catalog module-path ids] :as runtime} db preferences]
  (let [locale (model/initial-locale catalog preferences)]
    {:db (assoc-in db (conj module-path :locale) locale)
     :fx [[(:apply-document ids) (document-data runtime locale)]]}))

(defn set-locale-plan
  [{:keys [catalog module-path storage-key ids] :as runtime} db locale-value]
  (let [locale (model/ensure-locale catalog locale-value)]
    {:db (assoc-in db (conj module-path :locale) locale)
     :fx [[(:persist ids) {:storage-key storage-key :locale locale}]
          [(:apply-document ids) (document-data runtime locale)]]}))
