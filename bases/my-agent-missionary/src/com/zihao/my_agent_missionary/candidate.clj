(ns com.zihao.my-agent-missionary.candidate
  "Shared Datalevin composition. Imported stores require admission before recovery."
  (:require [clojure.java.io :as io]
            [com.zihao.agent-memory.interface :as memory]
            [com.zihao.agent-memory-client.interface :as client]
            [com.zihao.agent-net.interface :as network]
            [com.zihao.my-agent-missionary.agent-definition :as definition]
            [com.zihao.my-agent-missionary.agent-mcp :as mcp]
            [com.zihao.my-agent-missionary.external-provider :as external-provider]
            [com.zihao.my-agent-missionary.graph-transport :as transport]
            [com.zihao.my-agent-missionary.native-delivery :as delivery]
            [com.zihao.my-agent-missionary.runner-plugins :as plugins]
            [com.zihao.my-agent-missionary.socket :as socket]
            [com.zihao.my-agent-missionary.spaces.windows-native :as native]
            [com.zihao.my-agent-missionary.thread-runtime :as runtime]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [com.zihao.agent-account.interface :as account-api]
            [com.zihao.agent-account.interface.datalevin :as accounts]
            [com.zihao.agent-account.interface.schema :as account]
            [com.zihao.agent-db.interface :as db]
            [com.zihao.agent-graph.interface.datalevin :as knowledge]
            [com.zihao.agent-graph.interface.schema :as graph]
            [com.zihao.agent-inbox.interface.datalevin :as receipts]
            [com.zihao.agent-inbox.interface.schema :as inbox]
            [com.zihao.agent-model.interface :as model-api]
            [com.zihao.agent-model.interface.datalevin :as models]
            [com.zihao.agent-model.interface.schema :as model]
            [com.zihao.agent-runner-server.interface :as runner-api]
            [com.zihao.agent-runner-server.interface.datalevin :as catalogue]
            [com.zihao.agent-runner-server.interface.schema :as runner]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-session.interface.datalevin :as threads]
            [com.zihao.agent-session.interface.schema :as session]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.agent-outbox.interface :as outbox]
            [com.zihao.agent-session-index.interface :as index]
            [com.zihao.my-agent-missionary.agent-definition.datalevin :as definitions]
            [com.zihao.my-agent-missionary.business-schema :as host]
            [com.zihao.my-agent-missionary.candidate-http :as http]
            [com.zihao.my-agent-missionary.desktop-embedding :as embedding]
            [com.zihao.my-agent-missionary.embedding-component :as component]
            [com.zihao.my-agent-missionary.global-search :as search]
            [com.zihao.my-agent-missionary.graph-extract.datalevin :as extraction]
            [com.zihao.my-agent-missionary.items.datalevin :as items]
            [com.zihao.my-agent-missionary.learning :as learning]
            [com.zihao.my-agent-missionary.legacy-audit :as audit]
            [com.zihao.my-agent-missionary.legacy-business :as business]
            [com.zihao.my-agent-missionary.media :as media]
            [com.zihao.my-agent-missionary.media.datalevin :as images]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.service :as product]
            [com.zihao.my-agent-missionary.threads :as creation]
            [com.zihao.my-agent-missionary.semantic-search :as semantic]
            [com.zihao.my-agent-missionary.spaces.conversation :as conversation]
            [com.zihao.my-agent-missionary.spaces.datalevin :as spaces]
            [com.zihao.my-agent-missionary.spaces.datalevin-sandbox :as leases]
            [com.zihao.my-agent-missionary.triggers.datalevin :as triggers]
            [datalevin.core :as d]
            [missionary.core :as m]))

(def declarations [account/schema runner/schema model/schema directory/schema session/schema
                   inbox/schema graph/schema host/schema outbox/schema])
