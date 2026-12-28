(ns com.zihao.my-agent-web.rf2.ui.admin-threads.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as model]))

(def ^:private response
  ;; Wire responses arrive as kebab-case keywords.
  {:threads [{:thread-id "thread-1" :title "First" :updated-at 300}
             {:thread-id "thread-2" :title "Second" :updated-at 200}]
   :accounts [{:user-id "account-1" :identity-type "email"
               :identity-value "member@example.com"}]})

(deftest requested-thread-wins
  (let [state (-> (model/loading nil "account-1" "thread-2" "/admin" "request-1")
                  (model/list-loaded response))]
    (is (= "thread-2" (:active-thread-id state)))
    (is (= "member@example.com" (get-in state [:account :identity-value])))
    (is (= ["thread-1" "thread-2"] (mapv :id (:threads state))))))

(deftest the-workspace-state-is-the-shared-panels-scope-state
  ;; The read-only panels read this map by path, so the inspected account's
  ;; resource and media have to be addressed here, never the administrator's.
  (let [state (-> (model/loading nil "account-1" "thread-2" "/admin" "request-1")
                  (model/list-loaded response))]
    (is (= "account-1" (:session-user-id state)))
    (is (= "/api/admin/assets/account-1/" (:session-media-base state)))
    (is (true? (:session-resource? state))))
  (let [switched (model/loading nil "account-2" nil "/admin" "r")]
    (is (= "account-2" (:session-user-id switched)))
    (is (= "/api/admin/assets/account-2/" (:session-media-base switched)))
    (is (true? (:session-resource? switched)))))

(deftest requested-thread-falls-back-to-the-newest-row-of-that-account
  (is (= "thread-1"
         (:active-thread-id
          (model/list-loaded (model/loading nil "account-1" "someone-elses-thread" "/admin" "r")
                             response))))
  (is (= :empty
         (:status (model/list-loaded (model/loading nil "account-1" nil "/admin" "r")
                                     {:threads [] :accounts []})))))

(deftest stale-request-is-detectable
  (let [state (model/loading nil "account-1" nil "/admin" "latest")]
    (is (model/request-current? state "account-1" "latest"))
    (is (not (model/request-current? state "account-1" "stale")))
    (is (not (model/request-current? state "account-2" "latest")))))

(deftest forbidden-load-is-distinct-from-general-failure
  (is (= :forbidden (:status (model/failed nil 403))))
  (is (= :error (:status (model/failed nil 500)))))

(deftest inspected-session-names-the-account-and-thread
  (is (= ["account-1" "thread-2"]
         (model/inspected-session
          (model/list-loaded (model/loading nil "account-1" "thread-2" "/admin" "r")
                             response))))
  (is (nil? (model/inspected-session
             (model/loading nil "account-1" "thread-2" "/admin" "r")))
      "a rail that has not loaded yet inspects nothing"))

(deftest switching-account-drops-the-previous-accounts-inspection
  (let [ready (model/list-loaded (model/loading nil "account-1" "thread-1" "/admin" "r1")
                                response)
        switched (model/loading ready "account-2" "thread-9" "/admin" "r2")]
    (is (nil? (model/inspected-session switched))
        "the previous account's Session is never read as the new account's")
    (is (empty? (:threads switched)))
    (is (nil? (:active-thread-id switched)))
    (is (= "account-2" (:session-user-id switched)))))
