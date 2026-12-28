(ns com.zihao.agent-model.baml-relay-test
  "The BAML relay's own result stream, plus the shared read-model fold."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-model.baml-relay :as relay]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-session-state.interface :as read-model])
  (:import [baml_sdk RelayRequest RelayAgentTurnInput]
           [baml_sdk.ai Journal]
           [missionary Cancelled]))
(defn- await-task [task]
  (let [done (promise)
        cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    (try
      (deref done 5000 ::timeout)
      (finally (cancel)))))

(deftest java-relay-stream-and-authoritative-tool-result
  (let [events (atom [])
        request (relay/fixture-request {:text "ABCDE界" :thinking "先想，再答"
                                       :chunk-size 2 :tool-name "inspect"
                                       :tool-args-json "{\"path\":\"a.clj\",\"options\":{\"lines\":[1,null,true]}}"})
        [outcome result] (await-task (relay/invoke-task request #(swap! events conj %)))]
    (is (= :ok outcome))
    (is (:ok? result))
    (is (= "ABCDE界" (apply str (map :text @events))))
    (is (= "先想，再答" (apply str (map :thinking @events))))
    (is (= [:reasoning-delta :text-delta :text-delta :text-delta :tool-use-done :usage :done]
           (mapv :kind @events)))
    (let [tool (->> @events (filter #(= :tool-use-done (:kind %))) first :tool-call)]
      (is (= {:id "fixture-tool-1" :name "inspect"
              :args {"path" "a.clj" "options" {"lines" [1 nil true]}}} tool))
      (is (= tool (edn/read-string (pr-str tool)))))
    (is (= 11 (get-in result [:usage :input-tokens])))
    (is (= 7 (get-in result [:usage :reasoning-tokens])))
    ;; The final result still supplies the authoritative tool data for execution.
    (is (str/includes? (:turn-json result) "inspect"))
    (is (str/includes? (:turn-json result) "a.clj"))
    (is (not-any? :turn-json @events))))

(deftest model-errors-are-results-not-task-failures
  (let [valid (relay/fixture-request {})
        invalid (RelayRequest. (.tenant_id valid) (.request_id valid) (.program valid)
                  (.model valid) nil nil nil)
        events (atom [])
        [outcome result] (await-task (relay/invoke-task invalid #(swap! events conj %)))]
    (is (= :ok outcome))
    (is (false? (:ok? result)))
    (is (= [:error] (mapv :kind @events)))
    (is (= (:error result) (:error (first @events))))))

(deftest cancel-model-with-a-client-still-subscribed
  ;; The fixture's retry sleep leaves a real engine call in flight.
  (let [{:keys [cancel! result] :as model}
        (models/model-request! (relay/fixture-request {:failures 100}))
        ready (promise)
        source ((models/flow-for model) #(deliver ready true) (fn []))]
    (try
      (is (= true (deref ready 1000 ::timeout)))
      (is (= :running (:status @source)))
      (cancel!)
      (let [[outcome error] (await-task result)]
        (is (= :error outcome))
        (is (instance? Cancelled error)))
      (is (= :cancelled (:status @source)))
      (let [late-ready (promise)
            late ((models/flow-for model) #(deliver late-ready true) (fn []))]
        (try
          (is (= true (deref late-ready 1000 ::timeout)))
          (is (= :cancelled (:status @late)))
          (finally (late))))
      (finally
        (source)
        (cancel!)))))

(deftest pending-updates-preserve-every-tool-and-latest-metadata
  (let [a {:text "A" :thinking "x" :usage {:output-tokens 1}
           :tool-calls {"first" {:id "first" :name "read" :args {"path" "a"}}}}
        b {:text "BC" :tool-calls {"second" {:id "second" :name "list" :args {}}}}
        c {:thinking "yz" :status :completed :usage {:output-tokens 9}}
        expected {:text "ABC" :thinking "xyz" :status :completed :usage {:output-tokens 9}
                  :tool-calls {"first" {:id "first" :name "read" :args {"path" "a"}}
                               "second" {:id "second" :name "list" :args {}}}}]
    ;; Grouping differs between store, signal and frontend; both must agree.
    (is (= expected (read-model/combine-request (read-model/combine-request a b) c)))
    (is (= expected (read-model/combine-request a (read-model/combine-request b c))))))
(deftest graph-programs-run-as-one-agent-turn-and-name-themselves
  (doseq [program [:GraphExtractor :GraphAuditor]]
    (let [[outcome result] (await-task (relay/invoke-task
                                        (relay/fixture-request {:text "candidate proposition"
                                                                :program program})
                                        (fn [_])))]
      (is (= :ok outcome))
      (is (:ok? result))
      (is (= program (:program result))
          "the result carries the program identity a trace records")
      (is (str/includes? (:turn-json result) "candidate proposition"))))
  (testing "the graph programs validate exactly like an agent turn"
    (let [valid (relay/fixture-request {:program :GraphExtractor})
          blank-prompt (RelayRequest. (.tenant_id valid) (.request_id valid) (.program valid)
                        (.model valid)
                        (RelayAgentTurnInput. "  " (Journal. []) []) nil nil)
          [outcome result] (await-task (relay/invoke-task blank-prompt (fn [_])))]
      (is (= :ok outcome))
      (is (false? (:ok? result)))
      (is (false? (:retryable? (:error result))) "a rejected request is not retryable"))))
