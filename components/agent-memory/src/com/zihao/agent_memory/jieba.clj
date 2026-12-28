(ns com.zihao.agent-memory.jieba
  (:require [datalevin.udf :as udf])
  (:import (com.huaban.analysis.jieba JiebaSegmenter JiebaSegmenter$SegMode SegToken)))

(def version 1)
(defonce ^:private segmenter (delay (JiebaSegmenter.)))

(defn- analyze [mode text]
  (->> (.process ^JiebaSegmenter @segmenter text mode)
       (filter (fn [^SegToken t] (re-find #"[\p{L}\p{N}]" (.-word t))))
       (map-indexed (fn [i ^SegToken t] [(.-word t) i (.-startOffset t)]))
       vec))

(def options
  (let [index {:udf/lang :clj :udf/id :memory/jieba :udf/kind :analyzer :udf/version version}
        query (assoc index :udf/kind :query-analyzer)]
    {:search-opts {:analyzer index :query-analyzer query}
     :runtime-opts {:udf-registry (-> (udf/create-registry)
                                     (udf/register! index (partial analyze JiebaSegmenter$SegMode/INDEX))
                                     (udf/register! query (partial analyze JiebaSegmenter$SegMode/SEARCH)))}}))