(ns my-agent-runner.external-agent-agy-test
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.external-agent :as external-agent]
            [my-agent-runner.external-agent-agy :as agy]
            [my-agent-runner.kernel-socket :as kernel-socket]
            [my-agent-runner.mcp-bridge :as mcp-bridge]
            [my-agent-runner.runtime-test :as fixture]))

(deftest parse-session-models-maps-per-model-thought-levels
  (let [session-result
        {:sessionId "s-1"
         :models {:availableModels [{:modelId "gemini-4-neon-high" :name "Gemini Neon (High)"}
                                    {:modelId "gemini-4-neon-xhigh" :name "Gemini Neon (XHigh)"}
                                    {:modelId "gemini-4-neon-low" :name "Gemini Neon (Low)"}
                                    {:modelId "gemini-pro-orchestrator" :name "Orchestrator"}
                                    {:modelId "claude-opus-5-5-medium" :name "Claude Opus (Medium)"}
                                    {:modelId "claude-opus-5-5-high" :name "Claude Opus (High)"}]}
         :configOptions [{:id "model" :currentValue "gemini-4-neon"
                          :options [{:value "gemini-4-neon" :name "Gemini Neon"}
                                    {:value "gemini-pro-orchestrator" :name "Orchestrator"}
                                    {:value "claude-opus-5-5" :name "Claude Opus 5.5"}]}
                         {:id "thought_level" :currentValue "high"
                          :options [{:value "low" :name "Low"}
                                    {:value "medium" :name "Medium"}
                                    {:value "high" :name "High"}
                                    {:value "xhigh" :name "Extra"}]}]}
        parsed (agy/parse-session-models session-result {:version "1.5.23"})]
    (is (= "gemini-4-neon" (:default_model parsed)))
    (is (= "high" (:default_thought_level parsed)))
    (is (= "1.5.23" (:agy_version parsed)))
    (is (= [{:id "gemini-4-neon" :name "Gemini Neon" :is_default true
             :thought_levels ["low" "high" "xhigh"] :default_thought_level "high"}
            {:id "gemini-pro-orchestrator" :name "Orchestrator" :is_default false
             :thought_levels []}
            {:id "claude-opus-5-5" :name "Claude Opus 5.5" :is_default false
             :thought_levels ["medium" "high"] :default_thought_level "high"}]
           (:models parsed)))))

(deftest permission-decision-approves-myagent-and-honors-mode
  (let [options [{:optionId "allow" :kind "allow_once"}
                 {:optionId "deny" :kind "reject_once"}]]
    (is (= {:outcome {:outcome "selected" :optionId "allow"}}
           (agy/permission-decision {:toolCall {:name "mcp_myagent_memory"} :options options} "deny-local")))
    (is (= {:outcome {:outcome "selected" :optionId "allow"}}
           (agy/permission-decision {:toolCall {:name "run_command"} :options options} "allow")))
    (is (= {:outcome {:outcome "selected" :optionId "deny"}}
           (agy/permission-decision {:toolCall {:name "run_command"} :options options} "deny-local")))))

(deftest prompt-blocks-encodes-text-and-images
  (is (= [{"type" "text" "text" "Describe this"}
          {"type" "image" "data" "YWJj" "mimeType" "image/png"}]
         (agy/prompt-blocks {:text "Describe this"
                             :images [{:media_type "image/png" :data_base64 "YWJj"}]}))))

