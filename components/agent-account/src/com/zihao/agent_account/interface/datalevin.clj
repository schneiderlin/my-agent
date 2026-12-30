(ns com.zihao.agent-account.interface.datalevin
  "Offline conversion and identity checks for the candidate host."
  (:require [com.zihao.agent-account.service :as service]
            [clojure.string :as str]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn- rows [db sql]
  (jdbc/execute! db [sql] {:builder-fn rs/as-unqualified-lower-maps}))

(defn- flag [value]
  (case value 0 false 1 true (throw (ex-info "Invalid account flag" {}))))

(defn import-users! [tx db]
  (let [users (rows db "SELECT * FROM account_users")]
    (d/transact! tx (mapv (fn [{:keys [user_id label role active created_at]}]
                            {:user/id user_id :user/label label :user/role (keyword role)
                             :user/active? (flag active) :user/created-at created_at}) users))
    (into {} (map (juxt :runner_id :user_id)) (rows db "SELECT * FROM account_runners"))))

(defn import-auth! [tx db]
  (d/transact!
   tx (vec (concat
            (for [{:keys [kind value user_id]} (rows db "SELECT * FROM account_identities")]
              {:identity/kind (keyword kind) :identity/value value :identity/user [:user/id user_id]})
            (for [{:keys [id token_hash user_id created_at expires_at]} (rows db "SELECT * FROM account_sessions")]
              {:login/id id :login/token-hash token_hash :login/user [:user/id user_id]
               :login/created-at created_at :login/expires-at expires_at})
            (for [{:keys [id token_hash user_id runner_id created_at revoked]} (rows db "SELECT * FROM account_credentials")]
              {:credential/id id :credential/token-hash token_hash :credential/user [:user/id user_id]
               :credential/runner [:runner/id runner_id] :credential/created-at created_at
               :credential/revoked? (flag revoked)})
            (for [{:keys [token_hash kind browser_hash user_id identity_value return_to runner_id user_code expires_at]}
                  (rows db "SELECT * FROM account_grants")]
              (cond-> {:grant/token-hash token_hash :grant/kind (keyword kind) :grant/expires-at expires_at}
                browser_hash (assoc :grant/browser-hash browser_hash)
                user_id (assoc :grant/user [:user/id user_id])
                identity_value (assoc :grant/identity-value identity_value)
                return_to (assoc :grant/return-to return_to)
                runner_id (assoc :grant/runner-id runner_id)
                user_code (assoc :grant/user-code user_code)))
            (for [{:keys [identity_value sent_at]} (rows db "SELECT * FROM account_mail_cooldown")]
              {:cooldown/address identity_value :cooldown/sent-at sent_at}))))
  (when (seq (rows db "SELECT 1 FROM sqlite_master WHERE type='table' AND name='account_local'"))
    (when-let [{:keys [credential_id]} (first (rows db "SELECT credential_id FROM account_local"))]
      (d/transact! tx [{:store/key :main :store/local-credential [:credential/id credential_id]}]))))

(defn- paired-identity [credential]
    (let [user (:credential/user credential)
          runner (:credential/runner credential)]
      (when (and (false? (:credential/revoked? credential)) (:user/active? user)
                 (:runner/id runner) (:user/id user)
                 (= (:db/id user) (:db/id (:runner/paired-user runner)))
                 (or (nil? (:runner/owner runner)) (= (:db/id user) (:db/id (:runner/owner runner)))))
        {:kind :runner :user_id (:user/id user) :runner_id (:runner/id runner) :id (:credential/id credential)})))

(defn runner-identity [snapshot token]
  (when (and (string? token) (seq token))
    (paired-identity (d/entity snapshot [:credential/token-hash (service/token-hash token)]))))

(defn browser-identity [snapshot token now]
  (when (and (string? token) (seq token))
    (let [login (d/entity snapshot [:login/token-hash (service/token-hash token)])
          user (:login/user login)]
      (when (and (:user/active? user) (> (:login/expires-at login) now))
        {:kind :browser :user_id (:user/id user) :role (name (:user/role user))
         :id (:login/id login) :expires_at (:login/expires-at login)}))))

(defn- login! [tx user now session-ms path]
  (when-not (:user/active? user) (service/fail! 403 :account_disabled))
  (let [token (service/secret) id (str (random-uuid)) expires (+ now session-ms)]
    (d/transact! tx [{:login/id id :login/user (:db/id user) :login/token-hash (service/token-hash token)
                      :login/created-at now :login/expires-at expires}])
    {:id id :user_id (:user/id user) :token token :expires_at expires :return_to path}))

(defn complete-handoff! [conn ticket now session-ms]
  (when-not (and (string? ticket) (seq ticket)) (service/fail! 400 :invalid_grant))
  (d/with-transaction [tx conn]
    (let [grant (d/entity @tx [:grant/token-hash (service/token-hash ticket)])
          user (:grant/user grant)]
      (when-not (and (= :handoff (:grant/kind grant)) (> (:grant/expires-at grant) now)
                     (:user/active? user))
        (service/fail! 400 :invalid_grant))
      (d/transact! tx [[:db/retractEntity (:db/id grant)]])
      (login! tx user now session-ms "/"))))

(defn- handoff! [tx uid origin now]
  (let [ticket (service/secret)]
    (d/transact! tx [{:grant/token-hash (service/token-hash ticket) :grant/kind :handoff
                      :grant/user [:user/id uid] :grant/expires-at (+ now 600000)}])
    {:handoff_ticket ticket :desktop_completion_uri (str origin "/desktop/session/complete#" ticket)}))

(defn local-start! [conn origin now]
  (when-not (re-matches #"http://127\.0\.0\.1:[0-9]+" (or origin ""))
    (service/fail! 400 :invalid_configuration))
  (d/with-transaction [tx conn]
    (let [db @tx main (d/entity db [:store/key :main]) c (:store/local-credential main)
          u (:credential/user c) r (:credential/runner c)
          uid (if c (:user/id u) (str (random-uuid))) rid (if c (:runner/id r) (str (random-uuid)))
          cid (if c (:credential/id c) (str (random-uuid))) token (service/secret)]
      (when (and (:store/import-manifest main) (not c)) (service/fail! 403 :invalid_local_identity))
      (if c
        (do
          (when-not (and uid rid cid (:user/active? u) (= :user (:user/role u)) (false? (:credential/revoked? c))
                         (= uid (:user/id (:runner/paired-user r)))
                         (or (nil? (:runner/owner r)) (= uid (:user/id (:runner/owner r)))))
            (service/fail! 403 :invalid_local_identity))
          (d/transact! tx (into [[:db/add (:db/id c) :credential/token-hash (service/token-hash token)]]
                                (for [attr [:login/user :grant/user] row (d/datoms db :ave attr (:db/id u))]
                                  [:db/retractEntity (:e row)]))))
        (do
          (when (seq (d/datoms db :ave :user/id)) (service/fail! 409 :already_initialized))
          (d/transact! tx [{:db/id "user" :user/id uid :user/label "Local" :user/role :user :user/active? true :user/created-at now}
                           {:db/id "runner" :runner/id rid :runner/paired-user "user" :runner/owner "user"}
                           {:db/id "local" :credential/id cid :credential/token-hash (service/token-hash token)
                            :credential/user "user" :credential/runner "runner" :credential/created-at now :credential/revoked? false}
                           [:db/add (:db/id main) :store/local-credential "local"]])))
      (merge {:user_id uid :runner_id rid :id cid :token token
              :account {:user_id uid :identity_type "account" :identity_value uid}}
             (handoff! tx uid origin now)))))

(defn local-handoff! [conn origin token now]
  (d/with-transaction [tx conn]
    (let [{:keys [id user_id]} (runner-identity @tx token)
          main (d/entity @tx [:store/key :main])]
      (when-not (and id
                     (re-matches #"http://127\.0\.0\.1:[0-9]+" (or origin ""))
                     (= id (:credential/id (:store/local-credential main))))
        (service/fail! 403 :invalid_local_identity))
      (handoff! tx user_id origin now))))

(defn- admitted [db kind value]
  (when value
    (let [user (:identity/user (d/entity db [:identity/key [kind value]]))]
      (when (:user/active? user) user))))

(defn- grant [db token kinds now]
  (when (and (string? token) (seq token))
    (let [g (d/entity db [:grant/token-hash (service/token-hash token)])]
      (when (and (kinds (:grant/kind g)) (> (:grant/expires-at g) now)) g))))

(defn- consume! [tx g]
  (d/transact! tx [[:db/retractEntity (:db/id g)]]))

(defn- magic [db token now]
  (when-let [g (grant db token #{:magic} now)]
    (when (and (:grant/user g) (= (:db/id (:grant/user g)) (:db/id (admitted db :email (:grant/identity-value g))))) g)))

(defn- path! [path] (or (service/safe-return-to path) (service/fail! 400 :invalid_return_to)))

(defn- start-code! [tx origin now kind rid uid]
  (let [device? (= kind :device) secret (service/secret) code (subs (str/upper-case (str (random-uuid))) 0 8)
        url (str origin (if device? "/runner/authorize" "/runner/session/authorize"))]
    (d/transact! tx [(cond-> {:grant/token-hash (service/token-hash secret) :grant/kind kind :grant/user-code code
                              :grant/runner-id rid :grant/expires-at (+ now 600000)} uid (assoc :grant/user [:user/id uid]))])
    {(if device? :device_code :grant_code) secret :user_code code :verification_uri url
     :verification_uri_complete (str url (if device? (str "?user_code=" code) (str "?grant_code=" secret)))
     :interval 2 :expires_in 600}))

(defn- device [db code now]
  (let [g (d/entity db [:grant/user-code (str/upper-case (str/trim (str code)))])]
    (when (and (= :device (:grant/kind g)) (> (:grant/expires-at g) now)) g)))

(defn- desktop-grant! [db token now]
  (let [g (grant db token #{:desktop :desktop-approved} now) u (:grant/user g)]
    (when-not (and (:user/active? u) (= (:db/id u) (:db/id (:runner/paired-user (d/entity db [:runner/id (:grant/runner-id g)])))))
      (service/fail! 400 :invalid_session_grant)) g))

(defn- confirmation [g uid]
  (when-not (= uid (:user/id (:grant/user g))) (service/fail! 403 :runner_owner_required))
  {:user_code (:grant/user-code g) :confirmed (= :desktop-approved (:grant/kind g))})

(defn- grants [conn origin clock session-ms]
  {:magic-token-state (fn [_ token] (if (magic @conn token (clock)) :valid :unknown))
   :request-magic!
   (fn [{:keys [send! lock]} email path]
     (when-not send! (service/fail! 503 :email_unavailable))
     (let [path (path! path) address (service/normalize-identity "email" email)]
       (locking lock
         (when-let [u (admitted @conn :email address)]
           (let [now (clock) old (d/entity @conn [:cooldown/address address]) token (service/secret) expires (+ now 600000)]
             (when (or (not old) (<= (+ 60000 (:cooldown/sent-at old)) now))
               (d/with-transaction [tx conn]
                 (doseq [dt (d/datoms @tx :ave :grant/identity-value address)
                         :let [g (d/entity @tx (:e dt))] :when (= :magic (:grant/kind g))] (consume! tx g))
                 (d/transact! tx [(cond-> {:cooldown/address address :cooldown/sent-at now} old (assoc :db/id (:db/id old)))
                                  {:grant/token-hash (service/token-hash token) :grant/kind :magic :grant/user (:db/id u)
                                   :grant/identity-value address :grant/expires-at expires :grant/return-to path}]))
               (when (false? (try (send! {:to address :url (str origin "/auth/email/verify?token=" token) :expires-at expires})
                                  (catch Exception _ false)))
                 (when-let [g (magic @conn token now)] (consume! conn g))))))))
     {:accepted true})
   :confirm-magic! (fn [_ token]
                     (d/with-transaction [tx conn]
                       (let [g (or (magic @tx token (clock)) (service/fail! 400 :invalid_grant))]
                         (consume! tx g) (login! tx (:grant/user g) (clock) session-ms (:grant/return-to g)))))
   :oauth-begin! (fn [{:keys [github-identity! client-id]} path]
                   (when-not (and github-identity! (seq client-id)) (service/fail! 503 :github_unavailable))
                   (let [state (service/secret) browser (service/secret)]
                     (d/transact! conn [{:grant/token-hash (service/token-hash state) :grant/kind :oauth
                                         :grant/browser-hash (service/token-hash browser) :grant/return-to (path! path)
                                         :grant/expires-at (+ (clock) 600000)}])
                     {:state state :browser browser}))
   :oauth-callback! (fn [{:keys [github-identity!]} state browser code]
                      (let [g (d/with-transaction [tx conn]
                                (when-let [g (grant @tx state #{:oauth} (clock))]
                                  (let [v (select-keys g [:grant/browser-hash :grant/return-to])] (consume! tx g) v)))]
                        (when-not (and g (seq browser) (= (:grant/browser-hash g) (service/token-hash browser)) (string? code) (seq code))
                          (service/fail! 400 :invalid_oauth_state))
                        (let [id (try (service/normalize-identity "github" (str (github-identity! code)))
                                      (catch Exception _ (service/fail! 502 :github_exchange_failed)))]
                          (d/with-transaction [tx conn]
                            (login! tx (or (admitted @tx :github id) (service/fail! 403 :identity_not_admitted))
                                    (clock) session-ms (:grant/return-to g))))))
   :device-start! (fn [_ rid]
                    (when-not (or (nil? rid) (and (string? rid) (re-matches #"[A-Za-z0-9_-]{1,128}" rid)))
                      (service/fail! 400 :invalid_runner_id))
                    (start-code! conn origin (clock) :device (or rid (str "runner-" (random-uuid))) nil))
   :device-code-state (fn [_ code] (if-let [g (device @conn code (clock))] (if (:grant/user g) :approved :pending) :unknown))
   :device-approve! (fn [_ uid code]
                      (d/with-transaction [tx conn]
                        (let [g (or (device @tx code (clock)) (service/fail! 400 :invalid_device_code))
                              u (d/entity @tx [:user/id uid]) rid (:grant/runner-id g) r (d/entity @tx [:runner/id rid])]
                          (when-not (:user/active? u) (service/fail! 403 :account_disabled))
                          (when (:grant/user g) (service/fail! 409 :already_approved))
                          (when (some #(and % (not= (:db/id u) (:db/id %))) [(:runner/paired-user r) (:runner/owner r)])
                            (service/fail! 409 :runner_owned_by_another_user))
                          (d/transact! tx [{:runner/id rid :runner/paired-user (:db/id u)} [:db/add (:db/id g) :grant/user (:db/id u)]])
                          {:approved true})))
   :device-poll! (fn [{:keys [runner-account]} token]
                   (d/with-transaction [tx conn]
                     (let [g (or (grant @tx token #{:device} (clock)) (service/fail! 400 :invalid_device_code))
                           u (:grant/user g) rid (:grant/runner-id g) uid (:user/id u) cid (str (random-uuid)) secret (service/secret)]
                       (when-not u (service/fail! 202 :authorization_pending))
                       (when-not (and (:user/active? u) (= (:db/id u) (:db/id (:runner/paired-user (d/entity @tx [:runner/id rid])))))
                         (service/fail! 403 :authentication_required))
                       (consume! tx g)
                       (d/transact! tx [{:credential/id cid :credential/token-hash (service/token-hash secret) :credential/revoked? false
                                         :credential/user (:db/id u) :credential/runner [:runner/id rid] :credential/created-at (clock)}])
                       (merge {:id cid :token secret :user_id uid :runner_id rid :account (runner-account uid)} (handoff! tx uid origin (clock))))))
   :desktop-session-start! (fn [_ token]
                             (d/with-transaction [tx conn]
                               (let [{:keys [runner_id user_id]} (or (runner-identity @tx token) (service/fail! 401 :authentication_required))]
                                 (start-code! tx origin (clock) :desktop runner_id user_id))))
   :desktop-session-confirmation (fn [_ uid token] (confirmation (desktop-grant! @conn token (clock)) uid))
   :desktop-session-confirm! (fn [_ uid token]
                               (d/with-transaction [tx conn]
                                 (let [g (desktop-grant! @tx token (clock))]
                                   (when (:confirmed (confirmation g uid)) (service/fail! 409 :already_confirmed))
                                   (d/transact! tx [[:db/add (:db/id g) :grant/kind :desktop-approved]]) {:confirmed true})))
   :desktop-session-poll! (fn [_ token]
                            (d/with-transaction [tx conn]
                              (let [g (desktop-grant! @tx token (clock)) uid (:user/id (:grant/user g))]
                                (when (= :desktop (:grant/kind g)) (service/fail! 202 :authorization_pending))
                                (consume! tx g) (handoff! tx uid origin (clock)))))})

(defn- create-user! [tx now {:keys [label role] :or {label "" role "user"}}]
  (when-not (and (string? label) (<= (count label) 256) (#{"admin" "user"} role))
    (service/fail! 400 :invalid_user))
  (let [uid (str (random-uuid))]
    (d/transact! tx [{:user/id uid :user/role (keyword role) :user/active? true :user/label label :user/created-at now}])
    (d/entity @tx [:user/id uid])))

(defn- tailnet! [conn now ttl token login]
  (d/with-transaction [tx conn]
    (let [{:keys [id user_id]} (runner-identity @tx token)]
      (when-not (and id (= id (:credential/id (:store/local-credential (d/entity @tx [:store/key :main]))))
                     (string? login) (not (str/blank? login)) (<= (count login) 256))
        (service/fail! 403 :invalid_local_identity))
      (let [u (or (:identity/user (d/entity @tx [:identity/key [:tailscale login]]))
                  (let [u (create-user! tx now {:label login})]
                    (d/transact! tx [{:identity/user (:db/id u) :identity/kind :tailscale :identity/value login}]) u))]
        (when-not (and (= :user (:user/role u)) (not= user_id (:user/id u)))
          (service/fail! 403 :invalid_local_identity))
        (login! tx u now ttl "/")))))

(defn- account-row [u]
  {:user_id (:user/id u) :label (:user/label u) :role (name (:user/role u))
   :active (if (:user/active? u) 1 0) :created_at (:user/created-at u)})

(defn- admin! [conn clock sweep! op actor & args]
  (let [result
        (d/with-transaction [tx conn]
          (let [db @tx a (d/entity db [:user/id actor])
                _ (when-not (:user/active? a) (service/fail! 403 :account_disabled))
                _ (when-not (= :admin (:user/role a)) (service/fail! 403 :admin_required))
                [uid arg value] (if (= op :revoke) (rest args) args)
                u (when-not (#{:accounts :users :create :require} op)
                    (or (and (string? uid) (d/entity db [:user/id uid])) (service/fail! 404 :user_not_found)))
                rows (fn [attr user] (map #(d/entity db (:e %)) (d/datoms db :ave attr (:db/id user))))
                identities (fn [user] (->> (rows :identity/user user)
                                           (map #(hash-map :kind (name (:identity/kind %)) :value (:identity/value %)))
                                           (sort-by (juxt :kind :value)) vec))]
            (case op
              :require nil
              :create (account-row (create-user! tx (clock) uid))
              (:users :accounts)
              (->> (d/datoms db :ave :user/id)
                   (map #(d/entity db (:e %)))
                   (map #(cond-> (account-row %) (= op :accounts) (assoc :identities (identities %))))
                   (sort-by (juxt :created_at :user_id)) vec)
              :identities (identities u)
              (:bind :unbind)
              (let [v (or (service/normalize-identity arg value) (service/fail! 400 :invalid_identity))
                    existing (d/entity db [:identity/key [(keyword arg) v]])
                    mine? (= uid (:user/id (:identity/user existing)))]
                (if (= op :bind)
                  (do (when (and existing (not mine?)) (service/fail! 409 :identity_in_use))
                      (when-not existing (d/transact! tx [{:identity/user (:db/id u) :identity/kind (keyword arg) :identity/value v}]))
                      {:kind arg :value v :user_id uid})
                  (do (when mine?
                        (d/transact! tx (into [[:db/retractEntity (:db/id existing)]]
                                              (for [g (rows :grant/user u) :when (and (= arg "email") (= :magic (:grant/kind g))
                                                                                    (= v (:grant/identity-value g)))]
                                                [:db/retractEntity (:db/id g)]))))
                      {:removed true})))
              :label (do (when-not (and (string? arg) (<= (count arg) 256)) (service/fail! 400 :invalid_user))
                         (d/transact! tx [[:db/add (:db/id u) :user/label arg]]) (assoc (account-row u) :label arg))
              :active (do (when-not (boolean? arg) (service/fail! 400 :invalid_active))
                          (d/transact! tx (into [[:db/add (:db/id u) :user/active? arg]]
                                                (when-not arg
                                                  (concat (for [attr [:login/user :grant/user] row (rows attr u)] [:db/retractEntity (:db/id row)])
                                                          (for [c (rows :credential/user u)] [:db/add (:db/id c) :credential/revoked? true])))))
                          (assoc (account-row u) :active (if arg 1 0)))
              :sessions (mapv #(hash-map :id (:login/id %) :user_id uid :created_at (:login/created-at %) :expires_at (:login/expires-at %))
                              (rows :login/user u))
              :credentials (mapv #(hash-map :id (:credential/id %) :user_id uid :created_at (:credential/created-at %)
                                            :runner_id (:runner/id (:credential/runner %)) :revoked (if (:credential/revoked? %) 1 0))
                                 (rows :credential/user u))
              :revoke (let [[key owner] (case (first args) :browser [:login/id :login/user] :runner [:credential/id :credential/user])
                            c (d/entity db [key arg])]
                        (when (= uid (:user/id (owner c)))
                          (d/transact! tx [(if (= key :login/id) [:db/retractEntity (:db/id c)]
                                             [:db/add (:db/id c) :credential/revoked? true])]))
                        {:revoked true}))))]
    (when (#{:revoke :active} op) (sweep!))
    result))

(defn authority [conn origin clock]
  (let [connections (atom {}) gate (Object.) session-ms 604800000
        sweep! (fn []
                 (locking gate
                   (doseq [{:keys [kind id user_id role expires_at cancel!] :as entry} (vals @connections)]
                     (let [db @conn]
                       (when-not (if (= kind :runner)
                                   (= (dissoc entry :cancel!) (paired-identity (d/entity db [:credential/id id])))
                                   (let [login (d/entity db [:login/id id]) u (:login/user login)]
                                     (and (:user/active? u) (= user_id (:user/id u)) (= role (name (:user/role u)))
                                          (= expires_at (:login/expires-at login)) (> expires_at (clock)))))
                         (cancel! :revoked))))))]
    {:origin origin :lock gate :connections connections :session-ms session-ms :sweep! sweep!
     :admin (partial admin! conn clock sweep!)
     :tailnet! #(tailnet! conn (clock) session-ms %1 %2)
     :grant-ms 600000 :grants (grants conn origin clock session-ms)
     :active? #(true? (:user/active? (d/entity @conn [:user/id %])))
     :browser-identity #(browser-identity @conn % (clock))
     :complete-handoff! #(complete-handoff! conn % (clock) session-ms)
     :runner-identity #(runner-identity @conn %)
     :runner-account (fn [uid]
                       (let [db @conn u (d/entid db [:user/id uid])
                             identity (first (sort-by #(case (:identity/kind %) :github 0 :email 1 2)
                                               (map #(d/entity db (:e %)) (d/datoms db :ave :identity/user u))))]
                         {:user_id uid :identity_type (name (or (:identity/kind identity) :account))
                          :identity_value (or (:identity/value identity) uid)}))
     :logout! (fn [{:keys [id]}] (d/transact! conn [[:db/retractEntity [:login/id id]]]) (sweep!))
     :local-start! (fn []
                     (locking gate
                       (let [identity (local-start! conn origin (clock))]
                         (doseq [{:keys [id cancel!]} (vals @connections) :when (= id (:id identity))]
                           (cancel! :rotated))
                         (sweep!) identity)))
     :local-handoff! #(local-handoff! conn origin % (clock))}))
