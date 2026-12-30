(ns com.zihao.my-agent-missionary.chatgpt-auth
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.my-agent-missionary.chatgpt-auth.loopback :as loopback]
            [com.zihao.my-agent-missionary.chatgpt-auth.oauth :as oauth :refer [check!]])
  (:import [java.net ServerSocket]
           [java.nio.file CopyOption Files LinkOption OpenOption Path StandardCopyOption StandardOpenOption]
           [java.nio.file.attribute FileAttribute PosixFilePermissions]))

;; Only local commits hold the service monitor. Grant rotation has a separate
;; lock per registration so a slow provider never stalls other accounts.
(deftype Service [^Path file state report!])

(defn- failure [^Service s operation e]
  ;; An initial login also fetches models, and fetching models can rotate a
  ;; token. Report only the innermost failed operation, never the raw cause.
  (if (::reported (ex-data e)) e
    (let [{:keys [error status-code]} (ex-data e)
          status (when (and (integer? status-code) (<= 100 status-code 599)) status-code)
          reason (or (#{:dns :network :connect :tls :timeout :invalid-grant :token-request-failed
                        :request-failed :invalid-response :invalid-grant-response :invalid-discovery
                        :invalid-identity :wrong-account :wrong-client :invalid-issuer :invalid-callback
                        :authorization-denied :scope-required :storage :no-models :session-changed
                        :not-connected :unknown-account :revocation-unconfirmed} error) :unavailable)
          category (cond
                     (or (= 408 status) (= :timeout reason)) :Timeout
                     (#{:dns :network :connect :tls} reason) :Transport
                     (= 429 status) :RateLimit
                     (and status (>= status 500)) :Provider
                     (#{:invalid-response :invalid-grant-response :invalid-discovery :no-models} reason) :InvalidResponse
                     (= :storage reason) :Configuration
                     (= :unavailable reason) :Internal
                     :else :Authentication)
          facts (cond-> {:operation operation :error reason :category category}
                  status (assoc :status-code status))]
      (when-let [report! (.-report! s)] (report! facts))
      (ex-info (name reason) (assoc facts ::reported true)))))

(def ^:private windows? (= "\\" java.io.File/separator))

(defn- permissions [mode]
  ;; Windows inherits the protected owner-only DACL installed by Desktop.
  (if windows? (make-array FileAttribute 0)
      (into-array FileAttribute [(PosixFilePermissions/asFileAttribute (PosixFilePermissions/fromString mode))])))

(defn- write! [^Path file db]
  (let [tmp (Files/createTempFile (.getParent file) ".credentials-" ".tmp" (permissions "rw-------"))]
    (try
      (Files/writeString tmp (json/write-str db) (into-array OpenOption [StandardOpenOption/WRITE StandardOpenOption/SYNC]))
      (Files/move tmp file (into-array CopyOption [StandardCopyOption/ATOMIC_MOVE StandardCopyOption/REPLACE_EXISTING]))
      (finally (Files/deleteIfExists tmp)))))

(defn service [dir & [report!]]
  (try
    (let [^Path root (if (instance? Path dir) dir (.toPath (io/file dir)))
          file (.resolve root "credentials.json")
          nofollow (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])]
      (when-not windows? (Files/createDirectories root (permissions "rwx------")))
      (check! (Files/isDirectory root nofollow) :storage)
      (when-not windows? (Files/setPosixFilePermissions root (PosixFilePermissions/fromString "rwx------")))
      (when (Files/notExists file nofollow)
        (write! file {:host (str "urn:uuid:" (random-uuid)) :accounts []}))
      (check! (Files/isRegularFile file nofollow) :storage)
      (when-not windows? (Files/setPosixFilePermissions file (PosixFilePermissions/fromString "rw-------")))
      (let [db (json/read-str (Files/readString file) :key-fn keyword)]
        (check! (and (oauth/present? (:host db)) (vector? (:accounts db))) :storage)
        (Service. file (atom {:db (dissoc db :active)}) report!)))
    (catch Exception _ (check! false :storage))))

(defn- database [^Service s]
  (let [db (:db @(.-state s))]
    (check! db :closed)
    db))

(defn- commit! [^Service s db error]
  (try (write! (.-file s) db)
       (catch Exception _ (check! false :storage)))
  (swap! (.-state s) assoc :db db :error error)
  nil)

