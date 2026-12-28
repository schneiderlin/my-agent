(ns com.zihao.re-frame-i18n.interface
  "Public API for re-frame2 i18n: the locale catalog and translation helpers, the pure locale model,
  and the runtime that owns the locale in app-db, localStorage, and the document element."
  (:require
   [com.zihao.re-frame-i18n.catalog :as catalog]
   #?@(:cljs [[com.zihao.re-frame-i18n.event :as event]])
   [com.zihao.re-frame-i18n.model :as model]
   [com.zihao.re-frame-i18n.runtime :as runtime]))

(defn catalog
  "Builds an i18n catalog from locale configuration and message dictionaries.

  Parameters:
  - `config` — catalog configuration:
    - `:default-locale` — required; supported locale keyword used as the translation fallback.
    - `:locale-metadata` — required; map of locale keyword -> `{:label <string> :html-lang
      <string>}`, one entry per locale.
    - `:locales` — optional ordered locale vector; defaults to the keys of `:locale-metadata`.
    - `:messages` — required; map of locale keyword -> message map (keyword key -> string), every
      locale defining exactly the same keys.

  Returns: the config plus `:translate*`, the compiled translate function used by `tr`.

  Throws `ex-info` when the default locale is not supported, when a locale has no metadata or
  messages, when locales disagree on the message keys, or when a message key is not a keyword."
  [config]
  (catalog/catalog config))

(defn tr
  "Translates one message key with optional format arguments.

  Parameters:
  - `catalog` — catalog built by `catalog`.
  - `locale` — locale keyword; an unsupported or nil locale is normalized to `:default-locale`.
  - `key` — message key keyword.
  - `args` — the vararg list of optional format arguments forwarded to the message template.

  Returns: the translated string."
  [catalog locale key & args]
  (apply catalog/tr catalog locale key args))

(defn translator
  "Builds a translator bound to one catalog and locale.

  Parameters:
  - `catalog` — catalog built by `catalog`.
  - `locale` — locale keyword used for every translation.

  Returns: function of `(key & args)` with the same semantics as `tr`."
  [catalog locale]
  (catalog/translator catalog locale))

(defn translate-message
  "Renders a value that may be an i18n message or a plain value.

  Parameters:
  - `catalog` — catalog built by `catalog`.
  - `locale` — locale keyword used for message values.
  - `value` — message map produced by `message`, a plain value, or nil.

  Returns: the translated string for a message map (its `:i18n/args` passed as format arguments when
  present), nil for nil, and `(str value)` for anything else."
  [catalog locale value]
  (catalog/translate-message catalog locale value))

(defn normalize-locale
  "Resolves a locale value to one of the supported locales.

  Parameters:
  - `config` — catalog configuration carrying `:locales`.
  - `value` — locale keyword or tag string, e.g. `:zh-CN`, `\"zh_CN\"`, or `\"fr\"`.

  Returns: the exactly matching supported locale, otherwise the first supported locale with the
  same primary language tag; nil when nothing matches."
  [config value]
  (model/normalize-locale config value))

(defn ensure-locale
  "Resolves a locale value, falling back to the configured default.

  Parameters:
  - `config` — catalog configuration carrying `:locales` and `:default-locale`.
  - `value` — locale keyword or tag string.

  Returns: the normalized supported locale, or `:default-locale` when the value is unsupported or
  nil."
  [config value]
  (model/ensure-locale config value))

(defn initial-locale
  "Chooses the locale a fresh browser session starts in.

  Parameters:
  - `config` — catalog configuration carrying `:locales` and `:default-locale`.
  - `preferences` — locale preference sources:
    - `:stored-locale` — optional locale persisted by a previous session; wins when supported.
    - `:browser-locale` — optional browser/navigator language; used when the stored locale is
      absent or unsupported.

  Returns: the first supported of stored locale, browser locale, and `:default-locale`."
  [config preferences]
  (model/initial-locale config preferences))

(defn locale-label
  "Returns the human label of a locale.

  Parameters:
  - `config` — catalog configuration carrying `:locale-metadata` and `:default-locale`.
  - `locale` — locale keyword or tag string; normalized with `ensure-locale` first.

  Returns: the locale's `:label`, or nil when the locale is unsupported."
  [config locale]
  (model/locale-label config locale))

(defn html-lang
  "Returns the `lang` attribute value of a locale.

  Parameters:
  - `config` — catalog configuration carrying `:locale-metadata` and `:default-locale`.
  - `locale` — locale keyword or tag string; normalized with `ensure-locale` first.

  Returns: the locale's `:html-lang`, or nil when the locale is unsupported."
  [config locale]
  (model/html-lang config locale))

(defn locale-options
  "Lists the supported locales as options for a locale picker.

  Parameters:
  - `config` — catalog configuration carrying `:locales`, `:locale-metadata`, and
    `:default-locale`.

  Returns: vector of `{:locale <keyword> :value <name string> :label <string> :html-lang <string>}`,
  one entry per supported locale in catalog order."
  [config]
  (model/locale-options config))

