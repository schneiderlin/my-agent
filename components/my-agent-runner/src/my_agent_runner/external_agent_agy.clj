(ns my-agent-runner.external-agent-agy
  "Antigravity (`agy acp`) external agent driver.

   Manages `agy acp --process-per-session` over stdio JSON-RPC 2.0, streams
   thoughts, text, tool calls, usage, and session bindings into MyAgent's
   external event ledger, and injects a per-session stdio MCP shim without
   touching global ~/.gemini/config/mcp_config.json."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.mcp-bridge :as mcp-bridge])
  (:import [java.io BufferedReader BufferedWriter InputStreamReader OutputStreamWriter]))

(def ^:private max-preview-chars 16384)
(def ^:private models-cache-ttl-ms (* 5 60 1000))
(defonce ^:private models-cache (atom {}))

(defn- truncate-preview [text]
  (let [s (str (or text ""))]
    (if (> (count s) max-preview-chars)
      (str (subs s 0 max-preview-chars) "\n...[truncated]")
      s)))

(defn- stringify-value [value]
  (cond
    (nil? value) ""
    (string? value) value
    :else (try (json/write-str value :escape-unicode false :escape-slash false)
               (catch Throwable _ (pr-str value)))))

(defn- resolve-agy-binary []
  (or (some-> (fs/which "agy") str)
      (some #(when (fs/executable? %) %)
            ["/opt/homebrew/bin/agy"
             "/usr/local/bin/agy"
             (str (fs/path (System/getProperty "user.home") ".local/bin/agy"))])
      (throw (ex-info "Antigravity CLI (agy) was not found on PATH." {:code :agent_not_configured}))))

(defn launch-argv
  "Resolve the `agy acp` argv. Honors MY_AGENT_AGY_ARGV (JSON string array)
   for custom paths or deterministic test doubles."
  []
  (if-let [raw (not-empty (System/getenv "MY_AGENT_AGY_ARGV"))]
    (let [argv (try (json/read-str raw) (catch Throwable _ nil))]
      (when-not (and (vector? argv) (seq argv) (every? string? argv))
        (throw (ex-info "MY_AGENT_AGY_ARGV must be a JSON string array" {:code :agent_not_configured})))
      argv)
    [(resolve-agy-binary) "acp" "--process-per-session"]))

(defn permission-mode []
  (let [mode (System/getenv "MY_AGENT_AGY_PERMISSION_MODE")]
    (cond
      (or (nil? mode) (str/blank? mode)) "allow"
      :else (str/trim mode))))

