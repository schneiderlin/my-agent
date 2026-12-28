(ns code-intelligence.review
  (:require [code-intelligence.kondo :as kondo]
            [code-intelligence.review.abstraction :as abstraction]
            [code-intelligence.review.duplicates :as duplicates]
            [code-intelligence.review.explore :as explore]
            [code-intelligence.review.granularity :as granularity]
            [code-intelligence.review.hiccup :as hiccup]
            [code-intelligence.review.indirect :as indirect]
            [code-intelligence.review.rf2 :as rf2]
            [code-intelligence.review.wiring :as wiring]))

(defn facts
  "Analyze parsed forms for one language variant, without reading a checkout."
  [path forms {:keys [lang var-usages] :as variant} {:keys [project-prefix frame-db scope-class]}]
  (let [ns-name (some #(when (and (seq? %) (= 'ns (first %))) (second %)) forms)
        usages (kondo/var-targets variant)]
    (concat (granularity/facts path ns-name forms (kondo/local-refs variant))
            (duplicates/facts path ns-name forms)
            (case lang
              :clj (abstraction/facts path ns-name forms usages project-prefix)
              :cljs (concat (rf2/facts path ns-name forms usages frame-db)
                            (hiccup/facts path ns-name forms var-usages scope-class))))))

(defn findings
  ([db] (findings db (explore/references db)))
  ([db references]
   (concat (hiccup/findings db) (rf2/findings db) (wiring/findings db) (abstraction/findings db)
           (granularity/findings db) (duplicates/findings db) (indirect/findings db references))))
