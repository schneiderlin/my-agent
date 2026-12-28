(ns my-agent-runner.credentials
  "Runner-only device authorization; no model or Codex credentials."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [jolt.http-client :as http]
            [my-agent-runner.logging :as log]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.windows :as windows]))

(defn server-url [url]
  (let [[_ scheme host port] (when (string? url)
                               (re-matches #"(https?)://(\[[0-9a-fA-F:]+\]|[a-zA-Z0-9.-]+)(:[0-9]+)?/?" url))]
    (when-not (and scheme
                   (or (= scheme "https") (contains? #{"localhost" "127.0.0.1" "[::1]"} host)))
      (throw (ex-info "--server must be an HTTPS origin (HTTP allowed only on loopback for development)"
                      {:code :invalid-server})))
    (str scheme "://" host port)))

(defn secure-dir! [dir]
  (when (fs/sym-link? dir) (throw (ex-info "Runner credential directory must not be a symlink" {})))
  (if platform/windows?
    (do (fs/create-dirs dir) (windows/secure-path! dir true))
    (do (fs/create-dirs dir {:posix-file-permissions "rwx------"})
        (fs/set-posix-file-permissions dir "rwx------"))))

(defn- secure-file! [path]
  (if platform/windows?
    (windows/secure-path! path false)
    (fs/set-posix-file-permissions path "rw-------")))

(defn- valid-account?
  [{:keys [identity_type identity_value]}]
  (and (contains? #{"email" "github" "account"} identity_type)
       (string? identity_value)
       (not (str/blank? identity_value))
       (not (re-find #"[\r\n]" identity_value))))

(defn load! [data-dir]
  (let [path (fs/path data-dir "credentials.json")]
    (when (fs/exists? path)
      (secure-dir! data-dir)
      (when (fs/sym-link? path) (throw (ex-info "Runner credentials must not be a symlink" {})))
      (secure-file! path)
      (let [{:keys [server runner_id token account] :as value}
            (try (json/read-str (slurp (str path)) :key-fn keyword)
                 (catch Exception _ (throw (ex-info "Cannot read Runner credentials; run login again" {}))))]
        (when-not (and (= server (server-url server))
                       (every? #(and (string? %) (not (str/blank? %)) (not (re-find #"[\r\n]" %)))
                               [runner_id token])
                       (or (nil? account) (valid-account? account)))
          (throw (ex-info "Invalid saved Runner credentials; run login again" {})))
        value))))

(defn save! [data-dir credentials]
  (secure-dir! data-dir)
  (let [temp (fs/create-temp-file (cond-> {:dir data-dir :prefix ".c-"}
                                  (not platform/windows?) (assoc :posix-file-permissions "rw-------")))]
    (try
      (secure-file! temp)
      (spit (str temp) (json/write-str credentials))
      (fs/move temp (fs/path data-dir "credentials.json") {:replace-existing true :atomic-move true})
      (finally (fs/delete-if-exists temp))))
  credentials)

(defn delete!
  [data-dir]
  (fs/delete-if-exists (fs/path data-dir "credentials.json"))
  nil)

(defn- post!
  ([server path body]
   (post! server path body nil))
  ([server path body token]
  ;; Never include an HTTP exception/body in diagnostics (it may contain tokens).
  (try
    (let [response (http/post (str server path)
                              (cond-> {:body (json/write-str body) :content-type :json
                               :throw-exceptions false :follow-redirects false
                               :conn-timeout 5000 :socket-timeout 10000}
                                token (assoc :headers {"Authorization" (str "Bearer " token)})))]
      {:status (:status response) :body (json/read-str (:body response) :key-fn keyword)})
    (catch InterruptedException error (throw error))
    (catch Exception error
      (throw (ex-info "Runner device authorization HTTP request failed"
                      {:code (if (re-find #"(?i)certificate|TLS|SSL" (or (ex-message error) ""))
                               :tls :network)}))))))

(defn- valid-secret?
  [value]
  (and (string? value)
       (not (str/blank? value))
       (not (re-find #"[\r\n]" value))))

(defn- server-uri?
  [server value path-prefix]
  (and (valid-secret? value)
       (str/starts-with? value (str server path-prefix))))

(defn account!
  [{:keys [server token]}]
  (let [{:keys [status body]} (post! (server-url server) "/api/runner/account" {} token)]
    (when-not (and (= 200 status) (valid-account? body))
      (throw (ex-info "Server rejected Runner account lookup" {})))
    body))

(defn- error-code
  "Stable server error code. Servers using the documented product envelope send
   {\"error\":{\"code\":\"...\"}}, older BAML host endpoints sent {\"error\":\"...\"}."
  [body]
  (let [error (:error body)]
    (cond (string? error) error
          (map? error) (or (:code error) (:error_code error))
          :else nil)))

(defn- poll-authorization!
  [{:keys [server path body interval expires-in success? on-poll-error]}]
  (let [deadline (+ (System/nanoTime) (* expires-in 1000000000))]
    (loop []
      (when (>= (System/nanoTime) deadline)
        (throw (ex-info "Runner authorization expired; start again" {:code :expired})))
      (Thread/sleep (* 1000 interval))
      (let [{:keys [status body]} (try (post! server path body)
                                      (catch InterruptedException error (throw error))
                                      (catch Exception _ {:status 503}))]
        (cond
          (>= status 500) (do
                            (log/log! :authorization-poll-retry)
                            (when on-poll-error (on-poll-error))
                            (recur))
          (and (= 202 status) (= "authorization_pending" (error-code body))) (recur)
          (and (= 200 status) (success? body)) body
          :else (throw (ex-info "Runner authorization was denied or expired; start again" {})))))))

(defn login!
  "Explicit login reauthorizes the existing ID on this Server. A different Server
   must use a separate data-dir, because execution sequences belong to its ID.
   The optional callback receives the validated browser authorization details."
  ([opts]
   (login! opts (fn [{:keys [verification_uri user_code]}]
                  (println "Authorize this Runner at" verification_uri "with code" user_code)
                  (flush))))
  ([{:keys [server data-dir on-poll-error known-runner-ids persist?]
     :or {persist? true}} on-authorization]
   (let [server (server-url server)
         saved (load! data-dir)]
     (log/log! :authorization-started)
     (when (and saved (not= server (:server saved)))
       (throw (ex-info "Saved Runner belongs to another Server; use a separate --data-dir" {})))
     (let [{:keys [status body]} (post! server "/api/runner/device/start"
                                       (if saved {:runner_id (:runner_id saved)}
                                         (cond-> {} (seq known-runner-ids)
                                           (assoc :known_runner_ids (vec known-runner-ids)))))
           {:keys [device_code user_code verification_uri verification_uri_complete
                   interval expires_in]} body]
       (when-not (and (= 200 status)
                      (every? valid-secret? [device_code user_code])
                      (= verification_uri (str server "/runner/authorize"))
                      (server-uri? server verification_uri_complete
                                   "/runner/authorize?user_code=")
                      (integer? interval) (pos? interval) (integer? expires_in) (pos? expires_in))
         (throw (ex-info "Server rejected Runner device authorization start" {})))
       (on-authorization (select-keys body [:user_code :verification_uri
                                            :verification_uri_complete :expires_in]))
       (let [{:keys [runner_id token account] :as delivery}
             (poll-authorization!
              {:server server
               :path "/api/runner/device/poll"
               :body {:device_code device_code}
               :interval interval
               :expires-in expires_in
               :on-poll-error on-poll-error
               :success? #(and (every? valid-secret? ((juxt :runner_id :token) %))
                               (valid-account? (:account %))
                               (server-uri? server (:desktop_completion_uri %)
                                            "/desktop/session/complete#"))})]
         (when-not (or (nil? saved) (= runner_id (:runner_id saved)))
           (throw (ex-info "Invalid Runner authorization response or changed Runner ID" {})))
         (let [value {:server server :runner_id runner_id :token token :account account}
               identity (if persist? (save! data-dir value) value)]
           (log/log! :authorization-completed)
           (assoc identity :desktop_completion_uri (:desktop_completion_uri delivery))))))))

(defn logout!
  [{:keys [server token]}]
  (let [{:keys [status]} (post! (server-url server) "/api/runner/account/logout" {} token)]
    (when-not (= 200 status)
      (throw (ex-info "Server rejected Runner account logout" {})))
    true))

(defn desktop-session!
  "Authorize a fresh browser session without rotating the saved Runner token."
  [{:keys [server data-dir on-poll-error]} on-authorization]
  (let [server (server-url server)
        {:keys [token] :as saved} (load! data-dir)]
    (when-not (and saved (= server (:server saved)))
      (throw (ex-info "Runner login is required before desktop sign-in" {})))
    (let [{:keys [status body]} (post! server "/api/runner/session/start" {} token)
          {:keys [grant_code user_code verification_uri verification_uri_complete
                  interval expires_in]} body]
      (when-not (and (= 200 status)
                     (every? valid-secret? [grant_code user_code])
                     (= verification_uri (str server "/runner/session/authorize"))
                     (server-uri? server verification_uri_complete
                                  "/runner/session/authorize?grant_code=")
                     (integer? interval) (pos? interval)
                     (integer? expires_in) (pos? expires_in))
        (throw (ex-info "Server rejected desktop sign-in start" {})))
      (on-authorization (select-keys body [:user_code :verification_uri
                                           :verification_uri_complete :expires_in]))
      (let [delivery
            (poll-authorization!
             {:server server
              :path "/api/runner/session/poll"
              :body {:grant_code grant_code}
              :interval interval
              :expires-in expires_in
              :on-poll-error on-poll-error
              :success? #(server-uri? server (:desktop_completion_uri %)
                                      "/desktop/session/complete#")})]
        (select-keys delivery [:desktop_completion_uri])))))

(defn ensure-login! [{:keys [server data-dir] :as opts}]
  (let [server (server-url server)]
    (if-let [saved (load! data-dir)]
      (if (= server (:server saved)) saved
        (throw (ex-info "Saved Runner belongs to another Server; use a separate --data-dir" {})))
      (login! opts))))