(def migrations [threads/directory-migration
                 {:preflight! #(threads/require-drained! % ["spawn_thread" "send_message"])}])

(defn review-schema []
  {:version (inc (count migrations)) :options db/options
   :schema (into (sorted-map) (db/schema declarations))
   :semantic-extension (into (sorted-map) host/semantic-extension)})

(defn- import-copy! [root conn]
  (let [counts (audit/audit! root)]
    (with-open [users (audit/open-copy root "accounts.sqlite")
                providers (audit/open-copy root "models.sqlite")
                server (audit/open-copy root "server.sqlite")]
      (let [pair-count (d/with-transaction [tx conn]
                         (let [pairs (accounts/import-users! tx users)]
                           (catalogue/import-catalogue! tx server pairs)
                           (accounts/import-auth! tx users)
                           (count pairs)))
            catalogue (models/import-catalogue! conn providers)
            history (threads/import-threads! conn server)
            inputs (receipts/import-receipts! conn server)
            deliveries (catalogue/import-deliveries! conn server)
            tags (threads/import-tags! conn server)
            images (business/import-images! conn server)
            spaces (business/import-spaces! conn server)
            items (business/import-items! conn server)
            triggers (receipts/import-triggers! conn server)
            knowledge (business/import-graphs! conn server root)]
        (d/transact! conn [{:store/key :main :store/import-manifest
                            {:audit counts :pairs pair-count :models catalogue :history history
                             :tags tags :images images :spaces spaces :items items :triggers triggers :graph knowledge
                             :inbox inputs :deliveries deliveries}}])))))

(defn- open-store! [{:keys [target origin clock encoder sandbox desktop-resources synthetic-product]
                     :or {clock #(System/currentTimeMillis)}} mode]
  (when-not target (throw (ex-info "Explicit offline target required" {})))
  (when (and (not= mode :live) (:runner? sandbox)) (throw (ex-info "Runner providers are disabled in offline rehearsals" {})))
  (let [channel (when desktop-resources
                  (let [ch (component/channel desktop-resources target)]
                    (when-not (and (not encoder) (if (= mode :live) (false? (:isolated? ch))
                                                   (and synthetic-product (:isolated? ch))))
                      (throw (ex-info "Desktop channel mismatch" {})))
                    ch))
        worker (atom (when encoder (assoc encoder :queries (atom {}))))
        extended? (or encoder channel)
        conn (db/open! target (cond-> declarations extended? (conj host/semantic-extension)) migrations
                       nil (when-not extended? host/semantic-extension))
        controller (when channel (embedding/controller conn worker channel))
        search! (search/service conn worker) session-ref (atom nil)
        runners (atom {})
        catalogue (when (= mode :live) (runner-api/catalogue-service {:catalogue (catalogue/catalogue conn)} runners))
        provider (or sandbox (when catalogue (native/provider catalogue runners)))
        boxes (when provider (leases/service conn clock provider))
        resolve-space! (partial spaces/resolve-conversation! conn boxes)
        base (threads/storage conn triggers/advance-thread!)
        guarded (assoc base
                       :delete! (fn [uid id opts]
                                  (when boxes ((:before-delete! boxes) uid id (:idle? base)))
                                  ((:delete! base) uid id opts)))
        storage (assoc (threads/session-db conn guarded)
                       :images (images/storage conn) :delivery (catalogue/storage conn leases/delivery-allowed?) :catalogue (catalogue/catalogue conn))
        extraction-service (extraction/service conn clock)
        teaching (learning/service storage (:graph-store extraction-service) {:settle-drafts! (partial server/settle-review-drafts! session-ref)})
        command (fn [f]
                  (fn [& args]
                    (let [wake (volatile! #{})
                          result (binding [triggers/*wake-after-commit* wake] (apply f conn args))]
                      (when-let [svc @session-ref]
                        (doseq [id @wake] (conversation/wake! svc id)))
                      result)))
        collaboration (spaces/service conn clock session-ref boxes)
        stop-index! (when-let [uid (:index-user encoder)]
                      (semantic/start-index! conn worker (partial search/personal-fields uid)
                                             (or (:paused? encoder) (constantly false))))
        stop-encoder! (delay (when-let [stop! (:stop! encoder)] (stop!))
                             (when stop-index! (stop-index!)))]
    {:conn conn :db storage :clock clock :embedding! (:command! controller) :teaching teaching
     :pause-index! (:pause-index! controller) :resume-index! (:resume-index! controller)
     :agent-item! (command items/agent!)
     :start-synthetic! (fn [options-for callbacks]
                         (locking session-ref
                           (when (or @session-ref (and (= mode :offline) (:store/import-manifest (d/entity @conn [:store/key :main]))))
                             (throw (ex-info "Recovery requires an idle synthetic instance" {})))
                           (reset! session-ref
                             (sessions/service storage options-for
                               (merge (select-keys callbacks [:on-commit-error! :on-committed! :runners])
                                      {:clock clock :resolve-execution! (or (:resolve-execution! callbacks) resolve-space!)
                                       :delivery-by-source {:human :steer :agent :enqueue :space :enqueue :trigger :enqueue}})))))
     :session-ref session-ref :runners runners :catalogue catalogue
     :models (models/catalogue conn)
     :agent-directory (definitions/directory conn)
     :agent-trigger! (command triggers/agent!)
     :index (index/service (fn [uid] (m/sp (threads/summaries @conn uid))))
     :search search! :spaces collaboration
     :sandbox boxes
     :resolve-conversation! resolve-space!
     :backfill! (fn [uid limit] (semantic/backfill! conn worker (partial search/personal-fields uid) limit))
     :remove-encoder! #(do @stop-encoder! (semantic/remove! conn worker))
     :edit-graph! (partial knowledge/edit! conn)
     :extract! (:extract! extraction-service) :extract-chat! (:extract-chat! extraction-service)
     :handler (http/handler conn search! collaboration origin clock)
     :item-command! (command items/command!)
     :trigger-command! (command triggers/command!)
     :advance-triggers! (command triggers/scan!)
     :shutdown! #(locking session-ref
                   (when-let [svc (first (reset-vals! session-ref nil))] ((:shutdown! svc)))
                   (try (when controller ((:close! controller))) @stop-encoder!
                        (finally (db/close! conn))))}))

(defn- compose! [{:keys [synthetic-product target origin] :as config} mode settings]
  (when (and synthetic-product
             (not (and (fn? (:options-for synthetic-product))
                       (string? origin) (re-matches #"http://(?:127\.0\.0\.1|localhost):[0-9]+" origin))))
    (throw (ex-info "Local synthetic product and explicit model fixture required" {})))
  (doseq [root (:asset-roots settings)]
    (let [public (.toPath (.getCanonicalFile (io/file root)))
          data (.toPath (.getCanonicalFile (io/file (or (:desktop-root settings) target))))]
      (when (or (not (.isDirectory (.toFile public))) (.startsWith public data) (.startsWith data public))
        (throw (ex-info "Web assets must be separate from candidate data" {:code :unsafe_asset_root})))))
  (let [{:keys [db conn agent-directory start-synthetic! resolve-conversation! shutdown! runners session-ref clock]
         stored-models :models :as store}
        (open-store! config mode)
        target (or (:desktop-root settings) target)
        live? (= mode :live)]
    (if-not (or synthetic-product live?) (dissoc store :session-ref :runners :catalogue)
      (let [catalogue (or (:catalogue store) (runner-api/catalogue-service db runners))
            models (merge stored-models (select-keys (:desktop-plan settings) [:chatgpt-models :chatgpt-token!]))
            memory-ref (atom nil)
            sender-ref (atom nil)
            timer (when live? (java.util.concurrent.Executors/newSingleThreadScheduledExecutor))
            revision (atom 0)
            stop-graph! (atom nil)
            stop-provider! (atom nil)
            dispatcher (atom nil)
            titles (atom nil)
            flow (fn [uid resource params]
                   (m/eduction (dedupe)
                     (m/ap (m/?> (m/watch revision))
                           (m/? (m/via m/blk (items/snapshot @conn uid resource params))))))
            close! #(try (when-let [stop @stop-provider!] (stop))
                         (when-let [worker @dispatcher] (.close ^java.io.Closeable worker))
                         (when timer (.shutdownNow timer) (.awaitTermination timer 30 java.util.concurrent.TimeUnit/SECONDS))
                         (d/unlisten! conn ::resources)
                         (when-let [stop (:shutdown! @titles)] (stop))
                         (when-let [stop @stop-graph!] (stop))
                         (finally (try (shutdown!) (finally (when-let [stop (:shutdown! @sender-ref)] (stop))
                                                           (when-let [stop (:shutdown! @memory-ref)] (stop)) ((:shutdown! catalogue))))))]
        (try
          (when live? (upgrade/verify-store! @conn config))
          (d/listen! conn ::resources
                     (fn [{:keys [tx-data]}]
                       (when (some #(contains? #{"user" "thread" "item" "activity" "trigger" "space" "membership"
                                                 "post" "bot" "subscription" "link" "message" "avatar" "definition"
                                                 "model" "provider" "turn" "round" "result" "compute" "sandbox"}
                                               (namespace (:a %))) tx-data)
                         (swap! revision inc))))
          (let [{:keys [mail github send! github-identity!]} (when live? settings)
                sender (when (and mail (not send!))
                         (reset! sender-ref (account-api/sender (assoc mail :api-key (or (:api-key mail) (System/getenv (:api-key-env mail)))))))
                authority (assoc (accounts/authority conn origin clock)
                                 :on-disabled! (fn [uid]
                                                 (when-let [svc @session-ref]
                                                   (let [db @conn]
                                                     (doseq [dt (d/datoms db :ave :thread/id)
                                                             :let [t (d/entity db (:e dt))]
                                                             :when (= uid (or (:user/id (:thread/owner t))
                                                                              (:user/id (:bot/owner (:thread/bot t)))))
                                                             :let [runtime ((:loaded-session-for svc) (:v dt))]
                                                             :when runtime]
                                                       (m/? ((:hold-execution! runtime)))))))
                                 :send! (or send! (:send! sender)) :client-id (:client-id github)
                                 :github-identity! (or github-identity!
                                                       (when github (account-api/github-adapter
                                                                      {:origin origin :client-id (:client-id github)
                                                                       :client-secret (or (:client-secret github) (System/getenv (:client-secret-env github)))}))))
                external (when live? (external-provider/from-env))
                memories (when live? (reset! memory-ref (if-let [port (:memory-daemon-port settings)]
                                                         (client/service port (System/getenv "MEMORY_SERVICE_TOKEN"))
                                                         (memory/service (io/file target "memory")))))
                deps {:conn conn :external-provider external :catalogue catalogue :runners runners :media (media/service db) :models models :agent-directory agent-directory
                      :enabled-runtimes (runtime/enabled-kinds (:external-runtimes settings))
                      :items {:flow flow :agent! (fn [& args] (apply (:agent-item! store) (clock) args))}
                      :triggers {:flow #(flow % :triggers/list {}) :agent! #((:agent-trigger! store) (clock) %1 %2 %3)} :sandbox (:sandbox store)
                      :skill-root (str (io/file target "server-skills"))
                      :freeze-model! (partial model-api/resolve-config models)
                      :resolve-agent! (fn [uid id] (let [agent ((:resolve! agent-directory) uid id)]
                                                    (if memories ((:snapshot memories) uid agent) agent)))}
                resolve-conversation! (if live? (partial spaces/resolve-with! conn (:sandbox store) memories deps) resolve-conversation!)
                resolve! #(if (get-in % [:config :collaboration]) (resolve-conversation! %)
                            (creation/resolve-execution! deps %))
                options-for (fn [id binding]
                              (let [options ((:options-for synthetic-product) id binding)
                                    config (:config binding)
                                    {:keys [kind owner]} (:collaboration config)
                                    boxes (:sandbox store)
                                    operations (when (= kind :sandbox)
                                                 (into {} (for [op (map :name (get-in config [:agent-definition :tools]))
                                                                :when (contains? (:tools boxes) op)]
                                                            [op (fn [_ call] (m/via m/blk ((:operate! boxes) owner id op (:args call))))])))]
                                (update options :server-tools merge
                                        operations
                                        ((:tool-tasks (:teaching store)) id (:agent-definition config) (:user-id config)))))
                agent (learning/prepare-definition definition/definition)
                report! (partial server/report-session-error! (:diagnostic-file settings))
                model-options (when live? (or (:model-options-for settings)
                                              (model-api/options-for {:catalogue models :definition agent :read-image (:model-image! (:media deps))})))
                hooks (when live?
                        (reset! titles (server/title-hooks db session-ref stored-models model-options
                                         (fn [uid] {:auto_thread_title (not (contains? #{false 0} (:auto_thread_title (:user/preferences (d/entity @conn [:user/id uid])))))})
                                         report! (:title-task-for settings) (:hook-options settings))))
                execute (when live?
                          (server/execution-options
                            (assoc deps :db db :accounts authority :memories memories :session-ref session-ref
                                   :diagnostic-file (:diagnostic-file settings) :report-error! report!
                                   :request-trace (delay (model-api/request-input-trace (str (io/file target "request-inputs.sqlite"))))
                                   :agent-definition agent :thread-creation deps :learning-tools (:teaching store)
                                   :items-service (:items deps) :triggers-service (:triggers deps)
                                   :model-options model-options
                                   :collaboration-options (partial spaces/execution-options
                                                            (assoc deps :conn conn :spaces (:spaces store) :memories memories :native deps
                                                                   :session-ref session-ref :memory-task server/memory-task
                                                                   :learning-tasks (:tool-tasks (:teaching store)))))))
                svc (start-synthetic! (or execute options-for) (assoc synthetic-product :resolve-execution! resolve! :runners runners
                                                                     :on-committed! (if hooks (fn [uid event]
                                                                                                (when-not (.startsWith ^String uid "space:")
                                                                                                  ((:emit! hooks) uid event)))
                                                                                         (:on-committed! synthetic-product))
                                                                     :on-commit-error! (or (:on-commit-error! synthetic-product) report!)))
                graph-host (extraction/product-resources conn models clock
                             (if live?
                               {:graph-transport (or (:graph-transport settings) (transport/transports {:catalogue models}))}
                               synthetic-product))
                collaboration (merge (:spaces store) (spaces/workspace conn revision (assoc deps :sessions svc)))
                commands (product/service (assoc deps :sessions svc :resolve-execution! resolve!
                                                 :spaces collaboration :answer! (:answer! (:teaching store))))]
            (reset! stop-graph! (get-in graph-host [:graph-extraction :shutdown!]))
            (when live?
              (reset! dispatcher (outbox/start! (external-provider/worker (assoc deps :sessions svc)
                                                   #(report! {:code :outbox_failed} %))))
              (reset! stop-provider! (when external
                                       (external-provider/start-inbound! (assoc deps :sessions svc))))
              ((:advance-triggers! store) (clock) :recover)
              (.scheduleWithFixedDelay timer ^Runnable
                #(try ((:advance-triggers! store) (clock) :tick)
                      (catch Exception e (report! {:code :trigger_failed} e))) 1 1 java.util.concurrent.TimeUnit/SECONDS)
              (.scheduleWithFixedDelay timer ^Runnable
                #(try ((:recover! (:sandbox store))) ((:sleep-idle! (:sandbox store)))
                      (catch Exception e (report! {:code :sandbox_failed} e))) 60 60 java.util.concurrent.TimeUnit/SECONDS))
            (let [host (http/product-host
                         (merge (dissoc store :session-ref :start-synthetic!) deps graph-host
                                {:accounts authority :asset-roots (:asset-roots settings)
                                 :desktop-plan (:desktop-plan settings)
                                 :sessions svc :spaces collaboration :product commands :shutdown! close!}
                                (when live?
                                  {:network (:network settings)
                                   :plugin-catalogue (plugins/open (io/file target "runner-plugins"))
                                   :runtimes (runtime/enabled-ids (:external-runtimes settings))
                                   :runner-socket-response (partial socket/runner-response authority catalogue svc
                                                             (get-in settings [:network :runner])
                                                             (mcp/handler {:sessions svc :accounts authority :memories memories :session-ref session-ref}))})) origin)]
              (cond-> host live? (update :handler network/wrap (get-in settings [:network :browser])))))
          (catch Throwable e (close!) (throw e)))))))

(defn open! [config] (compose! config :offline (:synthetic-product config)))

(defn prepare-desktop! [source target generation]
  ;; Build offline. Never recover sessions, run triggers or call external services
  ;; until the reopened store agrees with the frozen SQLite snapshot.
  (let [conn (db/open! target declarations migrations
                       (fn [conn]
                         (when source (import-copy! source conn))
                         (d/transact! conn [{:store/key :main :store/desktop-generation generation}])))]
    (db/close! conn))
  (let [{:keys [conn shutdown!] :as store} (open! {:target target})]
    (try
      (upgrade/verify-store! @conn {:desktop-generation generation})
      (when source
        (let [{:keys [blockers]} (audit/reconcile! source store)]
          (when (seq blockers) (throw (ex-info "Unsettled work" {:blockers blockers})))
          ;; Exercise the same local identity checks as first launch before publication.
          (accounts/local-start! conn "http://127.0.0.1:1" (System/currentTimeMillis))))
      (finally (shutdown!)))))

(defn product! [{:keys [data-dir origin sandbox desktop-generation] :as settings}]
  (upgrade/exclusive-host! data-dir
    #(compose! {:target data-dir :origin origin :sandbox sandbox :desktop-resources (:desktop-resources settings)
                :desktop-generation desktop-generation
                :generation (when-not desktop-generation (upgrade/require-admission! settings))} :live settings)))
