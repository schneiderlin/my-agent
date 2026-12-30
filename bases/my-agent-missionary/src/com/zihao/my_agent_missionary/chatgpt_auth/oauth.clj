(ns com.zihao.my-agent-missionary.chatgpt-auth.oauth
  (:require [clojure.data.json :as json]
            [clojure.string :as str])
  (:import [java.net URI URLEncoder]
           [java.net.http HttpClient HttpRequest HttpRequest$BodyPublishers HttpResponse$BodyHandlers]
           [java.nio.charset StandardCharsets]
           [java.security KeyFactory MessageDigest SecureRandom Signature]
           [java.security.spec RSAPublicKeySpec]
           [java.time Duration Instant]
           [java.util Base64]))

(def issuer "https://auth.openai.com")
(def resource "https://api.openai.com/v1")
(def dynamic-client "dynamic_agent_client")
(def ^:private scopes "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct")
(def ^:private random (delay (SecureRandom.)))
(def ^:private http (delay (HttpClient/newHttpClient)))

(defn now [] (.getEpochSecond (Instant/now)))

(defn check! [ok error]
  (when-not ok (throw (ex-info (name error) {:error error}))))

(defn present? [x] (and (string? x) (not (str/blank? x))))

(defn- encode [bytes] (.encodeToString (.withoutPadding (Base64/getUrlEncoder)) bytes))
(defn- decode [^String s] (.decode (Base64/getUrlDecoder) s))
(defn- secret [] (encode (.generateSeed ^SecureRandom @random 32)))

(defn- form [params]
  (str/join "&" (for [[k v] params]
                  (str (name k) "=" (URLEncoder/encode ^String v StandardCharsets/UTF_8)))))

(defn attempt [host account redirect]
  (let [verifier (secret)
        challenge (.digest (MessageDigest/getInstance "SHA-256") (.getBytes ^String verifier StandardCharsets/US_ASCII))
        state (secret)
        nonce (secret)
        params (cond-> {:client_id (or (:client account) dynamic-client)
                        :ext_agent_host_id host :response_type "code" :redirect_uri redirect
                        :scope scopes :resource resource :nonce nonce :state state
                        :code_challenge (encode challenge) :code_challenge_method "S256"}
                 (nil? account) (assoc :agent_name_hint "My Agent Desktop")
                 (:id-token account) (assoc :id_token_hint (:id-token account))
                 (:email account) (assoc :login_hint (:email account))
                 (:needs-consent account) (assoc :prompt "consent"))]
    {:state state :nonce nonce :verifier verifier :redirect redirect
     :url (str issuer "/api/accounts/authorize?" (form params))}))

(defn- request [url params bearer]
  (try
    (let [builder (doto (HttpRequest/newBuilder (URI/create url)) (.timeout (Duration/ofSeconds 12)))
          _ (when bearer (.header builder "Authorization" (str "Bearer " bearer)))
          _ (when params
              (.header builder "Content-Type" "application/x-www-form-urlencoded")
              (.POST builder (HttpRequest$BodyPublishers/ofString (form params))))
          response (.send ^HttpClient @http (.build builder) (HttpResponse$BodyHandlers/ofString))]
      [(.statusCode response) (.body response)])
    (catch java.net.http.HttpTimeoutException _ (check! false :timeout))
    (catch java.net.UnknownHostException _ (check! false :dns))
    (catch java.net.ConnectException _ (check! false :connect))
    (catch javax.net.ssl.SSLException _ (check! false :tls))
    (catch java.io.IOException _ (check! false :network))))

(defn- parse-json [s]
  (try (json/read-str s :key-fn keyword)
       (catch Exception _ (check! false :invalid-response))))

(defn- http-error! [status error]
  (throw (ex-info (name error) {:error error :status-code status})))

(defn- fetch [url bearer]
  (let [[status body] (request url nil bearer)]
    (when-not (= 200 status) (http-error! status :request-failed))
    (parse-json body)))

