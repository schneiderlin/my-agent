(ns com.zihao.my-agent-missionary.agent-mcp
  "Server-side MCP tool routing for external execution runtimes (such as `:agy`).

   Validates `[user-id session-id runner-id]` ownership on every request and
   dispatches to the host's Server tools (Phase 1: `memory`). Designed so
   Phase 2 can expose additional workflow tools (e.g. `ask_user_question`,
   roadmap, graph) through the same adapter."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.my-agent-missionary.thread-history :as thread-history]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [missionary.core :as m]))

(def ^:private exposable-tool-names
  "Server tools allowed to be exposed to external runtimes via MCP."
  #{"memory"})

(defn exposed-tools
  "Return the subset of the Thread's frozen Agent definition tools that this
   Server exposes over MCP."
  [config]
  (let [tools (get-in config [:agent-definition :tools])]
    (filterv #(contains? exposable-tool-names (:name %)) tools)))

(defn mcp-tool-schemas
  "Project exposed Server tool definitions into MCP `tools/list` entries."
  [config]
  (mapv (fn [{:keys [name description input-schema]}]
          {"name" name
           "description" (or description "")
           "inputSchema" (or input-schema {"type" "object" "properties" {}})})
        (exposed-tools config)))

(defn system-prompt-append
  "Assemble the per-session system prompt appended to an external runtime
   (Agent instructions, which already include the Pinned Memory snapshot from
   `(:snapshot memories)`, plus concise MCP tool guidance)."
  [config]
  (let [base-prompt (get-in config [:agent-definition :prompt])
        tools (exposed-tools config)
        mcp-note (when (seq tools)
                   (str "MyAgent Server MCP tools are available under the `myagent` MCP server ("
                        (str/join ", " (map #(str "`mcp_myagent_" (:name %) "`") tools))
                        "). When you need to inspect, recall, or persist durable account memory, "
                        "use `mcp_myagent_memory` directly."))]
    (not-empty
     (str/join "\n\n"
               (remove str/blank? [base-prompt mcp-note])))))

(defn- format-tool-output [value]
  (cond
    (nil? value) ""
    (string? value) value
    :else (try (json/write-str value :escape-unicode false)
               (catch Throwable _ (pr-str value)))))

(defn- error-reply [code message]
  {:state :error :error {:code (name code) :message (str message)}})

(defn- ok-reply [result]
  {:state :ok :result result})

(defn- execute-tool! [{:keys [memories session-ref]} user-id tool-name arguments]
  (case tool-name
    "memory"
    (let [code (or (get arguments "code") (:code arguments))]
      (when-not (string? code)
        (throw (ex-info "memory tool requires a string `code` argument" {:code :invalid_arguments})))
      ((:evaluate memories) user-id (thread-history/callbacks session-ref user-id) code))

    (throw (ex-info (str "Unsupported MCP tool: " tool-name) {:code :tool_not_found}))))

(defn dispatch-sync!
  "Synchronously validate and handle one Runner MCP request map.
   Returns `{:state :ok :result ...}` or `{:state :error :error {:code :message}}`."
  [{:keys [sessions accounts] :as deps} {:keys [user-id runner-id]} {:keys [session_id method params]}]
  (try
    (when-not (and (string? user-id) (seq user-id) (string? session_id) (seq session_id))
      (throw (ex-info "Missing session context" {:code :invalid_request})))
    (when-not (account/user-active? accounts user-id)
      (throw (ex-info "Account disabled" {:code :account_disabled})))
    (let [{:keys [metadata]} ((:metadata-for sessions) user-id session_id)
          config (:config metadata)]
      (when-not (= runner-id (get-in metadata [:binding :runner-id]))
        (throw (ex-info "Runner does not own this Thread" {:code :forbidden})))
      (when-not (thread-runtime/supports? config :mcp-tools?)
        (throw (ex-info "This runtime does not expose Server MCP tools" {:code :unsupported_execution})))
      (case method
        "tools/list"
        (ok-reply {"tools" (mcp-tool-schemas config)})

        "tools/call"
        (let [tool-name (or (get params "name") (:name params))
              arguments (or (get params "arguments") (:arguments params) {})
              allowed (into #{} (map :name) (exposed-tools config))]
          (if-not (and (string? tool-name) (contains? allowed tool-name))
            (ok-reply {"content" [{"type" "text" "text" (str "Tool not enabled for this Thread: " tool-name)}]
                       "isError" true})
            (try
              (let [output (execute-tool! deps user-id tool-name arguments)]
                (ok-reply {"content" [{"type" "text" "text" (format-tool-output output)}]
                           "isError" false}))
              (catch AssertionError _
                (ok-reply {"content" [{"type" "text" "text" "Memory evaluation failed an assertion. Try a narrower query."}]
                           "isError" true}))
              (catch Throwable error
                (ok-reply {"content" [{"type" "text" "text" (or (ex-message error) "Tool execution failed")}]
                           "isError" true})))))

        (error-reply :invalid_method (str "Unsupported MCP method: " method))))
    (catch Throwable error
      (error-reply (or (:code (ex-data error)) :mcp_error)
                   (or (ex-message error) "MCP request failed")))))

(defn handler
  "Build an asynchronous `agent-mcp!` callback for `socket/runner-response`.
   Runs tool evaluation off the WS ingress thread so pings and reports never block."
  [deps]
  (let [executor (async/executor m/blk)]
    (fn [identity request reply!]
      ((m/via executor (dispatch-sync! deps identity request))
       (fn [response] (try (reply! response) (catch Throwable _ nil)))
       (fn [error]
         (try (reply! (error-reply :internal_error (or (ex-message error) "MCP handler error")))
              (catch Throwable _ nil)))))))
