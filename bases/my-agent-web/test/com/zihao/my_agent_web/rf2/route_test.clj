(ns com.zihao.my-agent-web.rf2.route-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.route :as route]))

(deftest standalone-pages-have-stable-path-routes
  (is (= route/knowledge-graph-page-id
         (route/page-id-for-path "/knowledge-graph")))
  (is (= route/providers-page-id
         (route/page-id-for-path "/providers")))
  (is (= route/settings-page-id
         (route/page-id-for-path "/settings")))
  (is (= route/settings-page-id
         (route/page-id-for-path "/settings/current-machine")))
  (is (= route/admin-page-id
         (route/page-id-for-path "/admin")))
  (is (= route/admin-thread-index-page-id
         (route/page-id-for-path "/admin/threads?account=account-1")))
  (is (= route/admin-threads-page-id
         (route/page-id-for-path "/admin/accounts/account-1/threads/thread-2")))
  (is (= {:user-id "account-1" :thread-id "thread-2"}
         (route/route-params-for-path "/admin/accounts/account-1/threads/thread-2")))
  (is (= route/current-machine-settings-section-id
         (route/settings-section-for-path "/settings/current-machine")))
  (is (= "/settings/providers"
         (route/settings-section-href route/providers-settings-section-id)))
  (is (= route/chat-page-id
         (route/page-id-for-path "/"))))

(deftest internal-links-only-accept-routes-owned-by-the-spa
  (is (route/internal-path? "/settings/agent"))
  (is (route/internal-path? "/admin/accounts/account-1/threads/thread-2?return-to=%2Fadmin%2Fthreads"))
  (is (not (route/internal-path? "/video-director")))
  (is (not (route/internal-path? "/download/result.zip")))
  (is (not (route/internal-path? "/admin/accounts/account-1/profile"))))

(deftest agents-deep-link-activates-on-authentication-or-section-entry
  (let [href (route/settings-section-href route/agents-settings-section-id)
        direct (route/route-state href)
        general (route/route-state "/settings/general")]
    (is (route/internal-path? href))
    (is (= :settings/agents (:settings-section-id direct)))
    (is (not (route/agents-entry? false :initialize nil direct)))
    (is (route/agents-entry? true :reactivate direct direct))
    (is (route/agents-entry? true :navigate general direct))
    (is (not (route/agents-entry? true :location-changed direct direct)))
    (is (not (route/agents-entry? true :navigate direct (assoc direct :query {:focus "section"}))))
    (is (not (route/agents-entry? true :navigate direct general)))))

(deftest settings-search-deep-link-round-trips-without-replacing-legacy-routes
  (let [href (route/with-query (route/settings-section-href :settings/knowledge)
                               {:focus "auditor"})]
    (is (route/internal-path? href))
    (is (= {:page-id :pages/settings :settings-section-id :settings/knowledge
            :query {:focus "auditor"}}
           (select-keys (route/route-state href) [:page-id :settings-section-id :query]))))
  (is (= :settings/general (:settings-section-id (route/route-state "/settings"))))
  (is (= :settings/account (:settings-section-id (route/route-state "/settings/account"))))
  (is (= :settings/providers (:settings-section-id (route/route-state "/providers"))))
  (is (= :settings/agent (:settings-section-id (route/route-state "/agent-config")))))

(deftest appearance-route-selects-the-settings-workspace
  (is (= route/settings-page-id (route/page-id-for-path "/settings/appearance")))
  (is (= route/appearance-settings-section-id
         (:settings-section-id (route/route-state "/settings/appearance"))))
  (is (= "/settings/appearance"
         (route/settings-section-href route/appearance-settings-section-id))))

(deftest route-state-carries-page-and-settings-section
  (is (= {:pathname "/settings/agent"
          :query {}
          :page-id route/settings-page-id
          :params nil
          :settings-section-id route/agent-settings-section-id}
         (route/route-state "/settings/agent"))))

(deftest admin-thread-index-query-round-trips-through-location
  (let [path (route/admin-thread-index-path
              {:q "customer sync"
               :account "account/1"
               :archive "all"})]
    (is (= {:pathname "/admin/threads"
            :query {:q "customer sync" :account "account/1" :archive "all"}}
           (route/location-parts path)))
    (is (= route/admin-thread-index-page-id
           (:page-id (route/route-state path))))))

(deftest admin-thread-return-path-is-limited-to-the-global-index
  (is (= "/admin/threads?account=user-1&q=recent"
         (route/admin-thread-index-return-path
          "/admin/threads?account=user-1&q=recent")))
  (is (nil? (route/admin-thread-index-return-path "/admin")))
  (is (nil? (route/admin-thread-index-return-path
             "https://example.test/admin/threads"))))
