(ns com.zihao.my-agent-web.rf2.ui.admin.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.ui.admin.model :as model]))

(def account-a
  {:user-id "account-a"
   :active true
   :providers [{:preset-id "kimi" :provider nil :configured false}
               {:preset-id "opencode-go" :provider nil :configured false}]})

(deftest account-and-provider-responses-replace-current-state
  (let [account-b (assoc account-a :user-id "account-b")
        state (model/loaded (model/loading nil :read) :read [account-a account-b])
        updated-account (assoc account-a :active false)
        updated-state (model/patch-account state (select-keys updated-account [:user-id :active]))
        saved {:preset-id "opencode-go" :provider "real-id" :configured true}
        provider-updated (model/replace-provider-status updated-state "account-a" saved)]
    (is (= :ready (:state (model/render-model provider-updated))))
    (is (= [(assoc-in updated-account [:providers 1] saved) account-b]
           (:accounts provider-updated)))))

(deftest forbidden-load-is-distinct-from-general-failure
  (let [loading (model/loading nil :read)]
    (is (= :forbidden (:state (model/render-model (model/load-failed loading :read 403)))))
    (is (= :error (:state (model/render-model (model/load-failed loading :read 500)))))))

(deftest account-search-matches-identity-without-case-sensitivity
  (let [accounts [{:identity-type "email" :identity-value "Owner@Example.com" :admin-label "林子豪"}
                  {:identity-type "github" :identity-value "17421608" :admin-label "Alice"}]]
    (is (= ["Owner@Example.com"]
           (mapv :identity-value (model/filter-accounts accounts " owner "))))
    (is (= ["17421608"]
           (mapv :identity-value (model/filter-accounts accounts "GITHUB"))))
    (is (= ["Owner@Example.com"]
           (mapv :identity-value (model/filter-accounts accounts "子豪"))))
    (is (= accounts (model/filter-accounts accounts "")))))
