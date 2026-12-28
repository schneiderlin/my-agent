(ns com.zihao.agent-rf2-chat-surface.command-model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.command-model :as model]))

(deftest command-status-state
  (testing "failed command status retains protocol error details"
    (let [intent {:source :thread-list
                  :action "thread-list/create-thread"
                  :op "threads/new"}
          error {:message "Workdir not found"
                 :http-status 400
                 :response-body {:error {:message "Workdir not found"
                                          :code "unknown-workdir"}}
                 :response-text "{:error {:message \"Workdir not found\"}}"}
          state (model/mark-failed {} intent error 42)
          status (get-in state model/status-root-path)]
      (is (= #{"thread-list/create-thread"} (set (keys status))))
      (is (= :error (get-in status ["thread-list/create-thread" :state])))
      (is (= "Workdir not found"
             (get-in status ["thread-list/create-thread" :error :message])))
      (is (= {:error {:message "Workdir not found"
                      :code "unknown-workdir"}}
             (get-in status ["thread-list/create-thread" :error :response-body])))))

  (testing "latest-error-status only returns the newest failed status"
    (let [state (-> {}
                    (model/mark-failed {:action "old"
                                        :op "threads/new"}
                                       {:message "old"} 1)
                    (model/mark-succeeded {:action "done"
                                           :op "threads/select"}
                                          2)
                    (model/mark-failed {:action "new"
                                        :op "threads/new"}
                                       {:message "new"} 3))]
      (is (= "new" (get-in (model/latest-error-status state) [:error :message]))))))
