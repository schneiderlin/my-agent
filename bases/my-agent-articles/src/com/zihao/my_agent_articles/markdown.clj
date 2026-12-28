(ns com.zihao.my-agent-articles.markdown
  "Safe Markdown projection for repository-owned public articles. Raw HTML is
   displayed as code and URL-bearing nodes are restricted to public schemes."
  (:require [clojure.string :as str]
            [nextjournal.markdown :as md]))

(def ^:private allowed-tags
  #{:a :blockquote :br :code :div :em :h1 :h2 :h3 :h4 :h5 :h6 :hr :img
    :li :ol :p :pre :s :span :strong :sup :table :tbody :td :th :thead :tr :ul})
(def ^:private allowed-url-schemes #{"http" "https" "mailto"})

(defn- safe-url [value]
  (let [url (some-> value str str/trim)
        scheme (some->> url (re-find #"^([A-Za-z][A-Za-z0-9+.-]*):") second str/lower-case)]
    (when (and (seq url)
               (or (contains? allowed-url-schemes scheme)
                   (and (not (str/starts-with? url "//")) (nil? scheme))))
      url)))

(defn- code-block [_ctx {:keys [language] :as node}]
  (let [language (when (and (seq language)
                            (re-matches #"[A-Za-z0-9_-]{1,40}" language))
                   language)]
    [:pre
     (cond-> [:code]
       language (conj {:class (str "language-" language)})
       true (conj (md/node->text node)))]))

(def ^:private renderers
  (assoc md/default-hiccup-renderers
         :code code-block
         :html-inline (fn [_ node] [:code (md/node->text node)])
         :html-block (fn [_ node] [:pre [:code (md/node->text node)]])
         :link (fn [ctx {:keys [attrs] :as node}]
                 (if-let [href (safe-url (:href attrs))]
                   (md/into-hiccup [:a {:href href}] ctx node)
                   (md/into-hiccup [:span] ctx node)))
         :image (fn [_ {:keys [attrs] :as node}]
                  (when-let [src (safe-url (:src attrs))]
                    [:img {:src src :alt (md/node->text node)}]))))

(declare normalize)

(defn- normalize-vector [node]
  (let [raw-tag (first node)
        tag (when (keyword? raw-tag) (keyword (first (str/split (name raw-tag) #"[.#]" 2))))
        tail (rest node)
        [attrs children] (if (map? (first tail)) [(first tail) (rest tail)] [nil tail])
        children (keep normalize children)]
    (when (contains? allowed-tags tag)
      (into (cond-> [tag]
              (= tag :a) (conj (select-keys attrs [:href]))
              (= tag :img) (conj (select-keys attrs [:src :alt :title]))
              (= tag :code) (conj (select-keys attrs [:class])))
            children))))

(defn- normalize [node]
  (cond
    (nil? node) nil
    (string? node) node
    (number? node) (str node)
    (vector? node) (normalize-vector node)
    (sequential? node) (into [:span] (keep normalize node))
    :else (str node)))

(defn markdown->safe-hiccup [source]
  (let [source (or source "")]
    (if (str/blank? source)
      [:div]
      (try
        (normalize (md/->hiccup renderers (md/parse source)))
        (catch Throwable _ [:div [:p source]])))))
