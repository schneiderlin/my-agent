(ns com.zihao.my-agent-web.rf2.ui.kernel.model-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-web.rf2.ui.kernel.model :as kernel]
            [com.zihao.my-agent-web.rf2.ui.thread-list.model :as threads]
            [com.zihao.my-agent-web.rf2.ui.thread-list.paths :as paths]))

(def thread {:id "thread-1" :runner-id "runner-1" :execution-profile "clojure_eval"})
(def state {:active-thread-id "thread-1"
            :runners [{:id "runner-1" :online? true}]
            ;; The session index resource is the transport truth the shell reads.
            :resources {[:rf.scope/global :session/index {}] {:status :success}}
            :active-kernel {:generation "generation-2" :kernel-id "kernel-2" :status "ready"}})

(deftest kernel-state-and-restart-follow-authoritative-capability-and-liveness
  (let [model (kernel/render-model state thread)]
    (is (= "generation-2" (:generation model)))
    (is (= "kernel-2" (:kernel-id model)))
    (is (false? (:disabled? model)))
    (is (= {:source :details :action kernel/restart-action
            :op "kernel/restart" :path-params {:id "thread-1"}
            :input {} :thread-id "thread-1"}
           (kernel/restart-intent state thread))))
  (testing "legacy tools never expose kernel controls"
    (is (nil? (kernel/render-model state (assoc thread :execution-profile "tools"))))
    (is (nil? (kernel/restart-intent state (assoc thread :execution-profile "tools")))))
  (testing "last observed state is not presented as live after disconnection"
    (doseq [db [(assoc-in state [:runners 0 :online?] false)
                (assoc-in state [:resources
                                 [:rf.scope/global :session/index {}]
                                 :status] :connecting)
                (assoc-in state [:resources
                                 [:rf.scope/global :session/index {}]
                                 :status] :error)
                (dissoc state :resources)]]
      (is (= :warning (:tone (kernel/render-model db thread))))
      (is (:disabled? (kernel/render-model db thread)))
      (is (nil? (kernel/restart-intent db thread)))))
  (testing "pending restart cannot be submitted twice"
    (is (nil? (kernel/restart-intent
               (assoc-in state [:ui :command-status kernel/restart-action :state] :pending)
               thread)))))

(deftest execution-profile-is-independent-of-model-and-limited-to-agent-workflow
  (let [modal {:workflow "agent" :model-id "model-1" :execution-profile "clojure_eval"}
        input (threads/new-thread-command-input modal)]
    (is (= "model-1" (get input "model_id")))
    (is (= "clojure_eval" (get input "execution_profile")))
    (is (not (contains? (threads/new-thread-command-input
                        (assoc modal :workflow "learn-teach"))
                       "execution_profile")))
    (is (not (contains? (threads/new-thread-command-input {}) "execution_profile"))))
  (let [db (threads/set-new-thread-execution-profile {} "clojure_eval")]
    (is (= "clojure_eval" (get-in db (conj paths/new-thread-modal-path :execution-profile))))))
