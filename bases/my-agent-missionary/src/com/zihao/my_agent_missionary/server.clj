(ns com.zihao.my-agent-missionary.server
  "Product composition, separate from the board/fixture playground."
  (:require [com.zihao.agent-account.http :as auth-http]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-memory.interface :as memory]
            [com.zihao.agent-memory-client.interface :as memory-client]
            [com.zihao.my-agent-missionary.thread-history :as thread-history]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-session-state.interface :as session-state]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.flow-transport.interface.ring :as flow-ring]
            [com.zihao.agent-net.interface :as network]
            [com.zihao.my-agent-missionary.admin :as admin]
            [com.zihao.my-agent-missionary.agent-definition :as host-definition]
            [com.zihao.my-agent-missionary.agent-mcp :as agent-mcp]
            [com.zihao.my-agent-missionary.freehand :as freehand]
            [com.zihao.my-agent-missionary.graph-extraction :as graph-extraction]
            [com.zihao.my-agent-missionary.graph-settings :as graph-settings]
            [com.zihao.my-agent-missionary.graph-transport :as graph-transport]
            [com.zihao.my-agent-missionary.hooks :as hooks]
            [com.zihao.my-agent-missionary.external-provider :as external-provider]
            [com.zihao.my-agent-missionary.http :as http]
            [com.zihao.my-agent-missionary.learning :as learning]
            [com.zihao.my-agent-missionary.media :as media]
            [com.zihao.my-agent-missionary.model-http :as model-http]
            [com.zihao.my-agent-missionary.normal-agent-migration :as normal-agent-migration]
            [com.zihao.my-agent-missionary.preferences :as preferences]
            [com.zihao.my-agent-missionary.runner-plugins :as runner-plugins]
            [com.zihao.my-agent-missionary.service :as product]
            [com.zihao.my-agent-missionary.socket :as socket]
            [com.zihao.my-agent-missionary.items :as items]
            [com.zihao.my-agent-missionary.items.tools :as item-tools]
            [com.zihao.my-agent-missionary.trigger-tools :as trigger-tools]
            [com.zihao.my-agent-missionary.triggers :as triggers]
            [com.zihao.my-agent-missionary.spaces :as spaces]
            [com.zihao.my-agent-missionary.spaces.execution :as execution]
            [com.zihao.my-agent-missionary.spaces.windows-native :as windows-native]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.static :as static]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [com.zihao.my-agent-missionary.thread-tools :as thread-tools]
            [com.zihao.my-agent-missionary.thread-title :as thread-title]
            [com.zihao.my-agent-missionary.threads :as threads]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [ring.adapter.jetty :as jetty]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-skill.interface :as skill]
            [missionary.core :as m])
  (:import [java.sql SQLException]
           [java.util.concurrent Executors TimeUnit ThreadFactory]))

(defn- throwable-class-name [error]
  (.getName (class error)))

(defn- sql-exception [error]
  (some #(when (instance? SQLException %) %)
        (take 16 (take-while some? (iterate ex-cause error)))))

(defn write-diagnostic! [^java.io.File file record error]
  ;; A Windows GUI child cannot rely on inherited stderr. Open per incident
  ;; so clearing Logs while Desktop is running doesn't lose subsequent errors.
  (let [write! (fn [^java.io.PrintWriter writer]
                 (locking writer
                   (.println writer (pr-str record))
                   (when error (.printStackTrace ^Throwable error writer))
                   (.flush writer)))]
    (if-not file
      (write! *err*)
      (try
        (locking file
          (io/make-parents file)
          (when (> (.length file) (* 5 1024 1024))
            (java.nio.file.Files/move (.toPath file) (.toPath (io/file (str file ".1")))
              (into-array java.nio.file.CopyOption [java.nio.file.StandardCopyOption/REPLACE_EXISTING])))
          (with-open [out (java.io.PrintWriter. (io/writer file :append true :encoding "UTF-8"))]
            (write! out)
            (when (.checkError out) (write! *err*))))
        (catch Exception _ (write! *err*))))))

