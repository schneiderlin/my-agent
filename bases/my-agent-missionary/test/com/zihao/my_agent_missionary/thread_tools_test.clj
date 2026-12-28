(ns com.zihao.my-agent-missionary.thread-tools-test
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [missionary.core :as m]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.agent-definition :as agent-definition]
            [com.zihao.my-agent-missionary.thread-tools :as thread-tools]
            [com.zihao.my-agent-missionary.threads :as threads])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]
           [java.util.concurrent Executor]))

(defn await! [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))
        [status value] (deref done 5000 [:timeout nil])]
    (case status :ok value :error (throw value)
          (do (cancel) (throw (ex-info "Test task timed out" {}))))))

(defn- eventually
  [f]
  (let [deadline (+ (System/currentTimeMillis) 3000)]
    (loop []
      (if-let [value (f)]
        value
        (if (> (System/currentTimeMillis) deadline)
          (throw (ex-info "Timed out waiting for durable state" {}))
          (do (Thread/sleep 20) (recur)))))))

(defn- inbound-texts
  "Every message one Thread's model has read as input so far, in order.

   A journal is cumulative, so the latest one the runtime recorded lists them
   all; the role filter keeps assistant output out of it."
  [journals id]
  (->> @journals
       (filter #(= id (:session %)))
       (last)
       :journal
       (filter #(= :user (:role %)))
       (mapv :text)))

(defn- id-of
  "The id behind one handle, resolved the way any reader has to: a tool receipt
   names a Thread and never hands back the id it would also accept."
  [db handle]
  (some (fn [[id summary]] (when (= handle (:handle summary)) id))
        (session/summaries db "alice")))

(defn- messages [db id]
  (into [] (mapcat :user-messages) (vals (get-in (session/load-session db id) [:state :turns]))))

(defn- with-tools [f]
  (let [dir (.toFile (Files/createTempDirectory "thread-tools" (make-array FileAttribute 0)))
        path (str (io/file dir "server.sqlite"))
        skill-root (io/file dir "server-skills")
        db (session/open! path) runners (atom {})
        catalogue (runner/catalogue-service db runners)
        freeze-model! (fn [uid model effort]
                        (when-not (#{"m" "other-model"} model)
                          (throw (ex-info "Model not found" {:code :model_not_found})))
                        {:user-id uid :model-id model :effort (or effort "low")
                         :remote-model (if (= model "m") "claude-sonnet" "openai/gpt-6-luna")
                         :context-window 100000 :max-output-tokens 10000})
        agents (agent-definition/directory db agent-definition/definition)
        creation {:catalogue catalogue :runners runners :freeze-model! freeze-model!
                  :resolve-agent! (:resolve! agents)
                  :skill-root (str skill-root)}
        ;; Every Round records the journal its model actually read, so the
        ;; envelope can be asserted end to end instead of at one layer.
        journals (atom [])
        runner-context (atom {})
        sessions (session/service path
                   (fn [id _]
                     {:round-task (fn [journal _]
                                    (swap! journals conj {:session id :journal journal})
                                    (m/sp {:model "test" :content [] :text "done"
                                           :stop-reason "Complete" :tool-calls []}))})
                   {:resolve-execution! (partial threads/resolve-execution! creation)})
        tasks-for (fn [parent]
                    (thread-tools/tool-tasks
                      {:sessions-ref (atom sessions)
                       :spawn! (fn [service]
                                 (fn [spawning request]
                                   (threads/spawn! (assoc creation :sessions service)
                                                   spawning request)))
                       :parent parent}))
        tasks (tasks-for {:session-id "parent"
                          :config {:user-id "alice" :model-id "m" :effort "high"
                                   :agent-definition {:id "normal" :name "Original"
                                                      :prompt "Keep the original prompt."
                                                      :tool-ids ["spawn_thread"]
                                                      :tools [thread-tools/spawn-tool]}}
                          :runner-id "r" :workdir "/work"})]
    (try
      ((:report! ((:for-user catalogue) "alice")) "r"
       {:directories ["/work" "/projects/other" "/one/repo" "/two/repo"]})
      ((:report! ((:for-user catalogue) "alice")) "another-runner"
       {:directories ["/elsewhere/other" "/elsewhere/remote-only"]})
      (runner/register! runners "r" {:token (Object.) :request-task (fn [_] (m/sp (assoc @runner-context :state :ok)))})
      ((:create! sessions) "parent" {:user-id "alice" :title "Main" :handle "main"})
      (f {:tasks tasks :tasks-for tasks-for :db db :journals journals :agents agents
          :execution #(threads/resolve-execution! creation (:metadata (session/load-session db %)))
          :sessions sessions :runner-context runner-context})
      (finally ((:shutdown! sessions)) ((:shutdown! catalogue))
               ;; Closing connections can remove the WAL sidecars underneath the
               ;; listing; the directory is temporary either way.
               (doseq [file (reverse (file-seq dir))] (io/delete-file file true))))))

(deftest spawning-creates-a-thread-and-hands-it-the-task
  (with-tools
    (fn [{:keys [tasks db journals]}]
      (let [worker (reify Executor
                     (execute [_ runnable]
                       (doto (Thread. ^Runnable runnable)
                         (.setContextClassLoader nil)
                         (.start))))
            spawn (get tasks "spawn_thread")
            result (await! (m/via worker
                                (await! (spawn {:turn 0 :round 0}
                                               {:id "call-7" :args {"name" "Parser Scan"
                                                                    "task" "read the parser"}}))))
            child (id-of db "parser-scan")]
        (is (= {:thread "parser-scan" :title "Parser Scan"} (:ref result))
            "the receipt names the Thread and offers nothing else to pass back")
        (is (= "normal" (get-in (session/load-session db child) [:metadata :agent-id])))
        (is (not-any? #(contains? result %) [:session-id :thread :to])
            "one reference, one shape: a spawn receipt and a send receipt agree")
        (is (= "parser-scan" (:handle (get (session/summaries db "alice") child)))
            "the new Thread is addressable under the name the model asked for")
        (is (= "parent" (:parent-session-id (get (session/summaries db "alice") child)))
            "the edge is recorded without the tool naming a field")
        (testing "the child receives one message, marked with who sent it"
          (let [[message] (eventually #(seq (messages db child)))]
            (is (= "read the parser" (:text message))
                "storage keeps what the sender wrote")
            (is (= {:kind :agent :thread-id "parent" :handle "main"
                    :origin {:turn 0 :round 0 :tool-call-id "call-7"}}
                   (:source message))
                "the send edge resolved the sender, and the tool said where it wrote from")))
        (testing "the receiving model reads that provenance as its first line"
          (is (= ["[from main]\nread the parser"]
                 (eventually #(seq (inbound-texts journals child))))
              "the envelope is the only way provenance reaches a provider"))))))

(deftest spawning-selects-directory-and-model-independently
  (with-tools
    (fn [{:keys [tasks db]}]
      (let [spawn (get tasks "spawn_thread")]
        (doseq [[name overrides expected]
                [["defaults" {} ["r" "/work" "m" "high"]]
                 ["same-model" {"model_id" "m"} ["r" "/work" "m" "high"]]
                 ["directory" {"workdir" "other"} ["r" "/projects/other" "m" "high"]]
                 ["model" {"model_id" "other-model"} ["r" "/work" "other-model" "low"]]
                 ["both" {:workdir "/two/repo" :model_id "other-model"}
                  ["r" "/two/repo" "other-model" "low"]]]]
          (testing name
            (let [result (await! (spawn {} {:args (merge {"name" name "task" "inspect"} overrides)}))
                  child (id-of db (get-in result [:ref :thread]))
                  {:keys [binding config]} (session/load-session db child)]
              (is (= expected [(:runner-id binding) (:workdir binding)
                               (:model-id config) (:effort config)])))))
        (let [before (set (keys (session/summaries db "alice")))]
          (doseq [[overrides code] [[{"workdir" "repo"} :ambiguous_workdir]
                                    [{"workdir" "remote-only"} :runner_directory_not_allowed]
                                    [{"workdir" "/elsewhere/other"} :runner_directory_not_allowed]
                                    [{"workdir" ""} :thread_tool_invalid]
                                    [{:model_id nil} :thread_tool_invalid]
                                    [{"model_id" "missing"} :model_not_found]]]
            (testing (pr-str overrides)
              (is (= code (try (await! (spawn {} {:args (merge {"name" "invalid" "task" "inspect"}
                                                              overrides)}))
                               nil
                               (catch clojure.lang.ExceptionInfo error (:code (ex-data error))))))
              (is (= before (set (keys (session/summaries db "alice"))))))))))))

(deftest plugin-tools-are-frozen-only-for-new-normal-definitions
  (with-tools
    (fn [{:keys [agents tasks-for db runner-context execution]}]
      (let [router ((:resolve! agents) "alice" "router")
            config! (fn [parent title args]
                     (let [task (get (tasks-for {:session-id "parent" :runner-id "r" :workdir "/work"
                                                :config {:user-id "alice" :model-id "m" :agent-definition parent}})
                                     "spawn_thread")
                           receipt (await! (task {} {:args (merge {"name" title "task" "inspect"} args)}))]
                       (execution (id-of db (get-in receipt [:ref :thread])))))
            spawn! (fn [& args] (:agent-definition (apply config! args)))
            old (spawn! router "Before installation" {})
            skill {:plugin_id "demo" :name "counting-down" :description "Count down." :path "/plugin/SKILL.md"}
            report {:plugin_id "demo" :name "countdown" :description "Count down."
                    :input_schema {:type "object" :properties {:demo/seconds {:type "integer"}}}}]
        (reset! runner-context {:skills [skill]
                                :plugin_tools [report (assoc report :name "bash")
                                               (assoc report :name "duplicate") (assoc report :name "duplicate")
                                               (assoc report :name "invalid" :input_schema {:type "array"})]})
        (let [config (config! router "After installation" {})
              fresh (:agent-definition config)
              plugins #(filterv :runner-plugin-id (:tools %))]
          (is (= [skill] (get-in config [:creation-context :skills])))
          (let [other (config! router "Other agent" {"agent_id" "router"})]
            (is (empty? (get-in other [:creation-context :skills])))
            (is (empty? (plugins (:agent-definition other)))))
          (is (= [{:name "countdown" :runner-plugin-id "demo" :description "Count down."
                   :input-schema {"type" "object" "properties" {"demo/seconds" {"type" "integer"}}}}]
                 (plugins fresh)))
          (is (some #{"countdown"} (:tool-ids fresh)))
          (is (empty? (plugins (spawn! old "Inherit old tools" {}))))
          (reset! runner-context {})
          (is (= (plugins fresh) (plugins (spawn! fresh "Inherit frozen tool" {})))))))))

(deftest router-spawns-a-normal-thread-unless-another-agent-is-selected
  (with-tools
    (fn [{:keys [tasks-for db agents execution]}]
      (let [router ((:resolve! agents) "alice" "router")
            draft {:name "Read-only reviewer" :prompt "Review the change." :tool_ids ["read_file"]}
            reviewer ((:create! agents) "alice" draft)
            private-agent ((:create! agents) "bob" draft)
            spawn (get (tasks-for {:session-id "parent" :runner-id "r" :workdir "/work"
                                   :config {:user-id "alice" :model-id "m" :agent-definition router}})
                       "spawn_thread")
            spawn! (fn [name args]
                     (await! (spawn {} {:args (merge {"name" name "task" "Review this."} args)})))
            child-agent (fn [ref]
                          (:agent-definition (execution (id-of db (get-in ref [:ref :thread])))))]
        (let [names (set (map :name (:tools router)))]
          (is (every? names ["grep" "glob" "read_file" "view_media" "bash"]))
          (is (not-any? names ["write_file" "edit_file" "apply_patch"]) "Router cannot directly edit the workspace"))
        (let [normal (child-agent (spawn! "default agent" {}))]
          (is (= "Normal" (:name normal)))
          (let [tools (into {} (map (juxt :name identity)) (:tools normal))]
            (is (contains? tools "edit_file"))
            (is (not-any? tools ["bash_status" "bash_kill"]))
            (doseq [name ["execution_status" "execution_cancel"]]
              (is (= ["execution_id"] (get-in tools [name :input-schema "required"]))))))
        (let [normal (child-agent (spawn! "patch agent" {"model_id" "other-model"}))
              names (set (map :name (:tools normal)))]
          (is (contains? names "apply_patch"))
          (is (not-any? names ["edit_file" "edit_memory" "read_memory"])))
        (doseq [[name overrides retained] [["replacement memory" {} ["old_string" "new_string" "replace_all"]]
                                           ["patch memory" {"model_id" "other-model"} ["patch"]]]]
          (let [agent (child-agent (spawn! name (assoc overrides "agent_id" "router")))
                edit (some #(when (= "edit_memory" (:name %)) %) (:tools agent))]
            (is (= (set retained) (set (keys (get-in edit [:input-schema "properties"])))))))
        (is (= (:id reviewer) (:id (child-agent (spawn! "explicit agent" {"agent_id" (:id reviewer)})))))
        (let [before (set (keys (session/summaries db "alice")))]
          (doseq [[id code] [[(:id private-agent) :invalid_agent] ["" :thread_tool_invalid]]]
            (is (= code (try (spawn! "rejected" {"agent_id" id}) nil
                             (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))))
          (is (= before (set (keys (session/summaries db "alice"))))))))))

(deftest messaging-reaches-a-named-thread-and-rejects-unknown-names
  (with-tools
    (fn [{:keys [tasks db journals]}]
      (let [_ (await! ((get tasks "spawn_thread") {}
                       {:args {"name" "Parser Scan" "task" "first"}}))
            child (id-of db "parser-scan")]
        (is (= 1 (count (eventually #(seq (messages db child))))))
        (testing "a message to a known name is stored and delivered"
          (let [receipt (await! ((get tasks "send_message") {}
                                 {:args {"to" "parser-scan"
                                         "text" "check the tests too"}}))]
            (is (= {:thread "parser-scan" :title "Parser Scan"} (:ref receipt))
                "the receipt names the Thread the handle resolved to")
            (is (= ["first" "check the tests too"]
                   (mapv :text (eventually #(when (= 2 (count (messages db child)))
                                              (messages db child))))))))
        (testing "the launched Thread reads the same label the parent wrote"
          (is (= ["[from main]\nfirst" "[from main]\ncheck the tests too"]
                 (eventually #(when (= 2 (count (inbound-texts journals child)))
                                (inbound-texts journals child))))))
        (testing "an unknown name fails with the name it could not resolve"
          (let [error (try (await! ((get tasks "send_message") {}
                                    {:args {"to" "nobody" "text" "hi"}}))
                           (catch clojure.lang.ExceptionInfo error error))]
            (is (= :unknown_thread (:code (ex-data error))))
            (is (str/includes? (ex-message error) "nobody"))))))))

(deftest a-reply-is-labelled-as-clearly-as-the-request
  (with-tools
    (fn [{:keys [tasks tasks-for journals db]}]
      (let [_ (await! ((get tasks "spawn_thread") {}
                       {:args {"name" "Parser Scan" "task" "read the parser"}}))
            child (id-of db "parser-scan")
            child-tasks (tasks-for {:session-id child
                                    :config {:user-id "alice"}
                                    :runner-id "r" :workdir "/work"})]
        (is (= {:thread "main" :title "Main"}
               (:ref (await! ((get child-tasks "send_message") {}
                              {:args {"to" "main" "text" "three tests fail"}}))))
            "a Thread addresses the Thread that spawned it by handle")
        (is (= ["[from parser-scan]\nthree tests fail"]
               (eventually #(seq (inbound-texts journals "parent"))))
            "the parent reads the child's reply as coming from the child, not from its user")))))

(deftest addressing-refuses-by-identity-not-permission
  (with-tools
    (fn [{:keys [tasks sessions db]}]
      (let [code (fn [to]
                   (try (await! ((get tasks "send_message") {} {:args {"to" to "text" "hi"}}))
                        nil
                        (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))]
        (testing "a Thread cannot address itself"
          (is (= :mail_self_send (code "main"))))
        (testing "another account's Thread is invisible, not forbidden"
          ((:create! sessions) "theirs" {:user-id "bob" :title "Theirs"})
          (is (= :unknown_thread (code "theirs"))))
        (testing "archiving organizes a list and leaves the address open"
          (let [_ (await! ((get tasks "spawn_thread") {}
                            {:args {"name" "Sleepy" "task" "wait"}}))
                child (id-of db "sleepy")]
            ((:archive! sessions) "alice" child true)
            (is (nil? (code "sleepy"))
                "an archived Thread still receives mail")))
        (testing "a deleted Thread leaves an unaddressable tombstone"
          ((:create! sessions) "quiet" {:user-id "alice" :title "Quiet"})
          ((:delete! sessions) "alice" "quiet")
          (is (= :unknown_thread (code "quiet"))
              "its handle no longer resolves, like any name that never existed")
          (is (= :session_not_found
                 (try (await! ((:send-message! sessions)
                               {:kind :agent :user-id "alice" :session-id "quiet"
                                :from-thread "parent" :text "hi"}))
                      nil
                      (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))
              "and the storage edge refuses the id before writing anything"))))))

(deftest reading-a-spawned-thread-reports-what-it-did
  (with-tools
    (fn [{:keys [tasks db sessions]}]
      (let [child (do (await! ((get tasks "spawn_thread") {}
                               {:args {"name" "Parser Scan" "task" "read the parser"}}))
                      (id-of db "parser-scan"))]
        ;; The child answers its own Turn with the fake model before a read can
        ;; say anything about it.
        (eventually #(= :completed (get-in (session/load-session db child)
                                           [:state :turns 0 :status])))
        (let [page (await! ((get tasks "read_thread") {}
                            {:args {"thread" "parser-scan"}}))]
          (is (= {:thread "parser-scan" :title "Parser Scan"} (:ref page))
              "a read is headed by the reference a row and a chip draw")
          (is (= {:thread "main" :title "Main"} (:parent page))
              "a reader can see which Thread created it")
          (is (= "waiting" (:status page)))
          (is (not (contains? page :thread))
              "the page names its Thread once, under the shared :ref key")
          (is (= [{:text "read the parser" :from "main"}]
                 (get-in page [:turns 0 :user]))
              "the task reads as coming from the Thread that sent it")
          (is (= "done" (get-in page [:turns 0 :answer])))
          (is (false? (:truncated? page)))
          (is (= 1 (:cursor page)) "the cursor is where the next read continues"))
        (await! ((:send-message! sessions) {:kind :human :session-id child
                                           :message {:text (apply str (repeat 700 "\"\n/"))}}))
        (eventually #(= :completed (get-in (session/load-session db child) [:state :turns 1 :status])))
        (let [read! #(await! ((get tasks "read_thread") {} {:args (assoc % "thread" "parser-scan")}))
              page (read! {"max_turns" 1})
              next-page (read! {"detail" "full" "since" (:cursor page) "max_chars" 1000})]
          (is (= [0] (mapv :turn (:turns page))))
          (is (true? (:truncated? page)))
          (is (= [1] (mapv :turn (:turns next-page))))
          (is (true? (:truncated? next-page)))
          (is (<= (count (json/write-str next-page :escape-unicode false)) 1000))
          (is (= [0] (mapv :round (:rounds (read! {"turn" 1})))))
          (is (= [1 0 "done"] ((juxt :turn :round :text) (read! {"turn" 1 "round" 0})))))))))

(deftest listing-shows-the-account-without-more-than-the-user-sees
  (with-tools
    (fn [{:keys [tasks sessions]}]
      (let [_ (await! ((get tasks "spawn_thread") {}
                        {:args {"name" "Parser Scan" "task" "read the parser"}}))
            rows (fn [args] (into {} (map (juxt :thread identity))
                                  (:rows (await! ((get tasks "list_threads") {} {:args args})))))]
        (testing "a spawned Thread is listed with how it relates to the caller"
          (let [row ((rows {}) "parser-scan")]
            (is (= "child" (:relation row)))
            (is (= "main" (:parent row)))
            (is (= "Parser Scan" (:title row)))))
        (is (= "self" (:relation ((rows {}) "main"))))
        (testing "a Thread the user filed away is out unless asked for"
          ((:create! sessions) "filed" {:user-id "alice" :title "Filed"})
          ((:archive! sessions) "alice" "filed" true)
          (is (nil? ((rows {}) "filed")))
          (is (true? (:archived ((rows {"include_archived" true}) "filed")))
              "the archived row is listed when asked for, and says why it is out by default"))
        (testing "the row cap is reported, not silently applied"
          (let [page (await! ((get tasks "list_threads") {} {:args {"max_rows" 1}}))]
            (is (= 1 (count (:rows page))))
            (is (true? (:truncated? page)))
            (is (< 1 (:total page)))))))))

(deftest a-definition-carries-the-collaboration-tools-and-their-wording
  (let [definition (thread-tools/attach {:id "shared" :prompt "Base" :tools []})
        schema (:input-schema (first (:tools definition)))]
    (is (= ["spawn_thread" "send_message" "read_thread" "list_threads"]
           (mapv :name (:tools definition))))
    (is (= {"workdir" "string" "model_id" "string"}
           (into {} (map (fn [[k v]] [k (get v "type")]))
                 (select-keys (get schema "properties") ["workdir" "model_id"]))))
    (is (not-any? #{"workdir" "model_id"} (get schema "required")))
    (is (str/starts-with? (:prompt definition) "Base"))
    (is (= definition (thread-tools/attach definition))
        "attaching twice does not duplicate tools or wording")))
