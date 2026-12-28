(ns com.zihao.my-agent-runner-state.interface-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-runner-state.interface :as state]))

(deftest native-state-normalization-is-shared-across-host-uis
  (testing "JSON enum strings become canonical keywords"
    (is (= {:platform :windows
            :page :settings
            :connection :connected
            :authorization {:status :waiting}
            :account {:status :switching}
            :settings {:status :saved
                       :diagnostic-logging :detailed
                       :notifications-enabled? true
                       :notification-permission :granted}
            :update {:status :available
                     :version "0.2.0"
                     :download-url "https://agent.example.com/runner-releases/runner-0.2.0-macos-arm64.zip"}
            :directories []}
           (state/normalize-state
            {:platform "windows"
             :page "settings"
             :connection "connected"
             :authorization {:status "waiting"}
             :account {:status "switching"}
             :settings {:status "saved"
                        :diagnostic-logging "detailed"
                        :notifications-enabled? true
                        :notification-permission "granted"}
             :update {:status "available"
                      :version "0.2.0"
                      :download-url "https://agent.example.com/runner-releases/runner-0.2.0-macos-arm64.zip"}}))))
  (testing "unknown values cannot create new UI states"
    (is (= {:platform :macos
            :page :overview
            :connection :offline
            :authorization {:status :ready}
            :account {:status :unknown}
            :settings {:status :ready
                       :diagnostic-logging :standard
                       :notifications-enabled? false
                       :notification-permission :unavailable}
            :update {:status :idle}
            :directories []}
           (state/normalize-state
            {:platform "plan9"
             :page "hidden"
             :connection "surprise"
             :authorization {:status "surprise"}
             :account {:status "surprise"}
             :settings {:status "surprise" :diagnostic-logging "surprise"}
             :update {:status "surprise"}})))))

(deftest legacy-native-account-fields-remain-readable
  (let [account {:status "ready" :identity_type "github" :identity_value "17421608"}
        state (state/normalize-state {:account account})]
    (is (= {:status :ready :identity-type "github" :identity-value "17421608"}
           (:account state)))
    (is (not (contains? state :identities)))
    (is (= {:status :ready :identity-type "email" :identity-value "current@example.com"}
           (:account
            (state/normalize-state
             {:account (assoc account :identity-type "email" :identity-value "current@example.com")}))))))

(deftest runner-update-commands-cross-the-native-bridge
  (doseq [[action wire-name] [[:download-update "download-update"]
                              [:cancel-download "cancel-download"]
                              [:discard-update "discard-update"]
                              [:install-update "install-update"]]]
    (testing wire-name
      (is (= wire-name (state/action-name action)))
      (is (= action (state/action-key wire-name))))))