(defn message
  "Builds an i18n message value to store in domain data instead of a translated string.

  Parameters:
  - `key` — message key keyword.
  - `args` — optional format arguments; omitted from the message when nil.

  Returns: `{:i18n/key key}`, plus `:i18n/args args` when `args` is non-nil. Render it with
  `translate-message`."
  ([key]
   (model/message key))
  ([key args]
   (model/message key args)))

(defn message?
  "Tests whether a value is an i18n message map.

  Parameters:
  - `value` — value to test.

  Returns: true when the value is a map with a keyword `:i18n/key`."
  [value]
  (model/message? value))

(defn runtime
  "Builds an i18n runtime configuration.

  Parameters:
  - `config` — runtime configuration:
    - `:id` — required; keyword namespace for the runtime's event, subscription, coeffect, and
      effect ids.
    - `:module-path` — required; app-db path vector where the locale is stored.
    - `:storage-key` — required; non-empty `localStorage` key the locale is persisted under.
    - `:catalog` — required; catalog built by `catalog`.
    - `:document-title-key` — optional message key translated into the document title.

  Returns: the config plus `:ids`, the map of derived ids (`:initialize`, `:set-locale`, `:locale`,
  `:preferences`, `:persist`, `:apply-document`).

  Throws `ex-info` when `:id` is not a keyword, `:module-path` is not a vector, `:storage-key` is
  not a non-empty string, or `:catalog` is not a map."
  [config]
  (runtime/runtime config))

(defn event-id
  "Returns one derived event/effect/subscription id of an i18n runtime.

  Parameters:
  - `runtime` — runtime built by `runtime`.
  - `event-name` — one of `:initialize`, `:set-locale`, `:locale`, `:preferences`, `:persist`, or
    `:apply-document`.

  Returns: the keyword id, or nil for an unknown name."
  [runtime event-name]
  (runtime/event-id runtime event-name))

(defn initialize-event
  "Builds the event vector that initializes the locale.

  Parameters:
  - `runtime` — runtime built by `runtime`.

  Returns: `[<initialize event id>]`."
  [runtime]
  (runtime/initialize-event runtime))

(defn set-locale-event
  "Builds the event vector that switches the locale.

  Parameters:
  - `runtime` — runtime built by `runtime`.
  - `locale` — locale keyword or tag string; normalized by the runtime before it is stored.

  Returns: `[<set-locale event id> locale]`."
  [runtime locale]
  (runtime/set-locale-event runtime locale))

(defn locale-query
  "Builds the subscription vector of the current locale.

  Parameters:
  - `runtime` — runtime built by `runtime`.

  Returns: `[<locale subscription id>]`."
  [runtime]
  (runtime/locale-query runtime))

(defn locale
  "Reads the current locale out of app-db.

  Parameters:
  - `runtime` — i18n runtime; `:catalog` and `:module-path` are read.
  - `db` — app-db map.

  Returns: the supported locale stored at the module path, or `:default-locale` when the stored
  value is missing or unsupported."
  [runtime db]
  (runtime/locale runtime db))

(defn initialize-plan
  "Computes the app-db and effects of the initialize event.

  Parameters:
  - `runtime` — i18n runtime.
  - `db` — app-db map.
  - `preferences` — locale preference sources:
    - `:stored-locale` — optional persisted locale.
    - `:browser-locale` — optional browser language.

  Returns: map of `:db` (app-db with `:locale` set at the module path) and `:fx` holding the
  apply-document effect with `:lang`, plus `:title` when the runtime declares
  `:document-title-key`."
  [runtime db preferences]
  (runtime/initialize-plan runtime db preferences))

(defn set-locale-plan
  "Computes the app-db and effects of the set-locale event.

  Parameters:
  - `runtime` — i18n runtime; `:storage-key` is the key the chosen locale is persisted under.
  - `db` — app-db map.
  - `locale-value` — requested locale keyword or tag string; normalized to a supported locale.

  Returns: map of `:db` (app-db with the normalized `:locale`) and `:fx` holding the persist effect
  with `:storage-key` and `:locale`, followed by the apply-document effect."
  [runtime db locale-value]
  (runtime/set-locale-plan runtime db locale-value))

#?(:cljs
   (defn register!
     "Registers the i18n runtime's coeffect, effects, event, and subscription.

     Parameters:
     - `config` — runtime built by `runtime`; `:ids` and `:storage-key` are read.

     Returns: `{:ok? true :runtime-id <id> :ids <id map>}`.

     The persisted-locale coeffect reads `localStorage` and the browser language, the persist
     effect writes the locale name to `localStorage` (ignoring storage failures), and the
     apply-document effect sets the document element `lang` and, when present, the document title."
     [config]
     (event/register! config)))
