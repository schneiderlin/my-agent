(ns com.zihao.agent-flow.window-delivery-test
  (:require [clojure.test :refer [deftest is]]
            [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [com.zihao.agent-flow.window-delivery :as delivery]
            [missionary.core :as m]))

(def ^:private append-text
  {:baseline count
   :diff (fn [sent-length text]
           (when (< sent-length (count text))
             [:patch (subs text sent-length)]))})

(def ^:private initial-rows {0 "" 1 "ab" 2 "你好" 3 "🌱"})

(defn- apply-batch [cache batch]
  (reduce (fn [cache [op key text]]
            (case op :snapshot (assoc cache key text) :patch (update cache key str text)))
          cache batch))

(defn- with-delivery [capacity run]
  (let [rows (atom initial-rows)
        visible (atom [])
        batches (atom [])
        failure (atom nil)
        source (delivery/frames (assoc append-text :max-baselines capacity)
                                (fn [_ keys] {:keys keys})
                                (m/latest #(hash-map :rows %) (m/watch rows)) (m/watch visible))
        cancel ((m/reduce (fn [_ frame] (swap! batches into (:batch frame))) nil source)
                (fn [_]) #(reset! failure %))]
    (try
      (run (fn [[op arg suffix]]
             (case op
               :look (reset! visible arg)
               :append (swap! rows update arg str suffix))
             (when-let [error @failure] (throw error))
             (first (swap-vals! batches (constantly [])))))
      (finally (cancel)))))

(def ^:private action-sequence
  (let [key (gen/choose 0 3)]
    (gen/vector
      (gen/one-of [(gen/tuple (gen/return :look) (gen/vector-distinct key {:max-elements 4}))
                   (gen/tuple (gen/return :append) key (gen/elements ["" "z" "中文" "🌱"]))])
      1 70)))

(defspec append-only-window-delivers-current-values 300
  (prop/for-all [capacity (gen/choose 1 4)
                 actions action-sequence]
    (with-delivery
      capacity
      (fn [advance!]
        (loop [rows initial-rows visible [] cache {} remaining actions]
          (if-let [[op arg suffix :as action] (first remaining)]
            (let [rows (if (= :append op) (update rows arg str suffix) rows)
                  visible (if (= :look op) arg visible)
                  batch (advance! action)
                  delivered (mapv second batch)
                  needs-content (into #{} (remove #(= (get cache %) (get rows %))) visible)
                  cache' (apply-batch cache batch)]
              (and (every? (set visible) delivered)
                   (= (count delivered) (count (set delivered)))
                   (= (select-keys cache' visible) (select-keys rows visible))
                   (or (< capacity (count initial-rows))
                       (and (= needs-content (set delivered))
                            (every? (fn [[kind key]]
                                      (= kind (if (contains? cache key) :patch :snapshot)))
                                    batch)))
                   (recur rows visible cache' (next remaining))))
            true))))))

(deftest offscreen-revisit-resumes-until-the-baseline-is-evicted
  (with-delivery
    2
    (fn [advance!]
      (is (= [[:snapshot 0 ""]] (advance! [:look [0]])))
      (is (= [[:snapshot 1 "ab"]] (advance! [:look [1]])))
      (is (empty? (advance! [:append 0 "c"])))
      (is (empty? (advance! [:append 0 "de"])))
      (is (= [[:patch 0 "cde"]] (advance! [:look [0]])))
      (is (= [[:snapshot 2 "你好"]] (advance! [:look [2]])))
      (is (= [[:snapshot 3 "🌱"]] (advance! [:look [3]])))
      (let [batch (advance! [:look [0]])]
        (is (= [[:snapshot 0 "cde"]] batch))
        (is (= {0 "cde"} (apply-batch {0 "cde"} batch)))))))
