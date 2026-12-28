(ns com.zihao.agent-model.model-adapter-test
  (:require [com.zihao.agent-model.baml-agent :as b]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-model.baml-relay :as relay]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-model.model-provider :as p]
            [com.zihao.agent-model.model-provider-test :as fixture])
  (:import [baml_sdk Fns RelayRequest RelayProgram RelayErrorCategory RelayErrorStage]
           [com.sun.net.httpserver HttpHandler HttpServer]
           [java.net InetSocketAddress]
           [java.util Base64]
           [baml_sdk.ai.errors InvalidRequest]
           [missionary Cancelled]))

(defn- await-task [task]
  (let [p (promise) cancel (task #(deliver p [:ok %]) #(deliver p [:error %]))]
    (try (deref p 5000 [:timeout]) (finally (cancel)))))
(defn- config! [s]
  (let [pid (:id (p/create-provider! s "alice" fixture/provider "test-key"))
        mid (:id (p/create-model! s "alice" (fixture/model pid)))]
    (p/resolve-config s "alice" mid nil)))
(defn- options [s config read-image]
  ((b/options-for {:catalogue s :definition {:prompt "host system" :tools []}
                   :read-image read-image}) "session" {:config config}))
(defn- with-fixture-model [invoke fixture-model requests]
  (fn [^RelayRequest request emit!]
    (swap! requests conj request)
    ;; Replace only the execution model at the network boundary. All generated
    ;; journal/tool/program values cross the actual native Java bridge.
    (invoke (RelayRequest. (.tenant_id request) (.request_id request) (.program request)
              fixture-model (.agent_turn request) (.compaction request) (.title request)) emit!)))

(deftest typed-model-selection-freezes-endpoint-and-uses-current-key
  (fixture/with-catalogue
    (fn [s _]
      (let [config (config! s) pid (:provider-id config)]
        (p/update-provider! s "alice" pid (assoc fixture/provider :base-url "https://changed.invalid"))
        (p/delete-model! s "alice" (:model-id config))
        (p/set-credential! s "alice" pid "rotated")
        (doseq [[protocol body] [[:openai-chat-completions {"reasoning_effort" "high"}]
                               [:openai-responses {"reasoning" {"effort" "high"} "prompt_cache_key" "session"}]
                               [:anthropic-messages {"output_config" {"effort" "high"}}]]]
          (let [model (b/model->java s "alice" (assoc config :protocol protocol) "session")]
            (is (= "rotated" (.api_key model)))
            (is (= (:base-url fixture/provider) (.base_url model)))
            (is (= "remote-1" (.model model)))
            (is (= body (json/read-str (.request_body model))))))
        (is (nil? (.request_body (b/model->java s "alice" (dissoc config :effort) "session"))))
        (let [responses (assoc (dissoc config :effort) :protocol :openai-responses)]
          (is (= {"prompt_cache_key" "another-session"}
                 (json/read-str (.request_body (b/model->java s "alice" responses "another-session"))))))
        (is (= :model_owner_mismatch (fixture/code #(b/model->java s "bob" config "session"))))
        (p/delete-provider! s "alice" pid)
        ;; Loading options works even with missing credentials, so retry can
        ;; repair a paused Turn instead of preventing Session recovery.
        (let [task (:round-task (options s config nil))
              [status error] (await-task (task [{:role :user :text "hi"}] (fn [_])))]
          (is (= :error status))
          (is (= :provider_credential_missing (:code (ex-data error)))))
        (p/set-credential! s "alice" pid "repaired")
        (is (= "repaired" (.api_key (b/model->java s "alice" config "session"))))))))

(deftest opencode-go-routes-rounds-and-summaries-by-owning-session
  (fixture/with-catalogue
    (fn [s _]
      (let [config (assoc (config! s) :base-url "https://opencode.ai/inference/go/openai/v1/")
            requests (atom [])]
        (with-redefs [relay/invoke-task
                      (fn [request _]
                        (swap! requests conj request)
                        (fn [success _]
                          (success {:ok? true :turn-json "{\"content\":[]}"
                                    :output-json "{}"})
                          (fn [])))]
          (doseq [session-id ["session-alpha" "session-beta"]]
            (reset! requests [])
            (let [opts ((b/options-for {:catalogue s :definition {:prompt "host" :tools []}})
                        session-id {:config config})]
              ;; Repeated rounds (including retry) and compaction share routing.
              (dotimes [_ 2]
                (is (= :ok (first (await-task ((:round-task opts) [] (fn [_])))))))
              (is (= :ok (first (await-task ((:summarize-task opts) {:history []})))))
              (is (= 3 (count @requests)))
              (doseq [^RelayRequest request @requests]
                (is (= {"User-Agent" "my-agent/1.0" "x-opencode-session" session-id}
                       (.headers (.model request))))))))
        ;; Endpoint identity, rather than a model or provider display name,
        ;; controls this requirement. Do not leak routing to other endpoints.
        (doseq [other [(assoc config :base-url "https://example.invalid/v1")
                       (assoc config :base-url "https://opencode.ai/inference/go/openai/v1-other")
                       (assoc config :protocol :openai-responses)]]
          (is (nil? (.headers (b/model->java s "alice" other "session-alpha")))))))))

(def png "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a7X8AAAAASUVORK5CYII=")

(deftest request-trace-captures-round-input-without-credentials
  (fixture/with-catalogue
    (fn [s _]
      (let [config (config! s)
            trace (atom []) requests (atom []) invoke relay/invoke-task
            opts ((b/options-for {:catalogue s :definition {:prompt "trace system" :tools []}})
                  "session" {:config config :record-request! #(swap! trace conj %)})
            journal (with-meta [{:role :user :text "edited input"}] {:session/turn 2 :session/round 5})]
        (with-redefs [relay/invoke-task
                      (with-fixture-model invoke (.model (relay/fixture-request {})) requests)]
          (is (= :ok (first (await-task ((:round-task opts) journal (fn [_])))))))
        (let [[row] @trace]
          (is (= (.request_id ^RelayRequest (first @requests)) (:request row)))
          (is (= {:owner "alice" :session "session" :turn 2 :round 5}
                 (select-keys row [:owner :session :turn :round])))
          (is (= [{:role :user :content [{:text "edited input"}]}] (:messages row)))
          (is (= "trace system" (get-in row [:frame :prompt])))
          (is (not (str/includes? (pr-str row) "test-key"))))))))

(deftest a-request-template-carries-its-program-and-its-tools
  (fixture/with-catalogue
    (fn [s _]
      (let [config (config! s)
            opts {:catalogue s :user "alice" :config config :session-id "run-1"
                  :prompt "Extract the propositions."
                  :tools [{:name "search_propositions" :description "Search."
                           :input-schema {"type" "object"}}]}]
        (doseq [[program expected] [[:agent-turn RelayProgram/AgentTurn]
                                    [:graph-extractor RelayProgram/GraphExtractor]
                                    [:graph-auditor RelayProgram/GraphAuditor]]]
          (let [template (models/request-template (assoc opts :program program))]
            (is (= expected (.program ^RelayRequest template))
                "the program identity a caller asks for is the one the relay records")
            (is (= "alice" (.tenant_id ^RelayRequest template))
                "the tenant defaults to the owner, never the run")
            (is (= (:model-id config) (.id (.model ^RelayRequest template)))
                "the template carries the frozen selection")
            (is (= "Extract the propositions."
                   (.prompt (.agent_turn ^RelayRequest template))))
            (is (= 1 (count (.tools (.agent_turn ^RelayRequest template)))))
            (is (empty? (.log (.journal (.agent_turn ^RelayRequest template))))
                "the template is journal-independent: round-task installs it")))
        (is (= "tenant-x" (.tenant_id ^RelayRequest (models/request-template
                                                     (assoc opts :program :agent-turn
                                                            :tenant-id "tenant-x")))))
        (is (= :unknown_relay_program
               (try (models/request-template (assoc opts :program :graph-extract))
                    nil (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))
            "a misspelled program is refused instead of charged to the default")
        (testing "the frozen model can name its program directly"
          (is (= (:model-id config)
                 (.id (models/model->java s "alice" config "run-1" :graph-extractor))))
          (is (= (:model-id config) (.id (models/model->java s "alice" config "run-1")))
              "the four-argument arity stays the agent-turn model"))))))

(deftest title-generation-uses-session-model-without-tools-or-image-payloads
  (fixture/with-catalogue
    (fn [s _]
      (let [config (assoc (config! s) :base-url "https://opencode.ai/inference/go/openai/v1")
            opts (options s config nil) requests (atom []) invoke relay/invoke-task]
        (with-redefs [relay/invoke-task
                      (with-fixture-model invoke (.model (relay/fixture-request {:text "会话标题"})) requests)]
          (is (= [:ok "会话标题"]
                 (await-task ((:title-task opts)
                              [{:role :user :text "理解模型" :images [{:id "image"}]}
                               {:role :assistant :content [{"text" "分析结果"} {"summary" "private reasoning"}]}
                               {:role :tool :text "private tool output"}]))))
          (is (= :empty_conversation
                 (-> (await-task ((:title-task opts) [])) second ex-data :code))))
        (is (= 1 (count @requests)))
        (let [^RelayRequest request (first @requests)]
          (is (= RelayProgram/ThreadTitle (.program request)))
          (is (= (:model-id config) (.id (.model request))))
          (is (= "session" (get (.headers (.model request)) "x-opencode-session")))
          (is (= "user: 理解模型\n\nassistant: 分析结果" (.conversation (.title request))))
          (is (nil? (.agent_turn request)))
          (is (nil? (.compaction request))))))))

(deftest minimax-separates-reasoning-and-only-disables-it-for-m3-titles
  (fixture/with-catalogue
    (fn [s _]
      (let [config (dissoc (config! s) :effort)
            requests (atom [])
            invoke relay/invoke-task
            journal [{:role :user :text "hello"}]]
        (with-redefs [relay/invoke-task
                      (with-fixture-model invoke (.model (relay/fixture-request {})) requests)]
          (doseq [[slug protocol round-body title-body]
                  [["MiniMax-M3" :openai-chat-completions
                    {"reasoning_split" true} {"reasoning_split" true "thinking" {"type" "disabled"}}]
                   ["minimax-m3.1-flash" :openai-chat-completions
                    {"reasoning_split" true} {"reasoning_split" true}]
                   ["MiniMax-M3" :anthropic-messages nil {"thinking" {"type" "disabled"}}]]]
            (testing (str slug " / " protocol)
              (reset! requests [])
              (let [opts (options s (assoc config :remote-model slug :protocol protocol) nil)]
                (is (= :ok (first (await-task ((:round-task opts) journal (fn [_]))))))
                (is (= :ok (first (await-task ((:title-task opts) journal)))))
                (is (= [round-body title-body]
                       (mapv (fn [^RelayRequest request]
                               (some-> (.request_body (.model request)) json/read-str))
                             @requests)))))))))))

(deftest generated-journal-retains-text-tools-and-user-and-tool-images
  (fixture/with-catalogue
    (fn [s _]
      (let [config (assoc (config! s)
                         :agent-definition {:prompt "frozen system"
                                            :tools [{:name "inspect" :description "Inspect"
                                                     :input-schema {"type" "object" "properties" {}}}]}
                         :creation-context {:agents-md "repo instructions"
                                            :skills [{:name "inspect-skill" :description "Inspect files"
                                                      :path "/repo/.agents/skills/inspect/SKILL.md"
                                                      :content "must never inline the skill body"}]
                                            :shell-instructions "shell instructions"})
            seen (atom []) images (atom [])
            opts (options s config (fn [user id] (swap! images conj [user id])
                                     {:id id :media_type "image/png"
                                      :bytes (.decode (Base64/getDecoder) png)}))
            journal [{:role :user :text "look" :images [{:id "upload" :media_type "image/png"}]}
                     {:role :assistant :client-id "fixture"
                      :content [{"text" "Checking"} {"summary" "Reason"}
                                {"id" "call" "name" "inspect" "args" {"nested" [1 true nil]}}]}
                     {:role :tool :id "call" :text {:status "ok" :result {:value 42}
                                                   :media [{:id "tool-image" :media_type "image/png"}]}}]
            invoke relay/invoke-task]
        (with-redefs [relay/invoke-task
                      (with-fixture-model invoke (.model (relay/fixture-request {:text "done" :tool-name "inspect"
                                                                               :tool-args-json "{\"x\":[1,true,null]}"})) seen)]
          (let [[status result] (await-task ((:round-task opts) journal (fn [_])))]
            (is (= :ok status))
            (is (= "done" (:text result)))
            (is (= {"x" [1 true nil]} (-> result :tool-calls first :args)))))
        (is (= [["alice" "upload"] ["alice" "tool-image"]] @images))
        (let [input (.agent_turn ^RelayRequest (first @seen))
              log (.log (.journal input))
              user (.value (nth log 0)) tool (.value (nth log 2))
              user-media (.value (nth (.content user) 1))
              tool-text (.text (.value (first (.content tool))))]
          (is (str/includes? (.prompt input) "frozen system\n\nrepo instructions"))
          (is (str/includes? (.prompt input)
                             (str "Available skills (load a skill's file only when applicable):\n"
                                  "- inspect-skill: Inspect files (/repo/.agents/skills/inspect/SKILL.md)")))
          (is (str/ends-with? (.prompt input) "shell instructions"))
          (is (not (str/includes? (.prompt input) "must never inline the skill body")))
          (is (= "inspect" (.name (first (.tools input)))))
          (is (= png (.base64 (.value (.media user-media)))))
          (is (= 2 (count (.content tool))))
          (is (= {"status" "ok" "result" {"value" 42}} (json/read-str tool-text))))))))

(deftest vision-round-keeps-all-images-in-working-context
  (fixture/with-catalogue
    (fn [s _]
      (let [config (assoc (config! s) :image-limits {:max-side 8192 :tile-ratio 3 :max-parts 5})
            reads (atom []) trace (atom nil) requests (atom [])
            opts ((b/options-for {:catalogue s :definition {:prompt "inspect" :tools []}
                                  :read-image (fn [_ id]
                                                (swap! reads conj id)
                                                {:media_type "image/png" :bytes (.decode (Base64/getDecoder) png)})})
                  "session" {:config config :record-request! #(reset! trace %)})
            journal (with-meta [{:role :user :text "look" :images [{:id "old"}]}
                                {:role :assistant :client-id "fixture"
                                 :content [{"id" "call" "name" "view_media" "args" {}}]}
                                {:role :tool :id "call" :text "seen"
                                 :images [{:id "a"} {:id "b"} {:id "c"}]}
                                {:role :user :text "compare" :images [{:id "upload"}]}]
                      {:session/turn 3 :session/round 1})]
        (is (> ((:context-token-bound opts) journal)
               ((:context-token-bound opts) (update journal 0 dissoc :images))))
        (is (empty? @reads))
        (with-redefs [relay/invoke-task (with-fixture-model relay/invoke-task (.model (relay/fixture-request {})) requests)]
          (let [[status result] (await-task ((:round-task opts) journal (fn [_])))]
            (is (= :ok status) (str result))))
        (is (= ["old" "a" "b" "c" "upload"] (distinct @reads)))
        (is (= 3 (:turn @trace)))
        (let [log (.log (.journal (.agent_turn ^RelayRequest (first @requests))))]
          (doseq [[i n] [[0 1] [2 3] [3 1]]]
            (is (= (repeat n png) (keep :data_base64 (get-in @trace [:messages i :content]))))
            (is (= (repeat n png) (map #(.base64 (.value (.media (.value %))))
                                       (rest (.content (.value (nth log i)))))))))))))

(defn- tall-png
  "A PNG taller than it is wide, encoded from real pixels."
  ^bytes [width height]
  (let [picture (java.awt.image.BufferedImage. width height java.awt.image.BufferedImage/TYPE_INT_RGB)
        out (java.io.ByteArrayOutputStream.)]
    (dotimes [y height]
      (dotimes [x width]
        (.setRGB picture x y (bit-or (bit-shift-left (mod y 256) 16) (mod x 256)))))
    (javax.imageio.ImageIO/write picture "png" out)
    (.toByteArray out)))

(deftest one-stored-image-reaches-a-limited-model-as-several-parts
  (fixture/with-catalogue
    (fn [s _]
      (let [bytes (tall-png 4 30)
            journal [{:role :user :text "look" :images [{:id "long" :media_type "image/png"}]}]
            read-image (fn [_ id] {:id id :media_type "image/png" :bytes bytes})
            invoke relay/invoke-task
            round (fn [config journal]
                    (let [seen (atom [])]
                      (with-redefs [relay/invoke-task
                                    (with-fixture-model invoke (.model (relay/fixture-request {:text "done"})) seen)]
                        (let [outcome (await-task ((:round-task (options s config read-image))
                                                   journal (fn [_])))]
                          {:outcome outcome
                           ;; Every media part of the one message, in order.
                           :content (when (= :ok (first outcome))
                                      (-> @seen first (.agent_turn) (.journal) (.log) first (.value) (.content)))}))))
            content-kinds (fn [content]
                            (mapv #(if (instance? baml_sdk.ai.content.Media (.value %)) :media :text)
                                  content))]
        (testing "a model with image limits reads tiles of the one upload"
          (let [{:keys [content]} (round (assoc (config! s)
                                                :image-limits {:max-side 8 :tile-side 8 :tile-ratio 3
                                                               :tile-overlap 0.0 :max-tiles 8})
                                          journal)]
            (is (= [:text :media :media :media :media] (content-kinds content)))))
        (testing "every other model still reads it as one image"
          (is (= [:text :media] (content-kinds (:content (round (config! s) journal))))))
        (testing "a crowded request is refused with the accounting, not sent"
          (let [crowded (into journal
                              (for [i (range 14)]
                                {:role :user :text "more" :images [{:id (str "i" i) :media_type "image/png"}]}))
                config (assoc (config! s)
                              :image-limits {:max-side 8 :tile-side 8 :tile-ratio 3
                                             :tile-overlap 0.0 :max-tiles 8
                                             :max-parts 600 :crowded-from 15 :crowded-max-side 2})
                {:keys [outcome]} (round config crowded)]
            (is (= :error (first outcome)))
            (is (= :image_budget_exceeded (:code (ex-data (second outcome)))))
            (let [budget (:image/budget (ex-data (second outcome)))]
              (testing "the report says what the request costs and what it may spend"
                (is (= 15 (get-in budget [:totals :images])))
                (is (= 60 (get-in budget [:totals :parts])))
                (is (= {:max-side 2 :because :crowded} (:effective budget)))
                (is (= 15 (count (:images budget)))))
              (testing "and names the images that lose resolution because of it"
                (is (= 15 (count (:conflicts budget))))
                (is (= 2 (:allowed-side (first (:conflicts budget)))))))))))))

(deftest server-scope-skill-rows-are-pathless-and-name-the-load-tool
  (fixture/with-catalogue
    (fn [s _]
      (let [config (assoc (config! s)
                         :agent-definition {:prompt "frozen system" :tools []}
                         :creation-context
                         {:skills [{:name "repo-skill" :description "Repo docs"
                                    :path "/repo/.agents/skills/repo/SKILL.md"
                                    :scope "repo" :source "repo-agents-skills"}
                                   {:name "server-map" :description "Server map"
                                    :scope "server" :source "server-skills"
                                    :package "server-map"}
                                   {:name "reading-scans" :description "Read scans"
                                    :scope "plugin" :source "runner-plugin" :plugin_id "ocr"
                                    :path "/Runner plugins/ocr/skills/reading-scans/SKILL.md"}]})
            seen (atom [])
            opts (options s config nil)
            invoke relay/invoke-task]
        (with-redefs [relay/invoke-task
                      (with-fixture-model invoke (.model (relay/fixture-request {:text "done"})) seen)]
          (let [[status _] (await-task ((:round-task opts) [{:role :user :text "hi"}] (fn [_])))]
            (is (= :ok status))))
        (let [prompt (.prompt (.agent_turn ^RelayRequest (first @seen)))]
          (is (str/includes? prompt "use read_file directly on the listed path"))
          (is (str/includes? prompt
                             (str "[server] entries are loaded with the load_skill tool):\n"
                                  "- repo-skill: Repo docs (/repo/.agents/skills/repo/SKILL.md)\n"
                                  "- server-map: Server map [server]\n"
                                  "- reading-scans: Read scans [Runner plugin: ocr] (/Runner plugins/ocr/skills/reading-scans/SKILL.md)")))
          (testing "a server row never exposes its server-side package or body"
            (is (not (str/includes? prompt "server-skills/")))
            (is (not (str/includes? prompt "server-map (")))))))))

(def summary
  (json/write-str (assoc (zipmap ["constraints_and_preferences" "progress" "outstanding_work_and_blockers"
                                  "key_decisions" "next_steps" "critical_context" "read_files"
                                  "modified_files" "kernel_state_notes" "rlm_notes"] (repeat [])) "goal" "continue")))

(deftest compaction-streams-from-provider-and-requires-terminal-event
  (let [server (HttpServer/create (InetSocketAddress. "127.0.0.1" 0) 0)
        streaming (atom [])
        complete? (atom true)]
    (.createContext server "/responses"
      (reify HttpHandler
        (handle [_ exchange]
          (swap! streaming conj (get (json/read-str (slurp (.getRequestBody exchange))) "stream"))
          (.set (.getResponseHeaders exchange) "Content-Type" "text/event-stream")
          (.sendResponseHeaders exchange 200 0)
          (with-open [out (io/writer (.getResponseBody exchange))]
            (doseq [part [(subs summary 0 9) (subs summary 9)]]
              (.write out (str "data: " (json/write-str {:type "response.output_text.delta" :delta part}) "\n\n"))
              (.flush out))
            (when @complete?
              (.write out "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\"}}\n\n"))))))
    (try
      (.start server)
      (fixture/with-catalogue
        (fn [s _]
          (let [config (assoc (config! s) :protocol :openai-responses
                              :base-url (str "http://127.0.0.1:" (.getPort (.getAddress server))))
                summarize (:summarize-task (options s config nil))
                run #(await-task (summarize {:history [{:role :user :text "history"}]}))
                [status result] (run)]
            (is (= :ok status))
            (is (= (json/read-str summary) (some-> result :summary json/read-str)))
            (reset! complete? false)
            (is (= :error (first (run))) "Even valid JSON must be rejected when the stream breaks")
            (is (= [true true] @streaming)))))
      (finally (.stop server 0)))))

(deftest existing-session-reads-current-compaction-template
  (fixture/with-catalogue
    (fn [s _]
      (let [{:keys [model-id provider-id] :as config} (config! s)
            summarize (:summarize-task (options s config nil))
            task (summarize {:instructions "original prompt" :previous summary
                             :history [{:role :user :text "new evidence"}] :max-summary-tokens 400})
            requests (atom [])
            original (fixture/model provider-id)]
        (with-redefs [relay/invoke-task (with-fixture-model relay/invoke-task (.model (relay/fixture-request {:text summary})) requests)]
          (doseq [[edit! expected] [[(constantly nil) "legacy-v1"]
                                    [#(p/update-model! s "alice" model-id (assoc original :compaction-template-id "handoff-v1"
                                                                                :remote-model "changed")) "handoff-v1"]
                                    [#(p/delete-model! s "alice" model-id) "legacy-v1"]]]
            (edit!)
            (let [[status result] (await-task task)
                  ^RelayRequest request (peek @requests)]
              (is (= :ok status) (str (when (= :error status) (ex-data result))))
              (is (= expected (:compaction-template-id result)))
              (is (= "remote-1" (.model (.model request))))
              (is (= (= "legacy-v1" expected) (= "original prompt" (.instructions (.compaction request))))))))))))

(deftest independent-native-structured-summary-no-tools-or-business-events
  (fixture/with-catalogue
    (fn [s _]
      (let [config (config! s) opts (options s config nil) requests (atom []) invoke relay/invoke-task]
        (with-redefs [relay/invoke-task (with-fixture-model invoke (.model (relay/fixture-request {:text summary})) requests)]
          (let [[status result] (await-task ((:summarize-task opts)
                                            {:previous summary
                                             :history [{:role :user :text "new evidence" :images [{:id "upload"}]}]
                                             :retained [{:role :tool :text "seen" :images [{:id "inspection"}]}]
                                             :instructions "summarize safely" :max-summary-tokens 400}))]
            (is (= :ok status))
            (is (= (json/read-str summary) (json/read-str (:summary result))))
            (is (= 11 (get-in result [:usage :input-tokens])))
            (is (= "Complete" (:stop-reason result)))
            (is (empty? (:tool-calls result)))))
        (let [^RelayRequest request (first @requests)]
          (is (= RelayProgram/CompactionSummary (.program request)))
          (is (nil? (.agent_turn request)))
          (is (= 400 (.max_output_tokens (.model request))))
          (is (str/includes? (first (.covered (.compaction request))) "view_media path: asset:upload"))
          (is (str/includes? (first (.retained (.compaction request))) "view_media path: asset:inspection"))
          (is (= summary (.previous_json (.compaction request)))))))))

(deftest round-failure-splits-the-reader-stream-from-durable-diagnostics
  ;; Two audiences, one failure: the stream feeds readers, the thrown failure
  ;; carries the provider diagnostics into storage and logs
  ;; (`docs/decisions/my-agent-model-errors.md`, *Trusted Internal Diagnostics*).
  (fixture/with-catalogue
    (fn [s _]
      (let [opts (options s (config! s) nil) events (atom [])
            upstream {:category :ContextOverflow :stage :Invoke :status-code 400
                      :message "upstream message" :diagnostic "upstream body"
                      :provider "openai" :retryable? false}]
        (with-redefs [relay/invoke-task
                      (fn [_ emit!]
                        (fn [success _]
                          (emit! {:kind :error :error upstream})
                          (success {:ok? false :error upstream})
                          (fn [])))]
          (let [[status error] (await-task ((:round-task opts) [{:role :user :text "hi"}]
                                           #(swap! events conj %)))
                streamed (some #(when (= :error (:kind %)) (:error %)) @events)]
            (is (= :error status))
            (testing "an overflow is normalized for the loop's compaction retry"
              (is (= :context-overflow (:model/error (ex-data error)))))
            (testing "a reader is streamed the classification, never the diagnostics"
              (is (= :ContextOverflow (:category streamed)))
              (is (= 400 (:status-code streamed)))
              (is (not-any? #(contains? streamed %)
                            [:message :diagnostic :error/trusted])))
            (testing "the durable failure keeps them for the Server's log line"
              (is (= "upstream body"
                     (:diagnostic (:error/trusted (ex-data error))))))))))))

(deftest native-cancellation-propagates-through-product-task
  (fixture/with-catalogue
    (fn [s _]
      (let [opts (options s (config! s) nil) requests (atom []) invoke relay/invoke-task result (promise)]
        (with-redefs [relay/invoke-task (with-fixture-model invoke (.model (relay/fixture-request {:failures 100})) requests)]
          (let [cancel (((:round-task opts) [{:role :user :text "wait"}] (fn [_]))
                        #(deliver result %) #(deliver result %))]
            (cancel)
            (is (instance? Cancelled (deref result 5000 ::timeout)))))))))

(deftest native-sdk-error-classification-is-structured
  (doseq [[status body expected]
          [[400 "{\"error\":{\"code\":\"context_length_exceeded\"}}" RelayErrorCategory/ContextOverflow]
           [400 "{\"error\":{\"message\":\"context_length_exceeded\"}}" RelayErrorCategory/InvalidRequest]
           [400 nil RelayErrorCategory/InvalidRequest]
           [401 nil RelayErrorCategory/Authentication]
           [403 nil RelayErrorCategory/Authentication]]]
    (let [error (Fns/relay_normalize_model_error
                  (InvalidRequest. "custom" (long status) "prompt is too long" body)
                  "model" RelayErrorStage/Invoke)]
      (is (= expected (.category error)))
      (is (= RelayErrorStage/Invoke (.stage error))))))

(deftest missing-images-and-tool-using-summaries-fail-explicitly
  (fixture/with-catalogue
    (fn [s _]
      (let [config (config! s) invoke relay/invoke-task requests (atom [])
            message {:role :user :text "look" :images [{:id "image"}]}
            no-images (options s (assoc config :supports-images false) nil)
            missing-image (options s config (fn [_ _] nil))]
        (let [budget (:context-token-bound missing-image)]
          (is (> (budget [message]) (+ 30000 (budget [{:role :user :text "look"}]))))
          (is (> (budget [{:role :tool :text {:media [{:id "a"} {:id "b"}]}}]) 60000)))
        (is (= :images_not_supported
               (-> (await-task ((:round-task no-images) [message] (fn [_]))) second ex-data :code)))
        (testing "a text-only model can continue past earlier inspections"
          (let [journal [message {:role :assistant :client-id "fixture" :content [{"text" "seen"}]}
                         {:role :user :text "continue"}]]
            (is (< ((:context-token-bound no-images) journal) 32768))
            (with-redefs [relay/invoke-task (with-fixture-model invoke (.model (relay/fixture-request {})) requests)]
              (is (= :ok (first (await-task ((:round-task no-images) journal (fn [_])))))))))
        (is (= :image_unavailable
               (-> (await-task ((:round-task missing-image) [message] (fn [_]))) second ex-data :code)))
        (with-redefs [relay/invoke-task
                      (with-fixture-model invoke (.model (relay/fixture-request {:text summary :tool-name "forbidden"
                                                                               :tool-args-json "{}"})) requests)]
          (let [[status error] (await-task ((:summarize-task (options s config nil))
                                            {:history [{:role :user :text "history"}]}))]
            (is (= :error status))
            (is (= :InvalidResponse (get-in (ex-data error) [:error :category])))))))))
