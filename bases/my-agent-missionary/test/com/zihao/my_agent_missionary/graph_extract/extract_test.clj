(ns com.zihao.my-agent-missionary.graph-extract.extract-test
  "One Extractor turn: the batch's prose and the source label go in, validated
   findings come out, and an answer that cannot be read stops the run before
   anything is written."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-missionary.graph-extract.extract :as extract]
            [com.zihao.my-agent-missionary.graph-extract.support :as support]
            [com.zihao.cell-missionary.interface :as cell]
            [missionary.core :as m]))

(def run-id "run-1")

(def source
  (support/source "thread-runtime" "JavaScript runtime foundations"))

(def coverage
  (support/coverage {:index 1 :of 2 :covered 0 :uncovered 3}))

(def batch
  [(support/slot "thread-runtime/0/0/assistant" "The event loop is a queue.")
   (support/slot "thread-runtime/0/1/assistant" "Microtasks run before timers.")])

(def findings
  {:propositions [{:id "p1" :name "Event loop"
                   :statement "JavaScript runs callbacks from a queue."
                   :message-id "thread-runtime/0/0/assistant"}
                  {:id "p2" :name "Microtask priority"
                   :statement "Microtasks run before timers."
                   :message-id "thread-runtime/0/1/assistant"}]
   :chains [{:premises ["p1"] :conclusion "p2"}]})

(defn- run
  ([answer] (run answer batch))
  ([answer batch]
   (let [[reports report!] (support/reporter)
         requests (atom [])
         resources {:extractor (fn [request]
                                 (swap! requests conj request)
                                 answer)
                    :extractions report!}]
     {:result (support/with-store
                (fn [graph]
                  (m/? (cell/task extract/cell (assoc resources :graph graph)
                                  {:run-id run-id :user-id "user-1"
                                   :source source :coverage coverage :batch batch}))))
      :requests @requests
      :reports @reports})))

(deftest a-read-proposal-becomes-findings-and-a-stage
  (let [{:keys [result reports]}
        (run {:text (json/write-str findings)
              :model "extractor-model"
              :steps [{:turn 1}]})]
    (is (= ["p1" "p2"] (mapv :id (get-in result [:findings :propositions]))))
    (is (= [{:premises ["p1"] :conclusion "p2"}]
           (mapv #(select-keys % [:premises :conclusion])
                 (get-in result [:findings :chains])))
        "the derivations the model proposed survive as findings")
    (is (= {:model "extractor-model" :steps [{:turn 1}]} (:extractor-stage result))
        "the model and its turns travel with the findings, so the panel shows what
         the stage spent")
    (testing "the run is told where it is, before and after the turn"
      (is (= [[run-id {:phase :extracting :batch {:index 1 :of 2} :stage :extractor}]
              [run-id {:phase :extracting :batch {:index 1 :of 2} :stage :extractor
                       :model "extractor-model" :steps [{:turn 1}]}]]
             reports)))))

(deftest first-batch-includes-the-source-and-labelled-passages
  (let [{:keys [requests]}
        (run {:text (json/write-str findings)
              :model "m" :steps []})
        request (first requests)
        text (get-in request [:messages 0 :text])]
    (is (= 1 (count (:messages request))))
    (is (str/includes? text "JavaScript runtime foundations")
        "the source label names what the passages are from")
    (is (str/includes? text "TEACHER [thread-runtime/0/1/assistant] Microtasks run before timers.")
        "the batch's prose goes to the model as the learner read it")
    (is (not (str/includes? text "uncovered"))
        "the Extractor never sees how much of the Thread is left")))

(deftest a-proposal-that-does-not-hold-together-is-refused
  (testing "a derivation without a conclusion"
    (let [{:keys [result reports]}
          (run {:text (json/write-str {:propositions [{:id "p1" :name "N" :statement "S."}]
                                       :chains [{:premises ["p1"]}]})
                :model "m" :steps [{:turn 1}]})]
      (is (= :extractor_failed (get-in result [:refusal :code])))
      (is (str/includes? (get-in result [:refusal :message]) "conclusion")
          "the refusal names what was wrong instead of saying the model failed")
      (is (= "m" (:model (second (map second reports))))
          "a refused turn still reports the model that was paid for")))
  (testing "a derivation naming a proposition it did not propose"
    (let [{:keys [result]}
          (run {:text (json/write-str (assoc-in findings [:chains 0 :conclusion] "p9"))
                :model "m" :steps []})]
      (is (= :extractor_failed (get-in result [:refusal :code])))
      (is (str/includes? (get-in result [:refusal :message]) "p9")))))

(deftest an-answer-that-is-not-a-proposal-is-refused
  (testing "prose around no structure at all"
    (let [{:keys [result]} (run {:text "I could not decide." :model "m" :steps []})]
      (is (= :extractor_failed (get-in result [:refusal :code])))
      (is (str/includes? (get-in result [:refusal :message]) "JSON or EDN"))))
  (testing "provenance must point to a passage the extractor actually read"
    (let [{:keys [result]} (run {:text (json/write-str findings) :model "m" :steps []}
                                [(first batch)])]
      (is (= :extractor_failed (get-in result [:refusal :code])))
      (is (str/includes? (get-in result [:refusal :message]) "message_id")))))

(deftest a-fenced-answer-is-still-an-answer
  (let [{:keys [result]}
        (run {:text (str "Here is what I read:\n\n```json\n" (json/write-str findings) "\n```\n")
              :model "m" :steps []})]
    (is (= ["p1" "p2"] (mapv :id (get-in result [:findings :propositions])))
        "a model that explains itself before answering is read, not refused")))
