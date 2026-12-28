(ns com.zihao.agent-account.service
  "Independent account authority. All times are epoch milliseconds.
   One authority instance owns a DB and its live connection callbacks."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.security MessageDigest SecureRandom]
           [java.util Base64 UUID]
           [java.net URI]))

(def ^:private sql-options {:builder-fn rs/as-unqualified-lower-maps})
(defn- rows [s sql & args]
  (jdbc/execute! (:db s) (into [sql] args) sql-options))
(defn- row [s sql & args] (first (apply rows s sql args)))
(defn- now [s] ((:clock s)))
(defn- id [] (str (UUID/randomUUID)))
(defn secret []
  (let [b (byte-array 32)]
    (.nextBytes (SecureRandom.) b)
    (.encodeToString (.withoutPadding (Base64/getUrlEncoder)) b)))
(defn token-hash [token]
  (when (string? token)
    (.encodeToString (Base64/getUrlEncoder)
                     (.digest (MessageDigest/getInstance "SHA-256")
                              (.getBytes ^String token "UTF-8")))))
(defn fail! [status code] (throw (ex-info (name code) {:status status :code code})))
(defn safe-return-to [candidate]
  (let [p (or candidate "/")]
    (when (and (string? p) (str/starts-with? p "/")
               (not (str/starts-with? p "//"))
               (not (re-find #"[\\\p{Cntrl}]|(?i)%[0-9a-f]{2}" p)))
      (try (let [u (URI. p)]
             (when (and (nil? (.getAuthority u)) (nil? (.getScheme u))) p))
           (catch Exception _ nil)))))
(defn- return-path! [p] (or (safe-return-to p) (fail! 400 :invalid_return_to)))
(defn normalize-identity [kind value]
  (when (string? value)
    (let [v (str/trim value)]
      (case kind
        "github" (when (re-matches #"[1-9][0-9]*" v) (str (bigint v)))
        "email" (when (and (<= (count v) 254)
                           (re-matches #"[^\s@]+@[^\s@]+\.[^\s@]+" v))
                  (str/lower-case v))
        nil))))

(defn open!
  "Creates only the account schema at :db-path. :send! receives {:to :url
   :expires-at}; :github-identity! receives OAuth code and returns numeric ID.
   No adapter is called during open. Keep this object private to the host."
  [{:keys [db-path origin clock session-ms grant-ms magic-cooldown-ms] :as config
    :or {clock #(System/currentTimeMillis) session-ms 604800000 grant-ms 600000
         magic-cooldown-ms 60000}}]
  (when-not (and (string? db-path) (seq db-path)
                 (string? origin)
                 (try (let [u (URI. origin)]
                        (and (contains? #{"https" "http"} (.getScheme u))
                             (.getHost u) (nil? (.getUserInfo u))
                             (contains? #{"" nil} (.getPath u))
                             (nil? (.getQuery u)) (nil? (.getFragment u))))
                      (catch Exception _ false))
                 (every? pos-int? [session-ms grant-ms magic-cooldown-ms]))
    (fail! 400 :invalid_configuration))
  (io/make-parents db-path)
  (let [db (jdbc/get-datasource {:dbtype "sqlite" :dbname db-path :busy_timeout 5000})]
    (doseq [sql ["PRAGMA journal_mode=WAL"
                 "CREATE TABLE IF NOT EXISTS account_users (user_id TEXT PRIMARY KEY, label TEXT NOT NULL, role TEXT NOT NULL CHECK(role IN ('admin','user')), active INTEGER NOT NULL, created_at INTEGER NOT NULL)"
                 "CREATE TABLE IF NOT EXISTS account_identities (kind TEXT NOT NULL, value TEXT NOT NULL, user_id TEXT NOT NULL, PRIMARY KEY(kind,value))"
                 "CREATE TABLE IF NOT EXISTS account_sessions (id TEXT PRIMARY KEY, token_hash TEXT UNIQUE NOT NULL, user_id TEXT NOT NULL, expires_at INTEGER NOT NULL, created_at INTEGER NOT NULL)"
                 "CREATE TABLE IF NOT EXISTS account_runners (runner_id TEXT PRIMARY KEY, user_id TEXT NOT NULL)"
                 "CREATE TABLE IF NOT EXISTS account_credentials (id TEXT PRIMARY KEY, token_hash TEXT UNIQUE NOT NULL, user_id TEXT NOT NULL, runner_id TEXT NOT NULL, created_at INTEGER NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)"
                 "CREATE TABLE IF NOT EXISTS account_grants (token_hash TEXT PRIMARY KEY, kind TEXT NOT NULL, browser_hash TEXT, user_id TEXT, identity_value TEXT, return_to TEXT, runner_id TEXT, user_code TEXT UNIQUE, expires_at INTEGER NOT NULL)"
                 "CREATE TABLE IF NOT EXISTS account_mail_cooldown (identity_value TEXT PRIMARY KEY, sent_at INTEGER NOT NULL)"
                 "CREATE INDEX IF NOT EXISTS account_sessions_user ON account_sessions(user_id)"
                 "CREATE INDEX IF NOT EXISTS account_credentials_user ON account_credentials(user_id)"]]
      (jdbc/execute! db [sql]))
    (merge config {:db db :clock clock :session-ms session-ms :grant-ms grant-ms
                   :magic-cooldown-ms magic-cooldown-ms :lock (Object.) :connections (atom {})})))

(defn- user! [s user-id]
  (or (row s "SELECT * FROM account_users WHERE user_id=?" user-id)
      (fail! 404 :user_not_found)))
(defn- active! [s user-id]
  (let [u (user! s user-id)]
    (when-not (= 1 (:active u)) (fail! 403 :account_disabled)) u))
(defn user-active?
  "Execution admission reads durable authority without taking the credential
   monitor. Session gates must not invert locks with revocation callbacks."
  [s user-id]
  (if-let [active? (:active? s)] (active? user-id)
    (= 1 (:active (row s "SELECT active FROM account_users WHERE user_id=?" user-id)))))
(defn- admin! [s actor]
  (when-not (= "admin" (:role (active! s actor))) (fail! 403 :admin_required)))
(defn- require-admin-sql! [s actor]
  (locking (:lock s) (admin! s actor)))
(defn- create-user* [s {:keys [label role] :or {role "user" label ""}}]
  (when-not (and (string? label) (<= (count label) 256) (contains? #{"admin" "user"} role))
    (fail! 400 :invalid_user))
  (let [uid (id)]
    (rows s "INSERT INTO account_users VALUES (?,?,?,?,?)" uid label role 1 (now s))
    (user! s uid)))

(defn bootstrap-admin!
  "Trusted host capability, never an HTTP route. Only an empty DB may bootstrap."
  [s label]
  (locking (:lock s)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)]
        (when (row s "SELECT user_id FROM account_users LIMIT 1") (fail! 409 :already_initialized))
        (create-user* s {:label label :role "admin"})))))
(defn- create-user-sql! [s actor input]
  (locking (:lock s) (admin! s actor) (create-user* s input)))
(defn- list-users-sql [s actor]
  (locking (:lock s) (admin! s actor)
    (rows s "SELECT * FROM account_users ORDER BY created_at,user_id")))
(defn- set-label-sql!
  "Rename one account's administrator-facing label. Never a role or identity
   change, so an administrator cannot grant power by renaming."
  [s actor uid label]
  (locking (:lock s)
    (admin! s actor) (user! s uid)
    (when-not (and (string? label) (<= (count label) 256))
      (fail! 400 :invalid_user))
    (rows s "UPDATE account_users SET label = ? WHERE user_id = ?" label uid)
    (row s "SELECT * FROM account_users WHERE user_id = ?" uid)))
(defn- admin-accounts-sql
  "Administrator projection: every account with its bound identities, in
   creation order. Two queries, no per-user round trips."
  [s actor]
  (locking (:lock s) (admin! s actor)
    (let [identities-by-user
          (group-by :user_id
                    (rows s "SELECT user_id,kind,value FROM account_identities ORDER BY kind,value"))]
      (mapv (fn [user]
              (assoc user :identities
                     (vec (map #(select-keys % [:kind :value]) (identities-by-user (:user_id user))))))
            (rows s "SELECT * FROM account_users ORDER BY created_at,user_id")))))
(defn- identities-sql [s actor uid]
  (locking (:lock s) (admin! s actor) (user! s uid)
    (rows s "SELECT kind,value FROM account_identities WHERE user_id=? ORDER BY kind,value" uid)))
(defn- bind-identity-sql! [s actor uid kind value]
  (locking (:lock s)
    (admin! s actor) (user! s uid)
    (let [v (or (normalize-identity kind value) (fail! 400 :invalid_identity))]
      (jdbc/with-transaction [tx (:db s)]
        (let [s (assoc s :db tx)]
          (rows s "INSERT INTO account_identities VALUES (?,?,?) ON CONFLICT(kind,value) DO NOTHING" kind v uid)
          (when-not (= uid (:user_id (row s "SELECT user_id FROM account_identities WHERE kind=? AND value=?" kind v)))
            (fail! 409 :identity_in_use))))
      {:kind kind :value v :user_id uid})))

(defn- notify! [s event]
  (let [matches? (fn [entry]
                   (and (= (:user_id event) (:user_id entry))
                        (or (= :account (:kind event))
                            (and (= (:kind event) (:kind entry))
                                 (= (:id event) (:id entry))))))
        entries (filter (comp matches? val) @(:connections s))]
    (swap! (:connections s) #(apply dissoc % (map key entries)))
    (doseq [[_ {:keys [cancel!]}] entries]
      (try (cancel! event) (catch Exception _ nil)))
    (when-let [f (:on-revoked s)] (try (f event) (catch Exception _ nil)))))

(defn- unbind-identity-sql! [s actor uid kind value]
  (locking (:lock s)
    (admin! s actor) (user! s uid)
    (let [v (or (normalize-identity kind value) (fail! 400 :invalid_identity))]
      (jdbc/with-transaction [tx (:db s)]
        (let [s (assoc s :db tx)]
          (rows s "DELETE FROM account_identities WHERE kind=? AND value=? AND user_id=?" kind v uid)
          (when (= kind "email")
            (rows s "DELETE FROM account_grants WHERE kind='magic' AND identity_value=? AND user_id=?" v uid))))
      {:removed true})))

(defn- set-active-sql! [s actor uid active]
  (locking (:lock s)
    (admin! s actor) (user! s uid)
    (when-not (instance? Boolean active) (fail! 400 :invalid_active))
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)]
        (rows s "UPDATE account_users SET active=? WHERE user_id=?" (if active 1 0) uid)
        (when-not active
          (rows s "DELETE FROM account_sessions WHERE user_id=?" uid)
          (rows s "UPDATE account_credentials SET revoked=1 WHERE user_id=?" uid)
          (rows s "DELETE FROM account_grants WHERE user_id=?" uid))))
    (when-not active (notify! s {:kind :account :user_id uid :reason :disabled}))
    (user! s uid)))

(defn- list-sessions-sql [s actor uid]
  (locking (:lock s) (admin! s actor) (user! s uid)
    (rows s "SELECT id,user_id,created_at,expires_at FROM account_sessions WHERE user_id=?" uid)))
(defn- list-credentials-sql [s actor uid]
  (locking (:lock s) (admin! s actor) (user! s uid)
    (rows s "SELECT id,user_id,runner_id,created_at,revoked FROM account_credentials WHERE user_id=?" uid)))
(defn- revoke* [s kind uid cid]
  (case kind
    :browser (rows s "DELETE FROM account_sessions WHERE id=? AND user_id=?" cid uid)
    :runner (rows s "UPDATE account_credentials SET revoked=1 WHERE id=? AND user_id=?" cid uid))
  (notify! s {:kind kind :user_id uid :id cid :reason :revoked})
  {:revoked true})
(defn- revoke-sql! [s actor kind uid cid]
  (locking (:lock s) (admin! s actor) (user! s uid) (revoke* s kind uid cid)))

(defn- issue-session* [s uid return-to]
  (active! s uid)
  (let [token (secret) sid (id) expires (+ (now s) (:session-ms s))]
    (rows s "INSERT INTO account_sessions VALUES (?,?,?,?,?)" sid (token-hash token) uid expires (now s))
    {:token token :id sid :user_id uid :expires_at expires :return_to return-to}))
(defn browser-identity [s token]
  (if-let [lookup (:browser-identity s)]
    (lookup token)
    (locking (:lock s)
      (when (seq token)
        (when-let [r (row s "SELECT s.id,s.user_id,s.expires_at,u.role FROM account_sessions s JOIN account_users u ON u.user_id=s.user_id WHERE s.token_hash=? AND s.expires_at>? AND u.active=1" (token-hash token) (now s))]
          (assoc r :kind :browser))))))
(defn runner-identity [s token]
  (if-let [lookup (:runner-identity s)]
    (lookup token)
    (locking (:lock s)
      (when (seq token)
        (when-let [r (row s "SELECT c.id,c.user_id,c.runner_id FROM account_credentials c JOIN account_users u ON u.user_id=c.user_id WHERE c.token_hash=? AND c.revoked=0 AND u.active=1" (token-hash token))]
          (assoc r :kind :runner))))))

(defn- runner-account-identity
  "Runner-visible display identity: the user's bound sign-in identity, else the
   opaque user id. Never a credential or token."
  [s uid]
  (let [{:keys [kind value]}
        (first (rows s "SELECT kind,value FROM account_identities WHERE user_id=?
                        ORDER BY CASE kind WHEN 'github' THEN 0 WHEN 'email' THEN 1 ELSE 2 END, kind" uid))]
    {:user_id uid
     :identity_type (or kind "account")
     :identity_value (or value uid)}))

(defn runner-account
  "Trusted Runner account identity for one validated Runner credential."
  [s token]
  (when-let [identity (runner-identity s token)]
    (if-let [lookup (:runner-account s)] (lookup (:user_id identity))
      (runner-account-identity s (:user_id identity)))))
(defn logout! [s token]
  (locking (:lock s)
    (when-let [identity (browser-identity s token)]
      (if-let [logout (:logout! s)] (logout identity)
        (revoke* s :browser (:user_id identity) (:id identity))))
    {:revoked true}))

(defn register-connection!
  "Validates a raw credential atomically with callback registration. Returns
   trusted :identity and idempotent :unregister!. Host retains no client owner ID.
   Call sweep-expired! on the host timer for browser expiry disconnects."
  [s kind token cancel!]
  (locking (:lock s)
    (when-not (and (contains? #{:browser :runner} kind) (ifn? cancel!))
      (fail! 400 :invalid_connection))
    (let [identity ((if (= :browser kind) browser-identity runner-identity) s token)
          key (id)]
      (when-not identity (fail! 401 :authentication_required))
      (swap! (:connections s) assoc key (assoc identity :cancel! cancel!))
      {:identity identity :unregister! #(swap! (:connections s) dissoc key)})))
(defn sweep-expired! [s]
  (locking (:lock s)
    (doseq [r (rows s "DELETE FROM account_sessions WHERE expires_at<=? RETURNING id,user_id" (now s))]
      (notify! s (assoc r :kind :browser :reason :expired)))
    (rows s "DELETE FROM account_grants WHERE expires_at<=?" (now s))
    nil))

(defn- admitted-identity [s kind value]
  (:user_id (row s "SELECT i.user_id FROM account_identities i JOIN account_users u ON u.user_id=i.user_id WHERE i.kind=? AND i.value=? AND u.active=1" kind value)))
(defn- request-magic-sql!
  "Identical acceptance for unknown, disabled, throttled and delivery failures.
   Adapter errors never reach clients or logs; failed tokens are invalidated."
  [s email return-to]
  (let [path (return-path! return-to)]
    (when-not (:send! s) (fail! 503 :email_unavailable))
    (locking (:lock s)
      (when-let [v (normalize-identity "email" email)]
        (when-let [uid (admitted-identity s "email" v)]
          (let [last-sent (:sent_at (row s "SELECT sent_at FROM account_mail_cooldown WHERE identity_value=?" v))]
            (when (or (nil? last-sent) (<= (+ last-sent (:magic-cooldown-ms s)) (now s)))
              (let [token (secret) h (token-hash token) expires (+ (now s) (:grant-ms s))]
                (jdbc/with-transaction [tx (:db s)]
                  (let [s (assoc s :db tx)]
                    (rows s "DELETE FROM account_grants WHERE kind='magic' AND identity_value=?" v)
                    (rows s "INSERT INTO account_mail_cooldown VALUES (?,?) ON CONFLICT(identity_value) DO UPDATE SET sent_at=excluded.sent_at" v (now s))
                    (rows s "INSERT INTO account_grants(token_hash,kind,user_id,identity_value,return_to,expires_at) VALUES (?,'magic',?,?,?,?)" h uid v path expires)))
                (try
                  (when (false? ((:send! s) {:to v :url (str (:origin s) "/auth/email/verify?token=" token) :expires-at expires}))
                    (rows s "DELETE FROM account_grants WHERE token_hash=?" h))
                  (catch Exception _ (rows s "DELETE FROM account_grants WHERE token_hash=?" h)))))))))
    {:accepted true}))

(defn- consume-grant! [s kind token]
  (or (row s "DELETE FROM account_grants WHERE token_hash=? AND kind=? RETURNING *" (token-hash token) kind)
      (fail! 400 :invalid_grant)))
(defn- confirm-magic-sql! [s token]
  (locking (:lock s)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)
            g (consume-grant! s "magic" token)]
        (when-not (and (> (:expires_at g) (now s))
                       (= (:user_id g) (admitted-identity s "email" (:identity_value g))))
          (fail! 400 :invalid_grant))
        (issue-session* s (:user_id g) (:return_to g))))))

(defn- magic-token-state-sql
  "Read-only check for the confirmation page: :valid or :unknown. Never consumes
   the grant, so the page can be opened repeatedly before the POST."
  [s token]
  (locking (:lock s)
    (let [g (row s "SELECT user_id, identity_value, expires_at FROM account_grants WHERE kind='magic' AND token_hash=?"
                 (token-hash (str token)))]
      (if (and g (> (:expires_at g) (now s))
               (= (:user_id g) (admitted-identity s "email" (:identity_value g))))
        :valid
        :unknown))))

(defn- oauth-begin-sql! [s return-to]
  (when-not (and (:github-identity! s) (seq (:client-id s))) (fail! 503 :github_unavailable))
  (locking (:lock s)
    (let [state (secret) browser (secret) path (return-path! return-to)]
      (rows s "INSERT INTO account_grants(token_hash,kind,browser_hash,return_to,expires_at) VALUES (?,'oauth',?,?,?)"
            (token-hash state) (token-hash browser) path (+ (now s) (:grant-ms s)))
      {:state state :browser browser})))
(defn- oauth-callback-sql! [s state browser code]
  ;; Consume before network IO, including mismatched-browser and failed exchange.
  (let [g (locking (:lock s) (consume-grant! s "oauth" state))]
    (when-not (and (> (:expires_at g) (now s)) (seq browser)
                   (= (:browser_hash g) (token-hash browser)) (string? code) (seq code))
      (fail! 400 :invalid_oauth_state))
    (let [github-id (try (normalize-identity "github" (str ((:github-identity! s) code)))
                         (catch Exception _ (fail! 502 :github_exchange_failed)))]
      (locking (:lock s)
        (let [uid (or (and github-id (admitted-identity s "github" github-id))
                      (fail! 403 :identity_not_admitted))]
          (issue-session* s uid (:return_to g)))))))

(defn- device-start-sql! [s runner-id]
  (when (and (some? runner-id)
             (not (and (string? runner-id) (re-matches #"[A-Za-z0-9_-]{1,128}" runner-id))))
    (fail! 400 :invalid_runner_id))
  (locking (:lock s)
    (let [token (secret)
          code (loop []
                 (let [c (apply str (take 8 (filter #(or (Character/isDigit ^char %) (Character/isUpperCase ^char %))
                                                        (str/upper-case (secret)))))]
                   (if (row s "SELECT 1 FROM account_grants WHERE user_code=?" c) (recur) c)))]
      (rows s "INSERT INTO account_grants(token_hash,kind,runner_id,user_code,expires_at) VALUES (?,'device',?,?,?)"
            (token-hash token) (or runner-id (str "runner-" (id))) code (+ (now s) (:grant-ms s)))
      {:device_code token :user_code code :verification_uri (str (:origin s) "/runner/authorize")
       :verification_uri_complete (str (:origin s) "/runner/authorize?user_code=" code)
       :interval 2 :expires_in (quot (:grant-ms s) 1000)})))
(defn- device-code-state-sql
  "Read-only status of a Runner code for the approval page: :pending, :approved
   or :unknown. Never consumes or mutates the grant."
  [s user-code]
  (locking (:lock s)
    (let [g (row s "SELECT user_id, expires_at FROM account_grants WHERE kind='device' AND user_code=?"
                 (str/upper-case (str/trim (str user-code))))]
      (cond
        (nil? g) :unknown
        (<= (:expires_at g) (now s)) :unknown
        (some? (:user_id g)) :approved
        :else :pending))))

(defn- device-approve-sql! [s uid user-code]
  (locking (:lock s)
    (active! s uid)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)
            g (row s "SELECT * FROM account_grants WHERE kind='device' AND user_code=?" (str/upper-case (str/trim (str user-code))))]
        (when-not (and g (> (:expires_at g) (now s))) (fail! 400 :invalid_device_code))
        (when (:user_id g) (fail! 409 :already_approved))
        (rows s "INSERT INTO account_runners VALUES (?,?) ON CONFLICT(runner_id) DO NOTHING" (:runner_id g) uid)
        (when-not (= uid (:user_id (row s "SELECT user_id FROM account_runners WHERE runner_id=?" (:runner_id g))))
          (fail! 409 :runner_owned_by_another_user))
        (rows s "UPDATE account_grants SET user_id=? WHERE token_hash=? AND user_id IS NULL" uid (:token_hash g))
        {:approved true}))))
(defn- handoff-grant!
  "One-time ticket the Runner hands to the desktop browser sign-in."
  [s uid]
  (let [ticket (secret)]
    (rows s "INSERT INTO account_grants(token_hash,kind,user_id,expires_at) VALUES (?,'handoff',?,?)"
          (token-hash ticket) uid (+ (now s) (:grant-ms s)))
    ticket))

(defn- handoff! [s uid]
  (let [ticket (handoff-grant! s uid)]
    {:handoff_ticket ticket
     :desktop_completion_uri (str (:origin s) "/desktop/session/complete#" ticket)}))

(defn- issue-runner! [s uid rid]
  (let [token (secret) cid (id)]
    (rows s "INSERT INTO account_credentials(id,token_hash,user_id,runner_id,created_at) VALUES (?,?,?,?,?)"
          cid (token-hash token) uid rid (now s))
    (merge {:token token :id cid :user_id uid :runner_id rid
            :account (runner-account-identity s uid)}
           (handoff! s uid))))

(defn local-start! [s]
  ;; Only the child JVM at startup can rotate this credential. No raw secret
  ;; survives the process, and a missing/revoked row is never a fresh install.
  (when-not (re-matches #"http://127\.0\.0\.1:[0-9]+" (:origin s))
    (fail! 400 :invalid_configuration))
  (locking (:lock s)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)]
        (rows s "CREATE TABLE IF NOT EXISTS account_local (singleton INTEGER PRIMARY KEY CHECK(singleton=1), credential_id TEXT NOT NULL)")
        (if-let [{cid :credential_id} (row s "SELECT credential_id FROM account_local")]
          (let [{uid :user_id rid :runner_id}
                (row s "SELECT c.user_id,c.runner_id FROM account_credentials c JOIN account_runners r USING(user_id,runner_id) WHERE c.id=? AND c.revoked=0" cid)]
            (when-not uid (fail! 403 :invalid_local_identity))
            (when-not (= "user" (:role (active! s uid))) (fail! 403 :invalid_local_identity))
            (let [token (secret)]
              (rows s "UPDATE account_credentials SET token_hash=? WHERE id=?" (token-hash token) cid)
              (rows s "DELETE FROM account_sessions WHERE user_id=?" uid)
              (rows s "DELETE FROM account_grants WHERE user_id=?" uid)
              (merge {:token token :id cid :user_id uid :runner_id rid
                      :account (runner-account-identity s uid)}
                     (handoff! s uid))))
          (do
            (when (row s "SELECT 1 FROM account_users LIMIT 1") (fail! 409 :already_initialized))
            (let [uid (:user_id (create-user* s {:label "Local"})) rid (id)]
              (rows s "INSERT INTO account_runners VALUES (?,?)" rid uid)
              (let [identity (issue-runner! s uid rid)]
                (rows s "INSERT INTO account_local VALUES (1,?)" (:id identity))
                identity))))))))

(defn- local-tailnet-session-sql! [s token login]
  ;; Only a host holding the local Runner credential can admit a Serve identity.
  ;; Keep the mapping after revocation so a re-admission restores the same user.
  (locking (:lock s)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)
            {cid :id owner :user_id} (runner-identity s token)]
        (when-not (and cid (row s "SELECT 1 FROM account_local WHERE credential_id=?" cid)
                       (string? login) (not (str/blank? login)) (<= (count login) 256))
          (fail! 403 :invalid_local_identity))
        (let [uid (or (:user_id (row s "SELECT user_id FROM account_identities WHERE kind='tailscale' AND value=?" login))
                      (let [uid (:user_id (create-user* s {:label login}))]
                        (rows s "INSERT INTO account_identities (kind,value,user_id) VALUES ('tailscale',?,?)" login uid)
                        uid))]
          (when-not (and (not= owner uid) (= "user" (:role (active! s uid))))
            (fail! 403 :invalid_local_identity))
          (issue-session* s uid "/"))))))

(defn- local-handoff-sql! [s token]
  (locking (:lock s)
    (let [{:keys [id user_id]} (runner-identity s token)]
      (when-not (and id (row s "SELECT 1 FROM account_local WHERE credential_id=?" id))
        (fail! 403 :invalid_local_identity))
      (handoff! s user_id))))

(defn- device-poll-sql! [s device-code]
  (locking (:lock s)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)
            g (row s "SELECT * FROM account_grants WHERE kind='device' AND token_hash=?" (token-hash device-code))]
        (when-not (and g (> (:expires_at g) (now s))) (fail! 400 :invalid_device_code))
        (when-not (:user_id g) (fail! 202 :authorization_pending))
        (active! s (:user_id g))
        (consume-grant! s "device" device-code)
        (issue-runner! s (:user_id g) (:runner_id g))))))

(defn- desktop-session-start-sql!
  "A saved Runner requests browser confirmation without rotating its credential."
  [s token]
  (locking (:lock s)
    (let [{:keys [user_id runner_id]} (or (runner-identity s token)
                                        (fail! 401 :authentication_required))
          grant (secret) code (subs (str/upper-case (secret)) 0 8)]
      (rows s "INSERT INTO account_grants(token_hash,kind,user_id,runner_id,user_code,expires_at) VALUES (?,'desktop',?,?,?,?)"
            (token-hash grant) user_id runner_id code (+ (now s) (:grant-ms s)))
      {:grant_code grant :user_code code
       :verification_uri (str (:origin s) "/runner/session/authorize")
       :verification_uri_complete (str (:origin s) "/runner/session/authorize?grant_code=" grant)
       :interval 2 :expires_in (max 1 (quot (:grant-ms s) 1000))})))

(defn- desktop-grant! [s grant]
  (let [g (row s "SELECT * FROM account_grants WHERE token_hash=? AND kind IN ('desktop','desktop-approved')"
               (token-hash grant))]
    (when-not (and g (> (:expires_at g) (now s))) (fail! 400 :invalid_session_grant))
    (active! s (:user_id g))
    g))

(defn- desktop-session-confirmation-sql
  "Read-only confirmation model, available only to the Runner's browser owner."
  [s uid grant]
  (locking (:lock s)
    (let [g (desktop-grant! s grant)]
      (when-not (= uid (:user_id g)) (fail! 403 :runner_owner_required))
      {:user_code (:user_code g) :confirmed (= "desktop-approved" (:kind g))})))

(defn- desktop-session-confirm-sql! [s uid grant]
  (locking (:lock s)
    (let [{:keys [confirmed]} (desktop-session-confirmation-sql s uid grant)]
      (when confirmed (fail! 409 :already_confirmed))
      (rows s "UPDATE account_grants SET kind='desktop-approved' WHERE token_hash=?" (token-hash grant))
      {:confirmed true})))

(defn- desktop-session-poll-sql! [s grant]
  (locking (:lock s)
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx) g (desktop-grant! s grant)]
        (when (= "desktop" (:kind g)) (fail! 202 :authorization_pending))
        (consume-grant! s "desktop-approved" grant)
        (handoff! s (:user_id g))))))

