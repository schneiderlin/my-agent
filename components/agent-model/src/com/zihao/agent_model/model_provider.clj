(ns com.zihao.agent-model.model-provider
  "Trusted host capabilities for user-owned model configuration; no HTTP or signals."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-model.interface.compaction-templates :as templates]
            [com.zihao.agent-model.interface.provider-presets :as presets]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.net URI]))

(def ^:private sql-options {:builder-fn rs/as-unqualified-lower-maps})
(def protocols #{:openai-chat-completions :openai-responses :anthropic-messages})
(defn- fail! [code] (throw (ex-info (name code) {:code code})))
(defn- nonblank? [x] (and (string? x) (not (str/blank? x))))
(defn- owner! [user] (when-not (nonblank? user) (fail! :user_required)) user)
(defn- rows [s sql & args]
  (jdbc/execute! (:db s) (into [sql] args) sql-options))
(defn- row [s sql & args] (first (apply rows s sql args)))
(defn- transaction [s f]
  (if-let [run (:transaction s)]
    (run f)
    (jdbc/with-transaction [tx (:db s)] (f (assoc s :db tx)))))
(defn- fields! [data allowed]
  (when-not (and (map? data) (every? allowed (keys data))) (fail! :invalid_model_fields)))

(defn service
  "Open independent tables in path. user arguments MUST come from authenticated
   host authority. IDs are generated here and can never be reassigned."
  [path]
  (io/make-parents path)
  (let [s {:db (jdbc/get-datasource {:dbtype "sqlite" :dbname path :busy_timeout 5000})}]
    (doseq [sql ["CREATE TABLE IF NOT EXISTS model_providers (
                   id TEXT PRIMARY KEY, user_id TEXT NOT NULL, config_edn TEXT NOT NULL,
                   credential TEXT, deleted INTEGER NOT NULL DEFAULT 0)"
                 "CREATE TABLE IF NOT EXISTS user_models (
                   id TEXT PRIMARY KEY, user_id TEXT NOT NULL, provider_id TEXT NOT NULL,
                   config_edn TEXT NOT NULL)"
                 "CREATE INDEX IF NOT EXISTS model_providers_user ON model_providers(user_id)"
                 "CREATE INDEX IF NOT EXISTS user_models_user ON user_models(user_id)"]]
      (rows s sql))
    s))

(defn- provider-row! [s user id]
  (owner! user)
  (or (if-let [lookup (:provider s)] (lookup user id)
        (row s "SELECT * FROM model_providers WHERE id = ? AND user_id = ?" id user))
      (fail! :provider_not_found)))
(defn- active-provider! [s user id]
  (let [p (provider-row! s user id)]
    (when (= 1 (:deleted p)) (fail! :provider_not_found)) p))
