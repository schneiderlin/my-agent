(ns com.zihao.re-frame-i18n.model
  (:require
   [clojure.string :as str]))

(defn- locale-tag
  [value]
  (some-> (cond
            (keyword? value) (name value)
            (string? value) value
            :else nil)
          str/trim
          str/lower-case
          (str/replace #"_" "-")))

(defn normalize-locale
  [{:keys [locales]} value]
  (let [tag (locale-tag value)
        exact (some (fn [locale]
                      (when (= tag (locale-tag locale)) locale))
                    locales)
        primary (some-> tag (str/split #"-") first)]
    (or exact
        (some (fn [locale]
                (when (= primary (some-> locale locale-tag (str/split #"-") first))
                  locale))
              locales))))

(defn ensure-locale
  [{:keys [default-locale] :as config} value]
  (or (normalize-locale config value) default-locale))

(defn initial-locale
  [config {:keys [stored-locale browser-locale]}]
  (or (normalize-locale config stored-locale)
      (normalize-locale config browser-locale)
      (:default-locale config)))

(defn locale-label
  [{:keys [locale-metadata] :as config} locale]
  (get-in locale-metadata [(ensure-locale config locale) :label]))

(defn html-lang
  [{:keys [locale-metadata] :as config} locale]
  (get-in locale-metadata [(ensure-locale config locale) :html-lang]))

(defn locale-options
  [{:keys [locales] :as config}]
  (mapv (fn [locale]
          {:locale locale
           :value (name locale)
           :label (locale-label config locale)
           :html-lang (html-lang config locale)})
        locales))

(defn message
  ([key]
   (message key nil))
  ([key args]
   (cond-> {:i18n/key key}
     (some? args) (assoc :i18n/args args))))

(defn message?
  [value]
  (and (map? value) (keyword? (:i18n/key value))))
