(ns com.zihao.agent-session-state.failure-test
  "The failure taxonomy and the trusted/public split, at the pure layer.

   These tests do not restate copy: they pin which failure facts produce which
   kind, and that the trusted half can never survive `public-error`."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.interface :as state]))

(defn- kind
  [error]
  (:kind (state/classify-failure error)))

(deftest public-error-strips-the-trusted-half
  (testing "trusted diagnostics never survive a reader projection"
    (let [error {:code :model_call_failed :category :Authentication :status-code 401}
          trusted {:message "Incorrect API key provided: sk-…" :diagnostic "body"}
          with-trusted (assoc error state/failure-trusted-key trusted)]
      (is (= error (state/public-error with-trusted)))
      (is (= trusted (state/trusted-error with-trusted)))))
  (testing "a value without the trusted key is returned unchanged"
    (is (= {:code :model_call_failed} (state/public-error {:code :model_call_failed}))))
  (testing "legacy non-map values pass through"
    (is (nil? (state/public-error nil)))
    (is (= "boom" (state/public-error "boom")))))

(deftest classification-follows-the-upstream-facts
  (testing "credentials and quota are separated, not merged into one code"
    (is (= :auth (kind {:category :Authentication :status-code 401})))
    (is (= :auth (kind {:status-code 403})))
    (is (= :rate-limit (kind {:category :RateLimit :status-code 429})))
    (is (= :rate-limit (kind {:status-code 429}))))
  (testing "a normalized category alone is enough"
    (is (= :transport (kind {:category :Transport})))
    (is (= :timeout (kind {:category :Timeout})))
    (is (= :config (kind {:category :Configuration})))
    (is (= :request (kind {:category :InvalidRequest :status-code 400})))
    (is (= :provider (kind {:category :Internal})))
    (is (= :provider (kind {:category :InvalidResponse}))))
  (testing "a Round that could not be assembled is a configuration failure"
    (is (= :config (kind {:code :compaction_budget_missing :stage :compaction})))
    (is (= :config (kind {:code :provider_credential_missing}))))
  (testing "a round written before the public half carried :category"
    (is (= :request (kind {:code :model_call_failed :model/error :InvalidRequest
                           :stage :compaction})))
    (is (= :auth (kind {:code :model_call_failed :model/error :Authentication}))))
  (testing "the loop's own codes"
    (is (= :context-overflow (kind {:code :model_call_failed :model/error :context-overflow})))
    (is (= :context-overflow (kind {:category :ContextOverflow})))
    (is (= :context-overflow (kind {:status-code 413})))
    (is (= :transport (kind {:code :model_call_failed})))
    (is (= :validation (kind {:code :learner_question_must_be_unique})))
    ;; The Server computed the image budget before sending, so the reader is told
    ;; input, not provider, is the problem.
    (is (= :image-budget (kind {:code :image_budget_exceeded})))
    (is (= :unknown (kind {})))
    (is (= :unknown (kind nil)))))

(deftest retryability-excludes-failures-retrying-cannot-fix
  (doseq [kind [:auth :config :context-overflow]]
    (is (false? (:retryable? (state/classify-failure
                               {:category (case kind
                                            :auth :Authentication
                                            :config :Configuration
                                            :context-overflow :ContextOverflow)})))
        (str kind " must not offer a retry")))
  (testing "an image budget failure is not retryable: the images must change"
    (is (false? (:retryable? (state/classify-failure {:code :image_budget_exceeded})))))
  (doseq [kind [:rate-limit :transport :timeout :provider :request :validation]]
    (is (true? (:retryable? (state/classify-failure
                              {:category (case kind
                                           :rate-limit :RateLimit
                                           :transport :Transport
                                           :timeout :Timeout
                                           :provider :Internal
                                           :request :InvalidRequest
                                           :validation nil)
                               :code (when (= :validation kind) :learner_question_must_be_unique)}))))))

(deftest facts-carry-only-reader-safe-values
  (let [{:keys [facts]} (state/classify-failure
                          {:category :Provider :status-code 502 :provider "openai"
                           :model/stage :Stream :stage :compaction})]
    (is (= {:category :Provider :status-code 502 :provider "openai"
            :stage :Stream :compaction? true}
           facts)))
  (testing "an empty failure carries no facts at all"
    (is (= {} (:facts (state/classify-failure nil)))))
  (testing "the detail line is built from the status and the provider only"
    (is (= "HTTP 401 · openai"
           (state/failure-detail-line {:status-code 401 :provider "openai" :category :Authentication})))
    (is (nil? (state/failure-detail-line {})))))
