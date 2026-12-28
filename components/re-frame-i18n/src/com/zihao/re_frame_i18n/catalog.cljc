(ns com.zihao.re-frame-i18n.catalog
  (:require
   [com.zihao.re-frame-i18n.model :as model]
   [tongue.core :as tongue]))

(defn- validate-config!
  [{:keys [default-locale locale-metadata locales messages] :as config}]
  (when-not (and (keyword? default-locale)
                 (contains? (set locales) default-locale))
    (throw (ex-info "The default locale must be supported"
                    {:default-locale default-locale
                     :locales locales})))
  (doseq [locale locales]
    (when-not (contains? locale-metadata locale)
      (throw (ex-info "Locale metadata is required"
                      {:locale locale})))
    (when-not (map? (get messages locale))
      (throw (ex-info "Locale messages are required"
                      {:locale locale}))))
  (let [key-sets (mapv #(set (keys (get messages %))) locales)]
    (when-not (apply = key-sets)
      (throw (ex-info "Every locale must define the same message keys"
                      {:message-keys (zipmap locales key-sets)})))
    (when-not (every? keyword? (first key-sets))
      (throw (ex-info "Translation message keys must be keywords" {}))))
  config)

(defn catalog
  [{:keys [default-locale locale-metadata locales messages]
    :as config}]
  (let [locales* (vec (or locales (keys locale-metadata)))
        config* (validate-config!
                 (assoc config
                        :default-locale default-locale
                        :locale-metadata locale-metadata
                        :locales locales*
                        :messages messages))]
    (assoc config*
           :translate*
           (tongue/build-translate
            (assoc messages :tongue/fallback default-locale)))))

(defn tr
  [catalog locale key & args]
  (apply (:translate* catalog)
         (model/ensure-locale catalog locale)
         key
         args))

(defn translator
  [catalog locale]
  (fn [key & args]
    (apply tr catalog locale key args)))

(defn translate-message
  [catalog locale value]
  (cond
    (model/message? value)
    (let [{:i18n/keys [key args]} value]
      (if (some? args)
        (tr catalog locale key args)
        (tr catalog locale key)))

    (nil? value) nil
    :else (str value)))