(defn permission-decision
  "Choose an ACP `session/request_permission` optionId for a tool call.
   MyAgent MCP tools (`mcp_myagent_*`) are always approved; local tools follow
   `mode` (`\"allow\"` approves unattended, `\"deny-local\"` rejects)."
  [params mode]
  (let [tool-name (str (or (get-in params [:toolCall :name])
                           (get-in params [:toolCall :title])
                           ""))
        options (vec (or (:options params) []))
        myagent-tool? (str/starts-with? tool-name "mcp_myagent_")
        allow? (or myagent-tool? (not= "deny-local" mode))
        preferred-kinds (if allow?
                          ["allow_once" "allow_always"]
                          ["reject_once" "reject_always"])
        chosen (or (some (fn [kind]
                           (some #(when (= kind (:kind %)) (:optionId %)) options))
                         preferred-kinds)
                   (:optionId (first options)))]
    (when chosen
      {:outcome {:outcome "selected" :optionId chosen}})))

(defn prompt-blocks
  "Convert a MyAgent message (`{:text :images}`) into ACP prompt content blocks."
  [{:keys [text images]}]
  (let [blocks (cond-> []
                 (and (string? text) (not (str/blank? text)))
                 (conj {"type" "text" "text" text}))]
    (into blocks
          (keep (fn [{:keys [media_type data_base64]}]
                  (when (and (string? media_type) (seq media_type)
                             (string? data_base64) (seq data_base64))
                    {"type" "image" "data" data_base64 "mimeType" media_type})))
          images)))

(defn parse-session-models
  "Extract available models and per-model thought levels from an ACP
   `session/new` result and optional `initialize` agentInfo."
  [session-result agent-info]
  (let [config-options (:configOptions session-result)
        model-opt (some #(when (= "model" (:id %)) %) config-options)
        thought-opt (some #(when (= "thought_level" (:id %)) %) config-options)
        global-levels (mapv :value (:options thought-opt))
        level-order (zipmap global-levels (range))
        available-ids (set (map :modelId (get-in session-result [:models :availableModels])))
        default-model (:currentValue model-opt)
        default-thought (:currentValue thought-opt)
        models (mapv (fn [{:keys [value name]}]
                       (let [supported (if (seq available-ids)
                                         (let [matched (filterv #(contains? available-ids (str value "-" %)) global-levels)]
                                           (if (seq matched)
                                             (vec (sort-by #(get level-order % 99) matched))
                                             (if (contains? available-ids value) [] global-levels)))
                                         global-levels)
                             model-default-thought (when (seq supported)
                                                     (or (some #{default-thought} supported)
                                                         (some #{"medium" "high"} supported)
                                                         (first supported)))]
                         (cond-> {:id value
                                  :name (or name value)
                                  :is_default (= value default-model)
                                  :thought_levels supported}
                           model-default-thought
                           (assoc :default_thought_level model-default-thought))))
                     (:options model-opt))]
    (cond-> {:models models
             :default_model (or default-model (:id (first models)))
             :default_thought_level default-thought}
      (:version agent-info) (assoc :agy_version (:version agent-info)))))

(defn- write-jsonrpc! [writer write-gate payload]
  (locking write-gate
    (.write ^BufferedWriter writer (json/write-str payload :escape-unicode false))
    (.write ^BufferedWriter writer "\n")
    (.flush ^BufferedWriter writer)))

(defn- read-until-response!
  "Read ACP stdout lines until the JSON-RPC response for `target-id` arrives.
   Notifications and incoming requests (such as `session/request_permission`)
   are forwarded to `on-message`."
  [^BufferedReader reader target-id on-message]
  (loop []
    (when-let [line (.readLine reader)]
      (let [trimmed (str/trim line)]
        (if (empty? trimmed)
          (recur)
          (let [msg (try (json/read-str trimmed :key-fn keyword) (catch Throwable _ nil))]
            (cond
              (nil? msg) (recur)

              (and (= target-id (:id msg))
                   (or (contains? msg :result) (contains? msg :error)))
              msg

              :else
              (do
                (when on-message (on-message msg))
                (recur)))))))))

(defn- extract-tool-output [update]
  (let [raw (:rawOutput update)
        content (:content update)]
    (cond
      (some? raw) (truncate-preview (stringify-value raw))
      (sequential? content)
      (truncate-preview
       (str/join "\n"
                 (keep (fn [block]
                         (or (get-in block [:content :text])
                             (:text block)
                             (when (string? block) block)))
                       content)))
      :else "")))

(defn create-stream-mapper
  "Stateful mapper from ACP `session/update` notifications to MyAgent external
   agent report items (`item.delta`, `item.open`, `item.final`)."
  [emit!]
  (let [state (atom {:seq 0 :active nil :tools {}})]
    (letfn [(flush-active! []
              (when-let [{:keys [kind item-id text]} (:active @state)]
                (swap! state assoc :active nil)
                (when (seq text)
                  (emit! (cond-> {:kind "item.final" :item_id item-id :text text}
                           (= :thinking kind) (assoc :role "thinking"))))))
            (append-text! [kind chunk]
              (when (and (string? chunk) (seq chunk))
                (let [cur (:active @state)]
                  (when (and cur (not= kind (:kind cur)))
                    (flush-active!))
                  (let [cur (:active @state)
                        {:keys [item-id text]}
                        (if cur
                          cur
                          (let [n (:seq (swap! state update :seq inc))
                                id (str (if (= :thinking kind) "thought-" "msg-") n)
                                created {:kind kind :item-id id :text ""}]
                            (swap! state assoc :active created)
                            created))
                        offset (count text)]
                    (swap! state assoc-in [:active :text] (str text chunk))
                    (emit! (cond-> {:kind "item.delta" :item_id item-id :text chunk :offset offset}
                             (= :thinking kind) (assoc :role "thinking")))))))
            (handle-tool! [update]
              (flush-active!)
              (let [call-id (str (or (:toolCallId update) (str "call-" (:seq (swap! state update :seq inc)))))
                    item-id (str "tool-" call-id)
                    existing (get-in @state [:tools call-id])
                    tool-name (or (:name update) (:name existing) (:title update) "tool")
                    raw-input (if (contains? update :rawInput)
                                (:rawInput update)
                                (if (contains? update :args) (:args update) (:raw-input existing)))
                    args-str (if (some? raw-input)
                               (truncate-preview (stringify-value raw-input))
                               (or (:arguments existing) "{}"))
                    status (:status update)]
                (when-not existing
                  (swap! state assoc-in [:tools call-id] {:name tool-name :arguments args-str :raw-input raw-input :final? false})
                  (emit! {:kind "item.open" :item_id item-id :role "tool"
                          :call_id call-id :name tool-name :arguments args-str}))
                (when (and (not (:final? (get-in @state [:tools call-id])))
                           (contains? #{"completed" "failed" "error" "cancelled"} status))
                  (let [output (extract-tool-output update)
                        success? (= "completed" status)]
                    (swap! state assoc-in [:tools call-id]
                           {:name tool-name :arguments args-str :raw-input raw-input :final? true})
                    (emit! {:kind "item.final" :item_id item-id :role "tool"
                            :call_id call-id :name tool-name :arguments args-str
                            :text output :success success?})))))]
      {:on-update! (fn [update]
                     (case (:sessionUpdate update)
                       "agent_thought_chunk"
                       (when (= "text" (get-in update [:content :type]))
                         (append-text! :thinking (get-in update [:content :text])))

                       "agent_message_chunk"
                       (when (= "text" (get-in update [:content :type]))
                         (append-text! :assistant (get-in update [:content :text])))

                       ("tool_call" "tool_call_update")
                       (handle-tool! update)

                       nil))
       :flush! flush-active!})))

(defn- usage-item [execution-id usage]
  (when (map? usage)
    (let [input (max 0 (long (or (:inputTokens usage) 0)))
          output (max 0 (long (or (:outputTokens usage) 0)))
          cached (min input (max 0 (long (or (:cachedReadTokens usage) 0))))]
      {:kind "request.usage"
       :item_id (str "usage-" execution-id)
       :input_tokens input
       :output_tokens output
       :cached_input_tokens cached})))

(defn- durable-item? [item]
  (contains? #{"item.final" "request.usage" "execution.ended" "session.bound"} (:kind item)))

(defn- ensure-bridge! [rt]
  (let [bridge-atom (:mcp-bridge rt)]
    (when bridge-atom
      (locking bridge-atom
        (or @bridge-atom
            (let [started (mcp-bridge/start!)]
              (reset! bridge-atom started)
              started))))))

(defn- server-mcp-handler [transport session-id execution-id]
  (fn [method params]
    (let [send-mcp! (:send-mcp-request! @transport)]
      (when-not send-mcp!
        (throw (ex-info "Runner transport is not connected to Server" {:code :runner_disconnected})))
      (let [reply (send-mcp! {:session_id session-id
                              :execution_id execution-id
                              :method method
                              :params params}
                             60000)]
        (if (= "ok" (some-> (:state reply) name))
          {:ok true :result (:result reply)}
          {:ok false :message (or (get-in reply [:error :message]) "Server MCP request failed")})))))

(defn presets!
  "Discover available `agy` models and thought levels via `agy acp`.
   Caches results briefly per workdir so reopening New Thread is fast."
  [_rt workdir]
  (let [now (System/currentTimeMillis)
        cached (get @models-cache workdir)]
    (if (and cached (< (- now (:at cached)) models-cache-ttl-ms))
      (assoc (:data cached) :state :ok)
      (let [argv (launch-argv)
            child (process/process argv {:dir workdir :err :inherit})
            write-gate (Object.)
            result (future
                     (with-open [writer (BufferedWriter. (OutputStreamWriter. (:in child) "UTF-8"))
                                 reader (BufferedReader. (InputStreamReader. (:out child) "UTF-8"))]
                       (write-jsonrpc! writer write-gate
                                       {"jsonrpc" "2.0" "id" 1 "method" "initialize"
                                        "params" {"protocolVersion" 1 "clientCapabilities" {}}})
                       (let [init-res (read-until-response! reader 1 nil)]
                         (when (or (nil? init-res) (:error init-res))
                           (throw (ex-info (or (get-in init-res [:error :message]) "agy initialize failed")
                                           {:code :agent_presets_unavailable})))
                         (write-jsonrpc! writer write-gate
                                         {"jsonrpc" "2.0" "id" 2 "method" "session/new"
                                          "params" {"cwd" workdir "mcpServers" []}})
                         (let [sess-res (read-until-response! reader 2 nil)]
                           (when (or (nil? sess-res) (:error sess-res))
                             (throw (ex-info (or (get-in sess-res [:error :message]) "agy session/new failed")
                                             {:code :agent_presets_unavailable})))
                           (when-let [sid (get-in sess-res [:result :sessionId])]
                             (try
                               (write-jsonrpc! writer write-gate
                                               {"jsonrpc" "2.0" "id" 3 "method" "session/close"
                                                "params" {"sessionId" sid}})
                               (catch Throwable _ nil)))
                           (parse-session-models (:result sess-res) (get-in init-res [:result :agentInfo]))))))]
        (try
          (let [data (deref result 18000 ::timeout)]
            (when (= ::timeout data)
              (throw (ex-info "Timed out querying agy models" {:code :agent_presets_unavailable})))
            (swap! models-cache assoc workdir {:at now :data data})
            (assoc data :state :ok))
          (finally
            (when (.isAlive (:proc child))
              (process/destroy-tree child))))))))

(defn capabilities! [_rt _query]
  {:state :ok :supports_images true})

(defn start!
  [{:keys [transport external-agents store state] :as rt}
   {:keys [execution_id session_id workdir message recoverable?
           model thought_level external_conversation_id system_prompt_append mcp_tools]}]
  (let [blocks (prompt-blocks message)
        argv (launch-argv)
        perm-mode (permission-mode)]
    (when (empty? blocks)
      (throw (ex-info "Invalid external agent prompt" {:code :invalid_message})))
    (locking external-agents
      (when-not (:accepting? @state)
        (throw (ex-info "Runner is stopping" {:code :runner_disconnected})))
      (when (and recoverable? (records/external-status store session_id execution_id))
        (throw (ex-info "External execution already admitted" {:code :execution_exists})))
      (when-let [{:keys [process]} (get @external-agents session_id)]
        (when process
          (throw (ex-info "External agent already running" {:code :execution_held}))))
      (let [use-mcp? (boolean (or (true? mcp_tools) (and (sequential? mcp_tools) (seq mcp_tools))))
            bridge (when use-mcp? (ensure-bridge! rt))
            mcp-token (when bridge
                        (mcp-bridge/register! bridge (server-mcp-handler transport session_id execution_id)))
            mcp-servers (if (and bridge mcp-token)
                          [(mcp-bridge/mcp-server-spec bridge mcp-token)]
                          [])
            _ (when recoverable? (records/accept-external! store session_id execution_id))
            child (try (process/process argv {:dir workdir :err :inherit})
                       (catch Exception error
                         (mcp-bridge/unregister! bridge mcp-token)
                         (when recoverable?
                           (records/append-external! store session_id execution_id
                                                     {:kind "execution.ended" :status "failed"}))
                         (throw error)))
            writer (BufferedWriter. (OutputStreamWriter. (:in child) "UTF-8"))
            write-gate (Object.)
            next-id (atom 0)
            req-id! #(swap! next-id inc)
            report (fn [item]
                     (if (and recoverable? (durable-item? item))
                       (records/append-external! store session_id execution_id item)
                       (when-let [send! (:send-agent-report! @transport)]
                         (try (send! {:kind "agent.report" :session_id session_id
                                      :execution_id execution_id :item item})
                              (catch Exception _ nil)))))
            emit-guarded! (fn [item]
                            (locking external-agents
                              (let [{:keys [execution-id cancelled?]} (get @external-agents session_id)]
                                (when (and (= execution-id execution_id) (not cancelled?))
                                  (report item)))))]
        (swap! external-agents assoc session_id
               {:driver :agy
                :process child
                :writer writer
                :write-gate write-gate
                :next-id next-id
                :execution-id execution_id
                :agy-session-id external_conversation_id
                :mcp-bridge bridge
                :mcp-token mcp-token})
        (let [worker
              (future
                (let [mapper (create-stream-mapper emit-guarded!)
                      on-msg (fn [msg]
                               (cond
                                 (= "session/request_permission" (:method msg))
                                 (when-let [decision (permission-decision (:params msg) perm-mode)]
                                   (try
                                     (write-jsonrpc! writer write-gate
                                                     {"jsonrpc" "2.0" "id" (:id msg) "result" decision})
                                     (catch Throwable _ nil)))

                                 (= "session/update" (:method msg))
                                 ((:on-update! mapper) (get-in msg [:params :update]))

                                 :else nil))
                      status
                      (try
                        (with-open [reader (BufferedReader. (InputStreamReader. (:out child) "UTF-8"))]
                          (let [init-id (req-id!)]
                            (write-jsonrpc! writer write-gate
                                            {"jsonrpc" "2.0" "id" init-id "method" "initialize"
                                             "params" {"protocolVersion" 1 "clientCapabilities" {}}})
                            (let [init-res (read-until-response! reader init-id on-msg)]
                              (when (or (nil? init-res) (:error init-res))
                                (throw (ex-info (or (get-in init-res [:error :message]) "agy initialize failed")
                                                {:code :agy_init_failed})))))
                          (let [resume? (and (string? external_conversation_id) (not (str/blank? external_conversation_id)))
                                open-id (req-id!)
                                agy-meta (cond-> {}
                                           (and (string? system_prompt_append) (not (str/blank? system_prompt_append)))
                                           (assoc "systemPrompt" {"append" system_prompt_append})
                                           (seq mcp-servers)
                                           (assoc "eagerMcpServers" ["myagent"]))
                                open-params (cond-> {"cwd" workdir
                                                     "mcpServers" mcp-servers}
                                              resume? (assoc "sessionId" external_conversation_id)
                                              (seq agy-meta) (assoc "_meta" {"antigravity" agy-meta}))]
                            (write-jsonrpc! writer write-gate
                                            {"jsonrpc" "2.0" "id" open-id
                                             "method" (if resume? "session/resume" "session/new")
                                             "params" open-params})
                            (let [open-res (read-until-response! reader open-id on-msg)
                                  _ (when (or (nil? open-res) (:error open-res))
                                      (throw (ex-info (or (get-in open-res [:error :message])
                                                          (if resume? "agy session/resume failed" "agy session/new failed"))
                                                      {:code :agy_session_failed})))
                                  sid (or (get-in open-res [:result :sessionId]) external_conversation_id)
                                  config-opts (get-in open-res [:result :configOptions])
                                  cur-model (:currentValue (some #(when (= "model" (:id %)) %) config-opts))
                                  cur-thought (:currentValue (some #(when (= "thought_level" (:id %)) %) config-opts))]
                              (when-not (and (string? sid) (seq sid))
                                (throw (ex-info "agy returned no sessionId" {:code :agy_session_failed})))
                              (swap! external-agents assoc-in [session_id :agy-session-id] sid)
                              (when (not= sid external_conversation_id)
                                (emit-guarded! {:kind "session.bound" :conversation_id sid}))
                              (when (and (string? model) (not (str/blank? model)) (not= model cur-model))
                                (let [cid (req-id!)]
                                  (write-jsonrpc! writer write-gate
                                                  {"jsonrpc" "2.0" "id" cid "method" "session/set_config_option"
                                                   "params" {"sessionId" sid "configId" "model" "value" model}})
                                  (let [res (read-until-response! reader cid on-msg)]
                                    (when (:error res)
                                      (throw (ex-info (or (get-in res [:error :message]) "agy set model failed")
                                                      {:code :agy_config_failed}))))))
                              (when (and (string? thought_level) (not (str/blank? thought_level))
                                         (not= thought_level cur-thought))
                                (let [cid (req-id!)]
                                  (write-jsonrpc! writer write-gate
                                                  {"jsonrpc" "2.0" "id" cid "method" "session/set_config_option"
                                                   "params" {"sessionId" sid "configId" "thought_level" "value" thought_level}})
                                  (let [res (read-until-response! reader cid on-msg)]
                                    ;; Ignore unsupported thought_level on models without thinking tiers.
                                    (when (and (:error res) (not (str/includes? (str (get-in res [:error :message])) "not supported")))
                                      (throw (ex-info (or (get-in res [:error :message]) "agy set thought_level failed")
                                                      {:code :agy_config_failed}))))))
                              (let [prompt-id (req-id!)]
                                (write-jsonrpc! writer write-gate
                                                {"jsonrpc" "2.0" "id" prompt-id "method" "session/prompt"
                                                 "params" {"sessionId" sid "prompt" blocks}})
                                (let [prompt-res (read-until-response! reader prompt-id on-msg)]
                                  ((:flush! mapper))
                                  (when-let [u (usage-item execution_id (get-in prompt-res [:result :usage]))]
                                    (emit-guarded! u))
                                  (cond
                                    (nil? prompt-res) "failed"
                                    (:error prompt-res)
                                    (do
                                      (emit-guarded! {:kind "item.final"
                                                      :item_id (str "error-" execution_id)
                                                      :text (str "Antigravity error: "
                                                                 (or (get-in prompt-res [:error :message]) "Unknown error"))})
                                      "failed")
                                    (= "cancelled" (get-in prompt-res [:result :stopReason])) "cancelled"
                                    :else "completed"))))))
                        (catch Exception error
                          ((:flush! mapper))
                          (let [cancelled? (boolean (get-in @external-agents [session_id :cancelled?]))]
                            (when-not cancelled?
                              (emit-guarded! {:kind "item.final"
                                              :item_id (str "error-" execution_id)
                                              :text (str "Antigravity error: " (or (ex-message error) "Execution failed"))}))
                            (if cancelled? "cancelled" "failed")))
                        (finally
                          (mcp-bridge/unregister! bridge mcp-token)
                          (try (.close writer) (catch Throwable _ nil))
                          (when (.isAlive (:proc child))
                            (try (process/destroy-tree child) (catch Throwable _ nil)))))]
                  (locking external-agents
                    (let [{:keys [execution-id cancelled?]} (get @external-agents session_id)]
                      (when (= execution-id execution_id)
                        (swap! external-agents dissoc session_id)
                        (report {:kind "execution.ended" :status (if cancelled? "cancelled" status)}))))))]
          (swap! external-agents assoc-in [session_id :worker] worker)))))
  {:state :ok})

(defn steer! [{:keys [external-agents transport store]} {:keys [session_id execution_id text]}]
  (when (or (not (string? text)) (str/blank? text) (> (count (.getBytes text "UTF-8")) 65536))
    (throw (ex-info "Steer requires text" {:code :invalid_steer})))
  (let [{:keys [process writer write-gate next-id execution-id cancelled? agy-session-id]}
        (get @external-agents session_id)]
    (when-not (and process writer (= execution-id execution_id) (not cancelled?)
                   (string? agy-session-id) (seq agy-session-id) (.isAlive (:proc process)))
      (throw (ex-info "External execution cannot receive Steer" {:code :steer_unavailable})))
    (try
      (let [sid agy-session-id
            req-id (swap! next-id inc)]
        (write-jsonrpc! writer write-gate
                        {"jsonrpc" "2.0" "id" req-id "method" "session/prompt"
                         "params" {"sessionId" sid "prompt" [{"type" "text" "text" text}]}})
        (let [steer-item {:kind "item.final" :item_id (str "steer-" req-id) :role "user" :text text}]
          (if (records/external-status store session_id execution_id)
            (records/append-external! store session_id execution_id steer-item)
            (when-let [send! (:send-agent-report! @transport)]
              (try (send! {:kind "agent.report" :session_id session_id
                           :execution_id execution_id :item steer-item})
                   (catch Throwable _ nil))))))
      {:state :ok}
      (catch Exception _
        (throw (ex-info "Antigravity rejected Steer" {:code :steer_failed}))))))

(defn cancel! [{:keys [external-agents]} {:keys [session_id execution_id]}]
  (let [target (locking external-agents
                 (let [{:keys [process writer write-gate execution-id cancelled? agy-session-id]}
                       (get @external-agents session_id)]
                   (when (and process (= execution-id execution_id) (not cancelled?) (.isAlive (:proc process)))
                     (swap! external-agents assoc-in [session_id :cancelled?] true)
                     {:process process :writer writer :write-gate write-gate :agy-session-id agy-session-id})))]
    (when-let [{:keys [process writer write-gate agy-session-id]} target]
      (when (and writer agy-session-id)
        (try
          (write-jsonrpc! writer write-gate
                          {"jsonrpc" "2.0" "method" "session/cancel"
                           "params" {"sessionId" agy-session-id}})
          (catch Throwable _ nil)))
      (future
        (Thread/sleep 2000)
        (when (.isAlive (:proc process))
          (try (process/destroy-tree process) (catch Throwable _ nil))))))
  {:state :ok})
