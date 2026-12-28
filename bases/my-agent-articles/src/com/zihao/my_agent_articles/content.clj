(ns com.zihao.my-agent-articles.content
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.my-agent-articles.markdown :as markdown]))

(def ^:private slug-pattern #"[a-z0-9]+(?:-[a-z0-9]+)*")
(def ^:private demo-line-pattern #"^\{\{demo:([a-z0-9-]+)\}\}$")
(def known-demos #{"diff-context"
                   "thread-collaboration-interface-audit"
                   "thread-collaboration-map-editor"})

(defn- parse-frontmatter [text]
  (let [lines (vec (str/split-lines (or text "")))]
    (when-not (= "---" (first lines))
      (throw (ex-info "Article must start with frontmatter" {})))
    (let [end (first (keep-indexed #(when (and (pos? %1) (= "---" %2)) %1) lines))]
      (when-not end (throw (ex-info "Article frontmatter is not closed" {})))
      {:meta (reduce (fn [m line]
                       (if-let [[_ k raw] (re-matches #"^([a-z_-]+):\s*(.*)$" line)]
                         (assoc m (keyword k)
                                (let [v (str/trim raw)]
                                  (if (and (str/starts-with? v "\"")
                                           (str/ends-with? v "\""))
                                    (edn/read-string v)
                                    v)))
                         m))
                     {}
                     (subvec lines 1 end))
       :body (str/join "\n" (subvec lines (inc end)))})))

(defn- body-blocks [body]
  (letfn [(markdown-block [lines]
            (let [source (str/trim (str/join "\n" lines))]
              (when-not (str/blank? source)
                {:type :markdown
                 :hiccup (markdown/markdown->safe-hiccup source)})))
          (finish [blocks lines]
            (if-let [block (markdown-block lines)]
              (conj blocks block)
              blocks))]
    (loop [lines (str/split-lines body) pending [] blocks []]
      (if-let [line (first lines)]
        (if-let [[_ demo] (re-matches demo-line-pattern (str/trim line))]
          (do
            (when-not (contains? known-demos demo)
              (throw (ex-info "Unknown article demo" {:demo demo})))
            (recur (next lines) []
                   (conj (finish blocks pending) {:type :demo :id demo})))
          (recur (next lines) (conj pending line) blocks))
        (finish blocks pending)))))

(defn read-article [file]
  (let [{:keys [meta body]} (parse-frontmatter (slurp file))
        slug (:slug meta)]
    (when-not (and (re-matches slug-pattern (or slug ""))
                   (seq (:title meta))
                   (seq (:date meta)))
      (throw (ex-info "Article requires a valid slug, title, and date"
                      {:file (.getPath (io/file file)) :metadata meta})))
    (assoc meta :blocks (body-blocks body))))

(defn read-articles [directory]
  (let [articles (->> (file-seq (io/file directory))
                      (filter #(.isFile %))
                      (filter #(str/ends-with? (.getName %) ".md"))
                      (mapv read-article))
        duplicates (->> articles (group-by :slug)
                        (keep (fn [[slug xs]] (when (< 1 (count xs)) slug))) seq)]
    (when duplicates (throw (ex-info "Article slugs must be unique" {:slugs duplicates})))
    (->> articles (sort-by :date #(compare %2 %1)) vec)))
