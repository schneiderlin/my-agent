(ns com.zihao.agent-rf2-chat-surface.markdown-copy
  (:require [clojure.string :as str]))

(defn text [node]
  (cond
    (string? node) node
    (vector? node) (case (first node)
                     :br "\n"
                     :img (:alt (second node))
                     (apply str (map text (rest node))))))

(defn- field [cell]
  (let [s (text cell)]
    (if (re-find #"[,\"\r\n]" s)
      (str "\"" (str/replace s "\"" "\"\"") "\"")
      s)))

(defn csv [table]
  (str/join "\r\n"
            (for [row (tree-seq vector? rest table)
                  :when (and (vector? row) (= :tr (first row)))]
              (str/join "," (map field (filter vector? (rest row)))))))