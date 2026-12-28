(ns my-agent-runner.desktop-settings-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is]]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.desktop-settings :as settings]))

(deftest local-preferences-do-not-create-a-remote-profile
  (fs/with-temp-dir [root {}]
    (settings/save-ui-locale! root nil "en")
    (is (settings/local-selected? root nil))
    (is (nil? (settings/load-server root nil)))
    (is (empty? (:servers (settings/public-profiles root nil))))
    (settings/save-server! root "https://agent.example.com")
    (is (not (settings/local-selected? root nil)))
    (is (= ["https://agent.example.com"] (:servers (settings/public-profiles root nil))))))

(deftest local-selection-preserves-the-existing-remote-profile
  (fs/with-temp-dir [root {}]
    (let [remote "https://agent.example.com"]
      (is (settings/local-selected? root remote))
      (spit (str (fs/path root "settings.json")) "{\"server\":\"https://legacy.example.com\"}")
      (is (not (settings/local-selected? root remote)))
      (settings/select-local! root remote)
      (is (settings/local-selected? root remote))
      (is (= "https://legacy.example.com" (settings/load-server root remote)))
      (settings/save-server! root remote)
      (is (not (settings/local-selected? root remote))))))

(deftest server-selection-is-persisted-and-identities-are-server-scoped
  (let [root (fs/create-temp-dir {:prefix "runner-desktop-settings-"})]
    (try
      (is (= "https://agent.example.com"
             (settings/load-server root "https://agent.example.com/")))
      (is (= "https://staging.example.com:8443"
             (settings/save-server! root "https://staging.example.com:8443/")))
      (is (= "https://staging.example.com:8443"
             (settings/load-server root "https://ignored.example.com")))
      (is (= :standard
             (settings/load-diagnostic-logging root "https://ignored.example.com")))
      (is (= :detailed
             (settings/save-diagnostic-logging! root "https://ignored.example.com" :detailed)))
      (is (= :detailed
             (settings/load-diagnostic-logging root "https://ignored.example.com")))
      (is (false? (settings/load-notifications-enabled root "https://ignored.example.com")))
      (is (true? (settings/save-notifications-enabled!
                  root "https://ignored.example.com" true)))
      (is (true? (settings/load-notifications-enabled root "https://ignored.example.com")))
      (is (false? (settings/save-notifications-enabled!
                   root "https://ignored.example.com" nil)))
      (is (thrown? Exception
                   (settings/save-diagnostic-logging!
                    root "https://ignored.example.com" :everything)))
      (is (= (settings/profile-data-dir root "https://staging.example.com:8443")
             (settings/profile-data-dir root "https://staging.example.com:8443/")))
      (is (not= (settings/profile-data-dir root "https://staging.example.com:8443")
                (settings/profile-data-dir root "https://agent.example.com")))
      (finally
        (fs/delete-tree root)))))

(deftest ui-language-survives-server-changes
  (let [root (fs/create-temp-dir {:prefix "runner-locale-"})
        server "https://agent.example.com"
        other "https://other.example.com"]
    (try
      (is (nil? (:ui-locale (settings/public-profiles root server))))
      (settings/save-ui-locale! root server "en")
      (settings/save-server! root other)
      (is (thrown? Exception (settings/save-ui-locale! root other "fr")))
      (is (= "en" (:ui-locale (settings/public-profiles root other))))
      (finally (fs/delete-tree root)))))

(deftest saved-pairs-survive-selection-reauthorization-and-single-account-removal
  (let [root (fs/create-temp-dir {:prefix "runner-identities-"})
        server "https://agent.example.com"
        other "https://other.example.com"
        a {:server server :runner_id "runner-a" :token "secret-a"
           :account {:user_id "account-a" :identity_type "email" :identity_value "a@example.com"}}
        b {:server server :runner_id "runner-b" :token "secret-b"
           :account {:user_id "account-b" :identity_type "github" :identity_value "12345"}}
        c (assoc a :server other :runner_id "runner-c" :token "secret-c")]
    (try
      (let [a-dir (settings/save-identity! root a)
            b-dir (settings/save-identity! root b)
            c-dir (settings/save-identity! root c)]
        (is (= 3 (count (set [a-dir b-dir c-dir]))))
        (is (= a (credentials/load! a-dir)))
        (is (= b (credentials/load! b-dir)))
        (is (= c (credentials/load! c-dir)))
        (is (= a-dir (settings/select-identity! root server "account-a")))
        (is (= server (settings/load-server root other)))
        (is (= a-dir (settings/selected-data-dir root server)))
        (is (= b-dir (settings/select-identity! root server "account-b")))
        (is (= a (credentials/load! a-dir)))
        (is (thrown? Exception (settings/select-identity! root other "account-b")))
        (is (= b-dir (settings/selected-data-dir root server)))
        (is (= a-dir (settings/save-identity! root (assoc a :token "secret-a-rotated"))))
        (let [{:keys [diagnostic-logging notifications-enabled? identities runner-id servers]
               :as projection}
              (settings/public-profiles root server)]
          (is (= :standard diagnostic-logging))
          (is (false? notifications-enabled?))
          (is (= #{server other} (set servers)))
          (is (= "runner-a" runner-id))
          (is (= 3 (count identities)))
          (is (= [[server "account-a"]]
                 (mapv (juxt :server :user-id) (filter :selected? identities))))
          (is (not-any? #(contains? % :runner-id) identities))
          (is (not (.contains (pr-str projection) "secret-"))))
        (is (not (.contains (slurp (str (fs/path root "settings.json"))) "secret-")))
        (settings/remove-identity! root server "account-a")
        (is (nil? (credentials/load! a-dir)))
        (is (= b (credentials/load! b-dir)))
        (is (= c (credentials/load! c-dir)))
        (is (= 2 (count (:identities (settings/public-profiles root server))))))
      (finally (fs/delete-tree root)))))
