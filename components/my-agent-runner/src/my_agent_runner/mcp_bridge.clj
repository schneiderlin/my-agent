(ns my-agent-runner.mcp-bridge
  "Per-session loopback MCP bridge and lightweight stdio MCP shim.

   Each external agent session gets an ephemeral bearer token bound to its
   [session-id execution-id] and a stdio MCP shim process configured via
   per-session ACP `mcpServers`. The global ~/.gemini/config/mcp_config.json
   is never read or written."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [my-agent-runner.kernel-socket :as kernel-socket])
  (:import [java.io BufferedReader BufferedWriter InputStreamReader OutputStreamWriter]
           [java.net InetAddress ServerSocket Socket]))

(def ^:private protocol-version "2024-11-05")

(defn- jsonrpc-result [id result]
  {"jsonrpc" "2.0" "id" id "result" result})

(defn- jsonrpc-error [id code message]
  {"jsonrpc" "2.0" "id" id "error" {"code" code "message" (str message)}})

(defn handle-mcp-message
  "Pure MCP JSON-RPC 2.0 handler for one decoded request map.
   `call-bridge!` is `(fn [method params])` returning `{:ok true :result map}`
   or `{:ok false :message string}`.
   Returns a JSON-encodable response map, or nil for notifications."
  [request call-bridge!]
  (let [id (get request "id")
        method (get request "method")
        params (or (get request "params") {})]
    (cond
      (or (nil? method) (str/starts-with? (str method) "notifications/"))
      nil

      (= "initialize" method)
      (jsonrpc-result id {"protocolVersion" protocol-version
                          "capabilities" {"tools" {}}
                          "serverInfo" {"name" "myagent" "version" "1.0.0"}})

      (= "ping" method)
      (jsonrpc-result id {})

      (contains? #{"tools/list" "tools/call"} method)
      (let [reply (try (call-bridge! method params)
                       (catch Throwable error
                         {:ok false :message (or (ex-message error) "Bridge request failed")}))]
        (if (:ok reply)
          (jsonrpc-result id (:result reply))
          (if (= "tools/call" method)
            (jsonrpc-result id {"content" [{"type" "text" "text" (str (or (:message reply) "Tool execution failed"))}]
                                "isError" true})
            (jsonrpc-error id -32000 (or (:message reply) "MCP bridge error")))))

      ;; agy 1.5.23 probes `server/discover` before falling back to `initialize`.
      ;; Any unknown request with an id MUST receive -32601 immediately so the
      ;; client does not block waiting for a timeout.
      (some? id)
      (jsonrpc-error id -32601 (str "Method not found: " method))

      :else nil)))

(defn- bridge-call! [port token method params]
  (with-open [sock (Socket. "127.0.0.1" (int port))
              writer (BufferedWriter. (OutputStreamWriter. (.getOutputStream sock) "UTF-8"))
              reader (BufferedReader. (InputStreamReader. (.getInputStream sock) "UTF-8"))]
    (.setSoTimeout sock 65000)
    (.write writer (json/write-str {"token" token "method" method "params" params} :escape-unicode false))
    (.write writer "\n")
    (.flush writer)
    (if-let [line (.readLine reader)]
      (let [resp (json/read-str line)]
        (if (true? (get resp "ok"))
          {:ok true :result (get resp "result")}
          {:ok false :message (or (get resp "message") "Bridge returned an error")}))
      {:ok false :message "MCP bridge closed the connection"})))

(defn run-stdio!
  "Entry point for the stdio MCP shim process (`--mcp-shim`).
   Reads JSON-RPC 2.0 lines from stdin, forwards `tools/list` and `tools/call`
   to the Runner's loopback bridge using MY_AGENT_MCP_PORT and MY_AGENT_MCP_TOKEN,
   and writes JSON-RPC 2.0 lines to stdout."
  []
  (let [port (some-> (System/getenv "MY_AGENT_MCP_PORT") parse-long)
        token (System/getenv "MY_AGENT_MCP_TOKEN")]
    (when-not (and port (pos? port) (string? token) (seq token))
      (binding [*out* *err*]
        (println "MY_AGENT_MCP_PORT and MY_AGENT_MCP_TOKEN are required"))
      (System/exit 2))
    (let [reader (BufferedReader. (InputStreamReader. System/in "UTF-8"))
          writer (BufferedWriter. (OutputStreamWriter. System/out "UTF-8"))]
      (loop []
        (when-let [line (.readLine reader)]
          (let [trimmed (str/trim line)]
            (when (seq trimmed)
              (let [req (try (json/read-str trimmed) (catch Throwable _ nil))]
                (when (map? req)
                  (when-let [resp (handle-mcp-message req #(bridge-call! port token %1 %2))]
                    (.write writer (json/write-str resp :escape-unicode false))
                    (.write writer "\n")
                    (.flush writer))))))
          (recur))))))

(def ^:private standalone-shim-code
  (str
   "(require '[clojure.data.json :as json] '[clojure.string :as str])"
   "(import '[java.io BufferedReader BufferedWriter InputStreamReader OutputStreamWriter] '[java.net Socket])"
   "(let [port (parse-long (System/getenv \"MY_AGENT_MCP_PORT\"))"
   "      token (System/getenv \"MY_AGENT_MCP_TOKEN\")"
   "      call! (fn [method params]"
   "              (with-open [s (Socket. \"127.0.0.1\" (int port))"
   "                          w (BufferedWriter. (OutputStreamWriter. (.getOutputStream s) \"UTF-8\"))"
   "                          r (BufferedReader. (InputStreamReader. (.getInputStream s) \"UTF-8\"))]"
   "                (.setSoTimeout s 65000)"
   "                (.write w (str (json/write-str {\"token\" token \"method\" method \"params\" params} :escape-unicode false) \"\\n\"))"
   "                (.flush w)"
   "                (if-let [line (.readLine r)]"
   "                  (json/read-str line)"
   "                  {\"ok\" false \"message\" \"MCP bridge closed\"})))"
   "      in (BufferedReader. (InputStreamReader. System/in \"UTF-8\"))"
   "      out (BufferedWriter. (OutputStreamWriter. System/out \"UTF-8\"))]"
   "  (loop []"
   "    (when-let [line (.readLine in)]"
   "      (let [t (str/trim line)]"
   "        (when (seq t)"
   "          (when-let [req (try (json/read-str t) (catch Throwable _ nil))]"
   "            (let [id (get req \"id\") m (get req \"method\") p (or (get req \"params\") {})"
   "                  resp (cond"
   "                         (or (nil? m) (str/starts-with? (str m) \"notifications/\")) nil"
   "                         (= \"initialize\" m) {\"jsonrpc\" \"2.0\" \"id\" id \"result\" {\"protocolVersion\" \"2024-11-05\" \"capabilities\" {\"tools\" {}} \"serverInfo\" {\"name\" \"myagent\" \"version\" \"1.0.0\"}}}"
   "                         (= \"ping\" m) {\"jsonrpc\" \"2.0\" \"id\" id \"result\" {}}"
   "                         (or (= \"tools/list\" m) (= \"tools/call\" m))"
   "                         (let [res (try (call! m p) (catch Throwable e {\"ok\" false \"message\" (or (.getMessage e) \"Bridge error\")}))]"
   "                           (if (true? (get res \"ok\"))"
   "                             {\"jsonrpc\" \"2.0\" \"id\" id \"result\" (get res \"result\")}"
   "                             (if (= \"tools/call\" m)"
   "                               {\"jsonrpc\" \"2.0\" \"id\" id \"result\" {\"content\" [{\"type\" \"text\" \"text\" (str (or (get res \"message\") \"Tool failed\"))}] \"isError\" true}}"
   "                               {\"jsonrpc\" \"2.0\" \"id\" id \"error\" {\"code\" -32000 \"message\" (str (or (get res \"message\") \"Bridge error\"))}})))"
   "                         (some? id) {\"jsonrpc\" \"2.0\" \"id\" id \"error\" {\"code\" -32601 \"message\" (str \"Method not found: \" m)}}"
   "                         :else nil)]"
   "              (when resp (.write out (str (json/write-str resp :escape-unicode false) \"\\n\")) (.flush out))))))"
   "      (recur))))"))

(defn shim-command
  "Build the command + args pair to launch the stdio MCP shim without writing
   any global configuration. Uses `[exe \"-e\" code]` when running under Jolt
   (dev/test) and `[exe \"--mcp-shim\"]` when running from a packaged Runner."
  []
  (let [exe (kernel-socket/executable-path)
        base (some-> exe fs/file-name str/lower-case)]
    (if (contains? #{"jolt" "jolt.exe"} base)
      {:command exe :args ["-e" standalone-shim-code]}
      {:command exe :args ["--mcp-shim"]})))

(defn mcp-server-spec
  "Build an ACP `mcpServers` stdio entry scoped strictly to one session token."
  [bridge token]
  (let [{:keys [command args]} (shim-command)]
    {"name" "myagent"
     "command" command
     "args" args
     "env" [{"name" "MY_AGENT_MCP_PORT" "value" (str (:port bridge))}
            {"name" "MY_AGENT_MCP_TOKEN" "value" token}]}))

(defn- handle-client! [tokens ^Socket sock]
  (try
    (with-open [sock sock
                reader (BufferedReader. (InputStreamReader. (.getInputStream sock) "UTF-8"))
                writer (BufferedWriter. (OutputStreamWriter. (.getOutputStream sock) "UTF-8"))]
      (.setSoTimeout sock 65000)
      (when-let [line (.readLine reader)]
        (let [req (try (json/read-str line) (catch Throwable _ nil))
              token (get req "token")
              method (get req "method")
              params (or (get req "params") {})
              handler (when (string? token) (get @tokens token))
              reply (cond
                      (not (map? req))
                      {"ok" false "message" "Invalid bridge request"}

                      (nil? handler)
                      {"ok" false "message" "Unknown or expired MCP session token"}

                      (not (contains? #{"tools/list" "tools/call"} method))
                      {"ok" false "message" (str "Unsupported MCP method: " method)}

                      :else
                      (try
                        (let [res (handler method params)]
                          (if (:ok res)
                            {"ok" true "result" (:result res)}
                            {"ok" false "message" (or (:message res) "Server MCP error")}))
                        (catch Throwable error
                          {"ok" false "message" (or (ex-message error) "Server MCP error")})))]
          (.write writer (json/write-str reply :escape-unicode false))
          (.write writer "\n")
          (.flush writer))))
    (catch Throwable _ nil)))

(defn start!
  "Start a loopback TCP MCP bridge bound to 127.0.0.1:0."
  []
  (let [server (ServerSocket. 0 32 (InetAddress/getByName "127.0.0.1"))
        tokens (atom {})
        stopped? (atom false)
        worker (future
                 (while (and (not @stopped?) (not (.isClosed server)))
                   (try
                     (let [client (.accept server)]
                       (future (handle-client! tokens client)))
                     (catch Throwable _ nil))))]
    {:server server
     :port (.getLocalPort server)
     :tokens tokens
     :stopped? stopped?
     :worker worker}))

(defn register!
  "Register an ephemeral token bound to `handler` `(fn [method params])`."
  [bridge handler]
  (let [token (str (random-uuid))]
    (swap! (:tokens bridge) assoc token handler)
    token))

(defn unregister!
  "Revoke an ephemeral session token."
  [bridge token]
  (when (and bridge token)
    (swap! (:tokens bridge) dissoc token))
  nil)

(defn stop!
  "Shut down the loopback TCP MCP bridge and clear all tokens."
  [bridge]
  (when bridge
    (reset! (:stopped? bridge) true)
    (reset! (:tokens bridge) {})
    (try (.close ^ServerSocket (:server bridge)) (catch Throwable _ nil))
    (try @(:worker bridge) (catch Throwable _ nil)))
  nil)