(defn report-session-error!
  ([context error] (report-session-error! nil context error))
  ([file context error]
  (let [sql-error (sql-exception error)
        record (cond-> (assoc context
                         :level :error
                         :at (System/currentTimeMillis)
                         :exception-class (throwable-class-name error)
                         :message (ex-message error))
                 sql-error
                 (assoc :sql-state (.getSQLState ^SQLException sql-error)
                        :sql-error-code (.getErrorCode ^SQLException sql-error)))]
    (write-diagnostic! file record error))))

(defn memory-task [session-id evaluate]
  (fn [{:keys [turn round]} {:keys [id args]}]
    (m/via (async/executor m/blk)
      (try
        (evaluate (or (get args "code") (:code args)))
        ;; A query assertion belongs to this invocation. SQL, cancellation and
        ;; fatal JVM failures still follow the session's infrastructure policy.
        (catch AssertionError error
          (report-session-error! {:code :memory_assertion_failed :session-id session-id
                                  :turn turn :round round :tool-id id} error)
          (throw (ex-info "Memory evaluation failed an assertion. Try a narrower query."
                          {:code :memory_assertion_failed :session/isolated true} error)))))))

(defn- report-round-failure!
  "One structured line per failed Round.

   A failed Round is a business outcome, not a runtime failure: it pauses the
   Turn and leaves the Session usable, so this prints one EDN record instead of
   the stack trace `report-session-error!` writes. The trusted half
   (`session-state/failure-trusted-key`) is the only place the upstream reason is
   recorded, because no reader-visible surface carries it."
  [file session-id turn round error]
  (let [trusted (session-state/trusted-error error)
        {classification :kind} (session-state/classify-failure error)
        record (cond-> {:level :warn
                        :at (System/currentTimeMillis)
                        :event :round/failed
                        :session-id session-id
                        :turn turn
                        :round round
                        :classification classification
                        :code (:code error)
                        :category (:category error)
                        :stage (:stage error)
                        :status-code (:status-code error)
                        :provider (:provider error)
                        :retryable? (:retryable? error)
                        :message (:message error)}
                 (:compaction-template-id error) (assoc :compaction-template-id (:compaction-template-id error))
                 trusted (assoc :trusted trusted))]
    (write-diagnostic! file record nil)))

