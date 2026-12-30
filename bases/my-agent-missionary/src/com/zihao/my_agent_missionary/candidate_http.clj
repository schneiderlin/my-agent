(ns com.zihao.my-agent-missionary.candidate-http
  (:require [clojure.set :as set]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-account.interface.datalevin :as auth]
            [com.zihao.my-agent-missionary.admin :as admin]
            [com.zihao.my-agent-missionary.http :as http]
            [com.zihao.my-agent-missionary.model-http :as model-http]
            [com.zihao.my-agent-missionary.preferences :as preferences]
            [com.zihao.my-agent-missionary.socket :as socket]
            [com.zihao.my-agent-missionary.static :as static]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.my-agent-missionary.spaces.http :as spaces]
            [datalevin.core :as d]))

(defn- options [{:keys [query mode types limit offset revision locate] :as data}]
  (when-not (and (every? #{:query :mode :types :limit :offset :revision :locate :space :mine :sent :tag :from :until} (keys data))
                 (string? query) (<= (count query) 512)
                 (or (nil? mode) (#{"quick" "tab"} mode))
                 (or (nil? types) (and (vector? types) (every? #{"thread" "post" "item" "concept" "proposition"} types)))
                 (or (nil? limit) (and (pos-int? limit) (<= limit 50)))
                 (or (nil? offset) (nat-int? offset))
                 (every? string? (vals (select-keys data [:space :revision :tag])))
                 (every? boolean? (vals (select-keys data [:mine :sent])))
                 (every? nat-int? (vals (select-keys data [:from :until])))
                 (or (nil? locate)
                     (and (string? revision) (map? locate)
                          (if (= "post" (:type locate)) (nat-int? (:id locate)) (string? (:id locate)))
                          (or (string? (:message locate))
                              (#{"thread" "post" "item" "concept" "proposition"} (:type locate))))))
    (throw (ex-info "Invalid search" {:status 422 :code :invalid_search})))
  (cond-> (assoc (set/rename-keys (into {} (remove (comp nil? val)) data) {:mine :mine? :sent :sent?}) :mode (keyword (or mode "tab")))
    types (assoc :types (set (map keyword types)))))

(defn handler [conn search commands origin clock]
  (letfn [(handle [{:keys [uri request-method headers] :as req}]
            (try
              (let [cookie (account/cookie-token req "server-session")
                    current #(auth/browser-identity @conn cookie (clock))
                    identity (current) uid (:user_id identity)]
                (cond
                  (not uid) (http/response 401 {:error {:code :unauthorized}})
                  (and (= :get request-method) (= uri "/api/auth/me"))
                  (http/response 200 (select-keys identity [:user_id :role :expires_at]))
                  (and (= :get request-method) (= uri "/api/runtime"))
                  (http/response 200 {:global_search true :search_only true :user_id uid})
                  (and (= :get request-method) (.startsWith ^String uri "/api/spaces/avatars/"))
                  (if-let [image ((:avatar commands) uid (subs uri (count "/api/spaces/avatars/")))]
                    {:status 200 :headers {"Content-Type" "image/webp" "Cache-Control" "private, no-store"
                                           "X-Content-Type-Options" "nosniff"}
                     :body (java.io.ByteArrayInputStream. image)}
                    (http/response 404 {:error {:code :not_found}}))
                  (not= :post request-method) (http/response 404 {:error {:code :not_found}})
                  (not (and origin (= origin (get headers "origin")))) (http/response 403 {:error {:code :invalid_origin}})
                  (= uri "/api/search")
                  (let [opts (assoc (options (http/input req 16384)) :login (:id identity))
                        before (:max-tx @conn) data (search uid opts)
                        result (if (and (= :ready (:status data)) (not= before (:max-tx @conn)))
                                 (search uid (assoc opts :revision (or (:revision data) (:revision opts))))
                                 data)]
                    (if (= identity (current))
                      (http/response 200 result)
                      (http/response 401 {:error {:code :unauthorized}})))
                  (= uri "/api/spaces/avatars")
                  (let [data (http/input-kebab req 1700000)]
                    (if (#{"set-avatar" "save-bot" "create-space"} (:op data))
                      (http/response 200 (spaces/command! commands uid data))
                      (http/response 400 {:error {:code :invalid_request}})))
                  (= uri "/api/spaces/commands")
                  (http/response 200 (spaces/command! commands uid (http/input-kebab req 196608)))
                  :else (http/response 404 {:error {:code :not_found}})))
              (catch Exception e (http/error-response e))))]
    (fn ([request] (handle request))
        ([request respond _raise] (respond (handle request))))))

(defn product-host [{:keys [conn clock product models handler shutdown! item-command! trigger-command!] :as store} origin]
  (let [authority (or (:accounts store) (auth/authority conn origin clock))
        connections (:connections authority)
        prefs {:read! #(:user/preferences (d/entity @conn [:user/id %]))
               :update! (fn [uid patch]
                          (d/with-transaction [tx conn]
                            (let [u (d/entity @tx [:user/id uid])]
                              (when-not (:user/active? u) (account/fail! 403 :account_disabled))
                              (d/transact! tx [[:db/add (:db/id u) :user/preferences (merge (:user/preferences u) patch)]]))))}
        host (assoc store :accounts authority :tag-colors sessions/tag-colors
                    :admin-handler (admin/service {:accounts authority :models models :input http/input
                                                   :summaries (get-in store [:db :sessions :admin-summaries])
                                                   :read-image (get-in store [:media :read-any!])})
                    :preferences (preferences/service {:preferences prefs})
                    :model-handler (partial model-http/handler (assoc models :desktop-plan (:desktop-plan store)))
                    :items (assoc (:items store) :command! #(item-command! %1 (clock) %2))
                    :triggers (assoc (:triggers store) :command! #(trigger-command! %1 (clock) %2))
                    :browser-socket-response (partial socket/browser-response authority product (get-in store [:network :browser])))
        sweep! (:sweep! authority)
        timer (java.util.concurrent.Executors/newSingleThreadScheduledExecutor)]
    (.scheduleWithFixedDelay timer ^Runnable sweep! 1 1 java.util.concurrent.TimeUnit/SECONDS)
    (assoc host
           :busy? (fn []
                    (let [db @conn idle? (get-in store [:db :sessions :idle?])]
                      (boolean
                        (or (when-let [busy? (get-in store [:graph-extraction :busy?])] (busy?))
                            (some #(seq (d/datoms db :ave :sandbox/state %)) [:allocating :releasing])
                            (some #(not (idle? (:v %))) (d/datoms db :ave :thread/id))))))
           :local-start! (:local-start! authority)
           :local-handoff! (:local-handoff! authority)
           :handler (fn [request respond raise]
                      (cond
                        (and (:runner-socket-response host)
                             (or (#{"/health" "/api/plugins"} (:uri request))
                                 (re-find #"^/(auth|runner|runner-plugins|api/admin|api/runner|api/runners|lite)(?:/|$)" (:uri request))))
                        (http/handler host request respond raise)
                        (#{"/desktop/session/complete" "/api/desktop/session/complete"} (:uri request))
                        (respond (account/handler authority request))
                        (and (seq (:asset-roots store)) (not (re-find #"^/+api(?:/|$)" (:uri request))))
                        (respond (or (static/response {:roots (:asset-roots store)
                                                       :signed-in? #((:browser-identity authority) (account/cookie-token % "server-session"))}
                                                      request)
                                     {:status 404 :body ""}))
                        (re-matches #"/api/(?:sessions|tags|models|providers|agents|images|graph)(?:/[^/]+){0,2}|/api/(?:flow|runtime|preferences|agent-presets|uploads/image|items/commands|triggers/commands|spaces|spaces/read|spaces/private)" (:uri request))
                        (http/handler host request respond raise)
                        :else (handler request respond raise)))
           :shutdown! (fn []
                        (.shutdownNow timer)
                        (doseq [{:keys [cancel!]} (vals @connections)] (cancel! :shutdown))
                        (shutdown!)))))
