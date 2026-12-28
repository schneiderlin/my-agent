(ns com.zihao.my-agent-web.rf2.ui.server-account.model-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-web.rf2.ui.server-account.model :as model]))

(deftest only-an-authenticated-session-renders-the-app
  (is (false? (model/gated? nil))
      "a missing session value is not gated")
  (is (false? (model/gated? {:status :authenticated})))
  (doseq [status [:loading :signed-out :unavailable :error]]
    (is (true? (model/gated? {:status status})))))

(deftest return-to-keeps-the-browser-where-the-user-was
  (is (= "/settings/appearance?tab=theme"
         (model/return-to {:pathname "/settings/appearance" :search "?tab=theme"})))
  (is (= "/threads"
         (model/return-to {:pathname "/threads" :search ""})))
  (testing "an explicit return_to on /login wins and is decoded"
    (is (= "/threads?id=7"
           (model/return-to {:pathname "/login"
                             :search "?return_to=%2Fthreads%3Fid%3D7"})))
    (is (= "/a b"
           (model/return-to {:pathname "/login"
                             :search "?return_to=%2Fa+b"}))))
  (testing "an empty or missing return_to on /login falls back to the home page"
    (is (= "/" (model/return-to {:pathname "/login" :search "?return_to="})))
    (is (= "/" (model/return-to {:pathname "/login" :search "?login=email-invalid"})))
    (is (= "/" (model/return-to {:pathname "/login" :search ""})))))

(deftest a-failed-magic-link-seeds-the-invalid-status
  (is (= :invalid (model/initial-email-status {:search "?login=email-invalid"})))
  (is (nil? (model/initial-email-status {:search "?login=other"})))
  (is (nil? (model/initial-email-status {:search ""}))))

(deftest auth-methods-normalize-and-fall-back-to-github
  (is (= {:github true :email false}
         (model/normalize-auth-methods {:github true :email false})))
  (is (= {:github true :email true}
         (model/normalize-auth-methods {:github true :email true})))
  (is (nil? (model/normalize-auth-methods nil)))
  (is (= {:github false :email false}
         (model/normalize-auth-methods {:github "true"}))
      "only real booleans count as supported methods")
  (testing "an unusable answer keeps the gate usable"
    (is (= model/fallback-auth-methods
           (get-in (model/auth-methods-received {} nil) model/auth-methods-path)))
    (is (= model/fallback-auth-methods
           (get-in (model/auth-methods-failed {}) model/auth-methods-path))))
  (is (= {:github true :email true}
         (get-in (model/auth-methods-received {} {:github true :email true})
                 model/auth-methods-path))))

(deftest native-sign-in-mirrors-the-runner-handoff
  (testing "no handoff yet"
    (is (= {:user-code nil
            :busy? false
            :label-key :login/continue-browser
            :message nil
            :error-key nil
            :error? false}
           (model/native-sign-in-model nil nil))))
  (testing "waiting for browser approval offers a reopen label"
    (is (= :login/open-browser-again
           (:label-key (model/native-sign-in-model {:status :waiting
                                                    :user-code "2FA937B1"}
                                                   nil))))
    (is (= "2FA937B1"
           (:user-code (model/native-sign-in-model {:status :waiting
                                                    :user-code "2FA937B1"}
                                                   nil)))))
  (testing "starting disables the primary action"
    (is (true? (:busy? (model/native-sign-in-model {:status :starting} nil)))))
  (testing "runner-reported and local failures read as errors"
    (is (true? (:error? (model/native-sign-in-model {:status :error
                                                     :message "boom"}
                                                    nil))))
    (let [failure (model/native-sign-in-model {:status :waiting}
                                              :login/native-switch-failed)]
      (is (true? (:error? failure)))
      (is (= :login/native-switch-failed (:error-key failure))))))

(deftest gate-model-joins-session-native-and-gate-state
  (testing "signed out in a browser with nothing loaded yet"
    (is (= {:status :signed-out
            :gated? true
            :native-host? false
            :sign-in {:user-code nil
                      :busy? false
                      :label-key :login/continue-browser
                      :message nil
                      :error-key nil
                      :error? false}
            :auth-methods model/fallback-auth-methods
            :auth-methods-loaded? false
            :email-status nil}
           (model/gate-model {:session {:status :signed-out}}))))
  (testing "native host, loaded methods, in-flight email and a recorded failure"
    (is (= {:status :signed-out
            :gated? true
            :native-host? true
            :sign-in {:user-code "9AF31C"
                      :busy? false
                      :label-key :login/open-browser-again
                      :message nil
                      :error-key :login/native-sign-in-failed
                      :error? true}
            :auth-methods {:github false :email true}
            :auth-methods-loaded? true
            :email-status :sending}
           (model/gate-model
            {:session {:status :signed-out}
             :native-state {:available? true
                            :sign-in {:status :waiting :user-code "9AF31C"}}
             :ui-state {:auth-methods {:github false :email true}
                        :email-status :sending
                        :sign-in-error :login/native-sign-in-failed}}))))
  (testing "an authenticated session is not gated"
    (is (= {:status :authenticated :gated? false}
           (select-keys (model/gate-model {:session {:status :authenticated}})
                        [:status :gated?])))))

(deftest gate-state-transitions
  (testing "initialize only seeds the URL-derived email status"
    (is (= :invalid
           (get-in (model/initialize {} {:search "?login=email-invalid"})
                   model/email-status-path)))
    (is (= {}
           (model/initialize {} {:search ""}))))
  (testing "the email link request walks sending -> sent | error"
    (is (= :sending
           (get-in (model/email-link-requested {}) model/email-status-path)))
    (is (= :sent (get-in (model/email-link-sent {}) model/email-status-path)))
    (is (= :error (get-in (model/email-link-failed {}) model/email-status-path))))
  (testing "a new native attempt clears the previous failure"
    (let [failed (model/native-command-failed {} :login/native-switch-failed)]
      (is (= :login/native-switch-failed
             (get-in failed model/sign-in-error-path)))
      (is (nil? (get-in (model/native-command-cleared failed)
                        model/sign-in-error-path))))))
