(ns com.zihao.my-agent-runner-state.model-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [com.zihao.my-agent-runner-state.model :as model]))

(deftest web-diagnostics-exclude-secrets-and-bound-string-values
  (let [long-source (apply str (repeat 250 "x"))]
    (is (= {:kind "provider-key-save"
            :provider "kimi"
            :line 42
            :app-children 1}
           (model/web-diagnostic
            {:event "provider-key-save"
             :provider "kimi"
             :pathname "C:\\Customer\\private"
             :source long-source
             :line 42
             :app-children 1
             :api-key "must-not-reach-the-log"
             :error {:request-body "also-secret"}})))))

(deftest directory-models-preserve-native-path-identity
  (is (= [{:id "/Users/demo/workspace/synapse"
           :name "synapse"
           :path "/Users/demo/workspace/synapse"
           :available? true}
          {:id "/Volumes/Archive/client"
           :name "client"
           :path "/Volumes/Archive/client"
           :available? false
           :detail "This folder is no longer available"}]
         (model/directory-models ["/Users/demo/workspace/synapse"
                                  "/Volumes/Archive/client/"]
                                 #(not= % "/Volumes/Archive/client")))))

(deftest desktop-state-carries-authorization-and-connection-lifecycle
  (let [initial (model/initial-state {:device-name "Studio Mac"
                                      :version "0.1.0"
                                      :server "https://agent.example.com"
                                      :directories []})
        authorization-required (model/connection-state
                                initial
                                :authorization-required)
        waiting (model/authorization-waiting
                 authorization-required
                 {:user_code "ABCD-EFGH"
                  :verification_uri "https://agent.example/device"
                  :expires_in 600})]
    (is (= :connecting (:connection initial)))
    (is (= :macos (:platform initial)))
    (is (= :windows (:platform (model/initial-state {:platform :windows}))))
    (is (= :overview (:page initial)))
    (is (= {:server-url "https://agent.example.com"
            :diagnostic-logging :standard
            :notifications-enabled? false
            :notification-permission :unavailable
            :status :ready}
           (:settings initial)))
    (is (= "Starting" (:last-connected initial)))
    (is (= :authorization-required (:connection authorization-required)))
    (is (= {:status :waiting
            :user-code "ABCD-EFGH"
            :verification-uri "https://agent.example/device"
            :expires-in "600 seconds"}
           (:authorization waiting)))
    (is (= :reconnecting
           (:connection (model/connection-state waiting :reconnecting))))
    (is (= :network
           (get-in (model/connection-state waiting :reconnecting) [:notice :kind])))
    (is (nil? (:notice (model/connection-state
                        (model/connection-state waiting :reconnecting)
                        :connected))))))

(deftest sign-in-state-keeps-the-active-code-until-the-flow-finishes
  (let [initial (model/initial-state {:server "https://agent.example.com"})
        starting (model/sign-in-starting initial "Opening")
        waiting (model/sign-in-waiting
                 starting
                 {:user_code "ABCD-EFGH"
                  :verification_uri "https://agent.example/authorize"
                  :expires_in 600}
                 "Compare codes")
        interrupted (model/sign-in-message waiting :waiting "Retrying" true)
        reopened (model/sign-in-message interrupted :waiting "Browser reopened")]
    (is (= {:status :waiting
            :message "Browser reopened"
            :user-code "ABCD-EFGH"
            :verification-uri "https://agent.example/authorize"
            :expires-in 600}
           (:sign-in reopened)))
    (is (nil? (get-in reopened [:sign-in :error?])))
    (is (= {:status :complete}
           (:sign-in (model/sign-in-finished reopened :complete))))
    (is (= {:status :error :message "Expired"}
           (:sign-in (model/sign-in-finished reopened :error "Expired"))))))

(deftest settings-navigation-and-feedback-stay-in-the-desktop-model
  (let [initial (model/initial-state {:device-name "Studio Mac"
                                      :version "0.1.0"
                                      :server "https://agent.example.com"
                                      :diagnostic-logging :detailed
                                      :directories []})]
    (is (= :settings (:page (model/show-page initial :settings))))
    (is (= :saving (get-in (model/settings-saving initial) [:settings :status])))
    (is (= {:server-url "https://new.example.com"
            :diagnostic-logging :detailed
            :notifications-enabled? false
            :notification-permission :unavailable
            :status :saved}
           (:settings (model/settings-saved initial "https://new.example.com"))))
    (is (= {:server-url "https://agent.example.com"
            :diagnostic-logging :detailed
            :notifications-enabled? false
            :notification-permission :unavailable
            :status :error
            :message "Use HTTPS"}
           (:settings (model/settings-error initial "Use HTTPS"))))
    (is (= {:notifications-enabled? true
            :notification-permission :granted}
           (select-keys (:settings (model/notification-settings initial true :granted))
                        [:notifications-enabled? :notification-permission])))
    (is (= {:connection :connecting
            :authorization {:status :ready}
            :settings {:server-url "https://new.example.com"
                       :diagnostic-logging :detailed
                       :notifications-enabled? false
                       :notification-permission :unavailable
                       :status :saved}}
           (select-keys (model/server-selected
                         (assoc initial
                                :connection :connected
                                :notice {:kind :network}
                                :sign-in {:status :waiting}
                                :authorization {:status :waiting})
                         "https://new.example.com")
                        [:connection :authorization :settings :sign-in])))))

(deftest native-notification-request-is-bounded-and-addressable
  (let [request (model/notification-request
                 {:thread-id "thread-42"
                  :event-seq 7
                  :title (apply str (repeat 200 "T"))
                  :body (apply str (repeat 600 "B"))})]
    (is (= "thread-42:7" (:identifier request)))
    (is (= 160 (count (:title request))))
    (is (= 512 (count (:body request))))
    (is (nil? (model/notification-request
               {:thread-id "" :event-seq 7 :title "Done"})))
    (is (nil? (model/notification-request
               {:thread-id "thread-42" :event-seq -1 :title "Done"})))))

(deftest notification-toggle-plans-each-host-permission-model
  (is (= {:save false}
         (model/notification-toggle-plan :macos :granted false))
      "turning the preference off never touches operating-system permission")
  (is (= {:save true}
         (model/notification-toggle-plan :macos :granted true)))
  (is (= {:ask true :await-answer true}
         (model/notification-toggle-plan :macos :not-determined true))
      "macOS asks, and the prompt's callback decides what to persist")
  (is (= {:save true :ask true}
         (model/notification-toggle-plan :windows :not-determined true))
      "Windows has no prompt, so opting in saves and re-reads the system state")
  (is (= {:save false :open-settings true}
         (model/notification-toggle-plan :macos :denied true)))
  (is (= {:save false :open-settings true}
         (model/notification-toggle-plan :windows :denied true))
      "a denied system permission is never stored as enabled")
  (is (= {:save false}
         (model/notification-toggle-plan :windows :unavailable true))
      "a Runner that cannot deliver stays off"))

(deftest startup-failure-keeps-recovery-in-the-main-window
  (let [initial (assoc (model/initial-state {:server "https://agent.example.com"})
                       :notice {:kind :network})
        failed (model/startup-failed
                initial
                {:code "RUN-302"
                 :kind :execution-storage
                 :title "Storage failed"
                 :detail "Copy a diagnosis"
                 :stage "open-execution-ledger"
                 :diagnostic-id "ABCD-1234"
                 :private "must-not-reach-the-browser"})
        retrying (model/startup-retrying failed)]
    (is (= :offline (:connection failed)))
    (is (= {:code "RUN-302"
            :kind :execution-storage
            :title "Storage failed"
            :detail "Copy a diagnosis"
            :stage "open-execution-ledger"
            :diagnostic-id "ABCD-1234"}
           (:startup-error failed)))
    (is (nil? (:notice failed)))
    (is (= :connecting (:connection retrying)))
    (is (nil? (:startup-error retrying)))))

(deftest account-transitions-preserve-identity-until-local-sign-out-completes
  (let [initial (model/initial-state {:server "https://agent.example.com"})
        ready (model/account-loaded initial {:identity_type "email"
                                             :identity_value "person@example.com"})]
    (is (= :switching (get-in (model/account-switching ready) [:account :status])))
    (is (= :confirming-sign-out
           (get-in (model/account-sign-out-confirmation ready true) [:account :status])))
    (is (= :ready
           (get-in (model/account-sign-out-confirmation ready false) [:account :status])))
    (is (= "person@example.com"
           (get-in (model/account-signing-out ready) [:account :identity-value])))
    (is (= {:account {:status :signed-out}
            :connection :authorization-required
            :authorization {:status :ready}}
           (select-keys (model/account-signed-out ready)
                        [:account :connection :authorization])))))

(deftest update-state-keeps-only-the-decided-fields
  (let [initial (model/initial-state {:server "https://agent.example.com"})
        checking (model/update-checking initial)
        available (model/update-result
                   checking
                   {:status :available
                    :current "0.1.0"
                    :version "0.2.0"
                    :download-url "https://agent.example.com/runner-releases/x.zip"
                    ;; Anything wider than the check's own decision map is dropped.
                    :releases [{:version "9.9.9"}]})]
    (is (= {:status :idle} (:update initial)))
    (is (= {:status :checking} (:update checking)))
    (is (= {:status :available
            :version "0.2.0"
            :download-url "https://agent.example.com/runner-releases/x.zip"}
           (:update available)))
    (is (= {:status :error :code :not-published}
           (:update (model/update-result initial {:status :error :code :not-published}))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'com.zihao.my-agent-runner-state.model-test)]
    #?(:clj (shutdown-agents))
    (when (pos? (+ fail error))
      #?(:clj (System/exit 1) :cljs nil))))
