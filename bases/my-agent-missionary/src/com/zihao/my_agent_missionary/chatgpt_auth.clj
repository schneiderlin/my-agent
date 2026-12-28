(ns com.zihao.my-agent-missionary.chatgpt-auth
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [com.zihao.my-agent-missionary.chatgpt-auth.loopback :as loopback]
            [com.zihao.my-agent-missionary.chatgpt-auth.oauth :as oauth :refer [check!]])
  (:import [java.net ServerSocket]
           [java.nio.file CopyOption Files LinkOption OpenOption Path StandardCopyOption StandardOpenOption]
           [java.nio.file.attribute FileAttribute PosixFilePermissions]))

;; The host owns one service per private directory. All mutations, including
;; rotating refresh grants and their durable replacement, serialize on it.
(deftype Service [^Path file state])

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

(defn service [dir]
  (try
    (let [^Path root (if (instance? Path dir) dir (.toPath (io/file dir)))
          file (.resolve root "credentials.json")
          nofollow (into-array LinkOption [LinkOption/NOFOLLOW_LINKS])]
      (when-not windows? (Files/createDirectories root (permissions "rwx------")))
      (check! (Files/isDirectory root nofollow) :storage)
      (when-not windows? (Files/setPosixFilePermissions root (PosixFilePermissions/fromString "rwx------")))
      (when (Files/notExists file nofollow)
        (write! file {:host (str "urn:uuid:" (random-uuid)) :accounts [] :active nil}))
      (check! (Files/isRegularFile file nofollow) :storage)
      (when-not windows? (Files/setPosixFilePermissions file (PosixFilePermissions/fromString "rw-------")))
      (let [db (json/read-str (Files/readString file) :key-fn keyword)]
        (check! (and (oauth/present? (:host db)) (vector? (:accounts db))) :storage)
        (Service. file (atom {:db db}))))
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
    (cond-> {:accounts (mapv #(assoc (select-keys % [:id :label]) :connected (connected? %)) (:accounts db))
             :active (:active db) :pending (boolean pending)}
      error (assoc :error error))))

(defn- cancel! [^Service s]
  (when-let [pending (:pending @(.-state s))]
    (swap! (.-state s) dissoc :pending)
    (.close ^ServerSocket pending)))

(defn close! [^Service s]
  (locking s
    (cancel! s)
    (reset! (.-state s) nil)))

(defn select! [s id]
  (locking s
    (let [db (database s)]
      (check! (connected? (account! db id)) :not-connected)
      (cancel! s)
      (commit! s (assoc db :active id) nil))))

(defn- replace-account [db account]
  (update db :accounts #(mapv (fn [a] (if (= (:id a) (:id account)) account a)) %)))

(defn- disconnect! [s db account error]
  (commit! s (cond-> (replace-account db (select-keys account [:id :label :email :subject :client]))
               (= (:id account) (:active db)) (assoc :active nil)) error))

(defn sign-out! [s id]
  (locking s
    (let [db (database s)
          account (account! db id)]
      (cancel! s)
      (disconnect! s db account
                   (when (and (:refresh account) (not (try (oauth/revoke! account) (catch Exception _ false))))
                     :revocation-unconfirmed)))))

(defn- save-session! [s db account]
  (let [id (or (:id account) (str (random-uuid)))
        db (if (:id account)
             (replace-account db account)
             (update db :accounts conj
                     (assoc account :id id
                            :label (str (or (:email account) "ChatGPT") " #" (inc (count (:accounts db)))))))]
    (if (connected? account)
      (commit! s (assoc db :active id) nil)
      (commit! s (cond-> db (= id (:active db)) (assoc :active nil)) :scope-required))))

(defn- complete! [^Service s listener account attempt params]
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
      ;; Network IO must not prevent selection, sign-out or close from
      ;; invalidating this callback while a code exchange is in flight.
      (let [session (oauth/exchange account client attempt code)]
        (locking s
          (when (identical? listener (:pending @(.-state s)))
            (when account
              (check! (identical? account (account! (database s) (:id account))) :session-changed))
            (save-session! s (database s) session)
            (swap! (.-state s) dissoc :pending)))))
    (catch Exception e
      (locking s
        (when (identical? listener (:pending @(.-state s)))
          (swap! (.-state s) assoc :pending nil :error (or (:error (ex-data e)) :authorization-failed)))))))

(defn authorize! [^Service s id]
  (locking s
    (let [db (database s)
          account (when (some? id) (account! db id))
          listener (loopback/open!)]
      (cancel! s)
      (swap! (.-state s) assoc :pending listener :error nil)
      (try
        (let [attempt (oauth/attempt (:host db) account (loopback/redirect listener))]
          (loopback/listen! listener (:state attempt) #(complete! s listener account attempt %))
          (:url attempt))
        (catch Exception _ (cancel! s) (check! false :authorization-failed))))))

(defn access-token! [s id]
  (locking s
    (let [db (database s)
          account (account! db id)]
      (check! (and (= id (:active db)) (connected? account)) :not-active)
      (if (> (:expires account) (+ 60 (oauth/now)))
        (:access account)
        (let [renewed (try (oauth/refresh! account)
                           (catch Exception e
                             (when (= :invalid-grant (:error (ex-data e)))
                               (disconnect! s db account :reauthorize))
                             (check! false :refresh-failed)))]
          (save-session! s db renewed)
          (check! (connected? renewed) :scope-required)
          (:access renewed))))))

(defn models! [s id]
  (locking s (oauth/models (access-token! s id))))
