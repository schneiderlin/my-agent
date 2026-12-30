(ns com.zihao.my-agent-missionary.desktop-portal
  "Local owner opt-in. Only the loopback proxy receives the per-launch credential."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.my-agent-missionary.desktop-tailnet :as remote]
            [com.zihao.my-agent-missionary.http :as http]
            [com.zihao.my-agent-missionary.server :as server])
  (:import [java.nio.file Files LinkOption StandardCopyOption]
           [java.nio.file.attribute FileAttribute PosixFilePermissions]
           [java.security MessageDigest SecureRandom]
           [java.util HexFormat]))

(defn registration-dir []
  (let [os (System/getProperty "os.name") home (System/getProperty "user.home")]
    (io/file (cond
               (= os "Mac OS X") (io/file home "Library" "Application Support")
               (str/starts-with? os "Windows") (System/getenv "APPDATA")
               :else (or (System/getenv "XDG_CONFIG_HOME") (io/file home ".config")))
             "FrameProbePortal")))

(defn- publish! [file registration]
  (let [dir (.toPath (.getParentFile file))
        posix? (.contains (.supportedFileAttributeViews (.getFileSystem dir)) "posix")
        attrs (fn [mode] (into-array FileAttribute
                            (when posix? [(PosixFilePermissions/asFileAttribute (PosixFilePermissions/fromString mode))])))
        _ (Files/createDirectories dir (attrs "rwx------"))
        _ (when (or (Files/isSymbolicLink dir)
                    (and posix? (not= (PosixFilePermissions/fromString "rwx------")
                                      (Files/getPosixFilePermissions dir (make-array LinkOption 0)))))
            (throw (ex-info "Private Portal directory required" {})))
        tmp (Files/createTempFile dir ".registration-" ".tmp" (attrs "rw-------"))]
    (try
      (spit (.toFile tmp) (json/write-str registration) :encoding "UTF-8")
      (Files/move tmp (.toPath file) (into-array java.nio.file.CopyOption
                                       [StandardCopyOption/ATOMIC_MOVE StandardCopyOption/REPLACE_EXISTING]))
      (finally (Files/deleteIfExists tmp)))))

(defn- start! [file accounts identity origin local]
  (let [secret (.formatHex (HexFormat/of) (.generateSeed (SecureRandom.) 32))
        sessions (atom {})
        assets (remote/web-assets)
        authenticate (fn [headers]
                       (let [device (get headers "x-portal-device")
                             credential (get headers "x-portal-key" "")]
                         (when (and (= "127.0.0.1:3468" (get headers "host"))
                                    (re-matches #"nodekey:[a-f0-9]{64}" (or device ""))
                                    (MessageDigest/isEqual (.getBytes secret "UTF-8") (.getBytes credential "UTF-8")))
                           (locking sessions
                             (when @sessions
                               (when (<= (get-in @sessions [device :expires_at] 0) (System/currentTimeMillis))
                                 (let [grant (account/local-handoff! accounts (:token identity))]
                                   (swap! sessions assoc device (account/complete-handoff! accounts (:handoff_ticket grant)))))
                               (get-in @sessions [device :token]))))))
        handler (remote/remote-handler assets "http://127.0.0.1:3468" origin authenticate local)
        listener (server/listen! handler "127.0.0.1" 3468)]
    (try
      (publish! file {:name "My Agent" :port 3468 :proxyKey secret})
      (catch Exception e (.stop listener) (throw e)))
    (let [watcher (when-let [refresh! (:refresh! assets)]
                    (future (loop [] (Thread/sleep 1000) (refresh!) (recur))))]
      (fn []
        (when watcher (future-cancel watcher))
        (let [issued (locking sessions (first (reset-vals! sessions nil)))]
          (try
            (Files/deleteIfExists (.toPath file))
            (finally
              (try (doseq [{:keys [token]} (vals issued)] (account/logout! accounts token))
                   (finally (.stop listener))))))))))

(defn open! [dir portal-dir accounts identity origin local]
  (let [file (io/file portal-dir "my-agent.portal.json")
        marker (io/file dir "portal-enabled")
        running (atom nil)
        enable! #(when-not @running (reset! running (start! file accounts identity origin local)))
        close! (fn [] (locking running (when-let [stop! (first (reset-vals! running nil))] (stop!))))]
    (try
      (when (and (.isFile marker) (= (:user_id identity) (slurp marker))) (enable!))
      (catch Exception _ (println "Desktop Portal unavailable")))
    {:close! close!
     :settings (fn [{:keys [headers request-method local-desktop?] :as request}]
                 (try
                   (if-not (and local-desktop? (= origin (str "http://" (get headers "host")))
                                (or (= origin (get headers "origin"))
                                    (and (= :get request-method) (nil? (get headers "origin"))))
                                (#{:get :post} request-method)
                                (some? (:user_id identity))
                                (= (:user_id identity) (:user_id (account/browser-identity accounts
                                                                   (account/cookie-token request "server-session")))))
                     (http/response 403 {:error {:code :forbidden}})
                     (locking running
                       (when (= :post request-method)
                         (case (:enabled (http/input request 128))
                           true (when-not @running
                                  (enable!)
                                  (try (spit marker (:user_id identity))
                                       (catch Exception e (close!) (throw e))))
                           false (try (Files/deleteIfExists (.toPath marker)) (finally (close!)))
                           (throw (ex-info "Invalid setting" {:status 400 :code :invalid_request}))))
                       (http/response 200 {:enabled (boolean @running)})))
                   (catch Exception e (http/error-response e))))}))
