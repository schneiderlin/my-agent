(ns com.zihao.my-agent-missionary.chatgpt-auth-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.desktop-plan :as plan]
            [com.zihao.my-agent-missionary.chatgpt-auth :as auth]
            [com.zihao.my-agent-missionary.chatgpt-auth.oauth :as oauth])
  (:import [java.net URI URLDecoder]
           [java.nio.file Files]
           [java.nio.file.attribute FileAttribute PosixFilePermissions]
           [java.security KeyPairGenerator MessageDigest Signature]
           [java.util Base64]))

(def ^:private keypair (delay (.generateKeyPair (KeyPairGenerator/getInstance "RSA"))))
(defn- encode [bs] (.encodeToString (.withoutPadding (Base64/getUrlEncoder)) bs))

(defn- signed [claims]
  (let [body (str/join "." (map #(encode (.getBytes (json/write-str %) "UTF-8"))
                                [{:kid "test" :alg "RS256"} claims]))
        signer (doto (Signature/getInstance "SHA256withRSA")
                 (.initSign (.getPrivate @keypair)) (.update (.getBytes body "UTF-8")))]
    (str body "." (encode (.sign signer)))))

(defn- begin [s id]
  (let [uri (URI/create (auth/authorize! s id))]
    (into {} (for [field (str/split (.getRawQuery uri) #"&")
                   :let [[k v] (str/split field #"=" 2)]]
               [(keyword k) (URLDecoder/decode v "UTF-8")]))))

(defn- callback [{:keys [redirect_uri state]} query]
  (let [conn (.openConnection (.toURL (URI/create (str redirect_uri "?state=" state "&" query))))]
    (.setReadTimeout conn 5000)
    (try (.getResponseCode conn) (finally (.disconnect conn)))))

(defn- ok [data] [200 (json/write-str data)])

(defn- provider [grant url params bearer]
  (case (.getPath (URI/create url))
    "/.well-known/openid-configuration"
    (ok {:issuer oauth/issuer :id_token_signing_alg_values_supported ["RS256"]
         :jwks_uri (str oauth/issuer "/keys") :revocation_endpoint (str oauth/issuer "/end")})
    "/keys" (let [key (.getPublic @keypair)]
              (ok {:keys [{:kid "test" :kty "RSA" :e (encode (.toByteArray (.getPublicExponent key)))
                           :n (encode (.toByteArray (.getModulus key)))}]}))
    "/v1/models" (if (#{"access-a" "access-b"} bearer)
                   (ok {:models [{:slug "z" :display_name "Zed" :visibility "list" :extra 42
                                  :input_modalities ["text" "image"]
                                  :supported_reasoning_levels [{:effort "low"} {:effort "medium"} {:effort "persistent"}]
                                  :default_reasoning_level "medium"} {:visibility "hide"}
                                 {:slug "a" :visibility "list"}]}) [401 ""])
    ("/api/accounts/oauth/token" "/end") (grant params)))

(defn- with-service [f]
  (let [dir (Files/createTempDirectory "test-auth" (make-array FileAttribute 0))
        s (auth/service dir)
        grant (atom nil)]
    (try
      (with-redefs-fn {#'oauth/request #(provider @grant %1 %2 %3)} #(f s grant dir))
      (finally
        (auth/close! s)
        (doseq [file (reverse (file-seq (.toFile dir)))] (Files/delete (.toPath file)))))))

(defn- tokens [attempt client overrides]
  {:id_token (signed (merge {:iss oauth/issuer :aud client :sub "same-sub" :email "same@example.com"
                             :exp (+ 600 (oauth/now)) :nonce (:nonce attempt)} overrides))
   :scope (:scope attempt) :token_type "Bearer" :access_token (str "access-" client)
   :refresh_token (str "refresh-" client) :expires_in 3600})

(defn- register! [s grant client]
  (let [attempt (begin s nil)
        exchange (promise)]
    (reset! grant (fn [params] (deliver exchange params) (ok (tokens attempt client {}))))
    (is (= 400 (callback (assoc attempt :state "wrong") "code=no")))
    (is (not (realized? exchange)))
    (callback attempt (str "code=good&client_id=" client))
    (let [{:keys [code_verifier redirect_uri client_id]} (deref exchange 1000 nil)]
      (is (= [client (:redirect_uri attempt)] [client_id redirect_uri]))
      (is (= (:code_challenge attempt)
             (encode (.digest (MessageDigest/getInstance "SHA-256") (.getBytes code_verifier "UTF-8"))))))
    (is (nil? (:error (auth/status s))))
    (:id (last (:accounts (auth/status s))))))

(defn- await-command! [p op id]
  (let [done (promise)]
    (add-watch (:state p) ::finished
               (fn [_ _ prev next] (when (and (:working prev) (not (:working next))) (deliver done true))))
    (try
      (plan/command! p {:op op :id id})
      (is (true? (deref done 2000 false)))
      (plan/command! p {:op "status"})
      (finally (remove-watch (:state p) ::finished)))))

(deftest failed-initial-catalog-can-be-refreshed-without-reauthorizing
  (with-service
    (fn [s grant dir]
      (let [attempt (begin s nil)]
        (reset! grant (constantly (ok (tokens attempt "a" {}))))
        (with-redefs [oauth/models (constantly [])]
          (callback attempt "code=good&client_id=a"))
        (is (= :no-models (:error (auth/status s))))
        (auth/close! s)
        (let [p (plan/open! dir)]
          (try
            (let [account (first (:accounts (plan/command! p {:op "status"})))]
              (is (:connected account))
              (is (empty? (:models account)))
              (is (= "Zed" (get-in (await-command! p "refresh" (:id account)) [:accounts 0 :models 0 :name])))
              (is (:url (plan/command! p {:op "authorize"})))
              (is (nil? (:url (plan/command! p {:op "status"}))))
              (is (false? (:pending (plan/command! p {:op "cancel"})))))
            (finally (plan/close! p))))))))

(deftest simultaneous-registrations-survive-restart
  (with-service
    (fn [s grant dir]
      (let [a (register! s grant "a") b (register! s grant "b")
            _ (auth/close! s)
            p (with-redefs [oauth/models (fn [_] (throw (AssertionError. "network on startup")))]
                (plan/open! dir))
            stored (models/service (str (.resolve dir "models.sqlite")))
            catalogue (merge stored (select-keys p [:chatgpt-models :chatgpt-token!]))
            choices #(models/list-models catalogue "local")
            resolve! #(models/resolve-config catalogue "local" (:id %) nil)]
        (try
          (is (empty? (choices)))
          (reset! (:owner p) "local")
          (is (= ["z" "a" "z" "a"] (mapv :remote-model (choices))))
          (is (apply distinct? (map :id (choices))))
          (is (= ["Zed" "a" "Zed" "a"] (mapv :name (choices))))
          (is (= [true false] (mapv (comp :supports-images resolve!) (take 2 (choices)))))
          (is (= ["low" "medium" "persistent"] (:effort-options (first (choices)))))
          (is (= "medium" (:effort (resolve! (first (choices))))))
          (is (= "persistent" (:effort (models/resolve-config catalogue "local" (:id (first (choices))) "persistent"))))
          (is (nil? (:effort (resolve! (second (choices))))))
          (is (thrown? Exception (models/resolve-config catalogue "local" (:id (second (choices))) "medium")))
          (is (not (str/includes? (Files/readString (.resolve dir "credentials.json")) "extra")))
          (is (empty? (models/list-models catalogue "other")))
          (is (empty? (models/list-models stored "local")))
          (let [model (nth (choices) 2) frozen (resolve! model)
                first-config (resolve! (first (choices)))
                custom (models/create-provider! catalogue "local"
                         {:name "ChatGPT" :protocol :openai-responses :base-url "https://api.openai.com/v1"}
                         "custom-key" (dissoc model :id :provider-id :protocol :provider-label :provider-source))
                key-config (resolve! (first (:models custom)))
                token! (:chatgpt-token! catalogue)]
            (is (= :chatgpt-plan (:provider-source frozen)))
            (is (not (str/includes? (pr-str frozen) "access-b")))
            (is (nil? (:provider-source key-config)))
            (is (= "custom-key" (models/current-credential catalogue "local" (:provider-id key-config))))
            (is (thrown? Exception (token! "local" key-config)))
            (is (= "access-b" (token! "local" frozen)))
            (is (thrown? Exception (token! "other" frozen)))
            (is (thrown? Exception (token! "local" (assoc frozen :collaboration {:kind :server}))))
            (is (thrown? Exception (token! "local" (assoc frozen :remote-model "a"))))
            (is (= (str "chatgpt-plan:" b) (:provider-id frozen)))
            (is (thrown? Exception (token! "local" (assoc frozen :provider-id (:provider-id first-config)))))
            (is (= "access-a" (token! "local" first-config)))
            (let [reply (plan/command! p {:op "rename" :id b :label " Office "})
                  account (second (:accounts reply))]
              (is (= #{:accounts :pending} (set (keys reply))))
              (is (= #{:id :label :email :connected :models} (set (keys account))))
              (is (= "Office" (:label account) (get-in account [:models 0 :provider-label])))
              (is (= :invalid-label (:error (plan/command! p {:op "rename" :id (:id (first (:accounts reply))) :label " Office "}))))
              (is (= (:id model) (get-in account [:models 0 :id])))
              (is (not (re-find #"access-b|refresh-b|id-token" (pr-str reply)))))
            (with-redefs [oauth/models (constantly [])]
              (is (= :no-models (:error (await-command! p "refresh" b)))))
            (is (= "access-b" (token! "local" frozen)))
            (reset! grant (constantly [200 ""]))
            (await-command! p "sign-out" b)
            (is (thrown? Exception (resolve! model)))
            (is (thrown? Exception (token! "local" frozen)))
            (is (= "access-a" (token! "local" first-config)))
            (is (= (str "chatgpt-plan:" a) (:provider-id first-config))))
          (finally (plan/close! p)))))))

(deftest independent-registrations
  (with-service
    (fn [s grant dir]
      (let [a (register! s grant "a")
            b (register! s grant "b")
            file (.resolve dir "credentials.json")
            host (:ext_agent_host_id (begin s b))]
        (is (apply distinct? (map :label (:accounts (auth/status s)))))
        (is (= "access-a" (auth/access-token! s a)))
        (auth/cancel! s)
        (is (false? (:pending (auth/status s))))
        (is (= ["z" "a"] (mapv :slug (get-in (auth/status s) [:accounts 0 :models]))))
        (let [revocations (atom [])]
          (reset! grant (fn [params] (swap! revocations conj params) [503 ""]))
          (auth/sign-out! s a)
          (is (= (repeat 2 {:token "refresh-a" :token_type_hint "refresh_token" :client_id "a"}) @revocations))
          (is (= :revocation-unconfirmed (:error (auth/status s)))))
        (is (= [false true] (mapv :connected (:accounts (auth/status s)))))
        (is (not (re-find #"access-a|refresh-a" (Files/readString file))))
        (when (= "/" java.io.File/separator)
          (is (= "rw-------" (PosixFilePermissions/toString (Files/getPosixFilePermissions file (make-array java.nio.file.LinkOption 0))))))
        (auth/close! s)
        (let [reopened (auth/service dir)]
          (try
            (is (= "access-b" (auth/access-token! reopened b)))
            (let [attempt (begin reopened a)]
              (is (= [host "a" nil nil] ((juxt :ext_agent_host_id :client_id :id_token_hint :agent_name_hint) attempt)))
              (reset! grant (constantly (ok (tokens attempt "a" {}))))
              (callback attempt "code=return")
              (is (= "access-a" (auth/access-token! reopened a))))
            (finally (auth/close! reopened))))))))

(deftest untrusted-returns-cannot-replace-session
  (with-service
    (fn [s grant _]
      (let [a (register! s grant "a")]
        (doseq [claims [{:nonce "wrong"} {:aud "b"} {:iss "other"} {:exp 0} {:sub "other"} :bad-signature]]
          (testing (str claims)
            (let [attempt (begin s a)
                  response (if (map? claims) (tokens attempt "a" claims)
                               (update (tokens attempt "a" {}) :id_token str "AA"))]
              (reset! grant (constantly (ok (assoc response :access_token "wrong"))))
              (callback attempt "code=return")
              (is (#{:wrong-account :invalid-identity} (:error (auth/status s))))
              (is (= "access-a" (auth/access-token! s a))))))
        (let [requests (atom 0)]
          (reset! grant (fn [_] (swap! requests inc) [400 ""]))
          (callback (begin s nil) "code=new&client_id=a")
          (callback (begin s a) "code=return&client_id=b")
          (callback (begin s nil) "error=access_denied&code=c&client_id=b")
          (is (zero? @requests)))
        (let [attempt (begin s nil)]
          (reset! grant (constantly (ok (assoc (tokens attempt "b" {}) :scope "openid"))))
          (callback attempt "code=new&client_id=b")
          (is (= :scope-required (:error (auth/status s))))
          (is (= [true false] (mapv :connected (:accounts (auth/status s)))))
          (is (= "access-a" (auth/access-token! s a))))))))

(deftest cancellation-invalidates-in-flight-exchange
  (with-service
    (fn [s grant _]
      (let [a (register! s grant "a")
            b (register! s grant "b")
            attempt (begin s a)
            started (promise)
            resume (promise)]
        (reset! grant (fn [_]
                        (deliver started true)
                        (deref resume 3000 nil)
                        (ok (assoc (tokens attempt "a" {}) :access_token "stale"))))
        (let [result (future (callback attempt "code=late"))]
          (is (deref started 2000 false))
          (auth/cancel! s)
          (deliver resume true)
          @result
          (is (= "access-b" (auth/access-token! s b)))
          (is (= "access-a" (auth/access-token! s a))))))))

(deftest refresh-diagnostics-distinguish-transient-failures-from-revocation
  (with-service
    (fn [original grant dir]
      (let [id (register! original grant "a")
            _ (auth/close! original)
            records (atom [])
            p (plan/open! dir #(swap! records conj %))
            later (+ 3600 (oauth/now))]
        (try
          (with-redefs [oauth/now (constantly later)]
            (doseq [[response category reason status]
                    [[nil :Transport :network nil]
                     [[408 "private"] :Timeout :token-request-failed 408]
                     [[429 "{\"error\":\"invalid_grant\"}"] :RateLimit :token-request-failed 429]
                     [[503 "<html>private</html>"] :Provider :token-request-failed 503]
                     [[200 "private"] :InvalidResponse :invalid-response 200]
                     [[400 "{\"error\":\"invalid_grant\",\"error_description\":\"private\"}"] :Authentication :invalid-grant 400]]]
              (reset! records [])
              (reset! grant (fn [_] (or response (throw (ex-info "private" {:error :network :token "private"})))))
              (let [result (await-command! p "refresh" id)]
                (is (= reason (:error result)))
                (is (= (not= :invalid-grant reason) (get-in result [:accounts 0 :connected])))
                (is (= [(cond-> {:operation :refresh-token :category category :error reason}
                          status (assoc :status-code status))] @records)))))
          (finally (plan/close! p)))))))

(deftest serialized-refresh-and-terminal-failure
  (with-service
    (fn [s grant _]
      (let [a (register! s grant "a")
            now (oauth/now)
            requests (atom [])]
        (reset! grant (fn [params]
                        (swap! requests conj (:refresh_token params))
                        (ok {:access_token "new" :refresh_token "rotated" :expires_in 3600 :token_type "Bearer"})))
        (with-redefs [oauth/now (constantly (+ now 3590))]
          (let [one (future (auth/access-token! s a)) two (future (auth/access-token! s a))]
            (is (= ["new" "new"] [@one @two])))
          (is (= ["refresh-a"] @requests)))
        (with-redefs [oauth/now (constantly (+ now 7200))]
          (reset! grant (constantly [503 ""]))
          (is (thrown? Exception (auth/access-token! s a)))
          (is (true? (get-in (auth/status s) [:accounts 0 :connected])))
          (reset! grant (fn [params] (swap! requests conj (:refresh_token params)) [400 "{\"error\":\"invalid_grant\"}"]))
          (is (thrown? Exception (auth/access-token! s a)))
          (is (= ["refresh-a" "rotated"] @requests))
          (is (= :reauthorize (:error (auth/status s))))
          (is (false? (get-in (auth/status s) [:accounts 0 :connected]))))))))
