(ns com.zihao.markdown-rendering.interface
  (:require [clojure.string :as str]
            #?(:cljs [com.zihao.markdown-rendering.parser :as parser])
            #?(:cljs [com.zihao.math-rendering.interface :as math])))

#?(:cljs
   (defn parse
     "Parse Markdown to Hiccup. Raw HTML is text; parsing does not activate links."
     [source]
     (parser/hiccup source)))

(defn- slot [tag in-pre?]
  (case tag
    :p :markdown-paragraph
    :h1 :markdown-heading-1
    :h2 :markdown-heading-2
    :h3 :markdown-heading-3
    :h4 :markdown-heading-4
    :h5 :markdown-heading-5
    :h6 :markdown-heading-6
    :ul :markdown-unordered-list
    :ol :markdown-ordered-list
    :li :markdown-list-item
    :blockquote :markdown-quote
    :a :markdown-link
    :pre :markdown-pre
    :code (if in-pre? :markdown-code-block :markdown-code)
    :table :markdown-table
    :thead :markdown-table-head
    :th :markdown-table-header
    :td :markdown-table-cell
    :hr :markdown-rule
    :strong :markdown-strong
    :em :markdown-emphasis
    nil))

(defn- default-link [{:keys [attrs children]}]
  (let [target (some-> (:href attrs) str/trim)]
    (if (and (seq target)
             (not (re-find #"[\s\\\x00-\x1f]" target))
             (not (str/starts-with? target "//"))
             (or (re-find #"(?i)^(https?://|mailto:)" target)
                 (not (re-find #"^[^/?#]*:" target))))
      (into [:a (assoc attrs :href target)] children)
      (into [:span (dissoc attrs :href)] children))))

(defn- render-node [node {:keys [presentation render-link render-image] :as options} in-pre?]
  (cond
    (vector? node)
    (let [[tag second-node] node
          [attrs children] (if (map? second-node) [second-node (nnext node)] [{} (next node)])
          task? (or (= "true" (:data-task-list attrs)) (= "true" (:data-task-list-item attrs)))
          style (when-let [part (and presentation (not task?) (slot tag in-pre?))]
                  (presentation part))
          styled (cond-> (merge attrs style)
                   (and (:class attrs) (:class style))
                   (assoc :class (str (:class attrs) " " (:class style))))
          rendered (mapv #(render-node % options (or in-pre? (= :pre tag))) children)]
      (cond
        (and (not in-pre?) (#{:span :div} tag) (#{"inline" "display"} (:data-math attrs)))
        #?(:cljs [math/tex {:source (apply str children) :display? (= "display" (:data-math attrs))}]
           :clj node)

        (= :a tag) ((or render-link default-link) {:attrs styled :children rendered})
        (and (= :img tag) render-image) (render-image styled)
        (and (:render-block options) (#{:table :pre} tag))
        ((:render-block options) node (into [tag styled] rendered))
        :else (into [tag styled] rendered)))

    (seq? node) (doall (map #(render-node % options in-pre?) node))
    :else node))

(defn render
  "Render a parsed Markdown tree. `:presentation` maps Markdown parts to attrs
   (or is a lookup function). `:render-link` receives {:attrs :children};
   `:render-image` receives attrs. `:render-block` receives the parsed and styled
   nodes for tables and preformatted blocks. Omitted hooks use default rendering."
  ([tree] (render tree nil))
  ([tree options]
   (when (vector? tree)
     (render-node tree options false))))
