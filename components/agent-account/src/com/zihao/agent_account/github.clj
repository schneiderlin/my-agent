(ns com.zihao.agent-account.github
  "JDK HTTPS GitHub OAuth adapter; no BAML dependency or email-based merging."
  (:require [clojure.data.json :as json]
            [clojure.string :as str])
  (:import [java.net URI URLEncoder]
           [java.net.http HttpClient HttpRequest HttpRequest$BodyPublishers HttpResponse$BodyHandlers]
           [java.time Duration]))

(defn form-encode [pairs]
  (str/join "&" (map (fn [[k v]] (str (URLEncoder/encode (name k) "UTF-8") "="
                                      (URLEncoder/encode (str v) "UTF-8"))) pairs)))
(defn authorize-url [{:keys [origin client-id]} state]
  (str "https://github.com/login/oauth/authorize?"
       (form-encode {:client_id client-id :redirect_uri (str origin "/auth/github/callback")
                     :state state :scope ""})))
(defn adapter
  "Returns code -> GitHub numeric ID. Host supplies :origin :client-id
   :client-secret. HTTP redirects are disabled by JDK default. Never logs bodies."
  [{:keys [origin client-id client-secret]}]
  (when-not (every? #(and (string? %) (seq %)) [origin client-id client-secret])
    (throw (ex-info "Missing GitHub configuration" {:code :invalid_configuration})))
  (let [client (-> (HttpClient/newBuilder) (.connectTimeout (Duration/ofSeconds 10)) .build)
        send-json (fn [request]
                    (let [r (.send client request (HttpResponse$BodyHandlers/ofString))]
                      (when-not (= 200 (.statusCode r))
                        (throw (ex-info "GitHub request failed" {:code :github_exchange_failed})))
                      (json/read-str (.body r))))]
    (fn [code]
      (let [exchange (-> (HttpRequest/newBuilder (URI. "https://github.com/login/oauth/access_token"))
                         (.timeout (Duration/ofSeconds 20))
                         (.header "Accept" "application/json")
                         (.header "Content-Type" "application/x-www-form-urlencoded")
                         (.POST (HttpRequest$BodyPublishers/ofString
                                 (form-encode {:client_id client-id :client_secret client-secret
                                               :code code :redirect_uri (str origin "/auth/github/callback")})))
                         .build)
            token (get (send-json exchange) "access_token")]
        (when-not (and (string? token) (seq token))
          (throw (ex-info "GitHub token missing" {:code :github_exchange_failed})))
        (let [identity (send-json (-> (HttpRequest/newBuilder (URI. "https://api.github.com/user"))
                                     (.timeout (Duration/ofSeconds 20))
                                     (.header "Accept" "application/vnd.github+json")
                                     (.header "User-Agent" "missionary-account")
                                     (.header "X-GitHub-Api-Version" "2022-11-28")
                                     (.header "Authorization" (str "Bearer " token))
                                     .GET .build))
              github-id (get identity "id")]
          (when-not (and (integer? github-id) (pos? github-id))
            (throw (ex-info "GitHub ID missing" {:code :github_exchange_failed})))
          (str github-id))))))
