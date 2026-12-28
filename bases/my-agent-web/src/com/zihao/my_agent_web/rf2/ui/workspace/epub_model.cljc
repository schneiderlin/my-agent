(ns com.zihao.my-agent-web.rf2.ui.workspace.epub-model
  (:require [clojure.string :as str]))

(def default-font-size 18)

(defn font-size [value]
  (if (integer? value) (min 32 (max 14 value)) default-font-size))

(defn adjust-font [size action]
  (case action
    :increase (font-size (+ size 2))
    :decrease (font-size (- size 2))
    :reset default-font-size
    size))

(defn toc-index [toc {:keys [chapter fragment]}]
  (when (some? chapter)
    (let [entries (keep-indexed #(when (= chapter (:chapter %2)) [%1 %2]) toc)]
      (or (some (fn [[i entry]]
                  (when (= (not-empty fragment) (not-empty (:fragment entry))) i))
                entries)
          (ffirst entries)))))

(def ^:private blocks
  #{"h1" "h2" "h3" "h4" "h5" "h6" "p" "blockquote" "li" "dt" "dd" "figcaption" "pre" "td" "th" "img"})

(defn index-chapter
  "Assigns deterministic chapter-local block IDs before any view styling or text decoration."
  [tree]
  (letfn [(node [path value]
            (if (string? value)
              value
              (cond-> (update value :children #(mapv (fn [i child] (node (conj path i) child)) (range) %))
                (blocks (:tag value)) (assoc :block (str/join "." path)))))]
    (mapv (fn [i value] (node [i] value)) (range) tree)))
