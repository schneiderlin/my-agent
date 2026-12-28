(ns com.zihao.my-agent-web.rf2.ui.settings.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-host]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as model]))

(deftest notification-preference-keeps-opt-in-separate-from-system-permission
  (doseq [permission [:granted :denied :not-determined]
          enabled? [true false]]
    (is (= {:enabled? enabled? :permission permission :unavailable? false}
           (model/notification-preference
            {:notifications-enabled? enabled?
             :notification-permission (name permission)}))))
  (doseq [settings [nil {}
                    {:notifications-enabled? true :notification-permission "future"}
                    {:notifications-enabled? false :notification-permission :unavailable}
                    {:notification-permission :granted}]]
    (is (true? (:unavailable? (model/notification-preference settings))))))

(defn- preference-model
  [db]
  (select-keys (model/render-model db)
               [:auto-thread-title? :pending? :error]))

(deftest render-model-defaults-a-fresh-account
  (testing "Enter already sends and the Server names Threads"
    (is (true? (:enter-to-send? (model/render-model {}))))
    (is (true? (:auto-thread-title? (model/render-model {})))
        "an account that has not answered keeps automatic Thread names on"))
  (testing "saved preference and mutation state are projected"
    (is (= {:auto-thread-title? false
            :pending? true
            :error {:message "failed"}}
           (preference-model
            {:account-preferences {:auto-thread-title? false}
             :ui {:settings {:pending? true
                             :error {:message "failed"}}}}))))
  (testing "the chosen send mode reads back from the account"
    (is (false? (:enter-to-send? (model/render-model
                                  {:account-preferences {:enter-to-send? false}}))))))

(deftest preference-update-is-optimistic-and-rolls-back-on-failure
  (let [initial {:account-preferences {:auto-thread-title? true}
                 :ui {:settings {:error {:message "old"}}}}
        pending (model/begin-update initial {:auto-thread-title? false})
        error {:message "save failed"}]
    (is (= {:auto-thread-title? false :pending? true :error nil}
           (preference-model pending)))
    (is (= {:auto-thread-title? true :pending? false :error error}
           (preference-model (model/fail-update pending (:account-preferences initial) error))))
    (is (= {:auto-thread-title? false :pending? false :error nil}
           (preference-model (model/complete-update pending))))))

(deftest settings-sections-follow-server-and-native-capabilities
  (let [server-db (assoc-in {} chat-surface/host-path
                            {:capabilities #{:agent-skills-config
                                             :codex-device-auth
                                             :account-preferences}})
        embedded-db (assoc-in server-db native-host/state-path
                              {:available? true :platform :macos})]
    (is (model/section-available? server-db route/agent-settings-section-id))
    (is (model/section-available? server-db route/providers-settings-section-id))
    (is (= route/current-machine-settings-section-id
           (:id (last (model/available-sections embedded-db)))))
    (is (false? (model/section-available? server-db
                                          route/current-machine-settings-section-id)))
    (is (model/section-available? embedded-db
                                  route/current-machine-settings-section-id))))

(deftest model-provider-settings-do-not-require-device-auth
  (let [db (assoc-in {} chat-surface/host-path
                     {:kind :missionary
                      :capabilities #{:model-providers :account-preferences}})]
    (is (model/section-available? db route/providers-settings-section-id))
    (is (not (model/section-available? db route/agent-settings-section-id)))))

(deftest agent-directory-and-agent-skills-have-independent-capability-gates
  (let [with-capability #(assoc-in {} chat-surface/host-path {:capabilities #{%}})
        directory (with-capability :agent-directory)
        legacy (with-capability :agent-skills-config)]
    (is (model/section-available? directory route/agents-settings-section-id))
    (is (not (model/section-available? directory route/agent-settings-section-id)))
    (is (model/section-available? legacy route/agent-settings-section-id))
    (is (not (model/section-available? legacy route/agents-settings-section-id)))))

(deftest one-preference-patch-stores-one-field
  (testing "the app-db predicate key becomes the request field the transport encodes"
    (is (= {:enter-to-send false}
           (model/preference-patch :enter-to-send? false)))
    (is (= {:auto-thread-title true}
           (model/preference-patch :auto-thread-title? true)))))

(deftest preference-responses-become-the-app-db-predicate-keys
  (testing "stored booleans, and only booleans, land on the predicate keys"
    (is (false? (:enter-to-send? (model/preferences {:enter-to-send false}))))
    (testing "the ?-less keys do not stay behind"
      (is (not (contains? (model/preferences {:enter-to-send true}) :enter-to-send)))))
  (testing "a missing or unusable value falls back to the product default"
    (doseq [response [{} {:enter-to-send "false"} {:auto-thread-title 0 :enter-to-send nil}]]
      (is (= {:enter-to-send? true :auto-thread-title? true}
             (select-keys (model/preferences response)
                          [:enter-to-send? :auto-thread-title?])))))
  (testing "turning automatic Thread names off reads back from the account"
    (is (false? (:auto-thread-title? (model/preferences {:auto-thread-title false})))))
  (testing "the selected system survives boolean preference normalization"
    (is (= :graphite (:design-system (model/preferences {:design-system "graphite"}))))
    (is (= :classic (:design-system (model/preferences {:design-system "unknown"}))))))

(deftest preference-patches-preserve-unrelated-server-values
  (is (= {:method :patch :url "/api/preferences" :body {:enter-to-send false}}
         (model/preference-request {} {:enter-to-send false})))
  (is (= {:method :patch :url "/api/preferences"
          :body {:design-system "graphite"}}
         (model/preference-request {} (model/preference-patch :design-system :graphite))))
  (is (nil? (model/preference-patch :design-system :unknown))))

(deftest search-destinations-inherit-page-and-row-capabilities
  (let [destinations (fn [capabilities]
                       (let [db (assoc-in {} chat-surface/host-path {:capabilities capabilities})]
                         (into {} (map (juxt :value (comp route/route-state :href)))
                               (model/search-items (model/available-sections db) name))))
        no-capabilities (destinations #{})
        slots-only (destinations #{:knowledge-extraction-settings})
        full (destinations #{:knowledge-extraction-settings :knowledge-extraction
                             :account-preferences})]
    (is (= "language" (get-in no-capabilities ["general/language" :query :focus])))
    (is (not (contains? no-capabilities "general/send")))
    (is (not (contains? no-capabilities "current-machine/notifications")))
    (is (not (contains? slots-only "providers")))
    (is (= route/knowledge-settings-section-id
           (get-in slots-only ["knowledge/auditor" :settings-section-id])))
    (is (= "auditor" (get-in slots-only ["knowledge/auditor" :query :focus])))
    (is (not (contains? slots-only "knowledge/import-notes")))
    (is (contains? full "knowledge/import-notes"))
    (is (contains? full "general/send"))
    (is (contains? full "general/auto-title"))))
