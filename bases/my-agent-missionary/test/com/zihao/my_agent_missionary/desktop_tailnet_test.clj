(ns com.zihao.my-agent-missionary.desktop-tailnet-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.my-agent-missionary.desktop-tailnet :as tailnet]))

(deftest serve-is-the-only-source-of-browser-identity
  (let [host "desktop.example.ts.net"
        origin (str "https://" host)
        local "http://127.0.0.1:3456"
        issued (atom 0)
        handle (tailnet/handler {:host host :proxy-key "private"} local
                               #(when (= % "owner@example.org") (swap! issued inc) "internal")
                               (fn [request respond _]
                                 (respond {:status 200 :headers {"set-cookie" "private"}
                                           :body (select-keys (:headers request) ["cookie" "origin" "authorization"])})))
        headers {"x-forwarded-host" host "x-forwarded-proto" "https"
                 "tailscale-user-login" "owner@example.org"}
        call (fn [method uri extra]
               (handle {:uri (str "/private" uri) :request-method method :headers (merge headers extra)} identity #(throw %)))]
    (is (= 403 (:status (handle {:uri "/" :request-method :get :headers headers} identity #(throw %)))))
    (doseq [changes [{"tailscale-user-login" nil} {"tailscale-user-login" "guest@example.org"}
                     {"x-forwarded-host" "other.example.ts.net"} {"x-forwarded-proto" "http"}
                     {"tailscale-funnel-request" "?1"} {"origin" "https://evil.example"}]]
      (is (= 403 (:status (call :get "/" changes)))))
    (is (= 403 (:status (call :post "/api/sessions" {}))))
    (is (= 403 (:status (call :get "/api/flow" {"upgrade" "websocket"}))))
    (is (= 403 (:status (call :get "/api/runner/ws" {"origin" origin}))))
    (is (zero? @issued))
    (is (= 200 (:status (call :get "/" {}))))
    (doseq [[method path] [[:post "/api/sessions"] [:get "/api/flow"]]]
      (is (= {:status 200 :headers {} :body {"cookie" "desktop-session=internal" "origin" local}}
             (call method path {"origin" origin "cookie" "desktop-session=foreign" "authorization" "Bearer foreign"}))))))

(deftest only-authenticated-versioned-assets-are-immutable
  (let [web (.toFile (java.nio.file.Files/createTempDirectory "tailnet-web" (make-array java.nio.file.attribute.FileAttribute 0)))
        name "abcdef123456abcdef123456.css"
        url (str "/_web/" name)
        release (atom {"version" "v1" "html" "first"})
        handle (tailnet/handler {:host "test.ts.net" :proxy-key "p" :web web :release release}
                                "http://localhost" #(when (= "owner" %) "token")
                                (fn [req respond _]
                                  (respond {:status 200 :body (io/file web (if (= "/app" (:uri req)) "index.html" "private.css"))})))
        get! (fn [path headers]
               (handle {:uri (str "/p" path) :request-method :get
                        :headers (merge {"x-forwarded-host" "test.ts.net" "x-forwarded-proto" "https"
                                         "tailscale-user-login" "owner"} headers)} identity #(throw %)))]
    (try
      (spit (io/file web name) "plain")
      (spit (io/file web (str name ".gz")) "compressed")
      (is (= 403 (:status (get! url {"tailscale-user-login" "guest"}))))
      (is (= 404 (:status (get! "/_web/../current.json" {}))))
      (is (= 404 (:status (get! "/js/my-agent-web-rf2/main.js" {}))))
      (is (nil? (get-in (get! "/api/private.css" {}) [:headers "cache-control"])))
      (let [{:keys [headers body]} (get! url {"accept-encoding" "br,gzip"})]
        (is (= "compressed" (slurp body)))
        (is (= "gzip" (get headers "content-encoding")))
        (is (= "private, max-age=31536000, immutable" (get headers "cache-control")))
        (is (= 304 (:status (get! url {"if-none-match" (get headers "etag")})))))
      (is (= "plain" (slurp (:body (get! url {"accept-encoding" "gzip;q=0"})))))
      (is (= "first" (:body (get! "/app" {}))))
      (reset! release {"version" "v2" "html" "second"})
      (is (= "second" (:body (get! "/app" {}))))
      (is (= "v2" (:body (get! "/_web/version" {}))))
      (finally (doseq [f (reverse (file-seq web))] (io/delete-file f))))))

(deftest admission-is-explicit-and-revocation-invalidates-existing-sessions
  (let [root (.toFile (java.nio.file.Files/createTempDirectory "serve-test" (make-array java.nio.file.attribute.FileAttribute 0)))
        dir (io/file root "server") file (io/file root "tailnet.edn")
        origin "http://127.0.0.1:3456" host "host.example.ts.net" key (apply str (repeat 64 "a"))
        config {:host host :proxy-key key}
        login "guest@example.org"
        request {:uri (str "/" key "/api/auth/me") :request-method :get
                 :headers {"x-forwarded-host" host "x-forwarded-proto" "https" "tailscale-user-login" login}}]
    (try
      (let [accounts (account/open! {:db-path (str (io/file root "accounts.sqlite")) :origin origin})
            owner (account/local-start! accounts)
            start #(tailnet/configured-handler dir accounts (:token owner) origin
                     (fn [req respond _] (respond {:status 200 :body (account/cookie-token req "desktop-session")})))]
        (is (nil? (start)))
        (spit file (pr-str (assoc config :login login :logins #{login})))
        (is (nil? (start)))
        (spit file (pr-str (assoc config :logins #{login})))
        (let [{:keys [handler close!]} (start)
              call #(handler request identity (fn [e] (throw e)))]
          (try
            (let [token (:body (call)) user (account/browser-identity accounts token)]
              (is (= "user" (:role user)))
              (is (not= (:user_id owner) (:user_id user)))
              (spit file "{")
              (is (= 403 (:status (call))))
              (is (nil? (account/browser-identity accounts token)))
              (spit file (pr-str (assoc config :logins #{login})))
              (is (= (:user_id user) (:user_id (account/browser-identity accounts (:body (call)))))))
            (finally (close!)))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
