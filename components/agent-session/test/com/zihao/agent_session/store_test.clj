(ns com.zihao.agent-session.store-test
  (:require [com.zihao.agent-session.external :as external]
            [com.zihao.agent-session.loop.runtime :as agent]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.agent-session.store :as storage]
            [com.zihao.agent-session.tool-result :as tool-result]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [missionary.core :as m]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *db* nil)
(def ^:dynamic *path* nil)
(def ^:dynamic *session-id* "test")

(use-fixtures :each
  (fn [run]
    (let [dir (.toFile (Files/createTempDirectory "agent-persistence-"
                                                  (make-array java.nio.file.attribute.FileAttribute 0)))
          path (.getPath (io/file dir "sessions.sqlite"))]
      (try
        (binding [*path* path *db* (storage/open! path)]
          (storage/create! *db* "test" {:user-id "test-user" :agent-id "test-agent"})
          (run))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- run-task [task]
  (let [done (promise)
        cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    {:done done :cancel cancel}))

(deftest external-preview-reconciles-with-durable-text
  (let [commands (atom [])
        runtime (external/start! (storage/session *db* *session-id*)
                  (fn [op query] (m/sp (swap! commands conj [op query]))))
        live (atom nil)
        stop ((m/reduce (fn [s delta] (reset! live (state/ingest-session s delta))) nil (:signal runtime))
              (fn [_]) (fn [_]))
        submit (run-task ((:submit-message! runtime) {:text "Start"}))
        execution (fn [] (get-in @commands [0 1 :execution_id]))
        report (fn [item] ((:external-report! runtime) {:execution_id (execution) :item item}))
        turn (fn [s] (get-in s [:turns 0]))
        texts (fn [s] (into [] (comp (filter #(= :assistant (:type %))) (map :content))
                        (chat/turn-items *session-id* 0 (turn s))))]
    (try
      (is (= [:ok {:turn-id 0}] (deref (:done submit) 1000 :timeout)))
      (report {:kind "item.delta" :item_id "retry" :offset 0 :text "preview"})
      (is (= ["preview"] (texts @live)))
      (is (empty? (texts (storage/load-display *db* *session-id*))))
      (report {:kind "item.discard" :item_id "retry"})
      (report {:kind "item.delta" :item_id "good" :offset 2 :text "missing-prefix"})
      (is (empty? (texts @live)))
      (report {:kind "item.final" :item_id "good" :text "committed"})
      (let [call {:item_id "tool:read-1" :role "tool" :call_id "read-1" :name "read"
                  :arguments "{\"path\":\"AGENTS.md\"}"}
            cards (fn [s] (filterv #(= :tool (:type %)) (chat/turn-items *session-id* 0 (turn s))))]
        (report (assoc call :kind "item.open"))
        (is (= [:running] (mapv :status (cards @live))))
        (is (empty? (cards (storage/load-display *db* *session-id*))))
        (report (assoc call :kind "item.final" :success true :text "# Agents"))
        (report (assoc call :kind "item.open"))
        (is (= [["read-1" "read" (:arguments call) "# Agents" true :completed]]
               (mapv (juxt :tool-use-id :tool :arg :result :success :status)
                     (cards @live))
               (mapv (juxt :tool-use-id :tool :arg :result :success :status)
                     (cards (storage/load-display *db* *session-id*))))))
      (let [steer (fn [turn] (deref (:done (run-task ((:steer-turn! runtime) turn "Change course"))) 1000 :timeout))]
        (is (= :steer_unavailable (-> (steer 1) second ex-data :code)))
        (is (= [:ok {:accepted true}] (steer 0)))
        (is (= [[:agent-start {:execution_id (execution) :message {:text "Start"}}]
                [:agent-steer {:execution_id (execution) :text "Change course"}]] @commands))
        (report {:kind "item.final" :item_id "steer" :role "user" :text "Change course"})
        (report {:kind "execution.ended" :status "completed"})
        (is (= :steer_unavailable (-> (steer 0) second ex-data :code))))
      (is (= ["committed"] (texts @live) (texts (storage/load-display *db* *session-id*))))
      (is (= [[:user "Start"] [:assistant "committed"] [:tool nil] [:user "Change course"]]
             (mapv (juxt :type :content)
                   (chat/turn-items *session-id* 0 (turn (storage/load-display *db* *session-id*))))))
      (finally (stop) ((:shutdown! runtime))))))

(deftest external-usage-survives-reload-and-ignores-repeated-reports
  (let [execution (atom nil)
        runtime (external/start! (storage/session *db* *session-id*)
                  (fn [_ query] (m/sp (reset! execution (:execution_id query)))))
        report (fn [item] ((:external-report! runtime) {:execution_id @execution :item item}))
        live (atom nil)
        stop ((m/reduce (fn [s delta] (reset! live (state/ingest-session s delta))) nil (:signal runtime))
              (fn [_]) (fn [_]))
        sample {:kind "request.usage" :item_id "12" :input_tokens 50379
                :cached_input_tokens 20480 :output_tokens 1140}
        first-usage {:input-tokens 50379 :cached-input-tokens 20480 :output-tokens 1140}
        latest-usage {:input-tokens 51000 :cached-input-tokens 0 :output-tokens 500}]
    (try
      (is (= [:ok {:turn-id 0}]
             (deref (:done (run-task ((:submit-message! runtime) {:text "Start"}))) 1000 :timeout)))
      (report sample)
      (report (assoc sample :item_id "17" :input_tokens 51000 :cached_input_tokens 0 :output_tokens 500))
      (report sample)
      (report {:kind "execution.ended" :status "completed"})
      (report (assoc sample :item_id "20"))
      (let [saved (storage/load-display *db* *session-id*)]
        (is (= latest-usage (:last-usage @live) (:last-usage saved)))
        (is (= {"12" first-usage "17" latest-usage}
               (get-in @live [:turns 0 :external-usage])
               (get-in saved [:turns 0 :external-usage]))))
      (finally (stop) ((:shutdown! runtime))))))

(deftest session-binding-survives-checkpoint-writes
  (let [binding {:runner-id "runner-a" :workdir "/workspace"}]
    (storage/create! *db* "bound" (assoc binding :user-id "test-user"))
    (let [session (storage/session *db* "bound")]
      ((:commit! session) {:kind :input/queued :messages [{:text "Run"}]}
                          {:pending-inputs [{:text "Run"}]})
      (is (= binding (:binding (storage/session *db* "bound")))))
    ;; Reopening an existing record cannot silently change its runner binding.
    (is (thrown? clojure.lang.ExceptionInfo
                 (storage/create! *db* "bound" {:user-id "test-user" :runner-id "other"})))
    (is (= binding (:binding (storage/session *db* "bound"))))))

(deftest external-title-outlives-the-turn-but-not-a-new-execution
  (let [execution (atom nil)
        runtime (external/start! (storage/session *db* *session-id*)
                  (fn [_ query] (m/sp (reset! execution (:execution_id query)))))
        submit (fn [text] (deref (:done (run-task ((:submit-message! runtime) {:text text}))) 1000 :timeout))
        rename! #(storage/update-summary! *db* "test-user" *session-id* {:title %} {})
        title #(get-in (storage/metadata-for *db* "test-user" *session-id*) [:summary :title])]
    (is (= [:ok {:turn-id 0}] (submit "First")))
    (let [first-execution @execution]
      ((:external-report! runtime) {:execution_id first-execution :item {:kind "execution.ended" :status "completed"}})
      (is (= :waiting (:status (storage/load-display *db* *session-id*))))
      ((:external-title! runtime) first-execution "A late title" rename!)
      (is (= "A late title" (title)))
      (is (= [:ok {:turn-id 1}] (submit "Next")))
      ((:external-title! runtime) first-execution "Stale title" rename!)
      (is (= "A late title" (title))))))

(deftest session-summary-freezes-the-model-selection
  (storage/create! *db* "modelled" {:user-id "test-user" :agent-id "dev-agent"
                                    :model-id "model-a" :model-label "Kimi"
                                    :config {:model-id "model-a" :name "Kimi"}})
  (let [summary #(get (storage/summaries *db* "test-user") "modelled")]
    (is (= {:model-id "model-a" :model-label "Kimi"}
           (select-keys (summary) [:model-id :model-label])))
    ;; Repeated creation cannot silently rebind the frozen model.
    (is (= :session_binding_conflict
           (try (storage/create! *db* "modelled" {:user-id "test-user" :model-id "model-b"})
                nil
                (catch clojure.lang.ExceptionInfo error (:code (ex-data error))))))
    (is (= "model-a" (:model-id (summary))))))

(defn- await! [done]
  (let [result (deref done 3000 ::timeout)]
    (when (= ::timeout result) (throw (ex-info "Timed out waiting for task" {})))
    result))

(defn- await-task [task]
  (let [{:keys [done cancel]} (run-task task)]
    (try (await! done) (finally (cancel)))))

(defn- await-state [session pred]
  (let [[outcome value]
        (await-task (m/reduce (fn [_ value] (when (pred value) (reduced value))) nil
                              (m/reductions state/ingest-session nil (:signal session))))]
    (when-not (= :ok outcome) (throw value))
    value))

(deftest external-execution-replays-after-server-restart
  (let [execution (atom nil)
        offline-once? (atom false)
        queue (atom [{:sequence 1 :item {:kind "request.usage" :item_id "usage-1"
                                       :input_tokens 229066 :output_tokens 380 :cached_input_tokens 43008}}])
        dispatch (fn [op query]
                   (m/sp
                     (case op
                       :agent-start-recoverable (reset! execution (:execution_id query))
                       :agent-execution-poll
                       (do
                         (is (= @execution (:execution_id query)))
                         (when (compare-and-set! offline-once? true false)
                           (throw (ex-info "Runner reconnecting" {:code :runner_offline})))
                         {:execution_state "running"
                          :events (if (some #(> (:sequence %) (:after query)) @queue)
                                    (filterv #(>= (:sequence %) (:after query)) @queue)
                                    [])}))))
        start #(external/start! (storage/session *db* *session-id*) dispatch true)
        runtime (start)]
    (try
      (is (= [:ok {:turn-id 0}] (await-task ((:submit-message! runtime) {:text "Start"}))))
      (await-state runtime #(= 229066 (get-in % [:last-usage :input-tokens])))
      (finally ((:shutdown! runtime))))
    (is (= 1 (get-in (storage/session *db* *session-id*) [:resume :external-sequence])))
    (swap! queue into [{:sequence 2 :item {:kind "request.usage" :item_id "usage-2"
                                         :input_tokens 252042 :output_tokens 279 :cached_input_tokens 32768}}
                       {:sequence 3 :item {:kind "item.final" :item_id "answer" :text "Finished offline"}}
                       {:sequence 4 :item {:kind "execution.ended" :status "completed"}}])
    (reset! offline-once? true)
    (let [runtime (start)]
      (try
        (await-state runtime #(= :completed (get-in % [:turns 0 :status])))
        (let [turn (get-in (storage/load-display *db* *session-id*) [:turns 0])]
          (is (= :completed (:status turn)))
          (is (= {"usage-1" {:input-tokens 229066 :output-tokens 380 :cached-input-tokens 43008}
                  "usage-2" {:input-tokens 252042 :output-tokens 279 :cached-input-tokens 32768}}
                 (:external-usage turn)))
          (is (= "Finished offline" (get-in turn [:external-items "answer" :text]))))
        (finally ((:shutdown! runtime)))))))

(defn- take-call! [^LinkedBlockingQueue queue]
  (or (.poll queue 3 TimeUnit/SECONDS) (throw (ex-info "Expected a model/tool call" {}))))

(defn- probe []
  (let [models (LinkedBlockingQueue.) tools (LinkedBlockingQueue.)]
    {:models models :tools tools
     :options {:round-task (fn [journal emit!]
                             (m/sp (let [finish (m/dfv)]
                                     (.add models {:journal journal :emit! emit! :finish! finish})
                                     (let [result (m/? finish)]
                                       (if (instance? Throwable result) (throw result) result)))))
               :tool-task (fn [_context call]
                            (m/sp (let [finish (m/dfv)]
                                    (.add tools {:call call :finish! finish})
                                    (m/? finish))))}}))

(defn- start-session [options]
  (agent/start! (assoc options :persistence (storage/session (storage/open! *path*) *session-id*))))

(def final-result
  {:text "Finished" :content [{"text" "Finished"}] :model "fixture"
   :stop-reason "Complete" :tool-calls []})

(def tool-result
  {:text "Two tools" :content [{"text" "Two tools"}
                               {"id" "a" "name" "inspect" "args" {"path" "a"}}
                               {"id" "b" "name" "inspect" "args" {"path" "b"}}]
   :stop-reason "ToolUse"
   :tool-calls [{:id "a" :name "inspect" :args {"path" "a"}}
                {:id "b" :name "inspect" :args {"path" "b"}}]})

(deftest retry-reopens-the-same-round-without-ending-the-turn
  (let [commit (fn [at event] (storage/commit! *db* *session-id* event {:clock (constantly at)}))
        times (fn []
                (let [turn (get-in (storage/load-display *db* *session-id*) [:turns 0])]
                  (mapv (juxt :started-at :ended-at) [turn (get-in turn [:rounds 0])])))]
    (commit 10 {:kind :turn/started :turn 0 :messages []})
    (commit 20 {:kind :round/started :turn 0 :round 0})
    (commit 35 {:kind :round/failed :turn 0 :round 0 :error {:message "Unavailable"}})
    (is (= [[10 nil] [20 35]] (times)))
    (commit 60 {:kind :round/retried :turn 0 :round 0})
    (commit 61 {:kind :round/started :turn 0 :round 0})
    (is (= [[10 nil] [20 nil]] (times)))
    (commit 80 {:kind :round/completed :turn 0 :round 0 :result final-result})
    (commit 95 {:kind :turn/completed :turn 0 :answer "Finished"})
    (is (= [[10 95] [20 80]] (times)))))

(deftest last-usage-survives-round-commit-and-reload
  (let [usage {:input-tokens 123 :output-tokens 7}]
    (doseq [event [{:kind :input/queued :messages [{:text "Old"}]}
                   {:kind :turn/started :turn 0 :messages [{:text "Old"}]}
                   {:kind :round/started :turn 0 :round 0}
                   {:kind :round/completed :turn 0 :round 0
                    :result (assoc final-result :usage usage)}]]
      (storage/commit! *db* "test" event))
    (is (= usage (get-in (storage/load-session *db* "test") [:state :last-usage])))
    (is (= usage
           (-> (jdbc/execute-one! *db* ["SELECT control_edn FROM sessions WHERE id = ?" "test"])
               :sessions/control_edn edn/read-string :last-usage)))))

(deftest event-commits-never-read-or-rewrite-historical-rows
  (doseq [event [{:kind :input/queued :messages [{:text "Old"}]}
                 {:kind :turn/started :turn 0 :messages [{:text "Old"}]}
                 {:kind :round/started :turn 0 :round 0}
                 {:kind :round/completed :turn 0 :round 0 :result final-result}
                 {:kind :turn/completed :turn 0 :answer "Finished"}]]
    (storage/commit! *db* "test" event))
  (let [hook (:commit! (storage/session *db* "test" {:clock (constantly 500)}))
        execute! jdbc/execute! execute-one! jdbc/execute-one!
        queries (atom [])
        ;; A read is bounded either by the row's complete identity or by an
        ;; explicit "newest one inside this parent" order+limit. Both stay
        ;; inside one parent row set; neither scans history.
        bounded-forms
        {"turns" [["session_id = ?" "turn_id = ?"]]
         "rounds" [["session_id = ?" "turn_id = ?" "round_id = ?"]
                   ["session_id = ?" "turn_id = ?" "ORDER BY round_id DESC LIMIT 1"]]
         "tool_results" [["session_id = ?" "turn_id = ?" "round_id = ?" "tool_id = ?"]]}
        check! (fn [[sql :as query]]
                 (swap! queries conj query)
                 (when (str/starts-with? sql "SELECT")
                   (doseq [[table forms] bounded-forms]
                     (when (str/includes? sql (str "FROM " table " "))
                       (when-not (some (fn [keys] (every? #(str/includes? sql %) keys)) forms)
                         (throw (ex-info "Unbounded history read" {:query query})))
                       (when-not (= 1 (nth query 2))
                         (throw (ex-info "Read outside the active turn" {:query query})))))))]
    ;; Make old payloads unreadable as a second, independent guard against
    ;; reconstruction; SQLite triggers reject even equal-value history writes.
    (doseq [[table column] [["turns" "turn_edn"] ["rounds" "round_edn"]]]
      (jdbc/execute! *db* [(str "UPDATE " table " SET " column " = 'invalid [' WHERE turn_id = 0")])
      (doseq [op ["UPDATE" "DELETE"]]
        (jdbc/execute! *db* [(str "CREATE TRIGGER guard_" table op " BEFORE " op " ON " table
                                  " WHEN OLD.turn_id = 0 BEGIN SELECT RAISE(ABORT, 'historical write'); END")])))
    (with-redefs [jdbc/execute! (fn [db query & args]
                                  (check! query) (apply execute! db query args))
                  jdbc/execute-one! (fn [db query & args]
                                      (check! query) (apply execute-one! db query args))
                  storage/load-session (fn [& _] (throw (ex-info "Unexpected runtime reconstruction" {})))]
      (doseq [event [{:kind :loop/waiting}
                     {:kind :input/queued :messages [{:text "New"}] :accepted-input? true}
                     {:kind :turn/started :turn 1 :messages [{:text "New"}]}
                     {:kind :round/started :turn 1 :round 0}
                     {:kind :round/failed :turn 1 :round 0 :error {:message "Unavailable"}}
                     {:kind :round/retried :turn 1 :round 0}
                     {:kind :round/completed :turn 1 :round 0 :result tool-result}
                     {:kind :tool/completed :turn 1 :round 0 :id "a" :output "Actual A"}
                     {:kind :tool/completed :turn 1 :round 0 :id "b" :output "Actual B"}
                     {:kind :round/started :turn 1 :round 1}
                     {:kind :loop/ended :status :failed :error {:message "Model failed"}}]]
        (hook event {})))
    (is (seq @queries))
    (is (= :failed (get-in (edn/read-string (:turns/turn_edn
                                             (jdbc/execute-one! *db*
                                                                ["SELECT turn_edn FROM turns WHERE turn_id = 1"]))) [:status])))
    (is (= {:status :failed :error {:message "Model failed"} :started-at 500 :ended-at 500}
           (edn/read-string (:rounds/round_edn
                             (jdbc/execute-one! *db*
                                                ["SELECT round_edn FROM rounds WHERE turn_id = 1 AND round_id = 1"])))))
    (is (= {:kind "succeeded" :output "Actual A"}
           (edn/read-string (:tool_results/output_edn
                             (jdbc/execute-one! *db*
                                                ["SELECT output_edn FROM tool_results WHERE tool_id = 'a'"])))))))

(deftest round-failure-keeps-trusted-diagnostics-out-of-every-read
  (let [id "trusted-failure"
        trusted {:message "Incorrect API key provided: sk-…"
                 :provider "openai"
                 :diagnostic "{\"error\":{\"code\":\"invalid_api_key\"}}"}
        public {:code :model_call_failed :category :Authentication :status-code 401}
        stored (fn []
                 (edn/read-string
                   (:rounds/round_edn
                     (jdbc/execute-one! *db* ["SELECT round_edn FROM rounds WHERE session_id = ? AND turn_id = 0 AND round_id = 0" id]))))]
    (storage/create! *db* id {:user-id "test-user"})
    (doseq [event [{:kind :input/queued :messages [{:text "Hi"}]}
                   {:kind :turn/started :turn 0 :messages [{:text "Hi"}]}
                   {:kind :round/started :turn 0 :round 0}
                   {:kind :round/failed :turn 0 :round 0
                    :error (assoc public state/failure-trusted-key trusted)}]]
      (storage/commit! *db* id event))
    (testing "durable storage keeps the upstream diagnostics"
      (is (= trusted (get-in (stored) [:error state/failure-trusted-key]))))
    (testing "a reloaded session never carries them"
      (is (= public
             (get-in (storage/load-session (storage/open! *path*) id)
                     [:state :turns 0 :rounds 0 :error]))))))

(deftest loop-termination-closes-active-tools-without-changing-committed-results
  (doseq [status [:failed :cancelled]]
    (let [id (name status)]
      (storage/create! *db* id {:user-id "test-user"})
      (doseq [event [{:kind :input/queued :messages [{:text "Old"}]}
                     {:kind :turn/started :turn 0 :messages [{:text "Old"}]}
                     {:kind :round/started :turn 0 :round 0}
                     {:kind :round/completed :turn 0 :round 0 :result final-result}
                     {:kind :turn/completed :turn 0 :answer "Finished"}
                     {:kind :input/queued :messages [{:text "Active"}]}
                     {:kind :turn/started :turn 1 :messages [{:text "Active"}]}
                     {:kind :round/started :turn 1 :round 0}
                     {:kind :round/completed :turn 1 :round 0 :result tool-result}
                     {:kind :tool/completed :turn 1 :round 0 :id "a" :output "Actual A"}
                     {:kind :input/queued :messages [{:text "Queued"}]}
                     {:kind :loop/ended :status status :error {:message "Terminated"}}]]
        (storage/commit! *db* id event))
      (let [saved (storage/load-session (storage/open! *path*) id)]
        (is (= :completed (get-in saved [:state :turns 0 :status])))
        (is (= final-result (get-in saved [:state :turns 0 :rounds 0 :result])))
        (is (= status (get-in saved [:state :turns 1 :status])))
        (is (= :completed (get-in saved [:state :turns 1 :rounds 0 :status])))
        (is (= tool-result (get-in saved [:state :turns 1 :rounds 0 :result])))
        (is (= {:status :completed :call (first (:tool-calls tool-result))
                :output {:kind "succeeded" :output "Actual A"}}
               (get-in saved [:state :turns 1 :rounds 0 :tools "a"])))
        (is (= status (get-in saved [:state :turns 1 :rounds 0 :tools "b" :status])))
        (is (not (contains? (get-in saved [:state :turns 1 :rounds 0 :tools "b"]) :output)))
        (is (= (if (= :failed status) ["Queued"] []) (mapv :text (:pending saved))))
        (let [entries (filter #(= :tool (:role %)) (:journal saved))]
          (is (= "Actual A" (:text (first entries))))
          (is (= (if (= :failed status) ["a" "b"] ["a"]) (mapv :id entries)))
          (when (= :failed status)
            (is (str/includes? (:text (last entries)) "unknown"))
            (let [{:keys [models tools options]} (probe)
                  runtime (binding [*session-id* id] (start-session options))]
              (try
                (let [next-call (take-call! models)]
                  (is (= "Queued" (:text (peek (:journal next-call)))))
                  (is (= (:journal saved) (pop (:journal next-call))))
                  ((:finish! next-call) final-result))
                (is (= :ok (first (await-task ((:submit! runtime) "Continue")))))
                (is (= "Continue" (:text (peek (:journal (take-call! models))))))
                (is (.isEmpty tools))
                (is (= :completed (get-in (storage/load-display *db* id) [:turns 2 :status])))
                (finally ((:shutdown! runtime)))))))
        (is (= ["a"] (mapv :tool_results/tool_id
                           (jdbc/execute! *db* ["SELECT tool_id FROM tool_results WHERE session_id = ?" id]))))))))

(deftest input-commit-gates-acceptance-and-an-incomplete-model-is-retried
  (let [{:keys [models tools options]} (probe)
        persistence (storage/session *db* "test")
        committing (promise) release (promise)
        session (agent/start! (assoc options :persistence
                                     (update persistence :commit!
                                             (fn [commit!]
                                               (fn [event patch]
                                                 (when (= :input/queued (:kind event))
                                                   (deliver committing true) (await! release))
                                                 (commit! event patch))))))
        ;; I/O is intentionally synchronous; a separate thread lets the test
        ;; inspect both sides of the blocked transaction boundary.
        sending (future (await-task ((:submit! session) "Question")))]
    (try
      (await! committing)
      (is (not (realized? sending)))
      (is (empty? (:pending (storage/load-session *db* "test"))))
      (is (.isEmpty models))
      (deliver release true)
      (is (= :ok (first (await! sending))))
      (let [model (take-call! models)]
        ((:emit! model) {:kind :text-delta :text "Discard this preview"})
        (is (= [{:role :user :text "Question"}] (:journal model))))
      ((:shutdown! session))
      (let [restarted (start-session options)]
        (try
          (let [model (take-call! models)]
            (is (= [{:role :user :text "Question"}] (:journal model)))
            (is (= "" (get-in (await-state restarted #(= :running (:status %)))
                              [:turns 0 :rounds 0 :text])))
            ((:finish! model) tool-result))
          ((:finish! (take-call! tools)) "Result A")
          ((:finish! (take-call! tools)) "Result B")
          (take-call! models) ; second round is now in flight
          ((:shutdown! restarted))
          (let [again (start-session options)]
            (try
              (let [model (take-call! models)]
                (is (= [:user :assistant :tool :tool] (mapv :role (:journal model))))
                (is (.isEmpty tools))
                ((:finish! model) final-result))
              (is (= :completed (get-in (await-state again #(= :waiting (:status %)))
                                        [:turns 0 :rounds 1 :status])))
              (finally ((:shutdown! again)))))
          (finally ((:shutdown! restarted)))))
      (finally (deliver release true) ((:shutdown! session))))))

(deftest committed-round-and-tools-resume-before-the-pending-turn
  (let [{:keys [models tools options]} (probe)
        session (start-session options)]
    (try
      (await-task ((:submit! session) "Original"))
      ((:finish! (take-call! models)) tool-result)
      ((:finish! (take-call! tools)) "Result A")
      (is (= "b" (get-in (take-call! tools) [:call :id])))
      (let [row (jdbc/execute-one! *db* ["SELECT round_edn FROM rounds WHERE session_id = 'test'"])
            output (jdbc/execute-one! *db* ["SELECT output_edn FROM tool_results WHERE session_id = 'test'"])
            control (edn/read-string (:sessions/control_edn
                                      (jdbc/execute-one! *db* ["SELECT control_edn FROM sessions WHERE id = 'test'"])))]
        (is (= tool-result (:result (edn/read-string (:rounds/round_edn row)))))
        (is (= {:kind "succeeded" :output "Result A"}
               (edn/read-string (:tool_results/output_edn output))))
        (is (not-any? #(contains? control %) [:journal :batch :turns]))
        (is (not (contains? (:state control) :turns))))
      (await-task ((:submit! session) "New direction"))
      (await-task ((:submit! session) "Include the tests"))
      (let [control (-> (jdbc/execute-one! *db* ["SELECT control_edn FROM sessions WHERE id='test'"])
                        :sessions/control_edn edn/read-string)]
        (is (not-any? #(contains? control %) [:pending :pending-inbox-ids]))
        (is (not (contains? (:state control) :pending-inputs))))
      (is (= ["New direction" "Include the tests"]
             (mapv :text (:pending-inputs (storage/load-display *db* "test")))))
      (is (= ["New direction" "Include the tests"]
             (mapv :text (:pending (storage/load-session *db* "test")))))
      ((:shutdown! session))
      (let [restarted (start-session options)]
        (try
          (let [b (take-call! tools)]
            (is (= "b" (get-in b [:call :id])))
            (is (.isEmpty models))
            ((:finish! b) "Result B"))
          (let [model (take-call! models)]
            (is (= [:user :assistant :tool :tool :user :user] (mapv :role (:journal model))))
            (is (= ["New direction" "Include the tests"]
                   (mapv :text (take-last 2 (:journal model)))))
            (is (empty? (:pending (storage/load-session *db* "test"))))
            (is (= ["Result A" "Result B"]
                   (mapv :text (filter #(= :tool (:role %)) (:journal model)))))
            ((:finish! model) final-result))
          (let [view (await-state restarted #(= :waiting (:status %)))]
            (is (= :interrupted (get-in view [:turns 0 :status])))
            (is (= :completed (get-in view [:turns 1 :status])))
            (is (= "Two tools" (get-in view [:turns 0 :rounds 0 :text]))))
          ((:shutdown! restarted))
          ;; Reject any attempt to rewrite completed history while new input,
          ;; its turn and its model start are committed. The SQLite boundary is
          ;; the contract: equal payloads must not cause historical writes.
          (doseq [table ["turns" "rounds" "tool_results"]
                  op ["UPDATE" "DELETE"]]
            (jdbc/execute! *db*
                           [(str "CREATE TRIGGER protect_" table "_" op " BEFORE " op " ON " table
                                 " WHEN OLD.turn_id < 2 BEGIN SELECT RAISE(ABORT, 'historical rewrite'); END")]))
          ;; Waiting history reloads without replay, and remains usable.
          (let [waiting (start-session options)]
            (try
              (is (.isEmpty models))
              (await-task ((:submit! waiting) "Third"))
              (let [model (take-call! models)]
                (is (= "Third" (:text (peek (:journal model)))))
                (is (= [:user :assistant :tool :tool :user :user :assistant :user]
                       (mapv :role (:journal model)))))
              (finally ((:shutdown! waiting)))))
          (finally ((:shutdown! restarted)))))
      (finally ((:shutdown! session))))))

(deftest commit-gates-completion-and-downstream-work
  (doseq [boundary [:round :tool]]
    (binding [*session-id* (str "boundary-" (name boundary))]
      (testing boundary
        (storage/create! *db* *session-id* {:user-id "test-user"})
        (let [{:keys [models tools options]} (probe)
              persistence (storage/session *db* *session-id*)
              committing (promise) release (promise)
              session (agent/start! (assoc options :persistence
                                           (update persistence :commit!
                                                   (fn [commit!]
                                                     (fn [event patch]
                                                       (when (= (:kind event) (case boundary
                                                                                :round :round/completed
                                                                                :tool :tool/completed))
                                                         (deliver committing true) (await! release))
                                                       (commit! event patch))))))]
          (try
            (await-task ((:submit! session) "Question"))
            (let [model (take-call! models)
                  finish (if (= boundary :round)
                           #((:finish! model) tool-result)
                           (do ((:finish! model) tool-result)
                               (let [tool (take-call! tools)] #((:finish! tool) "Result A"))))
                  finishing (future (finish))]
              (await! committing)
              (is (.isEmpty tools))
              (let [view (await-state session #(= :running (:status %)))
                    path (case boundary
                           :round [:turns 0 :rounds 0 :status]
                           :tool [:turns 0 :rounds 0 :tools "a" :status])]
                (is (= :running (get-in view path))))
              (deliver release true)
              (await! finishing)
              (is (= (case boundary :round "a" :tool "b")
                     (get-in (take-call! tools) [:call :id]))))
            (finally (deliver release true) ((:shutdown! session)))))))))

(deftest accepting-pending-input-survives-batch-completion-during-commit
  (let [{:keys [models options]} (probe)
        finish (atom nil)
        persistence (storage/session *db* "test")
        session (agent/start! (assoc options :persistence
                                     (update persistence :commit!
                                             (fn [commit!]
                                               (fn [event patch]
                                                 (when (and (= :input/queued (:kind event))
                                                            (= ["Second"] (mapv :text (:messages event))))
                                                   (@finish final-result))
                                                 (commit! event patch))))))]
    (try
      (await-task ((:submit! session) "First"))
      (reset! finish (:finish! (take-call! models)))
      (is (= :ok (first (await-task ((:submit! session) "Second")))))
      (let [model (take-call! models)]
        (is (= ["First" "Second"] (mapv :text (filter #(= :user (:role %)) (:journal model))))))
      (finally ((:shutdown! session))))))

(deftest a-full-queue-survives-restart-and-rejects-without-a-write
  (let [{:keys [models options]} (probe)
        session (start-session options)
        messages (mapv #(hash-map :text (str "Queued " %)) (range 100))]
    (try
      (await-task ((:submit! session) "Active"))
      (take-call! models)
      (doseq [message messages] (await-task ((:submit! session) (:text message))))
      ((:shutdown! session))
      (let [restarted (start-session options)]
        (try
          (let [model (take-call! models)
                before (storage/load-session *db* "test")
                [outcome error] (await-task ((:submit! restarted) "Overflow"))]
            (is (= :error outcome))
            (is (= :pending_queue_full (:code (ex-data error))))
            (is (= (mapv :text messages) (mapv :text (:pending before))))
            (is (= before (storage/load-session *db* "test")))
            ((:finish! model) final-result))
          (let [model (take-call! models)]
            (is (= messages (mapv #(dissoc % :role) (take-last 100 (:journal model)))))
            (is (empty? (:pending (storage/load-session *db* "test"))))
            ((:finish! model) final-result))
          (is (= #{0 1} (set (keys (:turns (await-state restarted #(= :waiting (:status %))))))))
          (finally ((:shutdown! restarted)))))
      (finally ((:shutdown! session))))))

(deftest saved-review-drafts-become-immutable-input
  (let [{:keys [models options]} (probe)
        draft {:id "note-1" :turn-id 0 :round-id 0 :start 0 :end 8
               :quote "Finished" :comment "Explain what changed."}
        saved #(storage/load-session *db* *session-id*)
        session (start-session options)]
    (try
      (is (= [:ok :accepted] (await-task ((:submit! session) "Draft a paragraph"))))
      ((:finish! (take-call! models)) final-result)
      (await-state session #(= :waiting (:status %)))
      (is (= [:ok {:saved true}] (await-task ((:change-annotation! session) :save-annotation draft))))
      (is (= [draft] (get-in (saved) [:state :annotation-drafts])))
      (is (= [:ok :accepted] (await-task ((:submit-user-input! session) {:text "" :images []}))))
      (let [next-model (take-call! models)
            state (:state (saved))]
        (is (empty? (:annotation-drafts state)))
        (is (= [draft] (get-in state [:turns 1 :user-messages 0 :annotations])))
        (is (str/includes? (:text (peek (:journal next-model))) "Explain what changed."))
        (is (= :annotation_no_longer_editable
               (-> (await-task ((:change-annotation! session) :save-annotation (assoc draft :edit? true)))
                   second ex-data :code)))
        ((:finish! next-model) final-result))
      (finally ((:shutdown! session))))))

(deftest settled-review-drafts-leave-the-live-view-alive
  ;; An answer commits the annotations it delivered in its own transaction, which
  ;; no runtime observes. The runtime holding the same list is told afterwards, so
  ;; the pending set it renders and the next save reads agree with storage.
  (let [{:keys [models options]} (probe)
        draft {:id "note-1" :turn-id 0 :round-id 0 :start 0 :end 8
               :quote "Finished" :comment "Explain what changed."}
        later {:id "note-2" :turn-id 0 :round-id 0 :start 0 :end 8
               :quote "Finished" :comment "And name the trade-off."}
        saved #(storage/load-session *db* *session-id*)
        session (start-session options)]
    (try
      (is (= [:ok :accepted] (await-task ((:submit! session) "Draft a paragraph"))))
      ((:finish! (take-call! models)) final-result)
      (await-state session #(= :waiting (:status %)))
      (is (= [:ok {:saved true}] (await-task ((:change-annotation! session) :save-annotation draft))))
      (is (= [:ok {:saved true}] (await-task ((:change-annotation! session) :save-annotation later))))
      (is (= [:ok {:saved true}]
             (await-task ((:change-annotation! session) :settle-annotations {:ids ["note-1"]}))))
      (is (= [later] (:annotation-drafts (await-state session #(= [later] (:annotation-drafts %)))))
          "the live view drops only what the reply delivered")
      (is (= [later] (get-in (saved) [:state :annotation-drafts]))
          "and the durable list agrees, so a reload cannot resurrect it")
      (is (= [:ok {:saved true}]
             (await-task ((:change-annotation! session) :settle-annotations {:ids ["note-2" "gone"]}))))
      (is (empty? (:annotation-drafts (saved)))
          "settling an id twice is a no-op, never an error")
      (finally ((:shutdown! session))))))

(deftest consuming-a-batch-commits-its-journal-and-empty-queue-together
  (let [{:keys [models options]} (probe)
        persistence (storage/session *db* "test")
        committing (promise) release (promise)
        session (agent/start! (assoc options :persistence
                                     (update persistence :commit!
                                             (fn [commit!]
                                               (fn [event patch]
                                                 (when (and (= :turn/started (:kind event)) (= 1 (:turn event)))
                                                   (deliver committing true) (await! release))
                                                 (commit! event patch))))))]
    (try
      (await-task ((:submit! session) "First"))
      (let [model (take-call! models)]
        (await-task ((:submit! session) "Second"))
        (await-task ((:submit! session) "Third"))
        (let [finishing (future ((:finish! model) final-result))]
          (await! committing)
          (let [before (storage/load-session *db* "test")]
            (is (= ["Second" "Third"] (mapv :text (:pending before))))
            (is (= ["First"] (mapv :text (filter #(= :user (:role %)) (:journal before))))))
          (is (.isEmpty models))
          (deliver release true)
          (await! finishing)))
      (let [model (take-call! models)
            saved (storage/load-session *db* "test")]
        (is (empty? (:pending saved)))
        (is (= (:journal model) (:journal saved)))
        ((:shutdown! session))
        (let [restarted (start-session options)]
          (try
            (is (= (:journal model) (:journal (take-call! models))))
            (finally ((:shutdown! restarted))))))
      (finally (deliver release true) ((:shutdown! session))))))

(deftest failed-commits-never-acknowledge-or-advance
  (doseq [boundary [:input :round :tool]]
    (binding [*session-id* (str "failure-" (name boundary))]
      (testing boundary
        (storage/create! *db* *session-id* {:user-id "test-user"})
        (let [{:keys [models tools options]} (probe)
              persistence (storage/session *db* *session-id*)
              session (agent/start! (assoc options :persistence
                                           (update persistence :commit!
                                                   (fn [commit!]
                                                     (fn [event patch]
                                                       (when (= (:kind event) (case boundary
                                                                                :input :input/queued
                                                                                :round :round/completed
                                                                                :tool :tool/completed))
                                                         (throw (ex-info "Disk unavailable" {})))
                                                       (commit! event patch))))))]
          (try
            (let [accepted (await-task ((:submit! session) "Question"))]
              (if (= :input boundary)
                (do (is (= :error (first accepted))) (is (.isEmpty models)))
                (do
                  (is (= :ok (first accepted)))
                  ((:finish! (take-call! models)) tool-result)
                  (when (= :tool boundary) ((:finish! (take-call! tools)) "Result A"))
                  (is (= :error (first (await-task (:result session)))))
                  (is (.isEmpty tools)))))
            (finally ((:shutdown! session)))))))))

(deftest explicit-terminal-outcomes-are-not-restarted
  (doseq [outcome [:stopped :cancelled :failed]]
    (binding [*session-id* (str "outcome-" (name outcome))]
      (testing outcome
        (storage/create! *db* *session-id* {:user-id "test-user"})
        (let [{:keys [models options]} (probe)
              session (start-session options)]
          (try
            (case outcome
              :stopped (await-task ((:stop! session)))
              :cancelled ((:cancel! session))
              :failed (do (await-task ((:submit! session) "Question"))
                          ((:finish! (take-call! models))
                           (java.sql.SQLException. "Storage failed"))))
            (await-task (:result session))
            (is (= outcome (get-in (storage/load-session *db* *session-id*) [:state :status])))
            (when (= :failed outcome)
              (is (= {:message "Storage failed"}
                     (get-in (storage/load-session (storage/open! *path*) *session-id*)
                             [:state :turns 0 :rounds 0 :error]))))
            (let [restarted (start-session options)]
              (try
                (is (= outcome (:status (await-state restarted #(= outcome (:status %))))))
                (is (.isEmpty models))
                (is (= :error (first (await-task ((:submit! restarted) "Too late")))))
                (finally ((:shutdown! restarted)))))
            (finally ((:shutdown! session)))))))))

(deftest failed-model-pauses-across-reopen-and-retries-the-same-input-once
  (let [{:keys [models tools options]} (probe)
        session (start-session options)]
    (try
      (await-task ((:submit! session) "First"))
      ((:finish! (take-call! models)) tool-result)
      ((:finish! (take-call! tools)) "A")
      ((:finish! (take-call! tools)) "B")
      (let [model (take-call! models)]
        ((:emit! model) {:kind :text-delta :text "Preview"})
        ((:finish! model) (ex-info "Model unavailable" {:code :provider_unavailable}))
        (await-state session #(= :paused (:status %)))
        (await-task ((:submit! session) "Second"))
        (await-task ((:submit! session) "Third"))
        (is (= :paused (get-in (storage/summaries *db* "test-user") ["test" :status])))
        (is (= :paused (get-in (storage/load-session *db* "test") [:state :turns 0 :status])))
        (is (nil? (get-in (storage/load-session *db* "test") [:state :turns 0 :rounds 1 :result])))
        ((:shutdown! session))
        (let [restarted (start-session options)]
          (try
            (is (.isEmpty models))
            (let [retry ((:retry-round! restarted) 0 1)]
              (is (.isEmpty models))
              (is (= [:ok {:turn-id 0 :round-id 1 :status :running}] (await-task retry))))
            (let [again (take-call! models)]
              (is (= (:journal model) (:journal again)))
              (is (.isEmpty tools))
              (is (= [:ok {:turn-id 0 :round-id 1 :status :running}]
                     (await-task ((:retry-round! restarted) 0 1))))
              (is (.isEmpty models))
              (is (= "" (get-in (await-state restarted #(= :running (:status %)))
                                 [:turns 0 :rounds 1 :text])))
              (is (nil? (get-in (storage/load-session *db* "test") [:state :turns 0 :rounds 1 :error])))
              ((:emit! again) {:kind :text-delta :text "Retry preview"})
              ((:finish! again) (ex-info "Latest failure" {:code :overloaded})))
            (await-state restarted #(= :paused (:status %)))
            (is (= {:message "Latest failure" :code :overloaded}
                   (get-in (storage/load-session *db* "test") [:state :turns 0 :rounds 1 :error])))
            (await-task ((:retry-round! restarted) 0 1))
            (let [again (take-call! models)]
              (is (= (:journal model) (:journal again)))
              (is (.isEmpty tools))
              ((:finish! again) final-result))
            (let [next (take-call! models)]
              (is (= ["Second" "Third"] (mapv :text (take-last 2 (:journal next)))))
              ((:finish! next) final-result))
            (is (= :waiting (:status (await-state restarted #(= :waiting (:status %))))))
            (is (= :retry_conflict (:code (ex-data (second (await-task ((:retry-round! restarted) 0 1)))))))
            (is (= :round_not_found (:code (ex-data (second (await-task ((:retry-round! restarted) 0 99)))))))
            (finally ((:shutdown! restarted))))))
      (finally ((:shutdown! session))))))

(deftest graceful-stop-waits-at-pause-and-targeted-cancel-drains-pending
  (let [{:keys [models options]} (probe) session (start-session options)]
    (try
      (await-task ((:submit! session) "Original"))
      ((:finish! (take-call! models)) (ex-info "Unavailable" {}))
      (await-state session #(= :paused (:status %)))
      (await-task ((:submit! session) "Queued"))
      (await-task ((:stop! session)))
      (is (.isEmpty models))
      (is (= :paused (get-in (storage/summaries *db* "test-user") ["test" :status])))
      (is (= [:ok {:turn-id 0 :status :cancelled}] (await-task ((:cancel-turn! session) 0))))
      (let [next (take-call! models)]
        (is (= ["Original" "Queued"] (mapv :text (:journal next))))
        ((:finish! next) final-result))
      (is (= :ok (first (await-task (:result session)))))
      (is (= :cancelled (get-in (storage/load-session *db* "test") [:state :turns 0 :status])))
      (finally ((:shutdown! session))))))

(deftest ordinary-tool-errors-are-committed-results-and-reasoning-continues
  (let [{:keys [models options]} (probe)
        session (start-session (assoc options :tool-task
                                      (fn [_ call] (m/sp (throw (ex-info (str "Denied " (:id call)) {}))))))]
    (try
      (await-task ((:submit! session) "Inspect"))
      ((:finish! (take-call! models)) tool-result)
      (let [model (take-call! models)]
        (is (= ["Tool failed: Denied a" "Tool failed: Denied b"]
               (mapv :text (filter #(= :tool (:role %)) (:journal model)))))
        (is (= :running (get-in (storage/summaries *db* "test-user") ["test" :status])))
        (is (= {:kind "failed" :message "Denied a"}
               (get-in (storage/load-session *db* "test") [:state :turns 0 :rounds 0 :tools "a" :output])))
        ((:finish! model) final-result))
      (finally ((:shutdown! session))))))

(deftest a-server-tool-outcome-can-be-committed-twice-but-never-changed
  (doseq [event [{:kind :input/queued :messages [{:text "Ask"}]}
                 {:kind :turn/started :turn 0 :messages [{:text "Ask"}]}
                 {:kind :round/started :turn 0 :round 0}
                 {:kind :round/completed :turn 0 :round 0 :result tool-result}]]
    (storage/commit! *db* "test" event))
  (let [answer {:question-id "q1" :option-ids ["a"]}
        complete! (fn [output]
                    (try (storage/commit! *db* "test" {:kind :tool/completed :turn 0 :round 0
                                                       :id "a" :output output})
                         :committed
                         (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))
        stored (fn [] (get-in (storage/load-session *db* "test")
                              [:state :turns 0 :rounds 0 :tools "a" :output]))]
    (is (= :committed (complete! answer)))
    ;; The host answers a Server tool out of band, then the loop publishes the
    ;; same outcome it already received. One durable row, no failure.
    (is (= :committed (complete! answer)))
    (is (= (tool-result/normalize answer) (stored)))
    (is (= :tool_result_conflict (complete! {:question-id "q1" :option-ids ["b"]})))
    (is (= (tool-result/normalize answer) (stored)))))

(deftest pre-envelope-tool-rows-load-as-envelopes-with-unchanged-model-text
  ;; Production still carries rows written before the envelope: a Server text
  ;; payload, the loop's failure text, and a bare payload map. Loading normalizes
  ;; them; the model text of each row stays exactly what the old loop produced.
  (storage/create! *db* "legacy" {:user-id "u"})
  (doseq [event [{:kind :input/queued :messages [{:text "Ask"}]}
                 {:kind :turn/started :turn 0 :messages [{:text "Ask"}]}
                 {:kind :round/started :turn 0 :round 0}
                 {:kind :round/completed :turn 0 :round 0
                  :result {:text "" :content [] :stop-reason "ToolUse"
                           :tool-calls [{:id "a" :name "load_skill"}
                                        {:id "b" :name "bash"}
                                        {:id "c" :name "ask_user_question"}]}}]]
    (storage/commit! *db* "legacy" event))
  (doseq [[id value] [["a" "{\"name\":\"poster-html\"}"]
                      ["b" "Tool failed: no such file"]
                      ["c" {:accepted true}]]]
    (jdbc/execute! *db* ["INSERT INTO tool_results VALUES (?, ?, ?, ?, ?)"
                         "legacy" 0 0 id (pr-str value)]))
  (let [saved (storage/load-session *db* "legacy")
        nodes (get-in saved [:state :turns 0 :rounds 0 :tools])]
    (is (= {:kind "succeeded" :output "{\"name\":\"poster-html\"}"}
           (:output (nodes "a"))))
    (is (= {:kind "failed" :message "no such file"} (:output (nodes "b"))))
    (is (= {:kind "succeeded" :value {:accepted true} :output "{\"accepted\":true}"}
           (:output (nodes "c"))))
    ;; A resumed batch hands the same envelopes back to the loop.
    (is (= {:kind "failed" :message "no such file"} (get-in saved [:batch :outputs "b"]))))
  ;; Once the turn is closed the round reaches the input journal, whose text is
  ;; exactly what the pre-envelope loop wrote for those rows.
  (storage/commit! *db* "legacy" {:kind :turn/cancelled :turn 0
                                 :turn-state {:status :cancelled}})
  (let [journal (into {} (keep #(when (= :tool (:role %)) [(:id %) (:text %)]))
                      (:journal (storage/load-session *db* "legacy")))]
    (is (= "{\"name\":\"poster-html\"}" (journal "a")))
    (is (= "Tool failed: no such file" (journal "b")))
    (is (= "{\"accepted\":true}" (journal "c")))))

(deftest streaming-commit-errors-stop-the-runtime-without-model-pause
  (let [events (atom [])
        session (agent/start!
                  {:round-task (fn [_ emit!]
                                 (m/sp (emit! {:kind :text-delta :text "Preview"}) final-result))
                   :persistence {:commit! (fn [event _]
                                             (swap! events conj (:kind event))
                                             (when (= :round/event (:kind event))
                                               (throw (ex-info "Storage failed" {}))))}})]
    (try
      (await-task ((:submit! session) "Question"))
      (is (= :error (first (await-task (:result session)))))
      (is (not-any? #{:round/failed :round/completed} @events))
      (finally ((:shutdown! session))))))

(deftest status-read-follows-the-summary-row
  (is (= :waiting (storage/status-for *db* *session-id*)))
  (storage/commit! *db* *session-id* {:kind :input/queued :messages [{:text "Run"}]})
  (is (= :waiting (storage/status-for *db* *session-id*))
      "accepted input does not make a Thread busy")
  (storage/commit! *db* *session-id* {:kind :turn/started :turn 0 :messages [{:text "Run"}]})
  (is (= :running (storage/status-for *db* *session-id*)))
  (testing "the Thread is idle only once the loop says it is waiting again"
    (storage/commit! *db* *session-id* {:kind :turn/completed :turn 0})
    (is (= :running (storage/status-for *db* *session-id*)))
    (storage/commit! *db* *session-id* {:kind :loop/waiting})
    (is (= :waiting (storage/status-for *db* *session-id*))))
  (is (nil? (storage/status-for *db* "unknown"))))

(deftest creation-allocates-a-handle-per-account
  (let [handle-of (fn [user-id id] (:handle (:summary (storage/metadata-for *db* user-id id))))]
    (is (= "thread" (handle-of "test-user" *session-id*))
        "a Thread created without a title still gets an address")
    (storage/create! *db* "second" {:user-id "test-user" :title "Parser Scan"})
    (storage/create! *db* "third" {:user-id "test-user" :title "Parser Scan" :handle "Parser Scan"})
    (is (= "parser-scan" (handle-of "test-user" "second")))
    (is (= "parser-scan-2" (handle-of "test-user" "third"))
        "the second Thread with that name is numbered")
    (testing "the handle is frozen in creation metadata, not only the summary"
      (is (= "parser-scan"
             (:handle (:metadata (storage/metadata-for *db* "test-user" "second"))))))
    (testing "another account has its own namespace"
      (storage/create! *db* "elsewhere" {:user-id "other-user" :title "Parser Scan"})
      (is (= "parser-scan" (handle-of "other-user" "elsewhere"))))))

(deftest a-parent-edge-is-one-validated-decision
  (let [code (fn [id metadata]
               (try (storage/create! *db* id metadata) nil
                    (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))
        edge-of (fn [id]
                  (let [record (storage/metadata-for *db* "test-user" id)]
                    {:metadata (get-in record [:metadata :parent-session-id])
                     :summary (get-in record [:summary :parent-session-id])}))]
    (storage/create! *db* "child" {:user-id "test-user" :parent-session-id *session-id*})
    (is (= {:metadata *session-id* :summary *session-id*} (edge-of "child"))
        "the edge is decided once and stored where both readers look")
    (testing "an addressable parent must exist, belong to the account and still exist"
      (is (= :parent_thread_not_found
             (code "orphan" {:user-id "test-user" :parent-session-id "absent"})))
      (storage/create! *db* "theirs" {:user-id "other-user"})
      (is (= :parent_thread_not_found
             (code "orphan" {:user-id "test-user" :parent-session-id "theirs"}))
          "another account's Thread is not a parent")
      (is (= :invalid_parent_thread
             (code "orphan" {:user-id "test-user" :parent-session-id " "})))
      (storage/create! *db* "doomed" {:user-id "test-user" :title "Doomed"})
      (storage/delete! *db* "test-user" "doomed" {})
      (is (= :parent_thread_not_found
             (code "orphan" {:user-id "test-user" :parent-session-id "doomed"})))
      (is (thrown? clojure.lang.ExceptionInfo (storage/metadata-for *db* "test-user" "orphan"))
          "a refused creation leaves nothing behind"))))
