(ns com.zihao.my-agent-web.rf2.ui.chatgpt-account.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.model :as model]))

(deftest normalizes-account-auth-states
  (testing "device authorization fields accept the backend wire naming"
    (is (= {:state :device_authorization_pending
            :refreshing? false
            :command-pending nil
            :command-error nil
            :verification-uri "https://example.test/device"
            :user-code "ABCD-EFGH"
            :expires-at "2026-10-15T12:00:00Z"
            :expires-in-seconds nil}
           (model/render-model
            {:status :loaded
             :data {:state "pending"
                    :verification_url "https://example.test/device"
                    :user_code "ABCD-EFGH"
                    :expires_at "2026-10-15T12:00:00Z"}}
            nil))))
  (is (= :signed_out
         (:state (model/render-model {:status :loaded
                                      :data {:state "logged-out"}}
                                     nil))))
  (is (= :reauth_required
         (:state (model/render-model {:status :loaded
                                      :data {:state "error"
                                             :error "Refresh failed"}}
                                     nil)))))

(deftest signed-in-model-allows-only-safe-account-metadata
  (let [rendered (model/render-model
                  {:status :loaded
                   :data {:state "logged-in"
                          :name "Ada"
                          :email "ada@example.test"
                          :plan_type "Plus"
                          :account_id "acct-1"
                          :access_token "secret-access"
                          :refresh_token "secret-refresh"}}
                  nil)]
    (is (= :signed_in (:state rendered)))
    (is (= [{:id :display-name :label "Name" :value "Ada"}
            {:id :email :label "Email" :value "ada@example.test"}
            {:id :plan :label "Plan" :value "Plus"}
            {:id :account-id :label "Account ID" :value "acct-1"}]
           (:account-fields rendered)))
    (is (not-any? #(re-find #"token|secret" (str %))
                  (tree-seq coll? seq rendered)))))

(deftest resource-errors-remain-semantic
  (is (= {:state :error
          :refreshing? false
          :command-pending nil
          :command-error nil
          :error {:code "offline" :message "Unavailable"}}
         (model/render-model {:status :error
                              :error {:code "offline" :message "Unavailable"}}
                             nil)))
  (is (= :loading (:state (model/render-model nil nil)))))

(deftest refresh-keeps-loaded-account-visible
  (is (= {:state :signed_in
          :refreshing? true}
         (select-keys
          (model/render-model {:status :fetching
                               :data {:state "logged-in"}}
                              nil)
          [:state :refreshing?]))))