(defn- provider-config! [data]
  (fields! data #{:name :protocol :base-url})
  (let [uri (try (URI. ^String (:base-url data)) (catch Exception _ nil))]
    (when-not (and (nonblank? (:name data)) (protocols (:protocol data))
                   uri (#{"http" "https"} (.getScheme uri))
                   (nonblank? (.getHost uri)) (nil? (.getUserInfo uri))
                   (nil? (.getQuery uri)) (nil? (.getFragment uri)))
      (fail! :invalid_provider)))
  data)
(defn- credential! [key]
  (when-not (nonblank? key) (fail! :invalid_credential)) key)
(defn- public-provider [p]
  (assoc (edn/read-string (:config_edn p)) :id (:id p)
         :credential-present? (nonblank? (:credential p))))

(declare create-model! insert-model!)

(defn create-provider!
  ([s user data credential] (create-provider! s user data credential nil))
  ([s user data credential initial-model]
   (owner! user)
   (let [preset (when (contains? data :preset-id)
                  (fields! data #{:preset-id})
                  (when initial-model (fail! :invalid_model_fields))
                  (or (presets/by-id (:preset-id data)) (fail! :invalid_provider)))
         config (provider-config! (if preset
                                    (-> (select-keys preset [:name :protocol :base-url])
                                        (update :protocol keyword))
                                    data))
         key (credential! credential) id (str (random-uuid))]
     (transaction s
       (fn [s]
         (if-let [insert (:insert-provider! s)] (insert user id config key)
           (rows s "INSERT INTO model_providers(id,user_id,config_edn,credential) VALUES (?,?,?,?)"
                 id user (pr-str config) key))
         (cond-> (public-provider (provider-row! s user id))
           preset
           (assoc :models [(insert-model! s user id {:preset-id (:id preset)})])
           initial-model
           (assoc :models [(create-model! s user (assoc initial-model :provider-id id))])))))))
(defn update-provider! [s user id data]
  (provider-config! data)
  (if-let [update! (:update-provider! s)] (update! (owner! user) id data)
    (do (when (some #(-> % :config_edn edn/read-string :preset-id)
                    (rows s "SELECT config_edn FROM user_models WHERE provider_id = ? AND user_id = ?"
                          id (owner! user)))
          (fail! :invalid_provider))
        (rows s "UPDATE model_providers SET config_edn = ? WHERE id = ? AND user_id = ? AND deleted = 0"
              (pr-str data) id user)))
  (public-provider (active-provider! s user id)))
(defn set-credential!
  "Rotate or repair credentials, including a deleted provider's identity.
   Nil removes the credential without changing provider or model identity.
   Repair does not restore that provider to new-session selection."
  [s user id credential]
  (when (some? credential) (credential! credential))
  (provider-row! s user id)
  (if-let [rotate (:credential! s)] (rotate user id credential false)
    (rows s "UPDATE model_providers SET credential = ? WHERE id = ? AND user_id = ?"
          credential id user))
  nil)
(defn delete-provider! [s user id]
  (provider-row! s user id)
  (if-let [rotate (:credential! s)] (rotate user id nil true)
    (rows s "UPDATE model_providers SET credential = NULL, deleted = 1 WHERE id = ? AND user_id = ?" id user))
  nil)
(defn list-providers [s user]
  (mapv public-provider (if-let [providers (:providers s)] (providers (owner! user))
                          (rows s "SELECT * FROM model_providers WHERE user_id = ? AND deleted = 0 ORDER BY id"
                                (owner! user)))))
(defn current-credential
  "Execution-only capability. Never return this value to HTTP or persistence."
  [s user provider-id]
  (if-let [read-key (:read-key s)]
    (read-key user provider-id)
    (let [p (provider-row! s user provider-id)]
      (or (not-empty (:credential p)) (fail! :provider_credential_missing)))))

(defn- model-config! [data]
  (fields! data #{:name :provider-id :remote-model :context-window :max-output-tokens
                  :supports-images :effort-options :default-effort :reasoning-replay
                  :compaction-template-id})
  (let [{:keys [name provider-id remote-model context-window max-output-tokens
                supports-images effort-options default-effort reasoning-replay]} data
        options (or effort-options [])]
    (when-not (and (every? nonblank? [name provider-id remote-model])
                   (pos-int? context-window) (pos-int? max-output-tokens)
                   (< (+ max-output-tokens (max 64 (min 4096 (quot context-window 20)))) context-window)
                   (boolean? supports-images) (vector? options)
                   (every? nonblank? options) (= (count options) (count (distinct options))))
      (fail! :invalid_model))
    (when-not (and (or (nil? default-effort) (some #{default-effort} options))
                   (or (nil? reasoning-replay) (boolean? reasoning-replay))
                   (or (nil? (:compaction-template-id data))
                       (some #{(:compaction-template-id data)} templates/ids)))
      (fail! :invalid_model))
    (assoc data :effort-options options)))
(defn- validate-provider-model! [s user data]
  (let [p (edn/read-string (:config_edn (active-provider! s user (:provider-id data))))]
    (when (and (:reasoning-replay data) (not= :openai-chat-completions (:protocol p)))
      (fail! :invalid_model))) data)
(defn- model-row [s user id]
  (if-let [lookup (:model s)] (lookup user id)
    (row s "SELECT * FROM user_models WHERE id = ? AND user_id = ?" id user)))
(defn- model-row! [s user id]
  (or (model-row s (owner! user) id) (fail! :model_not_found)))
(defn- public-model [{:keys [id config_edn provider_id]}]
  (let [{:keys [preset-id] :as config} (edn/read-string config_edn)]
    (if preset-id
      (let [initial (or (:initial-model (presets/by-id preset-id)) (fail! :invalid_model))]
        (assoc (model-config! (assoc initial :provider-id provider_id)) :id id :preset-id preset-id))
      (assoc config :id id))))

(defn current-compaction-template [s user model-id]
  (or (when (or (:db s) (:model s))
        (some-> (model-row s user model-id)
                public-model :compaction-template-id))
      templates/default-id))

(defn static-chat-model [owner {:keys [base-url remote-model] :as data} key]
  (owner! owner)
  (credential! key)
  (let [provider (provider-config! {:name base-url :protocol :openai-chat-completions :base-url base-url})
        model (model-config! (assoc (dissoc data :base-url) :provider-id base-url
                                    :name remote-model :supports-images false))]
    {:config (merge (select-keys provider [:protocol :base-url])
                    (dissoc model :effort-options) {:user-id owner :model-id remote-model})
     :catalogue {:read-key (fn [user provider-id]
                             (when-not (and (= owner user) (= base-url provider-id))
                               (fail! :provider_not_found))
                             key)}}))

(defn- insert-model! [s user provider-id config]
  (let [id (str (random-uuid))]
    (if-let [save (:save-model! s)] (save user id provider-id config true)
      (rows s "INSERT INTO user_models(id,user_id,provider_id,config_edn) VALUES (?,?,?,?)"
            id user provider-id (pr-str config)))
    (public-model (model-row! s user id))))
(defn create-model! [s user data]
  (let [data (validate-provider-model! s user (model-config! data))]
    (insert-model! s user (:provider-id data) data)))
(defn update-model! [s user id data]
  (when (:preset-id (public-model (model-row! s user id)))
    (fail! :invalid_model_fields))
  (let [data (validate-provider-model! s user (model-config! data))]
    (if-let [save (:save-model! s)] (save user id (:provider-id data) data false)
      (rows s "UPDATE user_models SET provider_id = ?, config_edn = ? WHERE id = ? AND user_id = ?"
            (:provider-id data) (pr-str data) id user))
    (public-model (model-row! s user id))))
(defn delete-model! [s user id]
  (model-row! s user id)
  (if-let [remove! (:delete-model! s)] (remove! user id)
    (rows s "DELETE FROM user_models WHERE id = ? AND user_id = ?" id user)) nil)
(defn- stored-models [s user]
  (mapv public-model
        (if-let [models (:models s)] (models (owner! user))
          (rows s "SELECT m.* FROM user_models m JOIN model_providers p ON p.id = m.provider_id
                 AND p.user_id = m.user_id WHERE m.user_id = ? AND p.deleted = 0 ORDER BY m.id"
                (owner! user)))))
(defn list-models [s user]
  (into (stored-models s user) (when-let [available (:chatgpt-models s)] (available user))))

(defn- stored-model [s user model-id]
  (transaction s
    (fn [s]
      (let [model (validate-provider-model! s user (public-model (model-row! s user model-id)))
            provider (edn/read-string (:config_edn (active-provider! s user (:provider-id model))))]
        (merge model (select-keys provider [:protocol :base-url]))))))

(defn resolve-config [s user model-id effort]
  (owner! user)
  (let [plan (when-let [available (:chatgpt-models s)]
               (some #(when (= model-id (:id %)) %) (available user)))
        model (or plan (stored-model s user model-id))
        selected (or effort (:default-effort model))]
    (when (and selected (not (some #{selected} (:effort-options model))))
      (fail! :invalid_effort))
    (cond-> (assoc (select-keys model [:name :provider-id :remote-model :context-window :protocol :base-url
                                       :max-output-tokens :supports-images :reasoning-replay])
                   :user-id user :model-id model-id)
      plan (assoc :provider-source :chatgpt-plan :provider-label (:provider-label plan))
      selected (assoc :effort selected))))
