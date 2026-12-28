(ns com.zihao.my-agent-web.rf2.ui.admin-thread-index.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.model :as model]))

(deftest route-query-round-trips-filters-and-cursor-into-request
  (let [query {:q "support"
               :account "account-1"
               :created-from "2026-10-01"
               :updated-to "2026-10-24"
               :archive "all"
               :cursor-updated-at "2026-10-23T08:40:00Z"
               :cursor-thread-id "thread-2"
               :cursor-direction "previous"}
        state (model/loading query "request-1")]
    (is (= {:query "support"
            :user-id "account-1"
            :created-from "2026-10-01"
            :created-to ""
            :updated-from ""
            :updated-to "2026-10-24"
            :archive "all"
            :cursor-updated-at "2026-10-23T08:40:00Z"
            :cursor-thread-id "thread-2"
            :cursor-direction "previous"}
           (model/request-payload (:filters state) (:cursor state))))
    (is (= query (model/route-query (:filters state) (:cursor state))))))

(deftest loaded-state-preserves-account-options-and-page-cursors
  (let [state (-> (model/loading {} "request-1")
                  (model/loaded {:threads [{:thread-id "thread-1"}]
                                 :accounts [{:user-id "account-1"}]
                                 :next-cursor {:updated-at "later" :thread-id "thread-1"}}))]
    (is (= :ready (:status state)))
    (is (= "account-1" (get-in state [:accounts 0 :user-id])))
    (is (= "thread-1" (get-in state [:next-cursor :thread-id])))
    (is (model/request-current? state "request-1"))))