(defn models [token]
  (let [rows (:models (fetch (str resource "/models") token))]
    (check! (vector? rows) :invalid-response)
    (filterv #(= "list" (:visibility %)) rows)))

(defn- discovery []
  (let [doc (fetch (str issuer "/.well-known/openid-configuration") nil)]
    (check! (and (= issuer (:issuer doc))
                 (some #{"RS256"} (:id_token_signing_alg_values_supported doc))) :invalid-discovery)
    doc))

(defn- endpoint [key]
  (let [url (key (discovery))]
    (check! (and (string? url) (str/starts-with? url (str issuer "/"))) :invalid-discovery)
    url))

(defn revoke! [{:keys [client refresh]}]
  (let [send! #(first (request (endpoint :revocation_endpoint)
                               {:token refresh :token_type_hint "refresh_token" :client_id client} nil))
        initial (try (send!) (catch Exception _ nil))
        status (if (or (nil? initial) (>= initial 500)) (do (Thread/sleep 250) (send!)) initial)]
    (when-not (= 200 status) (http-error! status :revocation-unconfirmed))))

(defn- signing-key [kid]
  (let [keys (:keys (fetch (endpoint :jwks_uri) nil))
        {:keys [n e]} (some #(when (and (= kid (:kid %)) (= "RSA" (:kty %))
                                        (= "sig" (:use % "sig")) (= "RS256" (:alg % "RS256"))) %) keys)]
    (check! (and n e) :invalid-identity)
    (.generatePublic (KeyFactory/getInstance "RSA")
                     (RSAPublicKeySpec. (BigInteger. 1 (decode n)) (BigInteger. 1 (decode e))))))

(defn- jwt-json [part] (parse-json (String. ^bytes (decode part) StandardCharsets/UTF_8)))

(defn- identity! [jwt client nonce refresh?]
  (try
    (let [[header payload sig :as parts] (str/split jwt #"\." -1)
          {:keys [alg kid crit]} (jwt-json header)
          verifier (Signature/getInstance "SHA256withRSA")]
      (check! (and (= 3 (count parts)) (= "RS256" alg) (present? kid) (nil? crit)) :invalid-identity)
      (.initVerify verifier ^java.security.PublicKey (signing-key kid))
      (.update verifier (.getBytes (str header "." payload) StandardCharsets/US_ASCII))
      (check! (.verify verifier ^bytes (decode sig)) :invalid-identity)
      (let [{:keys [iss sub aud azp exp nbf iat email] :as claims} (jwt-json payload)
            t (now)]
        (check! (and (= issuer iss) (present? sub)
                     (or (= client aud) (= [client] aud)
                         (and (vector? aud) (some #{client} aud) (= client azp)))
                     (or (nil? azp) (= client azp))
                     (integer? exp) (< t exp) (or (nil? nbf) (<= nbf t))
                     (or (nil? iat) (<= iat (+ t 60)))
                     (or (and refresh? (not (contains? claims :nonce)))
                         (= nonce (:nonce claims)))) :invalid-identity)
        (cond-> {:subject sub :id-token jwt} (present? email) (assoc :email email))))
    (catch clojure.lang.ExceptionInfo e (throw e))
    (catch Exception _ (check! false :invalid-identity))))

(def ^:private terminal-errors
  #{"invalid_grant" "invalid_refresh_token" "token_expired" "refresh_token_expired"
    "refresh_token_invalidated" "refresh_token_reused"})

(defn- grant [client params]
  (let [[status body] (request (str issuer "/api/accounts/oauth/token")
                               (assoc params :client_id client :resource resource) nil)
        ;; Gateways can return HTML or an empty body. Preserve the HTTP failure.
        result (try (parse-json body)
                    (catch clojure.lang.ExceptionInfo _
                      (http-error! status (if (= 200 status) :invalid-response :token-request-failed))))
        error (:error result)
        code (if (map? error) (:code error) error)]
    (when (or (not= 200 status) error)
      (http-error! status (if (and (not (#{408 429} status)) (< status 500) (terminal-errors code))
                            :invalid-grant :token-request-failed)))
    result))

(defn- credentials [client account nonce response refresh?]
  (let [{:keys [access_token refresh_token token_type id_token expires_in scope]} response
        identity (when (or (not refresh?) (contains? response :id_token))
                   (identity! id_token client nonce refresh?))
        granted (if (and refresh? (not (contains? response :scope))) (:scopes account)
                    (when (string? scope) (str/split scope #" +")))
        enabled? (every? (set granted) ["resource.invoke" "chatgpt.tokens.use.direct"])]
    (check! (or (nil? account) (nil? identity) (= (:subject account) (:subject identity))) :wrong-account)
    (check! (and (some present? granted) (present? access_token)
                 (string? token_type) (= "bearer" (str/lower-case token_type))
                 (integer? expires_in) (pos? expires_in)
                 (or (nil? refresh_token) (present? refresh_token))
                 (or (not enabled?) (present? refresh_token))) :invalid-grant-response)
    (merge account identity
           {:client client :nonce nonce :scopes granted :needs-consent (not enabled?)
            :access access_token :refresh refresh_token :expires (+ (now) expires_in)})))

(defn exchange [account client {:keys [nonce verifier redirect]} code]
  (credentials client account nonce
               (grant client {:grant_type "authorization_code" :code code :code_verifier verifier
                              :redirect_uri redirect}) false))

(defn refresh! [{:keys [client nonce refresh] :as account}]
  (credentials client account nonce
               (grant client {:grant_type "refresh_token" :refresh_token refresh}) true))
