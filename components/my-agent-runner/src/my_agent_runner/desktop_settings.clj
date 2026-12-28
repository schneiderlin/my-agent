(ns my-agent-runner.desktop-settings
  "Desktop identity registry. Secrets live in separate owner-only credential files."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.data.json :as json]
            [my-agent-runner.credentials :as credentials])
  (:import [java.math BigInteger]
           [java.security MessageDigest]))

(defn- settings-path [app-data-dir]
  (fs/path app-data-dir "settings.json"))

(def ^:private diagnostic-logging-modes #{:standard :detailed})

(defn- diagnostic-logging-mode [value]
  (let [mode (if (string? value) (keyword value) value)]
    (if (diagnostic-logging-modes mode) mode :standard)))

(defn profile-id
  [server]
  (let [origin (credentials/server-url server)
        digest (.digest (MessageDigest/getInstance "SHA-256")
                        (.getBytes origin "UTF-8"))]
    (format "%064x" (BigInteger. 1 digest))))

(defn profile-data-dir
  [app-data-dir server]
  (str (fs/path app-data-dir "servers" (profile-id server))))

(defn load-settings
  [app-data-dir default-server]
  ;; V1 credentials are deliberately not imported. Keep the old Server choice.
  (let [path (settings-path app-data-dir)
        saved (when (fs/exists? path)
                (try (json/read-str (slurp (str path)) :key-fn keyword)
                     (catch Exception _ (throw (ex-info "Cannot read Runner settings" {})))))
        server (some-> (or (:server saved) default-server) credentials/server-url)]
    (if (= 2 (:version saved))
      (update saved :diagnostic-logging diagnostic-logging-mode)
      {:version 2
       :server server
       :diagnostic-logging :standard
       :servers (if server [{:server server :accounts []}] [])})))

(defn- save-settings! [app-data-dir settings]
  (let [parent (fs/path app-data-dir)
        path (settings-path app-data-dir)]
    (fs/create-dirs parent)
    (let [temp (fs/create-temp-file {:dir parent :prefix ".settings-"})]
      (try
        (spit (str temp) (json/write-str settings))
        (fs/move temp path {:replace-existing true :atomic-move true})
        (finally
          (fs/delete-if-exists temp))))
    settings))

(defn load-server [app-data-dir default-server]
  (:server (load-settings app-data-dir default-server)))

(defn local-selected? [app-data-dir default-server]
  (let [{:keys [local server]} (load-settings app-data-dir default-server)]
    (or (nil? server) (not (fs/exists? (settings-path app-data-dir))) (true? local))))

(defn select-local! [app-data-dir default-server]
  ;; The last remote selection stays available. Never persist a transient port.
  (save-settings! app-data-dir (assoc (load-settings app-data-dir default-server) :local true)))

(defn load-diagnostic-logging [app-data-dir default-server]
  (:diagnostic-logging (load-settings app-data-dir default-server)))

(defn save-auto-updates! [app-data-dir default-server enabled?]
  (save-settings! app-data-dir (assoc (load-settings app-data-dir default-server)
                                     :auto-updates? (true? enabled?))))

(defn load-notifications-enabled [app-data-dir default-server]
  (true? (:notifications-enabled? (load-settings app-data-dir default-server))))

(defn save-ui-locale! [app-data-dir server locale]
  (when-not (contains? #{"zh" "en"} locale)
    (throw (ex-info "Unsupported Runner locale" {:code :ui-locale})))
  (save-settings! app-data-dir (assoc (load-settings app-data-dir server) :ui-locale locale)))

(defn save-diagnostic-logging! [app-data-dir default-server value]
  (let [mode (if (string? value) (keyword value) value)]
    (when-not (diagnostic-logging-modes mode)
      (throw (ex-info "Diagnostic logging must be standard or detailed"
                      {:code :diagnostic-logging})))
    (save-settings! app-data-dir
                    (assoc (load-settings app-data-dir default-server)
                           :diagnostic-logging mode))
    mode))

(defn save-notifications-enabled! [app-data-dir default-server enabled?]
  (let [enabled? (true? enabled?)]
    (save-settings! app-data-dir
                    (assoc (load-settings app-data-dir default-server)
                           :notifications-enabled? enabled?))
    enabled?))

(defn server-profile [app-data-dir server]
  (first (filter #(= server (:server %)) (:servers (load-settings app-data-dir server)))))

(defn save-server! [app-data-dir candidate]
  (let [server (credentials/server-url candidate)
        settings (load-settings app-data-dir server)]
    (save-settings! app-data-dir
                    (cond-> (assoc settings :server server :local false)
                      (not-any? #(= server (:server %)) (:servers settings))
                      (update :servers conj {:server server :accounts []})))
    server))

(defn identity-data-dir [app-data-dir server user-id]
  (str (fs/path (profile-data-dir app-data-dir server)
                "accounts" (if user-id
                             ;; Hash opaque account IDs; never use them as path segments.
                             (let [digest (.digest (MessageDigest/getInstance "SHA-256")
                                                   (.getBytes user-id "UTF-8"))]
                               ;; 128 bits keeps collision risk negligible while leaving
                               ;; room for atomic credential temp names under MAX_PATH.
                               (subs (format "%064x" (BigInteger. 1 digest)) 0 32))
                             "new"))))

(defn selected-data-dir [app-data-dir server]
  (identity-data-dir app-data-dir server (:user-id (server-profile app-data-dir server))))

(defn select-identity! [app-data-dir server user-id]
  (let [server (credentials/server-url server)
        settings (load-settings app-data-dir server)
        profile (first (filter #(= server (:server %)) (:servers settings)))]
    (when-not (some #(= user-id (:user-id %)) (:accounts profile))
      (throw (ex-info "Saved Runner identity not found" {})))
    (save-settings! app-data-dir
                    (-> settings
                        (assoc :server server)
                        (update :servers (fn [profiles]
                                           (mapv #(if (= server (:server %))
                                                    (assoc % :user-id user-id) %) profiles)))))
    (selected-data-dir app-data-dir server)))

(defn save-identity! [app-data-dir {:keys [server account runner_id] :as identity}]
  (let [user-id (:user_id account)]
    (when-not (and (string? user-id) (not (str/blank? user-id)))
      (throw (ex-info "Server must support persistent Runner accounts; update the Server" {:code :server-upgrade})))
    (let [dir (identity-data-dir app-data-dir server user-id)
          entry {:user-id user-id :runner-id runner_id
                 :identity-type (:identity_type account) :identity-value (:identity_value account)}]
      (credentials/save! dir (dissoc identity :desktop_completion_uri))
      (save-server! app-data-dir server)
      (save-settings! app-data-dir
                      (update (load-settings app-data-dir server) :servers
                              (fn [profiles]
                                (mapv #(if (= server (:server %))
                                         (assoc % :user-id user-id
                                                :accounts (conj (filterv (fn [a] (not= user-id (:user-id a)))
                                                                         (:accounts %)) entry)) %)
                                      profiles))))
      dir)))

(defn remove-identity! [app-data-dir server user-id]
  (save-settings! app-data-dir
                  (update (load-settings app-data-dir server) :servers
                          (fn [profiles]
                            (mapv #(if (= server (:server %))
                                     (cond-> (update % :accounts
                                                     (fn [accounts] (filterv (fn [a] (not= user-id (:user-id a))) accounts)))
                                       (= user-id (:user-id %)) (dissoc :user-id)) %)
                                  profiles))))
  (credentials/delete! (identity-data-dir app-data-dir server user-id)))

(defn public-profiles [app-data-dir server]
  (let [settings (load-settings app-data-dir server)
        selected-profile (some #(when (= (:server settings) (:server %)) %)
                               (:servers settings))
        selected-account (some #(when (= (:user-id selected-profile) (:user-id %)) %)
                               (:accounts selected-profile))]
    (cond->
     {:diagnostic-logging (:diagnostic-logging settings)
      :ui-locale (:ui-locale settings)
      :notifications-enabled? (true? (:notifications-enabled? settings))
      :servers (mapv :server (:servers settings))
      :identities (vec (mapcat (fn [profile]
                                (map #(-> %
                                          (dissoc :runner-id)
                                          (assoc :server (:server profile)
                                                 :selected? (and (= (:server settings) (:server profile))
                                                                 (= (:user-id profile) (:user-id %)))))
                                     (:accounts profile)))
                              (:servers settings)))}
      (:runner-id selected-account) (assoc :runner-id (:runner-id selected-account)))))