(defn- grant-operation [op fallback]
  (fn [s & args] (apply (if-let [grants (:grants s)] (get grants op) fallback) s args)))

(def request-magic! (grant-operation :request-magic! request-magic-sql!))
(def confirm-magic! (grant-operation :confirm-magic! confirm-magic-sql!))
(def magic-token-state (grant-operation :magic-token-state magic-token-state-sql))
(def oauth-begin! (grant-operation :oauth-begin! oauth-begin-sql!))
(def oauth-callback! (grant-operation :oauth-callback! oauth-callback-sql!))
(def device-start! (grant-operation :device-start! device-start-sql!))
(def device-code-state (grant-operation :device-code-state device-code-state-sql))
(def device-approve! (grant-operation :device-approve! device-approve-sql!))
(def device-poll! (grant-operation :device-poll! device-poll-sql!))
(def desktop-session-start! (grant-operation :desktop-session-start! desktop-session-start-sql!))
(def desktop-session-confirmation (grant-operation :desktop-session-confirmation desktop-session-confirmation-sql))
(def desktop-session-confirm! (grant-operation :desktop-session-confirm! desktop-session-confirm-sql!))
(def desktop-session-poll! (grant-operation :desktop-session-poll! desktop-session-poll-sql!))

(defn- complete-handoff-sql!
  "Consume one desktop handoff ticket and open a browser session for that user.
   The ticket is single use; missing and expired tickets are the same failure."
  [s ticket]
  (locking (:lock s)
    (when-not (and (string? ticket) (seq ticket)) (fail! 400 :invalid_grant))
    (jdbc/with-transaction [tx (:db s)]
      (let [s (assoc s :db tx)
            g (consume-grant! s "handoff" ticket)]
        (when-not (> (:expires_at g) (now s)) (fail! 400 :invalid_grant))
        (issue-session* s (:user_id g) "/")))))

