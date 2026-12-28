(ns com.zihao.my-agent-missionary.graph-extract.select-batch-test
  "The one place that answers what was extracted, what was not, and what is next:
   counts, the oldest uncovered batch, and the two boundaries it owns — a batch
   never splits a message, and another source's coverage is not this source's."
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.my-agent-missionary.graph-extract.select-batch :as select-batch]
            [com.zihao.my-agent-missionary.graph-extract.support :as support]
            [com.zihao.cell-missionary.interface :as cell]
            [missionary.core :as m]))

(def user-id "user-1")
(def source-id "thread-runtime")

(defn- store-coverage!
  [graph-resource source-id slots]
  (doseq [entry (graph/coverage-entries source-id slots "2026-11-16T00:00:00.000Z")]
    (graph/append-coverage! (:store graph-resource) user-id entry)))

(defn- select
  [graph-resource slots]
  (m/? (cell/task select-batch/cell
                        {:graph graph-resource}
                        {:user-id user-id
                         :source (support/source source-id "Runtime foundations")
                         :slots slots})))

(deftest an-untouched-source-batches-its-whole-transcript
  (support/with-store
    (fn [graph-resource]
      (let [slots [(support/slot "m1" "The event loop is a queue.")
                   (support/slot "m2" "Microtasks run before timers.")]
            {:keys [coverage batch]} (select graph-resource slots)]
        (is (= {:slots 2 :covered 0 :uncovered 2}
               (select-keys coverage [:slots :covered :uncovered])))
        (is (= :pending (:state coverage)))
        (is (= {:index 1 :of 1} (:next-batch coverage)))
        (is (= ["m1" "m2"] (mapv :message-id batch))
            "the oldest uncovered batch is the whole Thread while it fits one batch")))))

(deftest covered-messages-leave-the-next-batch
  (support/with-store
    (fn [graph-resource]
      (let [slots [(support/slot "m1" "The event loop is a queue.")
                   (support/slot "m2" "Microtasks run before timers.")
                   (support/slot "m3" "Timers run after the queue drains.")]]
        (store-coverage! graph-resource source-id (take 1 slots))
        (let [{:keys [coverage batch]} (select graph-resource slots)]
          (is (= {:slots 3 :covered 1 :uncovered 2}
                 (select-keys coverage [:slots :covered :uncovered])))
          (is (= (+ (:tokens (support/slot "m2" "Microtasks run before timers."))
                    (:tokens (support/slot "m3" "Timers run after the queue drains.")))
                 (:uncovered (:tokens coverage)))
              "uncovered tokens count exactly the messages that are left")
          (is (= :partial (:state coverage)))
          (is (= ["m2" "m3"] (mapv :message-id batch))
              "extraction resumes at the next uncovered message, never re-reading m1"))))))

(deftest a-fully-covered-source-is-refused-and-still-reports-its-counts
  (support/with-store
    (fn [graph-resource]
      (let [slots [(support/slot "m1" "The event loop is a queue.")
                   (support/slot "m2" "Microtasks run before timers.")]]
        (store-coverage! graph-resource source-id slots)
        (let [{:keys [coverage refusal batch]} (select graph-resource slots)]
          (is (= :already_covered (:code refusal))
              "a repeated click is answered, not run")
          (is (= :complete (:state coverage)))
          (is (nil? (:next-batch coverage)))
          (is (nil? batch)))))))

(deftest a-batch-never-splits-one-message
  (support/with-store
    (fn [graph-resource]
      (let [large (support/slot "large" (support/text 48000))
            small (support/slot "small" "Short.")]
        (is (< 4096 (:tokens large))
            "the message alone is larger than one batch's budget")
        (let [{:keys [coverage batch]} (select graph-resource [large small])]
          (is (= ["large"] (mapv :message-id batch))
              "a message over budget is extracted on its own instead of being cut in two")
          (is (= {:index 1 :of 2} (:next-batch coverage))
              "the position counts the batches the uncovered slots actually take"))))))

(deftest another-sources-coverage-does-not-advance-this-one
  (support/with-store
    (fn [graph-resource]
      (let [slots [(support/slot "m1" "The event loop is a queue.")]]
        (store-coverage! graph-resource "thread-other" slots)
        (let [{:keys [coverage batch]} (select graph-resource slots)]
          (is (= 0 (:covered coverage))
              "an identical fingerprint under another source is that source's progress")
          (is (= ["m1"] (mapv :message-id batch))))))))

(deftest the-batch-is-the-oldest-of-the-counted-batches
  (let [slots (mapv (fn [n] (support/slot (str "m" n) (support/text 12000))) (range 1 5))
        plan (select-batch/plan source-id slots [])]
    (is (= 4 (:of (:next-batch (:coverage plan))))
        ":of counts the batches over the uncovered slots, computed once")
    (is (= ["m1"] (mapv :message-id (:batch plan))))))
