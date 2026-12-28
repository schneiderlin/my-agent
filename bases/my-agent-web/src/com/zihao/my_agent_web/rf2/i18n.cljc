(ns com.zihao.my-agent-web.rf2.i18n
  "My Agent Web product copy and locale runtime.

   Every translation lives in `resources/i18n` (see `i18n-messages`); this
   namespace only wires that data into the shared re-frame2 i18n runtime."
  (:require
   [com.zihao.re-frame-i18n.interface :as i18n]
   #?(:clj [com.zihao.my-agent-web.rf2.i18n-messages :as i18n-messages]))
  #?(:cljs (:require-macros [com.zihao.my-agent-web.rf2.i18n-messages :as i18n-messages])))

(def catalog
  (i18n/catalog (i18n-messages/catalog)))

(def messages
  "Locale messages loaded from `resources/i18n/messages/<locale>.edn`."
  (:messages catalog))

(defn known-message? [key]
  (contains? (:en messages) key))

(def runtime
  (i18n/runtime
   {:id :my-agent-web/i18n
    :module-path [:ui :i18n]
    :storage-key "my-agent-web.locale"
    :catalog catalog
    :document-title-key :app/title}))

(defn tr
  [locale key & args]
  (apply i18n/tr catalog locale key args))

(defn translator [locale] (i18n/translator catalog locale))
(defn locale-options [] (i18n/locale-options catalog))
(defn initialize-event [] (i18n/initialize-event runtime))
(defn set-locale-event [locale] (i18n/set-locale-event runtime locale))
(defn locale-query [] (i18n/locale-query runtime))

#?(:cljs (defn register! [] (i18n/register! runtime)))