(defn- admin-operation [op fallback]
  (fn [s actor & args]
    (if-let [admin (:admin s)]
      (let [result (apply admin op actor args)]
        (when (and (= op :active) (false? (second args)) (:on-disabled! s))
          ((:on-disabled! s) (first args)))
        result)
      (apply fallback s actor args))))

(def require-admin! (admin-operation :require require-admin-sql!))
(def create-user! (admin-operation :create create-user-sql!))
(def list-users (admin-operation :users list-users-sql))
(def set-label! (admin-operation :label set-label-sql!))
(def admin-accounts (admin-operation :accounts admin-accounts-sql))
(def identities (admin-operation :identities identities-sql))
(def bind-identity! (admin-operation :bind bind-identity-sql!))
(def unbind-identity! (admin-operation :unbind unbind-identity-sql!))
(def set-active! (admin-operation :active set-active-sql!))
(def list-sessions (admin-operation :sessions list-sessions-sql))
(def list-credentials (admin-operation :credentials list-credentials-sql))
(def revoke! (admin-operation :revoke revoke-sql!))

(defn local-tailnet-session! [s token login]
  (if-let [issue! (:tailnet! s)] (issue! token login) (local-tailnet-session-sql! s token login)))
(defn local-handoff! [s token]
  (if-let [issue! (:local-handoff! s)] (issue! token) (local-handoff-sql! s token)))
(defn complete-handoff! [s ticket]
  (if-let [complete! (:complete-handoff! s)] (complete! ticket) (complete-handoff-sql! s ticket)))
