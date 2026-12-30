(ns com.zihao.my-agent-missionary.desktop-portal-test
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.my-agent-missionary.desktop-portal :as portal]
            [com.zihao.my-agent-missionary.server :as server]))

(deftest only-local-owner-can-grant-and-revoke-proxied-sessions
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory "portal" (make-array java.nio.file.attribute.FileAttribute 0)))
        origin "http://127.0.0.1:3456"
        accounts (account/open! {:db-path (str (io/file dir "accounts.sqlite")) :origin origin})
        owner (account/local-start! accounts)
        login (account/complete-handoff! accounts (:handoff_ticket owner))
        request {:local-desktop? true :request-method :post :body "{\"enabled\":true}"
                 :headers {"host" "127.0.0.1:3456" "origin" origin "content-type" "application/json"
                           "cookie" (str "server-session=" (:token login))}}
        file (io/file dir "my-agent.portal.json")
        endpoint (atom nil)
        local (fn [req respond _]
                (is (not-any? (:headers req) ["x-portal-key" "x-portal-device" "authorization"]))
                (respond {:status 200 :headers {"set-cookie" "private"} :body (account/cookie-token req "desktop-session")}))]
    (try
      (with-redefs [server/listen! (fn [handler _ _] (reset! endpoint handler) (org.eclipse.jetty.server.Server.))]
        (let [{:keys [settings close!]} (portal/open! dir dir accounts owner origin local)]
          (try
            (is (= {"enabled" false} (json/read-str (:body (settings (assoc request :request-method :get))))))
            (doseq [bad [(dissoc request :local-desktop?) (update request :headers dissoc "cookie")
                         (update request :headers dissoc "origin") (assoc-in request [:headers "origin"] "https://foreign.invalid")]]
              (is (= 403 (:status (settings bad)))))
            (is (not (.exists file)))
            (is (= 200 (:status (settings request))))
            (let [secret (get (json/read-str (slurp file)) "proxyKey")
                  headers {"host" "127.0.0.1:3468" "origin" "http://127.0.0.1:3468"
                           "x-portal-key" secret "x-portal-device" (str "nodekey:" (apply str (repeat 64 "a")))
                           "cookie" "desktop-session=foreign" "authorization" "Bearer foreign"}
                  call (fn [uri h] (@endpoint {:uri uri :headers h :request-method :get} identity #(throw %)))
                  response (call "/api/flow" headers) token (:body response)]
              (is (= 200 (:status response)))
              (is (empty? (:headers response)))
              (is (= (:user_id owner) (:user_id (account/browser-identity accounts token))))
              (doseq [bad [(dissoc headers "origin") (dissoc headers "x-portal-device") (assoc headers "x-portal-key" "wrong")]]
                (is (= 403 (:status (call "/api/flow" bad)))))
              (is (= 403 (:status (call "/api/desktop/portal" headers))))
              (is (= 200 (:status (settings (assoc request :body "{\"enabled\":false}")))))
              (is (not (.exists file)))
              (is (nil? (account/browser-identity accounts token)))
              (is (some? (account/browser-identity accounts (:token login))))
              (is (= 403 (:status (call "/" headers)))))
            (finally (close!)))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))