(defn- account! [db id]
  (or (some #(when (= id (:id %)) %) (:accounts db))
      (check! false :unknown-account)))

(defn- connected? [a]
  (boolean (and (not (:needs-consent a)) (oauth/present? (:access a)) (oauth/present? (:refresh a)))))

(defn status [^Service s]
  (let [{:keys [db pending error]} @(.-state s)]
    (cond-> {:accounts (mapv (fn [{:keys [id label email catalog] :as a}]
                               {:id id :label label :email email :connected (connected? a)
                                :models (if (connected? a) (or catalog []) [])}) (:accounts db))
             :pending (boolean pending)}
      error (assoc :error error))))

(defn cancel! [^Service s]
  (locking s
    (when-let [pending (:pending @(.-state s))]
      (swap! (.-state s) dissoc :pending)
      (.close ^ServerSocket pending))))

(defn close! [^Service s]
  (locking s
    (cancel! s)
    (reset! (.-state s) nil)))

(defn- replace-account [db account]
  (update db :accounts #(mapv (fn [a] (if (= (:id a) (:id account)) account a)) %)))

(defn rename! [s id label]
  (locking s
    (check! (oauth/present? label) :invalid-label)
    (let [db (database s) label (str/trim label)]
      (check! (and (<= (count label) 64)
                   (not-any? #(and (not= id (:id %)) (= label (:label %))) (:accounts db))) :invalid-label)
      (commit! s (replace-account db (assoc (account! db id) :label label)) nil))))

(defn- disconnect! [s db account error]
  (commit! s (replace-account db (select-keys account [:id :label :email :subject :client])) error))

(defn- rotation-lock [^Service s id]
  (locking s
    (account! (database s) id)
    (or (get-in @(.-state s) [:locks id])
        (let [lock (Object.)]
          (swap! (.-state s) assoc-in [:locks id] lock)
          lock))))

(defn sign-out! [^Service s id]
  (locking (rotation-lock s id)
    (let [account (locking s
                    (let [db (database s) a (account! db id)]
                      (cancel! s)
                      (disconnect! s db a nil)
                      a))]
      (when (:refresh account)
        (try (oauth/revoke! account)
             (catch Exception e
               (failure s :revoke e)
               (locking s
                 (when @(.-state s) (swap! (.-state s) assoc :error :revocation-unconfirmed)))))))))

(defn- save-session! [s db account label]
  (let [id (or (:id account) (str (random-uuid)))
        db (if (:id account)
             (replace-account db account)
             (update db :accounts conj
                     (assoc account :id id
                            :label (if (oauth/present? label) (str/trim label)
                                       (str (or (:email account) "ChatGPT") " #" (inc (count (:accounts db))))))))]
    (commit! s db (when-not (connected? account) :scope-required))
    id))

(defn access-token! [^Service s id]
  (locking (rotation-lock s id)
    (let [account (account! (database s) id)]
      (check! (connected? account) :not-connected)
      (if (> (:expires account) (+ 60 (oauth/now)))
        (:access account)
        (try
          (let [renewed (oauth/refresh! account)]
            (locking s
              (let [db (database s) current (account! db id)]
                (check! (= (:refresh account) (:refresh current)) :session-changed)
                (save-session! s db (merge renewed (select-keys current [:label :catalog])) nil)
                (check! (connected? renewed) :scope-required)
                (:access renewed))))
          (catch InterruptedException e (throw e))
          (catch Exception e
            (when (= :invalid-grant (:error (ex-data e)))
              (locking s
                (let [db (database s) current (account! db id)]
                  (when (= (:refresh account) (:refresh current))
                    (disconnect! s db current :reauthorize)))))
            (throw (failure s :refresh-token e))))))))

(defn- catalog-row [{:keys [slug display_name context_window visibility input_modalities
                            supported_reasoning_levels default_reasoning_level]}]
  (when (and (= "list" visibility) (oauth/present? slug))
    (let [efforts (into [] (comp (map :effort) (filter oauth/present?) (distinct)) supported_reasoning_levels)]
      (cond-> {:slug slug :display_name (if (oauth/present? display_name) display_name slug)
               :context_window (if (and (pos-int? context_window) (> context_window 4096)) context_window 128000)
               :supports-images (boolean (some #{"image"} input_modalities))
               :effort-options efforts}
        (some #{default_reasoning_level} efforts) (assoc :default-effort default_reasoning_level)))))

(defn refresh-catalog! [s id]
  (try
    (let [token (access-token! s id)
          catalog (into [] (keep catalog-row) (oauth/models token))]
      (check! (seq catalog) :no-models)
      (locking s
        (let [db (database s) account (account! db id)]
          (check! (= token (:access account)) :session-changed)
          (commit! s (replace-account db (assoc account :catalog catalog)) nil))))
    (catch Exception e (throw (failure s :list-models e)))))

(defn- complete! [^Service s listener account label attempt params]
  (try
    (check! params :timeout)
    (check! (not (contains? params "error")) :authorization-denied)
    (check! (= oauth/issuer (get params "iss" oauth/issuer)) :invalid-issuer)
    (let [client (get params "client_id" (:client account))
          code (get params "code")]
      (check! (and (oauth/present? code) (oauth/present? client) (not= oauth/dynamic-client client)) :invalid-callback)
      (locking s
        (check! (identical? listener (:pending @(.-state s))) :cancelled)
        (check! (if account (= client (:client account))
                    (not-any? #(= client (:client %)) (:accounts (database s)))) :wrong-client))
      ;; Network IO must not prevent cancellation, sign-out or close from
      ;; invalidating this callback while a code exchange is in flight.
      (let [session (oauth/exchange account client attempt code)
            id (locking s
                 (check! (identical? listener (:pending @(.-state s))) :cancelled)
                 (when account
                   (check! (identical? account (account! (database s) (:id account))) :session-changed))
                 (save-session! s (database s) session label))]
        (when (connected? session) (refresh-catalog! s id))
        (locking s
          (when (identical? listener (:pending @(.-state s)))
            (swap! (.-state s) dissoc :pending)))))
    (catch Exception e
      (locking s
        (when (identical? listener (:pending @(.-state s)))
          (swap! (.-state s) assoc :pending nil :error (:error (ex-data (failure s :authorize e)))))))))

(defn authorize! [^Service s id & [label]]
  (locking s
    (let [db (database s)
          account (when (some? id) (account! db id))
          listener (loopback/open!)]
      (cancel! s)
      (swap! (.-state s) assoc :pending listener :error nil)
      (try
        (let [attempt (oauth/attempt (:host db) account (loopback/redirect listener))]
          (loopback/listen! listener (:state attempt) #(complete! s listener account label attempt %))
          (:url attempt))
        (catch Exception _ (cancel! s) (check! false :authorization-failed))))))
