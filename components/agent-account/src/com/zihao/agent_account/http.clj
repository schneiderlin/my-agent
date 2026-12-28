(ns com.zihao.agent-account.http
  "Composable Ring boundary: JSON for clients, plus the small browser pages the
   sign-in and Runner-approval flows need. Never accepts a caller-supplied
   actor/owner."
  (:require [com.zihao.agent-account.service :as account]
            [com.zihao.agent-account.github :as github]
            [clojure.data.json :as json]
            [clojure.string :as str])
  (:import [java.net URLDecoder]
           [java.io InputStream]))

(defn- response [status data]
  {:status status :headers {"content-type" "application/json; charset=utf-8"
                           "cache-control" "no-store" "referrer-policy" "no-referrer"
                           "x-content-type-options" "nosniff"}
   :body (json/write-str data)})
(defn- decode [s] (URLDecoder/decode s "UTF-8"))
(defn- query [s]
  (into {} (for [pair (str/split (or s "") #"&") :when (seq pair)
                 :let [[k v] (str/split pair #"=" 2)]]
             [(keyword (decode k)) (decode (or v ""))])))
(defn cookie-token [request cookie-name]
  (some (fn [part]
          (let [[k v] (str/split (str/trim part) #"=" 2)]
            (when (= cookie-name k) v)))
        (str/split (get-in request [:headers "cookie"] "") #";")))
(defn same-origin?
  "Strict browser write/WS check: missing, null and sibling origins fail.
   Compare to trusted host config, never Host/X-Forwarded-Host from the client."
  [s request]
  (= (:origin s) (get-in request [:headers "origin"])))
(defn require-origin! [s request]
  (when-not (same-origin? s request) (account/fail! 403 :invalid_origin)))
(defn browser-identity! [s request]
  (or (account/browser-identity s (cookie-token request "server-session"))
      (account/fail! 401 :authentication_required)))
(defn browser-ws-identity! [s request]
  (require-origin! s request)
  (browser-identity! s request))
(defn runner-identity! [s request]
  (let [header (get-in request [:headers "authorization"] "")
        token (second (re-matches #"(?i)Bearer ([A-Za-z0-9_-]+)" header))]
    (or (account/runner-identity s token) (account/fail! 401 :authentication_required))))
(defn- runner-token [request]
  (second (re-matches #"(?i)Bearer ([A-Za-z0-9_-]+)"
                      (get-in request [:headers "authorization"] ""))))
(defn- cookie [s name value seconds]
  (str name "=" value "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" seconds
       (when (str/starts-with? (:origin s) "https://") "; Secure")))
(defn- login-response [s session]
  (assoc-in (response 200 (select-keys session [:user_id :expires_at :return_to]))
            [:headers "set-cookie"]
            (cookie s "server-session" (:token session) (quot (:session-ms s) 1000))))
(defn- input [request]
  (let [body (:body request)
        raw (cond (nil? body) "" (string? body) body
                  (instance? InputStream body)
                  (String. (.readNBytes ^InputStream body 16385) "UTF-8")
                  :else (account/fail! 400 :invalid_request))]
    (when (> (count raw) 16384) (account/fail! 413 :request_too_large))
    (if (str/starts-with? (get-in request [:headers "content-type"] "") "application/x-www-form-urlencoded")
      (query raw)
      (try (let [data (if (str/blank? raw) {} (json/read-str raw :key-fn keyword))]
             (when-not (map? data) (account/fail! 400 :invalid_request)) data)
           (catch clojure.lang.ExceptionInfo e (throw e))
           (catch Exception _ (account/fail! 400 :invalid_request))))))

(defn- form-request?
  [request]
  (str/starts-with? (get-in request [:headers "content-type"] "")
                    "application/x-www-form-urlencoded"))

(defn- html-escape
  [value]
  (-> (str value)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")
      (str/replace "\"" "&quot;")
      (str/replace "'" "&#39;")))

(def ^:private page-style
  (str "body{margin:0;background:#f6f3ea;color:#1d2a24;font-family:Georgia,\"Times New Roman\",\"Songti SC\",\"Source Han Serif SC\",\"Noto Serif CJK SC\",\"SimSun\",serif}"
       "main{max-width:32rem;margin:12vh auto;padding:2.5rem;border:1px solid #cfc8b6;"
       "background:#fbf9f2}h1{font-size:1.6rem;margin:0 0 1.25rem}p{line-height:1.55}"
       "form{margin:1.5rem 0 0}label{display:block;margin:0 0 .4rem;font-size:.85rem;"
       "letter-spacing:.08em;text-transform:uppercase;color:#5b6a61}"
       "input{width:100%;padding:.7rem;font:inherit;font-size:1.1rem;letter-spacing:.12em;"
       "border:1px solid #b9b2a1;background:#fff}button{margin-top:1rem;padding:.75rem 1.4rem;"
       "font:inherit;border:0;background:#1d2a24;color:#fbf9f2;cursor:pointer}"
       "code{font-size:1.35rem;letter-spacing:.2em}"))

(defn- html-page
  "Browser page for the sign-in and Runner-approval flows. `Referrer-Policy:
   origin` keeps the token/query out of the referrer while still letting the
   browser send an Origin on the form POST the same-origin check requires."
  [status content]
  {:status status
   :headers {"content-type" "text/html; charset=utf-8"
             "cache-control" "no-store"
             "referrer-policy" "origin"
             "content-security-policy" "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'"
             "x-content-type-options" "nosniff"}
   :body (str "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">"
              "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
              "<title>My Agent</title><style>" page-style "</style></head>"
              "<body><main><h1>My Agent</h1>" content "</main></body></html>")})

(defn- form-encode
  [value]
  (java.net.URLEncoder/encode (str value) "UTF-8"))

(defn- login-redirect-response
  [s session]
  (assoc (response 303 {})
         :headers {"location" (:return_to session)
                   "cache-control" "no-store"
                   "referrer-policy" "origin"
                   "set-cookie" (cookie s "server-session" (:token session)
                                        (quot (:session-ms s) 1000))}))

(defn- runner-authorize-page
  [s request code]
  (let [identity (account/browser-identity s (cookie-token request "server-session"))
        return-to (str "/runner/authorize"
                       (when (seq code) (str "?user_code=" (form-encode code))))]
    (if (nil? identity)
      (assoc (html-page 303 "")
             :headers {"location" (str "/login?return_to=" (form-encode return-to))
                       "cache-control" "no-store"
                       "referrer-policy" "origin"})
      (case (if (seq code) (account/device-code-state s code) :none)
        :pending
        (html-page 200 (str "<p>允许这台电脑连接你的 My Agent 账户？</p>"
                            "<p>Approve this computer for My Agent?</p>"
                            "<p>验证码 / Code: <code>" (html-escape code) "</code></p>"
                            "<form method=\"post\" action=\"/api/runner/device/approve\">"
                            "<input type=\"hidden\" name=\"user_code\" value=\"" (html-escape code) "\">"
                            "<button type=\"submit\">批准 / Connect this Runner</button></form>"))
        :approved
        (html-page 200 "<p>这台电脑已经批准过了，Runner 会自动继续。</p><p>This computer is already approved; the Runner will continue on its own.</p>")
        :unknown
        (html-page 400 "<p>这个批准请求无效或已过期，请回到 Runner 重新发起。</p><p>This Runner authorization request is invalid or expired. Start again from Runner.</p>")
        (html-page 200 (str "<p>输入 Runner 显示的一次性验证码。</p>"
                            "<p>Enter the one-time code shown in Runner.</p>"
                            "<form method=\"post\" action=\"/api/runner/device/approve\">"
                            "<label for=\"user_code\">验证码 / One-time code</label>"
                            "<input id=\"user_code\" name=\"user_code\" required autocomplete=\"off\">"
                            "<button type=\"submit\">批准 / Approve this Runner</button></form>"))))))

(defn- magic-link-page
  [s token]
  (if (= :valid (account/magic-token-state s token))
    (html-page 200 (str "<p>确认登录这个 My Agent 实例。</p>"
                        "<p>Confirm sign-in to this My Agent instance.</p>"
                        "<form method=\"post\" action=\"/auth/email/verify\">"
                        "<input type=\"hidden\" name=\"token\" value=\"" (html-escape token) "\">"
                        "<button type=\"submit\">登录 / Sign in</button></form>"))
    (html-page 400 "<p>这个登录链接已失效，请回到 My Agent 重新发送。</p><p>This sign-in link is invalid or expired. Return to My Agent and request a new one.</p>")))

(defn- desktop-session-page [s request grant]
  (if-let [identity (account/browser-identity s (cookie-token request "server-session"))]
    (let [{:keys [user_code confirmed]}
          (account/desktop-session-confirmation s (:user_id identity) grant)]
      (html-page 200
                 (if confirmed
                   "<p>登录已确认，可以回到 Runner 继续。</p>"
                   (str "<p>确认浏览器与这台 Runner 使用同一个账户。</p>"
                        "<p>一次性确认码 / Code: <code>" (html-escape user_code) "</code></p>"
                        "<form method=\"post\" action=\"/api/runner/session/confirm\">"
                        "<input type=\"hidden\" name=\"grant_code\" value=\"" (html-escape grant) "\">"
                        "<button type=\"submit\">确认这台电脑 / Sign in</button></form>"))))
    (assoc (html-page 303 "")
           :headers {"location" (str "/login?return_to="
                                    (form-encode (str "/runner/session/authorize?grant_code=" grant)))
                     "cache-control" "no-store" "referrer-policy" "origin"})))

(def ^:private public-routes
  #{"/api/auth/me" "/auth/methods" "/auth/logout" "/auth/github/begin" "/auth/github/callback"
    "/auth/email/request" "/auth/email/verify" "/runner/authorize"
    "/runner/session/authorize" "/api/runner/session/start" "/api/runner/session/poll"
    "/api/runner/session/confirm"
    "/desktop/session/complete" "/api/desktop/session/complete" "/api/runner/account"
    "/api/runner/device/start" "/api/runner/device/poll" "/api/runner/device/approve"})

(def ^:private desktop-completion-page
  (str "<!doctype html><html><head><meta charset=\"UTF-8\">"
       "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
       "<title>Completing sign-in</title></head><body><p>Completing desktop sign-in…</p>"
       "<script>const ticket=location.hash.slice(1);history.replaceState(null,\"\",location.pathname);"
       "fetch(\"/api/desktop/session/complete\",{method:\"POST\","
       "headers:{\"Content-Type\":\"application/json\"},body:JSON.stringify({ticket})})"
       ".then(r=>{if(!r.ok)throw 0;location.replace(\"/\")})"
       ".catch(()=>{document.body.textContent=\"Desktop sign-in failed. Start again.\"})</script></body></html>"))
(defn- admin-route [uri]
  (or (when (= uri "/api/admin/users") {:action :users})
      (when-let [[_ uid resource cid]
                 (re-matches #"/api/admin/users/([A-Za-z0-9-]+)/(active|identities|sessions|credentials)(?:/([A-Za-z0-9-]+))?" uri)]
        {:user-id uid :action (keyword resource) :credential-id cid})))
(defn- method! [actual allowed]
  (when-not (contains? allowed actual) (account/fail! 405 :method_not_allowed)))
(defn- admin-response [s request {:keys [user-id action credential-id]}]
  (let [method (:request-method request)
        actor (:user_id (browser-identity! s request))]
    ;; Check role before parsing input or reading another user's resource.
    (account/require-admin! s actor)
    (when-not (= :get method) (require-origin! s request))
    (response
     200
     (case action
       :users (do (method! method #{:get :post})
                  (if (= :get method) {:users (account/list-users s actor)}
                      (account/create-user! s actor (input request))))
       :active (do (method! method #{:post})
                   (when credential-id (account/fail! 404 :not_found))
                   (account/set-active! s actor user-id (:active (input request))))
       :identities (do (method! method #{:get :post :delete})
                       (when credential-id (account/fail! 404 :not_found))
                       (if (= :get method) {:identities (account/identities s actor user-id)}
                           (let [{:keys [kind value]} (input request)]
                             ((if (= :post method) account/bind-identity! account/unbind-identity!)
                              s actor user-id kind value))))
       (:sessions :credentials)
       (if credential-id
         (do (method! method #{:delete})
             (account/revoke! s actor (if (= action :sessions) :browser :runner) user-id credential-id))
         (do (method! method #{:get})
             {action ((if (= action :sessions) account/list-sessions account/list-credentials) s actor user-id)}))))))

(defn handler
  "Returns nil for unmatched paths. Responses are JSON, including confirmation
   models on GET; the host owns any HTML/UI. Writes require exact Origin except
   the unauthenticated native Runner start/poll endpoints (reject cookies there)."
  [s request]
  (let [uri (:uri request) admin (admin-route uri)]
    (when (or admin (contains? public-routes uri))
      (try
        (if admin
          (admin-response s request admin)
          (let [method (:request-method request) q (query (:query-string request))]
            (case uri
              "/api/auth/me"
              (do (method! method #{:get}) (response 200 (browser-identity! s request)))
              "/auth/methods"
              (do (method! method #{:get})
                  (response 200 {:github (boolean (:github-identity! s))
                                 :email (boolean (:send! s))}))
              "/auth/logout"
              (do (method! method #{:post}) (require-origin! s request)
                  (assoc-in (response 200 (account/logout! s (cookie-token request "server-session")))
                            [:headers "set-cookie"] (cookie s "server-session" "" 0)))
              "/auth/github/begin"
              (do (method! method #{:get})
                  (let [{:keys [state browser]} (account/oauth-begin! s (:return_to q))]
                    (-> (response 302 {})
                        (assoc-in [:headers "location"] (github/authorize-url s state))
                        (assoc-in [:headers "set-cookie"] (cookie s "server-oauth" browser (quot (:grant-ms s) 1000))))))
              "/auth/github/callback"
              (do (method! method #{:get})
                  ;; GitHub redirects the browser here, so answer with a redirect
                  ;; to the recorded return path instead of JSON.
                  (let [r (login-redirect-response
                           s (account/oauth-callback! s (:state q)
                                                      (cookie-token request "server-oauth") (:code q)))]
                    (update-in r [:headers "set-cookie"] vector (cookie s "server-oauth" "" 0))))
              "/auth/email/request"
              (do (method! method #{:post}) (require-origin! s request)
                  (let [{:keys [email return_to]} (input request)]
                    (response 202 (account/request-magic! s email return_to))))
              "/auth/email/verify"
              (do (method! method #{:get :post})
                  (if (= :get method)
                    ;; Repeating the GET must stay safe: the token is only
                    ;; consumed by the confirming POST.
                    (magic-link-page s (:token q))
                    (do (require-origin! s request)
                        (let [session (account/confirm-magic! s (:token (input request)))]
                          (if (form-request? request)
                            (login-redirect-response s session)
                            (login-response s session))))))
              "/runner/authorize"
              (do (method! method #{:get})
                  (runner-authorize-page s request (str/trim (or (:user_code q) ""))))
              "/runner/session/authorize"
              (do (method! method #{:get})
                  (desktop-session-page s request (:grant_code q)))
              "/api/runner/session/confirm"
              (do (method! method #{:post}) (require-origin! s request)
                  (let [result (account/desktop-session-confirm!
                                 s (:user_id (browser-identity! s request))
                                 (:grant_code (input request)))]
                    (if (form-request? request)
                      (html-page 200 "<p>登录已确认，可以回到 Runner 继续。</p>")
                      (response 200 result))))
              "/desktop/session/complete"
              (do (method! method #{:get})
                  {:status 200
                   :headers {"content-type" "text/html; charset=utf-8"
                             "cache-control" "no-store" "referrer-policy" "no-referrer"
                             "x-content-type-options" "nosniff"}
                   :body desktop-completion-page})
              "/api/desktop/session/complete"
              (do (method! method #{:post}) (require-origin! s request)
                  (let [redeem (or (:complete-handoff! s) (partial account/complete-handoff! s))]
                    (login-response s (redeem (:ticket (input request))))))
              "/api/runner/account"
              (do (method! method #{:post})
                  (when (seq (get-in request [:headers "cookie"])) (account/fail! 403 :native_request_required))
                  (response 200 (or (account/runner-account s (runner-token request))
                                    (account/fail! 401 :authentication_required))))
              "/api/runner/device/approve"
              (do (method! method #{:post}) (require-origin! s request)
                  (let [data (input request)
                        result (account/device-approve!
                                 s (:user_id (browser-identity! s request)) (:user_code data))]
                    (if (form-request? request)
                      (html-page 200 "<p>这台电脑已获授权，可以回到 Runner 继续。</p><p>This computer is approved. You can return to Runner.</p>")
                      (response 200 result))))
              (do (method! method #{:post})
                  (when (seq (get-in request [:headers "cookie"])) (account/fail! 403 :native_request_required))
                  (when (get-in request [:headers "origin"]) (require-origin! s request))
                  (let [data (input request)]
                    (response 200 (case uri
                                    "/api/runner/device/start" (account/device-start! s (:runner_id data))
                                    "/api/runner/device/poll" (account/device-poll! s (:device_code data))
                                    "/api/runner/session/start" (account/desktop-session-start! s (runner-token request))
                                    "/api/runner/session/poll" (account/desktop-session-poll! s (:grant_code data)))))))))
        (catch clojure.lang.ExceptionInfo e
          (let [{:keys [status code]} (ex-data e)]
            (response (or status 500) {:error {:code (name (or code :internal_error))}})))
        (catch IllegalArgumentException _ (response 400 {:error {:code "invalid_request"}}))
        (catch Exception _ (response 500 {:error {:code "internal_error"}}))))))
