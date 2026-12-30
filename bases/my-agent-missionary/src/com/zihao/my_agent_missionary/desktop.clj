(ns com.zihao.my-agent-missionary.desktop
  "Local child entry point. Only the launching desktop holds the control pipes."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.my-agent-missionary.desktop-store :as desktop-store]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [com.zihao.my-agent-missionary.desktop-plan :as plan]
            [com.zihao.my-agent-missionary.desktop-portal :as portal]
            [com.zihao.my-agent-missionary.desktop-tailnet :as tailnet]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]))

(defn- local-session [handler]
  ;; Loopback ports share a cookie jar. Never consume or replace the cookie
  ;; belonging to a separately configured development Server.
  (fn [request respond raise]
    (let [token (account/cookie-token request "desktop-session")
          request (assoc-in request [:headers "cookie"] (if token (str "server-session=" token) ""))]
      (handler request
               (fn [response]
                 (respond (if (get-in response [:headers "set-cookie"])
                            (update-in response [:headers "set-cookie"] str/replace-first
                                       #"^server-session=" "desktop-session=")
                            response)))
               raise))))

(defn- local-handler [delegate]
  (fn [{:keys [uri] :as request} respond raise]
    (cond
      (some #(str/starts-with? uri %) ["/api/runner/device/" "/api/runner/session/" "/api/admin/" "/admin"
                                       "/auth/github/" "/auth/email/" "/auth/logout" "/runner/authorize" "/runner/session/"])
      (respond {:status 403 :body ""})
      :else (if-let [handler @delegate]
              (handler request respond raise)
              (respond {:status 503 :body ""})))))

