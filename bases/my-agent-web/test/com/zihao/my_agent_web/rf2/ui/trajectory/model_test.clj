(ns com.zihao.my-agent-web.rf2.ui.trajectory.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.trajectory.model :as model]
   [com.zihao.my-agent-web.rf2.ui.trajectory.paths :as paths]
   [com.zihao.my-agent-web.state :as app-state]))

(def items
  [{:type :user :step-id "user-1" :content "Inspect this"}
   {:type :assistant :step-id "assistant-1" :content "Working"}
   {:type :codex-command
    :codex-item-id "tool-1"
    :command "pwd"
    :status :completed
    :duration-ms 18}
   {:type :runtime :step-id "runtime-1" :status :completed}
   {:type :tool :step-id "tool-2" :tool "bash" :success false}])

(def state
  (app-state/build-state-fixture
   {:active-thread-id "thread-1"
    :conversation-items-by-thread-id {"thread-1" items}}))

(deftest trajectory-render-model-classifies-conversation-items
  (let [{:keys [lanes counts segment-count]} (model/build-render-model state)
        segments (mapcat :segments lanes)]
    (is (= 5 segment-count))
    (is (= [:input :model :tools :runtime] (mapv :id lanes)))
    (is (= #{:user :assistant :tool :error :runtime}
           (set (map :tone segments))))
    (is (= {:user 1 :assistant 1 :tool 1 :runtime 1 :error 1}
           counts))
    (is (every? #(= 1 (count (keep identity %)))
                (apply map vector (map :slots lanes))))
    (is (every? :locatable? segments))
    (is (= "tool-1"
           (:anchor-id (some #(when (= :codex-command (:item-type %)) %)
                             segments))))
    (is (every? #(some? (:id %)) segments))))

(deftest trajectory-state-remains-frontend-local
  (testing "collapsed by default and toggles without changing conversation data"
    (is (false? (model/expanded? state)))
    (let [expanded (model/toggle-expanded state)
          collapsed (model/toggle-expanded expanded)]
      (is (true? (get-in expanded paths/expanded-path)))
      (is (false? (get-in collapsed paths/expanded-path)))
      (is (= (:conversation-items-by-thread-id state)
             (:conversation-items-by-thread-id collapsed)))))
  (testing "selection is retained only while its segment exists"
    (let [segment (-> (model/build-render-model state) :lanes first :segments first)
          selected (model/select-segment state (:id segment))]
      (is (= (:id segment)
             (:selected-segment-id (model/build-render-model selected))))
      (is (nil? (:selected-segment-id
                 (model/build-render-model
                  (assoc selected :conversation-items-by-thread-id {"thread-1" []}))))))))
