(ns com.zihao.my-agent-missionary.desktop-tailnet
  "Optional loopback Serve ingress. Only the local owner edits tailnet.edn."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-account.interface :as account])
  (:import [org.eclipse.jetty.http QuotedQualityCSV]))

(def ^:private immutable "private, max-age=31536000, immutable")

(defn- asset-response [web name request]
  (let [accepted (doto (QuotedQualityCSV. (java.util.List/of "gzip" "identity"))
                   (.addValue (str/lower-case (get-in request [:headers "accept-encoding"] ""))))
        gzip? (= "gzip" (some #{"gzip" "identity"} (.getValues accepted)))
        file (io/file web (str name (when gzip? ".gz")))
        etag (str "W/\"" name "\"")
        headers {"vary" "Accept-Encoding" "cache-control" immutable "etag" etag}]
    (cond
      (not (.isFile file)) {:status 404 :body ""}
      (= etag (get-in request [:headers "if-none-match"])) {:status 304 :headers headers}
      :else {:status 200 :body file
             :headers (cond-> (assoc headers "content-length" (str (.length file))
                                     "content-type" (if (str/ends-with? name ".css")
                                                      "text/css; charset=utf-8" "text/javascript; charset=utf-8"))
                        gzip? (assoc "content-encoding" "gzip"))})))

(defn- web-response [web manifest uri request]
  (when (and web (#{:get :head} (:request-method request)))
    (cond
      (= uri "/_web/version")
      {:status 200 :headers {"cache-control" "no-store" "content-type" "text/plain"}
       :body (get manifest "version" "")}
      (str/starts-with? uri "/_web/")
      (if-let [[_ name] (re-matches #"/_web/([a-f0-9]{24}\.(?:js|css))" uri)]
        (asset-response web name request)
        {:status 404 :body ""})
      (get-in manifest ["assets" uri])
      {:status 302 :headers {"cache-control" "no-store" "location" (str "/_web/" (get-in manifest ["assets" uri]))}}
      (str/starts-with? uri "/js/my-agent-web-rf2/") {:status 404 :body ""})))

(defn- shell-response [web manifest uri {:keys [status body] :as response}]
  (cond
    (not (and web (= 200 status) (instance? java.io.File body))) response
    (re-matches #"/fonts/[a-z0-9-]+/[a-f0-9]{20}\.woff2" uri)
    (assoc-in response [:headers "cache-control"] immutable)
    (and (= "index.html" (.getName ^java.io.File body))
         (not (str/starts-with? uri "/articles")) (not (str/starts-with? uri "/api/")))
    (if-let [html (get manifest "html")]
      {:status 200 :headers {"cache-control" "private, no-cache" "content-type" "text/html; charset=utf-8"} :body html}
      {:status 503 :headers {"retry-after" "5" "cache-control" "no-store"} :body "Preparing My Agent…"})
    :else response))

(defn remote-handler [{:keys [web release]} external origin authenticate local]
    (fn [{:keys [headers request-method] :as request} respond raise]
      (let [source (get headers "origin")
            uri (:uri request)]
        (if-let [token (and uri
                 (or (= external source)
                     (and (nil? source) (#{:get :head} request-method)
                          (not= uri "/api/flow") (not (contains? headers "upgrade"))))
                 (not-any? #(str/starts-with? uri %)
                           ["/api/runner/" "/api/desktop/" "/desktop/" "/runner/" "/lite" "/api/admin/" "/admin"])
                 (or (not (str/starts-with? uri "/auth/")) (= uri "/auth/methods"))
                 (authenticate headers))]
          ;; Never send the internal session to the phone or accept its cookies.
          (let [manifest (some-> release deref)]
            (if-let [asset (web-response web manifest uri request)]
              (respond asset)
              (local (assoc (dissoc request :cookies :session :local-desktop?) :uri uri :web-release release :headers
                            (-> headers (dissoc "authorization" "tailscale-user-login" "x-portal-key" "x-portal-device")
                                (assoc "origin" origin "cookie" (str "desktop-session=" token))))
                     #(respond (shell-response web manifest uri
                                               (update % :headers (fn [h] (into {} (remove (fn [[k _]] (= "set-cookie" (str/lower-case k)))) h))))) raise)))
          (respond {:status 403 :body ""})))))

(defn handler [{:keys [host proxy-key] :as config} origin session-token local]
  (let [prefix (str "/" proxy-key "/")
        authenticate (fn [headers]
                       (when (and (= "https" (get headers "x-forwarded-proto"))
                                  (= host (get headers "x-forwarded-host"))
                                  (not (contains? headers "tailscale-funnel-request")))
                         (session-token (get headers "tailscale-user-login"))))
        remote (remote-handler config (str "https://" host) origin authenticate local)]
    (fn [{:keys [uri] :as request} respond raise]
      ;; Serve prepends the private backend path, including for WS upgrades.
      (if (str/starts-with? uri prefix)
        (remote (assoc request :uri (subs uri (dec (count prefix)))) respond raise)
        (respond {:status 403 :body ""})))))

(defn web-assets []
  (when-let [web (System/getenv "MY_AGENT_TAILNET_WEB")]
    (let [release (atom nil)
          refresh! (fn []
                     (try
                       (let [next (json/read-str (slurp (io/file web "current.json") :encoding "UTF-8"))]
                         (when (not= (get next "version") (get @release "version"))
                           (reset! release next)))
                       (catch Exception _ nil)))]
      (refresh!)
      {:web web :release release :refresh! refresh!})))

(defn- valid-login? [login]
  (and (string? login) (re-matches #"[^\s,\p{Cntrl}]{1,256}" login)))

(defn- configuration [file]
  (try
    (let [{:keys [host login logins proxy-key] :as config} (edn/read-string (slurp file :encoding "UTF-8"))]
      (when (and (string? host) (re-matches #"[a-z0-9-]+\.[a-z0-9-]+\.ts\.net" host)
                 (string? proxy-key) (re-matches #"[a-f0-9]{64}" proxy-key)
                 (if (contains? config :login)
                   (and (or (= "Mac OS X" (System/getProperty "os.name"))
                            (= "1" (System/getenv "MY_AGENT_DESKTOP_DEVCTL")))
                        (not (contains? config :logins)) (valid-login? login))
                   (and (set? logins) (every? valid-login? logins))))
        config))
    (catch Exception _ nil)))

(defn configured-handler [dir accounts runner-token origin local]
  (let [file (io/file (.getParentFile (io/file dir)) "tailnet.edn")]
    (when-let [{:keys [login] :as initial} (configuration file)]
      (let [sessions (atom {})
            revoke! (fn [name]
                      (account/logout! accounts (:token (get @sessions name)))
                      (swap! sessions dissoc name))
            refresh! (fn []
                       (let [current (configuration file)
                             allowed (when (= (dissoc initial :logins) (dissoc current :logins))
                                       (if login #{login} (:logins current)))]
                         (doseq [name (keys @sessions) :when (not (contains? allowed name))]
                           (revoke! name))
                         allowed))
            issue! (fn [name]
                     (if login
                       (let [grant (account/local-handoff! accounts runner-token)]
                         (account/complete-handoff! accounts (:handoff_ticket grant)))
                       (account/local-tailnet-session! accounts runner-token name)))
            token (fn [name]
                    (locking sessions
                      (when (and (valid-login? name) (contains? (refresh!) name))
                        (when (<= (get-in @sessions [name :expires_at] 0) (System/currentTimeMillis))
                          (swap! sessions assoc name (issue! name)))
                        (get-in @sessions [name :token]))))
            assets (web-assets)
            ;; A quiet WebSocket must be revoked even without another HTTP request.
            watcher (future (loop [] (Thread/sleep 1000)
                              (locking sessions (refresh!)) (when-let [read! (:refresh! assets)] (read!)) (recur)))]
        {:handler (handler (merge initial assets) origin token local)
         :close! (fn [] (future-cancel watcher)
                   (locking sessions (doseq [name (keys @sessions)] (revoke! name))))}))))