(defn- control! [{:keys [accounts busy? handler local-handoff! embedding! pause-index! resume-index!]} identity delegate origin reply! subscription]
  (let [local (local-session handler)
        active (atom 0)
        busy-now? #(or (pos? @active) (busy?))
        accept (fn [req respond raise]
                 ;; A request may have read the delegate just before prepare-update.
                 (if (locking delegate (when @delegate (swap! active inc)))
                   (let [done (atom false)
                         finish #(when (compare-and-set! done false true) (swap! active dec))]
                     (try
                       (local req #(try (respond %) (finally (finish)))
                                  #(try (raise %) (finally (finish))))
                       (catch Throwable e (finish) (throw e))))
                   (respond {:status 503 :body ""})))]
    (when subscription (reset! (:owner subscription) (:user_id identity)))
    (reset! delegate accept)
    (reply! (cond-> (assoc identity :server origin)
              embedding! (assoc :embedding true)))
    (loop []
      (when-let [command (read-line)]
        (case command
          "handoff" (reply! (cond (nil? @delegate) {:error :updating}
                                  local-handoff! (local-handoff! (:token identity))
                                  :else (account/local-handoff! accounts (:token identity))))
          ("embedding-status" "embedding-confirm-install" "embedding-confirm-open"
           "embedding-confirm-disable" "embedding-confirm-remove")
          (reply! (if (and embedding! @delegate)
                    (embedding! (:token identity) (keyword (last (str/split command #"-")))
                                (str/starts-with? command "embedding-confirm-"))
                    {:error :unsupported}))
          "status" (reply! {:busy (busy-now?)})
          "prepare-update" (do (locking delegate (reset! delegate nil))
                               (let [busy (boolean (or (busy-now?) (and pause-index! (not (pause-index!)))))]
                                 (when busy (reset! delegate accept))
                                 (reply! {:busy busy})))
          "resume" (do (when resume-index! (resume-index!)) (reset! delegate accept) (reply! {:ready true}))
          (if-let [[_ status id] (re-matches #"browser-(ok|failed) (\S+)" command)]
            (when-let [result (some-> subscription :browser-pending deref (get id))]
              (deliver result (= "ok" status)))
            (reply! {:error :unsupported})))
        (recur)))))

(defn run-rehearsal!
  "Private pipes, synthetic models and an isolated signed channel. Never starts Tailnet or Runner."
  [target resources options-for reply!]
  (let [delegate (atom nil)
        listener (server/listen! (local-handler delegate) "127.0.0.1" 0)]
    (try
      (let [origin (str "http://127.0.0.1:" (.getLocalPort (first (.getConnectors listener))))
            public (io/file resources "server" "public")
            host (server/open! {:offline-candidate {:origin origin :target target :desktop-resources resources
                                                     :synthetic-product {:options-for options-for
                                                                         :asset-roots (when (.isDirectory public) [public])}}})]
        (try
          (let [identity ((:local-start! host))
                busy? #(or ((:busy? host))
                           (= :busy (:state ((:embedding! host) (:token identity) :status false))))]
            (control! (assoc host :busy? busy?) identity delegate origin reply! nil))
          (finally (reset! delegate nil) ((:shutdown! host)))))
      (finally (.stop listener)))))

(defn- start-tailnet! [dir accounts identity origin delegate]
  ;; A malformed optional configuration or a busy port must not lock the
  ;; owner out of the desktop. Never log the private Serve target.
  (try
    (when-let [{:keys [handler close!]} (tailnet/configured-handler dir accounts (:token identity) origin (local-handler delegate))]
      (try
        (let [listener (server/listen! handler "127.0.0.1" 3467)]
          #(try (.stop listener) (finally (close!))))
        (catch Exception e (close!) (throw e))))
    (catch Exception e
      (println "Desktop Tailnet disabled:" (.getSimpleName (class e)))
      nil)))

(defn- open-browser! [reply! pending url]
  (let [id (str (random-uuid))
        result (promise)]
    (swap! pending assoc id result)
    (try
      (reply! {:browser-id id :url url})
      (deref result 5000 false)
      (finally (swap! pending dissoc id)))))

(defn- run-child! [dir assets command store reply!]
  (let [delegate (atom nil)
        pending (atom {})
        parent (.getParentFile (io/file dir))
        diagnostic-file (io/file (if (= "local" (some-> parent .getName)) (.getParentFile parent) dir)
                                 "Logs" "desktop-server.log")
        subscription (when (= "start-siwc" command)
                       (assoc (plan/open! (io/file parent "chatgpt")
                                          #(server/write-diagnostic! diagnostic-file
                                             (assoc % :event :chatgpt/failed :level :warn :at (System/currentTimeMillis)) nil))
                              :browser-pending pending
                              :open-browser! (partial open-browser! reply! pending)))
        local (local-handler delegate)
        ;; Only the direct listener may manage accounts, never the Tailnet delegate.
        listener (server/listen! #(local (assoc %1 :local-desktop? true) %2 %3) "127.0.0.1" 0)]
    (try
      (let [origin (str "http://127.0.0.1:" (.getLocalPort (first (.getConnectors listener))))
            resources (System/getProperty "my-agent.desktop-resources")
            channel (when resources (io/file resources "desktop-channel.json"))
            host (server/open! (merge {:desktop-root dir} store
                               {:store :datalevin :origin origin :asset-roots assets
                                :desktop-resources (when (and channel (.isFile channel)
                                                              (not (get (json/read-str (slurp channel)) "isolated")))
                                                     resources)
                                :diagnostic-file diagnostic-file
                                :external-runtimes (thread-runtime/parse-enabled-property
                                                    (System/getProperty "my-agent.dev.external-runtimes"))
                                :desktop-plan subscription}))]
        (try
          (let [identity ((:local-start! host))
                mobile (when-not (= "probe" command)
                         (start-tailnet! dir (:accounts host) identity origin delegate))
                access (when-not (= "probe" command)
                         (portal/open! parent (portal/registration-dir) (:accounts host) identity origin (local-handler delegate)))
                handle (fn [request respond raise]
                         (if (and access (= "/api/desktop/portal" (:uri request)))
                           (respond ((:settings access) request))
                           ((:handler host) request respond raise)))]
            (try
              (control! (assoc host :handler handle) identity delegate origin reply! subscription)
              (finally
                (reset! delegate nil)
                (try (when access ((:close! access))) (finally (when mobile (mobile)))))))
          (finally
            (reset! delegate nil)
            ((:shutdown! host)))))
      (finally
        (when subscription (plan/close! subscription))
        (.stop listener)))))

(defn -main [dir & assets]
  (let [out System/out]
    (System/setOut System/err)
    (binding [*out* *err*]
      (try
        (let [request (read-line)
              importing? (#{"import" "import-siwc"} request)
              command (case request "import" "start" "import-siwc" "start-siwc" request)
              lock (io/file dir "desktop.lock")]
          (when-not (and (seq dir) (seq assets) (#{"start" "start-siwc" "probe"} command))
            (throw (ex-info "Desktop parent required" {})))
          (io/make-parents lock)
          (with-open [file (java.io.RandomAccessFile. lock "rw")]
            (when-not (.tryLock (.getChannel file)) (throw (ex-info "Desktop data in use" {})))
            (let [archive (when importing? (json/read-str (read-line)))
                  _ (when (and importing? (not (and (string? archive) (seq archive))))
                      (throw (ex-info "Desktop backup path required" {})))
                  store (if (= command "probe") (desktop-store/probe! dir)
                          (desktop-store/prepare! dir archive))
                  reply! #(.println out (str "desktop:" (json/write-str %)))]
              (run-child! dir assets command store
                          (fn [response]
                            (reply! response)
                            (when (and importing? (:runner_id response))
                              (when-not (= "accept-import" (read-line))
                                (throw (ex-info "Desktop import interrupted" {})))
                              (upgrade/publish! dir (:desktop-generation store))
                              (reply! {:accepted true})))))))
        (finally (shutdown-agents))))))
