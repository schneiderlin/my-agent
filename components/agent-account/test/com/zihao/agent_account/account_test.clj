(ns com.zihao.agent-account.account-test
  (:require [clojure.test :refer [deftest is]]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-account.service :as a]
            [com.zihao.agent-account.http :as http]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn- with-authority [f]
  (let [dir (.toFile (Files/createTempDirectory "com.zihao.agent-account.account-test" (make-array FileAttribute 0)))
        clock (atom 1000000) mail (atom []) events (atom [])
        config {:db-path (str (io/file dir "accounts.sqlite")) :origin "https://app.example"
                :clock #(deref clock) :session-ms 10000 :grant-ms 1000 :magic-cooldown-ms 100
                :client-id "test-client" :github-identity! (constantly "42")
                :send! #(swap! mail conj %) :on-revoked #(swap! events conj %)}
        s (a/open! config)
        admin (:user_id (a/bootstrap-admin! s "Operator"))
        user (:user_id (a/create-user! s admin {:label "Member"}))]
    (try (f {:s s :config config :admin admin :user user :clock clock :mail mail :events events})
         (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))
(defn- error-code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))
(defn- email-token [mail] (second (str/split (:url (last @mail)) #"token=" 2)))
(defn- email-login! [s admin uid address mail]
  (a/bind-identity! s admin uid "email" address)
  (a/request-magic! s address "/")
  (a/confirm-magic! s (email-token mail)))
(defn- req
  ([method uri] (req method uri nil nil))
  ([method uri token data]
   {:request-method method :uri uri
    :headers (cond-> {"origin" "https://app.example" "content-type" "application/json"}
               token (assoc "cookie" (str "server-session=" token)))
    :body (when data (json/write-str data))}))
(defn- body [r] (json/read-str (:body r) :key-fn keyword))

(deftest local-desktop-ownership-survives-restart-but-not-revocation
  (let [dir (.toFile (Files/createTempDirectory "desktop-auth" (make-array FileAttribute 0)))
        config {:db-path (str (io/file dir "accounts.sqlite")) :origin "http://127.0.0.1:18701"}]
    (try
      (let [s (a/open! config) first-run (a/local-start! s)
            ticket (:handoff_ticket first-run)
            session (a/complete-handoff! s ticket)]
        (is (= "user" (:role (a/browser-identity s (:token session)))))
        (is (= :invalid_grant (error-code #(a/complete-handoff! s ticket))))
        (let [next-host (a/open! (assoc config :origin "http://127.0.0.1:18702"))
              restarted (a/local-start! next-host)]
          (is (= (select-keys first-run [:user_id :runner_id]) (select-keys restarted [:user_id :runner_id])))
          (is (nil? (a/runner-identity next-host (:token first-run))))
          (is (nil? (a/browser-identity next-host (:token session))))
          (is (= (:user_id first-run) (:user_id (a/complete-handoff! next-host
                                                 (:handoff_ticket (a/local-handoff! next-host (:token restarted)))))))
          (jdbc/execute! (:db next-host) ["UPDATE account_credentials SET revoked=1"])
          (is (= :invalid_local_identity (error-code #(a/local-start! next-host))))
          (is (= :invalid_local_identity (error-code #(a/local-handoff! next-host (:token restarted)))))))
      (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))

(deftest administrator-capability-and-identity-ownership
  (with-authority
    (fn [{:keys [s admin user]}]
      (is (= :already_initialized (error-code #(a/local-start! (assoc s :origin "http://127.0.0.1:1234")))))
      (is (= :already_initialized (error-code #(a/bootstrap-admin! s "Other"))))
      (doseq [op [#(a/create-user! s user {}) #(a/list-users s user)
                  #(a/bind-identity! s user admin "github" "43")
                  #(a/set-active! s user admin false)
                  #(a/list-sessions s user admin) #(a/list-credentials s user admin)
                  #(a/revoke! s user :browser admin "unknown")]]
        (is (= :admin_required (error-code op))))
      (a/bind-identity! s admin user "github" "42")
      (a/bind-identity! s admin user "email" " Member@Example.com ")
      (is (= 2 (count (a/identities s admin user))))
      (is (= :identity_in_use (error-code #(a/bind-identity! s admin admin "github" "42"))))
      (a/unbind-identity! s admin user "github" "42")
      (is (= 1 (count (a/identities s admin user))))
      (is (= :invalid_identity (error-code #(a/bind-identity! s admin user "github" "abc"))))
      (is (= :invalid_user (error-code #(a/create-user! s admin {:role "owner"})))))))

(deftest both-proofs-resolve-to-explicitly-linked-user-and-survive-reopen
  (with-authority
    (fn [{:keys [s config admin user mail]}]
      (let [email-session (email-login! s admin user "member@example.com" mail)
            _ (a/bind-identity! s admin user "github" "42")
            {:keys [state browser]} (a/oauth-begin! s "/runner/authorize?user_code=ABCDEFGH")
            github-session (a/oauth-callback! s state browser "code")
            reopened (a/open! config)]
        (is (= user (:user_id email-session) (:user_id github-session)))
        (is (= user (:user_id (a/browser-identity reopened (:token email-session)))))
        (is (= user (:user_id (a/browser-identity reopened (:token github-session)))))
        (is (= :invalid_grant (error-code #(a/oauth-callback! s state browser "code"))))
        (let [stored (pr-str (jdbc/execute! (:db s) ["SELECT * FROM account_sessions"]))]
          (is (not (str/includes? stored (:token email-session))))
          (is (not (str/includes? stored (:token github-session)))))
        (is (every? #(not-any? (set (keys %)) [:token :token_hash])
                    (a/list-sessions s admin user)))))))

(deftest unknown-identities-do-not-register-and-email-responses-do-not-enumerate
  (with-authority
    (fn [{:keys [s admin user mail]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (let [known (a/request-magic! s "member@example.com" "/")]
        (is (= known (a/request-magic! s "unknown@example.com" "/")
               (a/request-magic! s "invalid" "/")
               (a/request-magic! s "member@example.com" "/")))
        (is (= 1 (count @mail))))
      (let [{:keys [state browser]} (a/oauth-begin! s "/")]
        (is (= :identity_not_admitted (error-code #(a/oauth-callback! s state browser "code")))))
      (is (= 2 (count (a/list-users s admin)))))))

(deftest magic-confirmation-is-post-only-single-use-and-expiring
  (with-authority
    (fn [{:keys [s admin user mail clock]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (a/request-magic! s "member@example.com" "/settings")
      (let [token (email-token mail)
            get-request (assoc (req :get "/auth/email/verify") :query-string (str "token=" token))
            page (http/handler s get-request)]
        (is (= 200 (:status page)))
        (is (= 200 (:status (http/handler s get-request)))
            "the confirmation page must not consume the token")
        (is (str/starts-with? (get-in page [:headers "content-type"]) "text/html"))
        (is (str/includes? (:body page) "action=\"/auth/email/verify\""))
        (is (str/includes? (:body page) (str "value=\"" token "\"")))
        (is (= 403 (:status (http/handler s (assoc-in (req :post "/auth/email/verify" nil {:token token}) [:headers "origin"] "https://evil.example")))))
        (let [r (http/handler s (req :post "/auth/email/verify" nil {:token token}))]
          (is (= 200 (:status r)))
          (is (= "/settings" (:return_to (body r))))
          (is (nil? (:token (body r))))
          (is (str/includes? (get-in r [:headers "set-cookie"]) "; HttpOnly; SameSite=Lax;"))
          (is (str/includes? (get-in r [:headers "set-cookie"]) "; Secure")))
        (is (= :invalid_grant (error-code #(a/confirm-magic! s token))))
        (is (= 400 (:status (http/handler s get-request)))
            "an expired or consumed token renders the invalid page"))
      (swap! clock + 101)
      (a/request-magic! s "member@example.com" "/")
      (let [token (email-token mail)]
        (swap! clock + 1000)
        (is (= :invalid_grant (error-code #(a/confirm-magic! s token))))))))

(deftest browser-form-sign-in-redirects-to-the-recorded-return-path
  (with-authority
    (fn [{:keys [s admin user mail]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (a/request-magic! s "member@example.com" "/runner/authorize?user_code=ABCDEFGH")
      (let [token (email-token mail)
            r (http/handler s (-> (req :post "/auth/email/verify" nil nil)
                                  (assoc-in [:headers "content-type"]
                                            "application/x-www-form-urlencoded")
                                  (assoc :body (str "token=" token))))]
        (is (= 303 (:status r)))
        (is (= "/runner/authorize?user_code=ABCDEFGH" (get-in r [:headers "location"])))
        (is (str/includes? (get-in r [:headers "set-cookie"]) "server-session="))))))

(deftest runner-authorize-page-signs-in-then-approves
  (with-authority
    (fn [{:keys [s admin user mail]}]
      ;; Cooldown is per identity, so each sign-in uses its own address.
      (let [sign-in (fn [address]
                      (a/bind-identity! s admin user "email" address)
                      (a/request-magic! s address "/")
                      (:token (a/confirm-magic! s (email-token mail))))
            anonymous (http/handler s (assoc (req :get "/runner/authorize")
                                             :query-string "user_code=ABCDEFGH"))]
        (is (= 303 (:status anonymous)))
        (is (= "/login?return_to=%2Frunner%2Fauthorize%3Fuser_code%3DABCDEFGH"
               (get-in anonymous [:headers "location"])))
        (let [session (sign-in "approver@example.com")
              {:keys [user_code]} (a/device-start! s nil)
              page (http/handler s (assoc (req :get "/runner/authorize" session nil)
                                          :query-string (str "user_code=" user_code)))]
          (is (= 200 (:status page)))
          (is (str/starts-with? (get-in page [:headers "content-type"]) "text/html"))
          (is (str/includes? (:body page) "/api/runner/device/approve"))
          (is (str/includes? (:body page) user_code)))
        (let [session (sign-in "unknown-code@example.com")
              missing (http/handler s (assoc (req :get "/runner/authorize" session nil)
                                             :query-string "user_code=ZZZZZZZZ"))]
          (is (= 400 (:status missing)))
          (is (str/includes? (:body missing) "invalid or expired")))
        (let [session (sign-in "form-poster@example.com")
              {:keys [user_code]} (a/device-start! s nil)
              approved (http/handler s
                                     (-> (req :post "/api/runner/device/approve" session nil)
                                         (assoc-in [:headers "content-type"]
                                                   "application/x-www-form-urlencoded")
                                         (assoc :body (str "user_code=" user_code))))]
          (is (= 200 (:status approved)))
          (is (str/starts-with? (get-in approved [:headers "content-type"]) "text/html")))))))

(deftest magic-replacement-unbinding-and-delivery-failure
  (with-authority
    (fn [{:keys [s admin user mail clock]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (a/request-magic! s "member@example.com" "/")
      (let [old-token (email-token mail)]
        (swap! clock + 101)
        (a/request-magic! s "member@example.com" "/")
        (is (= :invalid_grant (error-code #(a/confirm-magic! s old-token)))))
      (let [token (email-token mail)]
        (a/unbind-identity! s admin user "email" "member@example.com")
        (a/bind-identity! s admin admin "email" "member@example.com")
        (is (= :invalid_grant (error-code #(a/confirm-magic! s token)))))
      (swap! clock + 101)
      (let [broken (assoc s :send! (fn [message] (swap! mail conj message) (throw (Exception. "private provider error"))))]
        (is (= {:accepted true} (a/request-magic! broken "member@example.com" "/")))
        (is (= :invalid_grant (error-code #(a/confirm-magic! s (email-token mail)))))))))

(deftest return-to-and-oauth-state-are-restricted
  (doseq [unsafe ["https://evil.example" "//evil.example" "/\\evil.example" "/%2f%2fevil.example"
                  "/\r\nLocation:evil" "javascript:alert(1)"]]
    (is (nil? (a/safe-return-to unsafe))))
  (is (= "/runner/authorize?user_code=ABCDEFGH" (a/safe-return-to "/runner/authorize?user_code=ABCDEFGH")))
  (with-authority
    (fn [{:keys [s admin user clock]}]
      (a/bind-identity! s admin user "github" "42")
      (is (= :invalid_return_to (error-code #(a/oauth-begin! s "//evil.example"))))
      (let [{:keys [state browser]} (a/oauth-begin! s "/")]
        (is (= :invalid_oauth_state (error-code #(a/oauth-callback! s state "wrong-browser" "code"))))
        (is (= :invalid_grant (error-code #(a/oauth-callback! s state browser "code")))))
      (let [{:keys [state browser]} (a/oauth-begin! s "/")]
        (swap! clock + 1000)
        (is (= :invalid_oauth_state (error-code #(a/oauth-callback! s state browser "code"))))))))

(deftest device-grants-are-once-only-owned-and-credentials-revocable
  (with-authority
    (fn [{:keys [s admin user config]}]
      (let [device (a/device-start! s "runner-one")]
        (is (= :authorization_pending (error-code #(a/device-poll! s (:device_code device)))))
        (a/device-approve! s user (:user_code device))
        (is (= :already_approved (error-code #(a/device-approve! s admin (:user_code device)))))
        (let [credential (a/device-poll! s (:device_code device))
              token (:token credential)]
          (is (= user (:user_id credential)))
          (is (= "runner-one" (:runner_id (a/runner-identity s token))))
          (is (= user (:user_id (a/runner-identity (a/open! config) token))))
          (is (= :invalid_device_code (error-code #(a/device-poll! s (:device_code device)))))
          (is (not (str/includes? (pr-str (jdbc/execute! (:db s) ["SELECT * FROM account_credentials"])) token)))
          (let [closed (atom [])]
            (a/register-connection! s :runner token #(swap! closed conj %))
            (a/revoke! s admin :runner user (:id credential))
            (is (= 1 (count @closed)))
            (is (nil? (a/runner-identity s token))))
          (is (every? #(not-any? (set (keys %)) [:token :token_hash]) (a/list-credentials s admin user)))))
      (let [attempt (a/device-start! s "runner-one")]
        (is (= :runner_owned_by_another_user (error-code #(a/device-approve! s admin (:user_code attempt))))))
      (let [again (a/device-start! s "runner-one")]
        (is (= {:approved true} (a/device-approve! s user (:user_code again))))))))

(deftest disabling-revokes-existing-connections-without-restoring-tokens
  (with-authority
    (fn [{:keys [s admin user mail events]}]
      (let [session (email-login! s admin user "member@example.com" mail)
            device (a/device-start! s nil)
            _ (a/device-approve! s user (:user_code device))
            credential (a/device-poll! s (:device_code device))
            closed (atom [])]
        (a/register-connection! s :browser (:token session) #(swap! closed conj %))
        (a/register-connection! s :runner (:token credential) #(swap! closed conj %))
        (a/set-active! s admin user false)
        (is (= 2 (count @closed)))
        (is (= :disabled (:reason (last @events))))
        (is (nil? (a/browser-identity s (:token session))))
        (is (nil? (a/runner-identity s (:token credential))))
        (is (= :authentication_required (error-code #(a/register-connection! s :runner (:token credential) identity))))
        (a/set-active! s admin user true)
        (is (nil? (a/browser-identity s (:token session))))
        (is (nil? (a/runner-identity s (:token credential))))))))

(deftest browser-revoke-expiry-and-unregister-hooks
  (with-authority
    (fn [{:keys [s admin user mail clock]}]
      (let [session (email-login! s admin user "member@example.com" mail)
            closed (atom [])
            registration (a/register-connection! s :browser (:token session) #(swap! closed conj %))]
        (is (= user (get-in registration [:identity :user_id])))
        ((:unregister! registration))
        (a/logout! s (:token session))
        (is (empty? @closed)))
      (swap! clock + 101)
      (let [session (email-login! s admin user "member@example.com" mail)
            closed (atom [])]
        (a/register-connection! s :browser (:token session) #(swap! closed conj %))
        (swap! clock + 10000)
        (is (nil? (a/browser-identity s (:token session))))
        (a/sweep-expired! s)
        (a/sweep-expired! s)
        (is (= [:expired] (mapv :reason @closed)))))))

(deftest direct-handler-isolates-admin-and-checks-browser-origin
  (with-authority
    (fn [{:keys [s admin user mail]}]
      (let [admin-session (email-login! s admin admin "admin@example.com" mail)
            session (email-login! s admin user "member@example.com" mail)
            token (:token admin-session)]
        (is (nil? (http/handler s (req :get "/unrelated"))))
        (is (= 401 (:status (http/handler s (req :get "/api/admin/users")))))
        (doseq [path ["/api/admin/users" (str "/api/admin/users/" admin "/sessions")
                     (str "/api/admin/users/" admin "/credentials")]]
          (is (= 403 (:status (http/handler s (req :get path (:token session) nil))))))
        (doseq [origin [nil "null" "https://evil.example"]]
          (is (= 403 (:status (http/handler s (assoc-in (req :post "/api/admin/users" token {:label "New"}) [:headers "origin"] origin))))))
        (is (= 200 (:status (http/handler s (req :get "/api/admin/users" token nil)))))
        (is (= 200 (:status (http/handler s (req :post "/api/admin/users" token {:label "New"})))))
        (is (= 400 (:status (http/handler s (assoc (req :post "/api/admin/users" token nil) :body "{broken")))))
        (is (= 405 (:status (http/handler s (req :delete "/api/admin/users" token nil)))))
        (is (= user (:user_id (http/browser-ws-identity! s (req :get "/ws" (:token session) {:user_id admin})))))
        (is (= :invalid_origin (error-code #(http/browser-ws-identity! s (update (req :get "/ws" (:token session) nil) :headers dissoc "origin")))))
        (is (= 403 (:status (http/handler s (req :post "/api/runner/device/start" (:token session) {})))))
        (let [device (body (http/handler s (req :post "/api/runner/device/start" nil {})))
              approved (http/handler s (req :post "/api/runner/device/approve" (:token session)
                                            {:user_code (:user_code device) :user_id admin}))
              credential (body (http/handler s (req :post "/api/runner/device/poll" nil {:device_code (:device_code device)})))]
          (is (= 200 (:status approved)))
          (is (= user (:user_id credential))))))))

(deftest admin-handler-mutates-and-requeries-without-exposing-credentials
  (with-authority
    (fn [{:keys [s admin user mail]}]
      (let [admin-token (:token (email-login! s admin admin "admin@example.com" mail))
            session (email-login! s admin user "member@example.com" mail)
            base (str "/api/admin/users/" user)
            call (fn [method suffix data]
                   (http/handler s (req method (str base suffix) admin-token data)))
            cancelled (atom [])]
        (is (= 200 (:status (call :post "/identities" {:kind "github" :value "42"}))))
        (is (= 2 (count (:identities (body (call :get "/identities" nil))))))
        (is (= 200 (:status (call :delete "/identities" {:kind "github" :value "42"}))))
        (is (= 1 (count (:identities (body (call :get "/identities" nil))))))
        (is (nil? (:token (first (:sessions (body (call :get "/sessions" nil)))))))
        (a/register-connection! s :browser (:token session) #(swap! cancelled conj %))
        (is (= 200 (:status (call :delete (str "/sessions/" (:id session)) nil))))
        (is (= [:revoked] (mapv :reason @cancelled)))
        (is (empty? (:sessions (body (call :get "/sessions" nil)))))
        (let [device (a/device-start! s nil)]
          (a/device-approve! s user (:user_code device))
          (let [credential (a/device-poll! s (:device_code device))
                listed (:credentials (body (call :get "/credentials" nil)))]
            (is (= (:id credential) (:id (first listed))))
            (is (nil? (:token_hash (first listed))))
            (is (= 200 (:status (call :delete (str "/credentials/" (:id credential)) nil))))
            (is (nil? (a/runner-identity s (:token credential))))))
        (is (= 200 (:status (call :post "/active" {:active false}))))
        (is (= 0 (:active (body (call :post "/active" {:active false})))))
        (is (= 200 (:status (call :post "/active" {:active true}))))))))

(deftest oauth-http-cookie-binding-and-failed-exchange
  (with-authority
    (fn [{:keys [s admin user]}]
      (a/bind-identity! s admin user "github" "42")
      (let [begin (http/handler s (req :get "/auth/github/begin"))
            state (second (re-find #"[?&]state=([^&]+)" (get-in begin [:headers "location"])))
            oauth-cookie (first (str/split (get-in begin [:headers "set-cookie"]) #";"))
            callback (-> (req :get "/auth/github/callback")
                         (assoc :query-string (str "state=" state "&code=test"))
                         (assoc-in [:headers "cookie"] oauth-cookie))
            result (http/handler s callback)]
        (is (= 302 (:status begin)))
        (is (= 303 (:status result)))
        (is (= "/" (get-in result [:headers "location"])))
        (is (= 2 (count (get-in result [:headers "set-cookie"]))))
        (is (some #(str/includes? % "server-session=")
                  (get-in result [:headers "set-cookie"]))
            "the browser session cookie is set on the redirect")
        (is (= 400 (:status (http/handler s callback)))))
      (let [broken (assoc s :github-identity! (fn [_] (throw (Exception. "private exchange body"))))
            {:keys [state browser]} (a/oauth-begin! broken "/")]
        (is (= :github_exchange_failed (error-code #(a/oauth-callback! broken state browser "code"))))
        (is (= :invalid_grant (error-code #(a/oauth-callback! s state browser "code"))))))))

(deftest disabled-and-expired-pending-grants-cannot-mint-credentials
  (with-authority
    (fn [{:keys [s admin user mail clock]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (a/request-magic! s "member@example.com" "/")
      (let [token (email-token mail)
            device (a/device-start! s nil)]
        (a/device-approve! s user (:user_code device))
        (a/set-active! s admin user false)
        (is (= {:accepted true} (a/request-magic! s "member@example.com" "/")))
        (is (= 1 (count @mail)))
        (a/set-active! s admin user true)
        (is (= :invalid_grant (error-code #(a/confirm-magic! s token))))
        (is (= :invalid_device_code (error-code #(a/device-poll! s (:device_code device))))))
      (let [device (a/device-start! s nil)]
        (swap! clock + 1000)
        (is (= :invalid_device_code (error-code #(a/device-approve! s user (:user_code device)))))
        (is (= :invalid_device_code (error-code #(a/device-poll! s (:device_code device)))))))))

(deftest saved-runner-opens-a-browser-session-only-after-owner-confirmation
  (with-authority
    (fn [{:keys [s admin user mail clock]}]
      (let [browser (email-login! s admin user "member@example.com" mail)
            other-browser (email-login! s admin admin "admin@example.com" mail)
            device (a/device-start! s nil)
            _ (a/device-approve! s user (:user_code device))
            runner (a/device-poll! s (:device_code device))
            native (fn [uri data]
                     (-> (req :post uri nil data)
                         (assoc-in [:headers "authorization"] (str "Bearer " (:token runner)))))
            start #(http/handler s (native "/api/runner/session/start" {}))
            grant-response (start)
            grant (body grant-response)
            code (:grant_code grant)
            poll #(http/handler s (native "/api/runner/session/poll" {:grant_code code}))
            page (assoc (req :get "/runner/session/authorize" (:token browser) nil)
                        :query-string (str "grant_code=" code))]
        (is (= 200 (:status grant-response)))
        (is (= "https://app.example/runner/session/authorize" (:verification_uri grant)))
        (is (= (str (:verification_uri grant) "?grant_code=" code) (:verification_uri_complete grant)))
        (is (= 401 (:status (http/handler s (req :post "/api/runner/session/start")))))
        (is (= 403 (:status (http/handler s (assoc-in (native "/api/runner/session/start" {})
                                                                   [:headers "cookie"] "server-session=x")))))
        (is (= 303 (:status (http/handler s (update page :headers dissoc "cookie")))))
        (is (= 200 (:status (http/handler s page))))
        (is (= 200 (:status (http/handler s page))))
        (is (= 202 (:status (poll))) "GET does not confirm the grant")
        (is (= 403 (:status (http/handler s (req :post "/api/runner/session/confirm"
                                                   (:token other-browser) {:grant_code code})))))
        (is (= 403 (:status (http/handler s (assoc-in (req :post "/api/runner/session/confirm"
                                                              (:token browser) {:grant_code code})
                                                    [:headers "origin"] "https://evil.example")))))
        (is (= 200 (:status (http/handler s (req :post "/api/runner/session/confirm"
                                                   (:token browser) {:grant_code code})))))
        (is (= 409 (:status (http/handler s (req :post "/api/runner/session/confirm"
                                                   (:token browser) {:grant_code code})))))
        (let [delivery (poll)
              ticket (:handoff_ticket (body delivery))
              completion (http/handler s (req :post "/api/desktop/session/complete" nil {:ticket ticket}))]
          (is (= 200 (:status delivery)))
          (is (= (str "https://app.example/desktop/session/complete#" ticket)
                 (:desktop_completion_uri (body delivery))))
          (is (= 200 (:status completion)))
          (is (= user (:user_id (body completion))))
          (is (seq (get-in completion [:headers "set-cookie"])))
          (is (= 400 (:status (poll))))
          (is (= :invalid_grant (error-code #(a/complete-handoff! s ticket)))))
        (is (= user (:user_id (a/runner-identity s (:token runner)))))
        (let [expired (:grant_code (body (start)))]
          (swap! clock + 1000)
          (is (= :invalid_session_grant (error-code #(a/desktop-session-poll! s expired)))))))))

(deftest simultaneous-magic-consumption-creates-exactly-one-session
  (with-authority
    (fn [{:keys [s admin user mail]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (a/request-magic! s "member@example.com" "/")
      (let [token (email-token mail)
            gate (promise)
            attempt (fn [] @gate (or (error-code #(a/confirm-magic! s token)) :success))
            first-result (future (attempt))
            second-result (future (attempt))]
        (deliver gate true)
        (is (= #{:success :invalid_grant} #{@first-result @second-result}))
        (is (= 1 (count (a/list-sessions s admin user))))))))

(deftest administrator-label-rename-and-account-projection
  (with-authority
    (fn [{:keys [s admin user]}]
      (a/bind-identity! s admin user "email" "member@example.com")
      (a/bind-identity! s admin user "github" "77")
      (let [accounts (a/admin-accounts s admin)
            member (some #(when (= user (:user_id %)) %) accounts)]
        ;; One projection query set, identities grouped per account.
        (is (= #{["github" "77"] ["email" "member@example.com"]}
               (set (map (juxt :kind :value) (:identities member)))))
        (is (= "Member" (:label member)))
        (is (= 1 (:active member))))
      ;; Only an active administrator may rename, and renaming never grants power.
      (is (= :admin_required (error-code #(a/set-label! s user user "Mine"))))
      (is (= "Renamed" (:label (a/set-label! s admin user "Renamed"))))
      (is (= "user" (:role (first (filter #(= user (:user_id %)) (a/list-users s admin))))))
      (is (= :invalid_user (error-code #(a/set-label! s admin user nil))))
      (is (= :user_not_found (error-code #(a/set-label! s admin "missing" "Nope")))))))