(defn- run-task! [task]
  (let [done (promise)]
    (task #(deliver done [:ok %]) #(deliver done [:error %]))
    (let [[kind value] @done] (if (= :ok kind) value (throw value)))))

(defn settle-review-drafts!
  "Tell a running runtime which review drafts an answer already delivered.

   The answer path commits the reply and spends those drafts in one transaction,
   so this is a cache repair, never the fact itself: a Thread with no running
   runtime has nothing to move, and starting one just to say so would be worse
   than the stale list a reload fixes. Best effort and non-blocking — the answer
   route must not wait on, or fail with, a runtime that is going away."
  [session-ref session-id ids]
  (when-let [sessions @session-ref]
    (when-let [runtime ((:loaded-session-for sessions) session-id)]
      (((:change-annotation! runtime) :settle-annotations {:ids ids})
       (fn [_] nil)
       (fn [error]
         (report-session-error! {:code :annotation_drafts_not_settled
                                 :session-id session-id}
                                error))))))

(defn file-config
  "Read one config file for the host.

   The agent definition is code (`agent-definition/definition`), so a leftover
   `:agent-definition` is reported and dropped instead of honored: a config
   copied forward by an upgrade must not shadow the definition that shipped with
   this build. Tests inject a definition by calling `open!` directly."
  [path]
  (let [port (System/getenv "MEMORY_DAEMON_PORT")
        config (cond-> (edn/read-string (slurp path))
                 port (assoc :memory-daemon-port (Integer/parseInt port)))]
    (if (contains? config :agent-definition)
      (do (println (str "[config] ignoring :agent-definition in " path
                        "; the host owns its agent definition in code"))
          (flush)
          (dissoc config :agent-definition))
      config)))

(defn execution-options
  [{:keys [db media model-options collaboration-options runners accounts request-trace
           items-service triggers-service learning-tools agent-definition skill-root memories
           session-ref thread-creation diagnostic-file report-error!]}]
  (fn [id {:keys [config handle] :as binding}]
    (cond
      (:read-only? config)
      {:execution-allowed? (constantly false) :allowed-tool-names #{}}

      (:collaboration config)
      (merge (model-options id binding) (collaboration-options id (assoc config :handle handle))
             (when (#{:sandbox :native} (get-in config [:collaboration :kind]))
               {:result->value (partial media/project! db media (:user-id config))}))

      (= :dsh (thread-runtime/runtime-kind config))
      (let [preset-id (thread-runtime/dsh-preset-id config)]
        {:recover-external? true
         :external-dispatch!
         (fn [op query]
           (m/sp
             (when-not (account/user-active? accounts (:user-id config))
               (throw (ex-info "Account disabled" {:code :account_disabled})))
             (m/? (threads/query runners (:runner-id binding) op
                    (cond-> (assoc query :session_id id :workdir (:workdir binding))
                      (and (contains? #{:agent-start :agent-start-recoverable} op) preset-id)
                      (assoc :preset_id preset-id)
                      (and (contains? #{:agent-start :agent-start-recoverable} op) preset-id
                           (seq (get-in query [:message :images])))
                      (update-in [:message :images]
                                 #(media/runner-images (:model-image! media) (:user-id config) %)))))))})

      (= :agy (thread-runtime/runtime-kind config))
      (let [model (thread-runtime/agy-model config)
            thought-level (thread-runtime/agy-thought-level config)
            system-prompt-append (agent-mcp/system-prompt-append config)
            mcp-tools (mapv :name (agent-mcp/exposed-tools config))]
        {:recover-external? true
         :external-dispatch!
         (fn [op query]
           (m/sp
             (when-not (account/user-active? accounts (:user-id config))
               (throw (ex-info "Account disabled" {:code :account_disabled})))
             (m/? (threads/query runners (:runner-id binding) op
                    (cond-> (assoc query :session_id id :workdir (:workdir binding) :runtime "agy")
                      (and (contains? #{:agent-start :agent-start-recoverable} op) model)
                      (assoc :model model)
                      (and (contains? #{:agent-start :agent-start-recoverable} op) thought-level)
                      (assoc :thought_level thought-level)
                      (and (contains? #{:agent-start :agent-start-recoverable} op) system-prompt-append)
                      (assoc :system_prompt_append system-prompt-append)
                      (and (contains? #{:agent-start :agent-start-recoverable} op) (seq mcp-tools))
                      (assoc :mcp_tools mcp-tools)
                      (and (contains? #{:agent-start :agent-start-recoverable} op)
                           (seq (get-in query [:message :images])))
                      (update-in [:message :images]
                                 #(media/runner-images (:model-image! media) (:user-id config) %)))))))})
      :else
      (let [finish (thread-tools/finish-options config)
            mode (get freehand/modes (get-in config [:agent-definition :execution-strategy]))
            {:keys [capabilities record-request!]} (when mode (mode request-trace))]
        (assoc (merge (model-options id (cond-> binding record-request! (assoc :record-request! record-request!)))
                      capabilities)
           :finish-tool-name (:finish-tool-name finish)
           :execution-allowed? #(account/user-active? accounts (:user-id config))
           :allowed-tool-names (when (contains? (:agent-definition config) :tool-ids)
                                 (into #{} (map :name) (get-in config [:agent-definition :tools])))
           :unified-execution? (boolean (some #(= "execution_status" (:name %))
                                              (get-in config [:agent-definition :tools])))
           :runner-plugin-tools (into {} (keep (fn [{:keys [name runner-plugin-id]}]
                                                 (when runner-plugin-id [name runner-plugin-id])))
                                      (get-in config [:agent-definition :tools]))
           ;; Dispatch and the model's schemas share one execution snapshot.
           :server-tools (merge
                           (:server-tools finish)
                           (item-tools/tasks items-service id handle config)
                           (trigger-tools/tasks triggers-service id config)
                           ((:tool-tasks learning-tools) id
                            (or (:agent-definition config) agent-definition)
                            (:user-id config))
                           (skill/tool-tasks {:root skill-root :config config})
                           (when (some #(= "memory" (:name %)) (get-in config [:agent-definition :tools]))
                             (let [uid (:user-id config)]
                               {"memory" (memory-task id (partial (:evaluate memories) uid
                                                                  (thread-history/callbacks session-ref uid)))}))
                           (:server-tools capabilities)
                           (let [ext (:external-provider thread-creation)
                                 host {:conn (:conn thread-creation) :provider ext
                                       :media (:media thread-creation)}]
                             (thread-tools/tool-tasks
                               {:sessions-ref session-ref :conn (:conn thread-creation)
                                ;; A spawn inherits this Thread's
                                ;; frozen selection and records it
                                ;; as the parent; the tool hands
                                ;; the identity over whole.
                                :spawn! (fn [sessions]
                                          (fn [parent request]
                                            (threads/spawn! (assoc thread-creation :sessions sessions)
                                                            parent request)))
                                :external-spawn! (when ext
                                                   (fn [parent args context call]
                                                     (external-provider/spawn-thread! host parent args context call)))
                                :send-message! (when ext
                                                 (fn [request]
                                                   (external-provider/send-message! host request)))
                                :provider-readers (when ext
                                                    {(:provider-id ext)
                                                     (external-provider/reader (:conn thread-creation) ext)})
                                :parent {:session-id id :handle handle :config config
                                         :runner-id (:runner-id binding)
                                         :workdir (:workdir binding)}})))
           :report-round-failure!
           (fn [{:keys [turn round error]}]
             (report-round-failure! diagnostic-file id turn round error))
           :report-loop-failure!
           (fn [context error]
             (report-error! (assoc context :session-id id :code :session_loop_failed) error))
           :local-call (partial media/asset-view media (:user-id config))
           :result->value (partial media/project! db media (:user-id config))))))
)

(defn title-hooks [db session-ref stored-models model-options read-preferences report-error! title-task-for hook-options]
  (let [generate (or title-task-for
                     (thread-title/title-task-for {:catalogue stored-models :model-options model-options
                                                   :load-journal (fn [id] (:journal (session/load-session db id)))}))]
    (hooks/service
      (merge {:hooks [(thread-title/hook
                        {:title-task-for (fn [uid id]
                                           (let [{:keys [metadata summary]} ((:metadata-for @session-ref) uid id)]
                                             (when (and (not (:hidden? summary))
                                                        (thread-runtime/supports? (:config metadata) :supports-auto-title?))
                                               (generate uid id))))
                         :rename! (fn [uid id expected title] ((:rename-if! @session-ref) uid id expected title))})]
              :context-for (fn [uid {:keys [session-id]}]
                             (when-let [{:keys [summary first-turn]} (session/read-progress db session-id)]
                               {:user-id uid :thread-id session-id :title (:title summary) :first-turn first-turn
                                :preferences {:auto-thread-title? (true? (:auto_thread_title (read-preferences uid)))}}))
              :on-error! report-error!} hook-options))))

(defn- open-runtime!
  "Open one host authority/runtime per data directory, without starting Jetty.
   The default agent definition comes from `agent-definition/definition`; a
   caller may still pass one (tests, fixtures). Model options may be injected, and
   so may `:title-task-for` — `(fn [user-id thread-id])` returning nil or a cold
   task of the Thread's title, which is how a test drives automatic titles without
   a MiniMax model. `:hook-options` is merged into the post-commit hook service
   (executors, timeouts), so a test can run hooks on the calling thread.
   :send! and :github-identity! are injectable I/O boundaries,
   never HTTP input."
  [{:keys [data-dir origin agent-definition github mail asset-roots network memory-daemon-port update-probe? diagnostic-file
           send! github-identity! model-options-for title-task-for hook-options external-runtimes sandbox desktop-plan]
    :or {data-dir "data/product"
         agent-definition host-definition/definition}}]
  (when-not (and (string? (:id agent-definition)) (string? (:prompt agent-definition))
                 (vector? (:tools agent-definition)))
    (throw (ex-info "A global agent definition is required" {:code :invalid_configuration})))
  (let [path (str (io/file data-dir "server.sqlite"))
        report-error! (partial report-session-error! diagnostic-file)
        plugin-catalogue (runner-plugins/open (io/file data-dir "runner-plugins"))
        request-trace (delay (models/request-input-trace (str (io/file data-dir "request-inputs.sqlite"))))
        ;; Administrator-managed packages live beside the Server's own stores,
        ;; one root for every account. Nothing here ships to a Runner.
        skill-root (str (io/file data-dir "server-skills"))
        memories (if (some? memory-daemon-port)
                   (memory-client/service memory-daemon-port (System/getenv "MEMORY_SERVICE_TOKEN"))
                   (memory/service (io/file data-dir "memory")))
        ;; Derive the learning host's question tool from its workflow kind.
        agent-definition (learning/prepare-definition agent-definition)
        db (session/open! path)
        ;; A trial must never resume paid model calls from the copied database.
        _ (when (and update-probe? (seq (session/recoverable-ids db)))
            (throw (ex-info "Pending sessions require the original installation" {})))
        _ (normal-agent-migration/migrate! db)
        runners (atom {}) session-ref (atom nil)
        enabled-runtimes (thread-runtime/enabled-kinds external-runtimes)
        runtime-ids (thread-runtime/enabled-ids external-runtimes)
        agent-directory (host-definition/directory db agent-definition)
        ;; One datasource, one writer gate: the host, the session runtimes and
        ;; the answer path all write through this handle.
        failure (atom nil)
        sender (when (and mail (not send!))
                 (account/sender (assoc mail :api-key (or (:api-key mail)
                                                        (System/getenv (:api-key-env mail)))
                                           :on-error #(reset! failure %))))
        accounts (account/open!
                   {:db-path (str (io/file data-dir "accounts.sqlite")) :origin origin
                    :send! (or send! (:send! sender))
                    :client-id (:client-id github)
                    :github-identity! (or github-identity!
                                         (when github
                                           (account/github-adapter {:origin origin :client-id (:client-id github)
                                                            :client-secret (or (:client-secret github)
                                                                               (System/getenv (:client-secret-env github)))})))
                    :on-revoked
                    (fn [{:keys [kind reason user_id]}]
                      (when (and (= kind :account) (= reason :disabled))
                        (when-let [service @session-ref]
                          (let [owned (merge (session/summaries db user_id)
                                             (session/summaries db (str "space:" user_id)))]
                            (doseq [id (filter #(contains? owned %) (session/recoverable-ids db))]
                              (try (run-task! ((:hold-execution! service) id))
                                   (catch Exception _ (reset! failure :account_hold_failed))))))))})
        media (media/service db)
        ;; One graph folder per account, beside the Server's other stores. The
        ;; store takes the root and validates the account id itself, so an id
        ;; from HTTP identity can never escape it.
        graph (graph/open-store (io/file data-dir "server-users"))
        learning-tools (learning/service db graph
                         ;; The answer route commits first and tells the live
                         ;; runtime after; see `settle-review-drafts!`.
                         {:settle-drafts! (partial settle-review-drafts! session-ref)})
        ;; The browser read model: stored assertions folded and drawn, labeled
        ;; with this account's Thread titles. Layout stays in the browser.
        graph-snapshot (fn [user-id]
                         (let [{:keys [data sources revision]} (graph/snapshot-input graph user-id)
                               labels (product/thread-labels (session/summaries db user-id))]
                           (assoc (graph/snapshot-wire
                                    (graph/snapshot data {:thread-labels labels :sources sources}))
                                  :graph_revision revision)))
        stored-models (models/service (str (io/file data-dir "models.sqlite")))
        models (merge stored-models
                      (select-keys desktop-plan [:chatgpt-models :chatgpt-token!]))
        ;; Which model extracts and what a finished run cost are Server product
        ;; state, so they live in `server.sqlite` rather than in the portable
        ;; graph folder. Saving a slot validates its id against `models`.
        extraction-settings (graph-settings/service db stored-models)
        catalogue (runner/catalogue-service db runners)
        ;; Both the browser command and a spawning Server tool freeze a model
        ;; selection the same way, so the boundary is bound once.
        freeze-model! (partial models/resolve-config models)
        ;; Creation deps as a Server tool sees them: the Session service is still
        ;; being built here, so the tool resolves it from `session-ref` when it
        ;; actually runs.
        thread-creation {:catalogue catalogue :runners runners
                         :freeze-model! freeze-model!
                         :enabled-runtimes enabled-runtimes
                         :resolve-agent! (fn [uid agent-id]
                                           ((:snapshot memories) uid ((:resolve! agent-directory) uid agent-id)))
                         :skill-root skill-root}
        model-options (or model-options-for
                          (models/options-for {:catalogue models :definition agent-definition
                                             :read-image (:model-image! media)}))
        preference-service (preferences/service db)
        post-commit-hooks (title-hooks db session-ref stored-models model-options (:read! preference-service)
                                       report-error! title-task-for hook-options)
        sandbox (or sandbox (windows-native/provider catalogue runners))
        triggers-service (triggers/open! {:db db :session-ref session-ref :active? (partial account/user-active? accounts)
                                          :resolve-definition! (:resolve! agent-directory)
                                          :resolve-behavior! (:resolve-behavior! agent-directory)
                                          :clock #(System/currentTimeMillis)})
        items-service (items/open! db (partial account/user-active? accounts) triggers-service)
        ;; A Space member can trigger the owner's Bot, never the owner's personal plan.
        space-model! (partial models/resolve-config stored-models)
        collaboration (spaces/open! {:db db :native (assoc thread-creation :freeze-model! space-model!)
                                     :session-ref session-ref :items items-service
                                     :triggers triggers-service
                                     :memories memories :memory-task memory-task
                                     :learning-tasks (:tool-tasks learning-tools)
                                     :default-agent-id (:id agent-definition)
                                     :resolve-behavior! (:resolve-behavior! agent-directory)
                                     :active? (partial account/user-active? accounts)
                                     :resolve-definition! (:resolve! agent-directory)
                                     :freeze-model! space-model! :sandbox sandbox})
        sessions (session/service db
                   (execution-options
                     {:db db :media media :model-options model-options :runners runners :accounts accounts
                      :collaboration-options (partial execution/options collaboration) :request-trace request-trace
                      :items-service items-service :triggers-service triggers-service :learning-tools learning-tools
                      :agent-definition agent-definition :skill-root skill-root :memories memories :session-ref session-ref
                      :thread-creation thread-creation :diagnostic-file diagnostic-file :report-error! report-error!})
                   (merge (spaces/session-options collaboration)
                          {:runners runners
                           :on-index-change! (:index! triggers-service)
                           :on-delete! (fn [tx id] (work/on-delete! tx id) ((:delete! triggers-service) tx id))
                           :on-commit-error! report-error!
                           :on-turn-event-error! report-error!
                           :on-committed! (fn [uid event]
                                            (reset! (:revision collaboration) (:session-id event))
                                            (when (= uid (work/account uid))
                                              ((:emit! post-commit-hooks) uid event)))}))
        _ (reset! session-ref sessions)
        space-service (spaces/service (assoc collaboration :sessions sessions :models stored-models :agent-directory agent-directory))
        product (product/service (assoc thread-creation :sessions sessions :media media :spaces space-service :items items-service
                                        :triggers triggers-service
                                        :resolve-execution! (partial execution/resolve! collaboration)
                                        :title-task-for title-task-for :answer! (:answer! learning-tools)))
        ;; Extraction: the graph's cells and this Server's transports. The store
        ;; root is the same one the read model folds, so a run writes the folder
        ;; `GET /api/graph` serves. One service means one store handle and one
        ;; three-permit concurrency bound for every account.
        extraction
        (graph-extraction/service
          {:sources (graph-transport/sources {:db db :sessions sessions})
           :settings extraction-settings
           :transport (graph-transport/transports {:catalogue stored-models})
           :store graph
           :graph-tools-for (graph-transport/graph-tools
                              {:store graph
                               :titles (fn [user-id]
                                         (product/thread-labels (session/summaries db user-id)))})
           :on-error! report-error!})
        host {:accounts accounts :product product :media media :sessions sessions :models models :spaces space-service
              :busy? #(boolean (some (fn [summary] (contains? #{:running :stopping} (:status summary)))
                                     (session/all-summaries db)))
              :items items-service :triggers triggers-service
              :graph-extraction extraction
              :graph graph :graph-snapshot graph-snapshot
              :graph-settings extraction-settings
              :agent-directory agent-directory
              :runtimes runtime-ids
              :preferences preference-service
              :plugin-catalogue plugin-catalogue
              ;; The tag palette is Server product state: one list every client
              ;; renders, so a color key is never invented by a browser.
              :tag-colors session/tag-colors
              :catalogue catalogue :runners runners :failures failure
              :model-handler (partial model-http/handler models)
              :admin-handler (admin/service {:accounts accounts
                                             :models models
                                             :summaries (fn [] (filterv #(= (:user-id %) (work/account (:user-id %)))
                                                                       (session/all-summaries db)))
                                             :read-image (:read-any! media)
                                             :input http/input})
              :static-response (when (seq asset-roots)
                                 (partial static/response
                                          {:roots asset-roots
                                           :signed-in? #(account/browser-identity
                                                         accounts (auth-http/cookie-token % "server-session"))}))
              :browser-socket-response (partial socket/browser-response accounts product
                                                (:browser network))
              :runner-socket-response (partial socket/runner-response accounts catalogue sessions
                                               (:runner network)
                                               (agent-mcp/handler {:sessions sessions :accounts accounts
                                                                   :memories memories :session-ref session-ref}))}
        timer (Executors/newSingleThreadScheduledExecutor
                (reify ThreadFactory
                  (newThread [_ runnable] (doto (Thread. runnable "account-expiry") (.setDaemon true)))))
        idle-timer (when sandbox (Executors/newSingleThreadScheduledExecutor))
        stop-triggers! (when-not update-probe? (triggers/start! triggers-service))
        stopped? (atom false)]
    (when idle-timer
      (.scheduleWithFixedDelay idle-timer
        ^Runnable #(try ((:sleep-idle! space-service))
                        (catch Exception _ (reset! failure :sandbox_sleep_failed)))
        60 60 TimeUnit/SECONDS))
    (.scheduleWithFixedDelay timer
      ^Runnable #(try (account/sweep-expired! accounts)
                      (catch Exception _ (reset! failure :account_expiry_failed)))
      60 60 TimeUnit/SECONDS)
    (assoc host :handler (network/wrap (partial http/handler host) (:browser network))
           :shutdown!
           (fn []
             (when (compare-and-set! stopped? false true)
               (when stop-triggers! (stop-triggers!))
               (.shutdownNow timer)
               (when idle-timer (.shutdownNow idle-timer))
               ((:shutdown! post-commit-hooks))
               (doseq [entry (vals @(:connections accounts))] ((:cancel! entry) {:reason :shutdown}))
               ((:shutdown! extraction))
               ((:shutdown! sessions))
               ((:shutdown! memories))
               ((:shutdown! catalogue))
               (when sender ((:shutdown! sender))))))))

(defn open! [config]
  (if (contains? config :offline-candidate)
    ((requiring-resolve 'com.zihao.my-agent-missionary.candidate/open!) (:offline-candidate config))
    (let [dir (get config :data-dir "data/product")]
      (case (:store config :sqlite)
        :datalevin ((requiring-resolve 'com.zihao.my-agent-missionary.candidate/product!) config)
        :sqlite (do (upgrade/require-legacy! dir)
                    (upgrade/exclusive-host! dir #(do (upgrade/require-legacy! dir) (open-runtime! config))))
        (throw (ex-info "Unknown store" {:code :maintenance}))))))

(defn listen! [handler host port]
  (jetty/run-jetty (flow-ring/wrap-keepalive handler)
                   {:host host :port port :join? false :async? true
                    :ws-max-text-size (* 32 1024 1024)}))

(defn serve!
  "Run the composed host on its configured listener until the JVM stops."
  [{:keys [handler shutdown!]} config]
  (let [{:keys [browser runner]} (:network config)
        server (listen! handler (or (:host config) "127.0.0.1") (or (:port config) 3480))
        stop! (fn []
                (.stop server)
                (when shutdown! (shutdown!)))
        hook (Thread. ^Runnable stop! "product-shutdown")]
    (.addShutdownHook (Runtime/getRuntime) hook)
    ;; One line so a surprising measurement is never blamed on the wrong layer.
    (println (str "[network] browser=" (network/describe browser)
                  " runner=" (network/describe runner)))
    (flush)
    (try (.join server)
         (finally
           (stop!)
           (try (.removeShutdownHook (Runtime/getRuntime) hook)
                (catch IllegalStateException _))))))

(defn -main [& [config-file]]
  (when-not config-file (throw (ex-info "Usage: com.zihao.my-agent-missionary.server CONFIG.edn" {})))
  (let [config (file-config config-file)]
    (serve! (open! config) config)))
