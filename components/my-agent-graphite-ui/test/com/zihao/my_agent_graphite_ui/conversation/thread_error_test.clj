(ns com.zihao.my-agent-graphite-ui.conversation.thread-error-test
  "Which failure gets which copy key, at the pure layer.

   The translator is a stub on purpose: these tests pin the selection rules
   (code before classification before fallback, compaction as a prefix, a detail
   line only when the failure carried facts), never the Chinese or English text."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-graphite-ui.conversation.thread-error :as thread-error]))

(defn- translator
  [locale]
  (fn [key & args]
    (str (name key) (when (seq args) (str "<" (str/join "," args) ">")) "@" (name locale))))

(defn- known
  [& keys]
  (set keys))

(deftest key-chain-goes-from-the-most-specific-answer-to-the-generic-one
  (testing "a Server-raised code with copy comes before the classification"
    (is (= [:thread-error/learner_question_must_be_unique :thread-error/validation
            :thread-error/model_failed]
           (thread-error/key-chain
             {:error-code "validation"
              :error {:code :learner_question_must_be_unique}}))))
  (testing "the loop's own transport code adds nothing a classification misses"
    (is (= [:thread-error/transport :thread-error/model_failed]
           (thread-error/key-chain {:error-code "transport"
                                    :error {:code :model_call_failed}}))))
  (testing "an unclassified legacy item still lands on the fallback"
    (is (= [:thread-error/model_failed] (thread-error/key-chain {})))))

(deftest presentation-picks-the-first-key-the-locale-has
  (testing "a code without copy falls through to the classification"
    (let [presentation (thread-error/presentation
                         (translator :en)
                         (known :thread-error/auth :thread-error/model_failed)
                         {:error-code "auth" :error {:code :some_new_code}})]
      (is (= "auth@en" (:text presentation)))))
  (testing "nothing known falls back to the generic message"
    (is (= "model_failed@zh"
           (:text (thread-error/presentation (translator :zh) #{} {:error-code "auth"}))))))

(deftest presentation-says-when-the-failure-never-reached-the-model
  (let [presentation (thread-error/presentation
                       (translator :en) (known :thread-error/transport :thread-error/compaction)
                       {:error-code "transport"
                        :error-facts {:compaction? true}})]
    (is (= "compaction<transport@en>@en" (:text presentation)))))

(deftest presentation-shows-only-facts-the-failure-really-carries
  (testing "status and provider become one technical line"
    (is (= ["HTTP 401 · openai"]
           (:detail-lines (thread-error/presentation
                            (translator :en) (known :thread-error/auth)
                            {:error-code "auth" :error-facts {:status-code 401 :provider "openai"}})))))
  (testing "no facts, no line"
    (is (nil? (:detail-lines (thread-error/presentation
                               (translator :en) (known :thread-error/timeout)
                               {:error-code "timeout"})))))
  (testing "an item projected before classification is classified here"
    (is (= ["HTTP 429"]
           (:detail-lines (thread-error/presentation
                            (translator :en) (known :thread-error/rate-limit)
                            {:error {:category :RateLimit :status-code 429}}))))))

(def budget
  {:limits {:max-side 8192 :crowded-from 15 :crowded-max-side 4096 :max-parts 600}
   :totals {:images 15 :parts 60}
   :images [{:name "a.png" :width 2252 :height 9518 :parts 5}
            {:name "b.png" :width 640 :height 480 :parts 1}
            {:name "c.png" :width 6000 :height 3000 :parts 1}]
   :conflicts [{:name "c.png" :width 6000 :height 3000 :parts 1 :allowed-side 4096}]
   :effective {:max-side 4096 :because :crowded}
   :over? true})

(deftest an-image-budget-failure-says-what-each-image-spends
  (let [presentation (thread-error/presentation
                       (translator :en)
                       (known :thread-error/image_budget_exceeded
                              :thread-error-image-budget/totals
                              :thread-error-image-budget/limit
                              :thread-error-image-budget/image
                              :thread-error-image-budget/more)
                       {:error-code "image-budget"
                        :error {:code :image_budget_exceeded :image/budget budget}})
        lines (:detail-lines presentation)]
    (is (= "image_budget_exceeded@en" (:text presentation))
        "the Server's own code is the message, not the classification")
    (testing "totals, the model's limits, and the images that lose resolution"
      (is (= ["totals<15,60,600>@en"
              "limit<8192,15,4096>@en"
              "image<c.png,6000,3000,1>@en"]
             lines)))
    (testing "no provider facts line, because nothing left the machine"
      (is (not-any? #(str/includes? % "HTTP") lines)))))

(deftest an-image-budget-failure-lists-five-images-and-counts-the-rest
  (let [lines (:detail-lines (thread-error/presentation
                               (translator :en) #{}
                               {:error-code "image-budget"
                                :error {:code :image_budget_exceeded
                                        :image/budget (assoc budget :conflicts
                                                             (mapv #(assoc (first (:conflicts budget))
                                                                           :name (str "c" % ".png"))
                                                                   (range 8)))}}))]
    (is (= 5 (count (filter #(str/starts-with? % "image<") lines))))
    (is (= "more<3>@en" (last lines)))))

(deftest an-image-budget-failure-with-no-conflicts-lists-the-biggest-spenders
  (let [presentation (thread-error/presentation
                       (translator :en) #{}
                       {:error-code "image-budget"
                        :error {:code :image_budget_exceeded
                                :image/budget (-> budget
                                                  (dissoc :conflicts)
                                                  (assoc :totals {:images 601 :parts 601}))}})]
    (testing "the count, not a side, is what it exceeded"
      (is (str/includes? (first (:detail-lines presentation)) "601")))))

(deftest an-item-without-an-image-budget-keeps-its-old-lines
  (is (nil? (:detail-lines (thread-error/presentation
                             (translator :en) (known :thread-error/image_budget_exceeded)
                             {:error-code "image-budget"
                              :error {:code :image_budget_exceeded}})))))
