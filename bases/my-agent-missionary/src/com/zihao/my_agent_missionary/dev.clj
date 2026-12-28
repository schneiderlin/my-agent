(ns com.zihao.my-agent-missionary.dev
  "Local development composition for the product host.

   Adds two things a real deployment must not have: a fallback magic-link mailer
   that prints the sign-in URL into the service log, and a one-time account
   bootstrap command that does not need OAuth or a mail provider.

   Missionary is the BAML host's successor, so it reads the same
   `MY_AGENT_SERVER_CONFIG` file (default `~/.config/my-agent/server.dev.json`)
   for the GitHub app and Resend mail sender instead of keeping a second copy of
   the secrets. Explicit EDN config in `config.dev.edn` always wins, and the
   log-only mailer is used only when no real sender is configured."
  (:require [com.zihao.agent-account.interface :as account]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.my-agent-missionary.server :as server]))

(defn send-to-file!
  "Dev :send! adapter. Writes and prints the sign-in URL instead of mailing it,
   so a manual browser login needs no mail provider. Never use in deployment."
  [path]
  (fn [{:keys [to url]}]
    (let [line (str (System/currentTimeMillis) "\t" to "\t" url)]
      (io/make-parents path)
      (spit path (str line "\n") :append true)
      (println (str "[dev-mail] " to " " url))
      (flush)
      true)))

(defn legacy-config-path
  []
  (or (not-empty (System/getenv "MY_AGENT_SERVER_CONFIG"))
      (str (System/getProperty "user.home") "/.config/my-agent/server.dev.json")))

(defn legacy-auth-config
  "Credential config carried over from the BAML host's JSON file: the same GitHub
   app and the same Resend sender. Lifetimes keep Missionary's own defaults."
  [path]
  (when (and path (.exists (io/file path)))
    (let [config (json/read-str (slurp path) :key-fn keyword)
          magic (:magic_link config)]
      (cond-> {}
        (and (string? (:github_client_id config))
             (not (str/blank? (:github_client_id config)))
             (string? (:github_client_secret config))
             (not (str/blank? (:github_client_secret config))))
        (assoc :github {:client-id (:github_client_id config)
                        :client-secret (:github_client_secret config)})

        (and (map? magic) (string? (:from magic)) (not (str/blank? (:from magic)))
             (string? (:resend_api_key magic)) (not (str/blank? (:resend_api_key magic))))
        (assoc :mail {:from (:from magic) :api-key (:resend_api_key magic)})))))

(defn dev-config
  "Fill missing credentials from the retired BAML config. Use the dev mail
   adapter only as a fallback when neither a sender nor mail credentials exist."
  [config]
  (let [legacy (or (legacy-auth-config (legacy-config-path)) {})
        config (reduce-kv (fn [config key value]
                            (if (some? (get config key)) config (assoc config key value)))
                          config
                          legacy)]
    (if-let [path (and (nil? (:send! config))
                       (nil? (:mail config))
                       (:dev-mail-file config))]
      (assoc config :send! (send-to-file! path))
      config)))

(defn bootstrap!
  "Create the first administrator and bind one sign-in identity to it.
   Trusted host access: run it while no product host owns the database."
  [{:keys [data-dir origin] :or {data-dir "data/product"}} email label]
  (let [authority (account/open! {:db-path (str (io/file data-dir "accounts.sqlite"))
                                  :origin origin})
        administrator (try (account/bootstrap-admin! authority label)
                           (catch clojure.lang.ExceptionInfo e
                             (if (= :already_initialized (:code (ex-data e)))
                               (throw (ex-info "Account database already has users; bootstrap only runs once."
                                               (ex-data e)))
                               (throw e))))
        user-id (:user_id administrator)]
    (account/bind-identity! authority user-id user-id "email" email)
    (println (str "admin user_id=" user-id " email=" (str/lower-case (str/trim email))))
    (flush)
    {:user-id user-id :email (str/lower-case (str/trim email))}))

(defn -main [& [command config-file & args]]
  (when-not (and command config-file)
    (throw (ex-info (str "Usage: com.zihao.my-agent-missionary.dev server CONFIG.edn"
                         " | com.zihao.my-agent-missionary.dev bootstrap CONFIG.edn EMAIL [LABEL]")
                    {:code :usage})))
  (let [config (server/file-config config-file)]
    (case command
      "server" (let [wrap-articles (when (:article-content-root config)
                                     (requiring-resolve 'com.zihao.my-agent-articles.dev/wrap-articles))
                     host (server/open! (dev-config config))]
                 (server/serve! (cond-> host wrap-articles (update :handler wrap-articles config))
                                config))
      "bootstrap" (apply bootstrap! config args)
      (throw (ex-info (str "Unknown command: " command) {:code :usage})))))