(deftest stream-mapper-emits-thinking-tools-and-assistant-in-order
  (let [events (atom [])
        mapper (agy/create-stream-mapper #(swap! events conj %))]
    ((:on-update! mapper) {:sessionUpdate "agent_thought_chunk"
                           :content {:type "text" :text "Plan: "}})
    ((:on-update! mapper) {:sessionUpdate "agent_thought_chunk"
                           :content {:type "text" :text "check memory"}})
    ((:on-update! mapper) {:sessionUpdate "tool_call"
                           :toolCallId "c1"
                           :name "mcp_myagent_memory"
                           :rawInput {:code "(mem/schema)"}
                           :status "in_progress"})
    ((:on-update! mapper) {:sessionUpdate "tool_call_update"
                           :toolCallId "c1"
                           :status "completed"
                           :rawOutput "{\"ok\":true}"})
    ((:on-update! mapper) {:sessionUpdate "agent_message_chunk"
                           :content {:type "text" :text "Done!"}})
    ((:flush! mapper))
    (is (= [{:kind "item.delta" :item_id "thought-1" :role "thinking" :text "Plan: " :offset 0}
            {:kind "item.delta" :item_id "thought-1" :role "thinking" :text "check memory" :offset 6}
            {:kind "item.final" :item_id "thought-1" :role "thinking" :text "Plan: check memory"}
            {:kind "item.open" :item_id "tool-c1" :role "tool" :call_id "c1"
             :name "mcp_myagent_memory" :arguments "{\"code\":\"(mem/schema)\"}"}
            {:kind "item.final" :item_id "tool-c1" :role "tool" :call_id "c1"
             :name "mcp_myagent_memory" :arguments "{\"code\":\"(mem/schema)\"}"
             :text "{\"ok\":true}" :success true}
            {:kind "item.delta" :item_id "msg-2" :text "Done!" :offset 0}
            {:kind "item.final" :item_id "msg-2" :text "Done!"}]
           @events))))

(deftest mcp-shim-protocol-handles-server-discover-and-bridge-roundtrip
  (testing "unknown methods like server/discover return -32601 immediately"
    (is (= {"jsonrpc" "2.0" "id" 1 "error" {"code" -32601 "message" "Method not found: server/discover"}}
           (mcp-bridge/handle-mcp-message {"jsonrpc" "2.0" "id" 1 "method" "server/discover" "params" {}}
                                          (fn [_ _] (throw (ex-info "should not call" {})))))))
  (testing "initialize, notifications, tools/list, and tools/call work"
    (is (= "2024-11-05"
           (get-in (mcp-bridge/handle-mcp-message {"jsonrpc" "2.0" "id" 2 "method" "initialize" "params" {}} nil)
                   ["result" "protocolVersion"])))
    (is (nil? (mcp-bridge/handle-mcp-message {"jsonrpc" "2.0" "method" "notifications/initialized" "params" {}} nil)))
    (let [bridge (mcp-bridge/start!)]
      (try
        (let [calls (atom [])
              token (mcp-bridge/register! bridge (fn [method params]
                                                   (swap! calls conj [method params])
                                                   (case method
                                                     "tools/list" {:ok true :result {"tools" [{"name" "memory"}]}}
                                                     "tools/call" {:ok true :result {"content" [{"type" "text" "text" "42"}]
                                                                                     "isError" false}})))
              spec (mcp-bridge/mcp-server-spec bridge token)]
          (is (= "myagent" (get spec "name")))
          (is (= [{"name" "MY_AGENT_MCP_PORT" "value" (str (:port bridge))}
                  {"name" "MY_AGENT_MCP_TOKEN" "value" token}]
                 (get spec "env")))
          (let [call-tcp (fn [tok method params]
                           (with-open [s (java.net.Socket. "127.0.0.1" (int (:port bridge)))
                                       w (java.io.BufferedWriter. (java.io.OutputStreamWriter. (.getOutputStream s) "UTF-8"))
                                       r (java.io.BufferedReader. (java.io.InputStreamReader. (.getInputStream s) "UTF-8"))]
                             (.write w (str (json/write-str {"token" tok "method" method "params" params}) "\n"))
                             (.flush w)
                             (json/read-str (.readLine r))))]
            (is (= {"ok" true "result" {"tools" [{"name" "memory"}]}}
                   (call-tcp token "tools/list" {})))
            (is (= {"ok" true "result" {"content" [{"type" "text" "text" "42"}] "isError" false}}
                   (call-tcp token "tools/call" {"name" "memory" "arguments" {"code" "(+ 20 22)"}})))
            (is (false? (get (call-tcp "wrong-token" "tools/list" {}) "ok")))
            (mcp-bridge/unregister! bridge token)
            (is (false? (get (call-tcp token "tools/list" {}) "ok")))))
        (finally
          (mcp-bridge/stop! bridge))))))

(def ^:private fake-acp-code
  (str
   "(require '[clojure.data.json :as json] '[clojure.string :as str])"
   "(import '[java.io BufferedReader BufferedWriter InputStreamReader OutputStreamWriter])"
   "(let [in (BufferedReader. (InputStreamReader. System/in \"UTF-8\"))"
   "      out (BufferedWriter. (OutputStreamWriter. System/out \"UTF-8\"))"
   "      send! (fn [m] (.write out (str (json/write-str m :escape-unicode false) \"\\n\")) (.flush out))]"
   "  (loop [sid nil]"
   "    (when-let [line (.readLine in)]"
   "      (let [req (json/read-str line :key-fn keyword) id (:id req) m (:method req) p (:params req)]"
   "        (case m"
   "          \"initialize\""
   "          (do (send! {:jsonrpc \"2.0\" :id id :result {:protocolVersion 1 :agentInfo {:version \"1.5.23\"}}})"
   "              (recur sid))"
   "          \"session/new\""
   "          (do (send! {:jsonrpc \"2.0\" :id id :result {:sessionId \"agy-conv-1\""
   "                                                       :configOptions [{:id \"model\" :currentValue \"gemini-4-neon\""
   "                                                                        :options [{:value \"gemini-4-neon\" :name \"Gemini Neon\"}]}"
   "                                                                       {:id \"thought_level\" :currentValue \"high\""
   "                                                                        :options [{:value \"high\" :name \"High\"}]}]}})"
   "              (recur \"agy-conv-1\"))"
   "          \"session/resume\""
   "          (do (send! {:jsonrpc \"2.0\" :id id :result {:sessionId (:sessionId p) :configOptions []}})"
   "              (recur (:sessionId p)))"
   "          \"session/set_config_option\""
   "          (do (send! {:jsonrpc \"2.0\" :id id :result {:configOptions []}})"
   "              (recur sid))"
   "          \"session/prompt\""
   "          (do (send! {:jsonrpc \"2.0\" :method \"session/update\""
   "                      :params {:sessionId sid :update {:sessionUpdate \"agent_thought_chunk\" :content {:type \"text\" :text \"thinking\"}}}})"
   "              (send! {:jsonrpc \"2.0\" :id \"perm-1\" :method \"session/request_permission\""
   "                      :params {:sessionId sid :toolCall {:name \"mcp_myagent_memory\"} :options [{:optionId \"allow\" :kind \"allow_once\"}]}})"
   "              (let [perm-reply (json/read-str (.readLine in) :key-fn keyword)]"
   "                (send! {:jsonrpc \"2.0\" :method \"session/update\""
   "                        :params {:sessionId sid :update {:sessionUpdate \"agent_message_chunk\""
   "                                                         :content {:type \"text\" :text (str \"sid=\" sid \" perm=\" (get-in perm-reply [:result :outcome :optionId]))}}}}))"
   "              (send! {:jsonrpc \"2.0\" :id id :result {:stopReason \"end_turn\""
   "                                                       :usage {:inputTokens 100 :outputTokens 20 :cachedReadTokens 10}}})"
   "              (recur sid))"
   "          (recur sid))))))"))

(deftest agy-driver-runs-turn-binds-conversation-and-resumes
  (fixture/with-runner
    (fn [root rt]
      (let [reports (atom [])
            _ (reset! (:transport rt)
                      {:send-agent-report! #(swap! reports conj %)})
            jolt-exe (kernel-socket/executable-path)]
        (with-redefs [agy/launch-argv (constantly [jolt-exe "-e" fake-acp-code])]
          ;; Turn 1: session/new -> session.bound + thinking + permission + message + usage + ended
          (is (= {:state :ok}
                 (external-agent/start! rt {:runtime "agy" :execution_id "exec-1" :session_id "sess-1"
                                            :workdir root :message {:text "hello"} :recoverable? true})))
          (loop [n 100]
            (when (and (pos? n) (not= "finished" (records/external-status (:store rt) "sess-1" "exec-1")))
              (Thread/sleep 50)
              (recur (dec n))))
          (is (= "finished" (records/external-status (:store rt) "sess-1" "exec-1")))
          (let [durable (loop [after 0 acc []]
                          (let [{:keys [events]} (records/poll-external (:store rt) "sess-1" "exec-1" after)]
                            (if (seq events)
                              (recur (:sequence (last events)) (into acc (map :item events)))
                              acc)))]
            (is (= {:kind "session.bound" :conversation_id "agy-conv-1"} (first durable)))
            (is (some #(= {:kind "item.final" :item_id "thought-1" :role "thinking" :text "thinking"} %) durable))
            (is (some #(= {:kind "item.final" :item_id "msg-2" :text "sid=agy-conv-1 perm=allow"} %) durable))
            (is (some #(= {:kind "request.usage" :item_id "usage-exec-1"
                           :input_tokens 100 :output_tokens 20 :cached_input_tokens 10} %) durable))
            (is (= {:kind "execution.ended" :status "completed"} (last durable))))
          ;; Turn 2: session/resume reuses external_conversation_id
          (is (= {:state :ok}
                 (external-agent/start! rt {:runtime "agy" :execution_id "exec-2" :session_id "sess-1"
                                            :workdir root :message {:text "follow up"}
                                            :external_conversation_id "agy-conv-1" :recoverable? true})))
          (loop [n 100]
            (when (and (pos? n) (not= "finished" (records/external-status (:store rt) "sess-1" "exec-2")))
              (Thread/sleep 50)
              (recur (dec n))))
          (let [durable (loop [after 0 acc []]
                          (let [{:keys [events]} (records/poll-external (:store rt) "sess-1" "exec-2" after)]
                            (if (seq events)
                              (recur (:sequence (last events)) (into acc (map :item events)))
                              acc)))]
            (is (not-any? #(= "session.bound" (:kind %)) durable))
            (is (some #(= {:kind "item.final" :item_id "msg-2" :text "sid=agy-conv-1 perm=allow"} %) durable))))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.external-agent-agy-test)]
    (shutdown-agents) (when (pos? (+ fail error)) (System/exit 1))))
