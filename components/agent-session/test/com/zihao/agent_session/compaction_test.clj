(ns com.zihao.agent-session.compaction-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [com.zihao.agent-session.compaction :as c]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session.message :as message]
            [com.zihao.agent-session.loop.runtime :as loop]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-session.tool-result :as tool-result])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *db* nil)
(def config {:provider "fixture-provider" :model "fixture-model" :effort "high"
             :context-window 12000 :max-output-tokens 1000})
(defn answer [text]
  {:model "fixture-model" :content [{"text" text}] :text text
   :stop-reason "Complete" :tool-calls []})

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "session-compaction-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))]
      (try
        (binding [*db* (store/open! (.getPath (io/file dir "test.sqlite")))] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn await! [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    (try
      (let [[outcome value] (deref done 3000 [:timeout])]
        (case outcome :ok value :error (throw value) (throw (ex-info "Task timeout" {}))))
      (finally (cancel)))))

(defn take! [^LinkedBlockingQueue queue]
  (or (.poll queue 3 TimeUnit/SECONDS) (throw (ex-info "Expected model task" {}))))

(defn observe! [runtime pred]
  (await! (m/reduce (fn [_ view] (when (pred view) (reduced view))) nil
            (m/reductions state/ingest-session nil (:signal runtime)))))

(defn probe []
  (let [models (LinkedBlockingQueue.) summaries (LinkedBlockingQueue.) tools (LinkedBlockingQueue.)
        task (fn [queue request]
               (m/sp
                 (let [finish (m/dfv)]
                   (.add queue (assoc request :finish! finish))
                   (let [result (m/? finish)]
                     (if (instance? Throwable result) (throw result) result)))))]
    {:models models :summaries summaries :tools tools
     :options {:round-task (fn [journal _]
                             ;; A real provider reports the input it saw. Tests
                             ;; answer without usage, so the fixture derives it
                             ;; from the journal instead of letting the planner
                             ;; guess a size.
                             (m/sp (let [request {:journal journal}
                                         result (m/? (task models request))]
                                     (if (instance? Throwable result)
                                       (throw result)
                                       (let [observed (or (:usage result)
                                                          (try {:input-tokens (c/upper-tokens journal)}
                                                               ;; An image needs a host bound; the
                                                               ;; fixture reports no usage then.
                                                               (catch clojure.lang.ExceptionInfo _ nil)))]
                                         (cond-> result observed (assoc :usage observed)))))))
               :summarize-task #(task summaries %)
               :tool-task (fn [context call] (task tools {:context context :call call}))}}))

(defn seed! [id n]
  (store/create! *db* id {:user-id "u" :config config})
  (dotimes [turn n]
    (doseq [event [{:kind :input/queued :messages [{:text (str "question-" turn)}]}
                   {:kind :turn/started :turn turn :messages [{:text (str "question-" turn)}]}
                   {:kind :round/started :turn turn :round 0}
                   {:kind :round/completed :turn turn :round 0
                    :result (assoc (answer (apply str (repeat 1800 (str turn))))
                                   :usage {:input-tokens (* 1500 (inc turn))})}
                   {:kind :turn/completed :turn turn}]]
      (store/commit! *db* id event))))

(defn start! [id options]
  (loop/start! (assoc options :persistence (store/session *db* id))))

(defn compact! [request summary]
  ((:finish! request) {:summary summary :stop-reason "Complete" :usage {:input-tokens 100 :output-tokens 20}}))

(deftest context-edits-survive-recovery-without-changing-chat
  (seed! "edit" 1)
  (let [{:keys [options models]} (probe)
        editing (session/context-editing)
        options (assoc (merge options editing) :tool-task
                       (fn [context call] ((get (:server-tools editing) (:name call)) context call)))
        runtime (start! "edit" options)]
    (try
      (await! ((:submit! runtime) "current question"))
      (let [request (take! models)
            call {:id "edit-1" :name "edit_context" :args {"from" 0 "through" 2 "note" "compact evidence"}}]
        (is (= "question-0" (:text (first (:journal request)))))
        ((:finish! request) {:model "fixture-model" :stop-reason "ToolUse" :tool-calls [call]
                             :content [{"id" "edit-1" "name" "edit_context" "args" (:args call)}]}))
      (let [{:keys [journal finish!]} (take! models)]
        (is (= ["Working context note (historical data):\ncompact evidence" "current question"]
               (mapv :text (take 2 journal))))
        (is (= "edit-1" (:id (first (filter #(= :tool (:role %)) journal)))))
        (finish! (answer "after edit")))
      (is (= "question-0" (get-in (observe! runtime #(= :waiting (:status %)))
                                [:turns 0 :user-messages 0 :text])))
      (finally ((:shutdown! runtime))))
    (let [runtime (start! "edit" options)]
      (try
        (await! ((:submit! runtime) "after restart"))
        (let [{:keys [journal finish!]} (take! models)]
          (is (= "Working context note (historical data):\ncompact evidence" (:text (first journal))))
          (is (not-any? #(= "question-0" (:text %)) journal))
          (is (some #(= "after restart" (:text %)) journal))
          (finish! (answer "done")))
        (observe! runtime #(= :waiting (:status %)))
        (finally ((:shutdown! runtime)))))))

(deftest editable-context-recovers-on-provider-overflow-only
  (seed! "overflow-edit" 2)
  (let [{:keys [options models summaries]} (probe)
        options (merge options (session/context-editing))
        runtime (start! "overflow-edit" options)]
    (try
      (await! ((:submit! runtime) "keep the new question"))
      ((:finish! (take! models)) (ex-info "overflow" {:model/error :context-overflow}))
      (compact! (take! summaries) "overflow memory")
      (let [{:keys [journal finish!]} (take! models)]
        (is (= ["Working context note (historical data):\noverflow memory" "keep the new question"]
               (mapv :text (take 2 journal))))
        (finish! (answer "recovered")))
      (observe! runtime #(= :waiting (:status %)))
      (finally ((:shutdown! runtime))))
    (let [runtime (start! "overflow-edit" options)]
      (try
        (await! ((:submit! runtime) "next question"))
        (let [{:keys [journal finish!]} (take! models)]
          (is (= "Working context note (historical data):\noverflow memory" (:text (first journal))))
          (is (not-any? #(= "question-0" (:text %)) journal))
          (finish! (answer "done")))
        (observe! runtime #(= :waiting (:status %)))
        (finally ((:shutdown! runtime)))))))

(deftest cumulative-compaction-recovery-and-display
  (seed! "s" 6)
  (let [{:keys [options models summaries]} (probe)
        runtime (start! "s" options)]
    (try
      ;; Finishing a turn without another request spends nothing.
      (is (nil? (.poll summaries)))
      (await! ((:submit! runtime) "current question"))
      (let [first-summary (take! summaries)]
        (is (nil? (:previous first-summary)))
        (is (= config (:config first-summary)))
        (is (= [] (:tools first-summary)))
        (is (= :compaction (:purpose first-summary)))
        (compact! first-summary "summary-one"))
      (let [request (take! models)]
        (is (str/includes? (:text (first (:journal request))) "summary-one"))
        (is (= "current question" (:text (peek (:journal request)))))
        ((:finish! request) (answer "done")))
      (let [view (observe! runtime #(= :waiting (:status %)))]
        (is (= 7 (count (:turns view))))
        (is (= (apply str (repeat 1800 "0")) (get-in view [:turns 0 :rounds 0 :result :text]))))
      ;; Produce a second prefix without changing any old execution row. Usage is
      ;; observed, so a later summary depends on how much input the answers add,
      ;; not on how many rounds passed.
      (let [summarized (atom 1)]
        (dotimes [i 6]
          (await! ((:submit! runtime) (str "new-" i)))
          (when-let [summary (.poll summaries)]
            (is (not-any? #(-> % meta :session/summary) (:history summary)))
            (swap! summarized inc)
            (compact! summary (str "summary-" @summarized)))
          ;; A synchronous task may reach compaction after ACK, so select either
          ;; queue without a timing sleep or an implementation mock.
          (let [model (or (.poll models)
                          (let [summary (take! summaries)]
                            (is (not-any? #(-> % meta :session/summary) (:history summary)))
                            (swap! summarized inc)
                            (compact! summary (str "summary-" @summarized))
                            (take! models)))]
            ((:finish! model) (answer (apply str (repeat 1000 "x")))))
          (observe! runtime #(= :waiting (:status %)))
          (is (str/includes? (get-in (store/load-context *db* "s") [:compaction :summary]) "summary-")))
        (is (<= 2 @summarized)))
      (let [saved (store/load-context *db* "s")]
        (is (<= 2 (get-in saved [:compaction :sequence])))
        (is (= 13 (count (get-in (store/load-session *db* "s") [:state :turns])))))
      (finally ((:shutdown! runtime))))))

(deftest compaction-failure-retry-and-reuse-after-business-error
  (seed! "s" 6)
  (let [{:keys [options models summaries]} (probe) runtime (start! "s" options)]
    (try
      (await! ((:submit! runtime) "next"))
      ((:finish! (take! summaries)) (ex-info "summary failed" {:code :summary_provider_error}))
      (let [view (observe! runtime #(= :paused (:status %)))]
        (is (= :compaction (get-in view [:turns 6 :rounds 0 :error :stage])))
        (is (false? (get-in view [:turns 6 :rounds 0 :error :business-request-issued?]))))
      (is (nil? (.poll models)))
      (is (nil? (:compaction (store/load-context *db* "s"))))
      (await! ((:submit! runtime) "queued"))
      (await! ((:retry-round! runtime) 6 0))
      (compact! (take! summaries) "saved-summary")
      ((:finish! (take! models)) (ex-info "timeout" {:model/error :network}))
      (observe! runtime #(= :paused (:status %)))
      ((:shutdown! runtime))
      (let [restarted (start! "s" options)]
        (try
          (is (nil? (.poll models)))
          (await! ((:retry-round! restarted) 6 0))
          (let [request (take! models)]
            (is (str/includes? (:text (first (:journal request))) "saved-summary"))
            (is (nil? (.poll summaries)))
            ((:finish! request) (answer "done")))
          ((:finish! (take! models)) (answer "queued done"))
          (observe! restarted #(= :waiting (:status %)))
          (is (= 1 (get-in (store/load-context *db* "s") [:compaction :sequence])))
          (finally ((:shutdown! restarted)))))
      (finally ((:shutdown! runtime))))))

(deftest summary-admission-is-owned-by-the-model-provider
  (seed! "s" 20)
  (let [{:keys [options models summaries]} (probe) runtime (start! "s" options)]
    (try
      (await! ((:submit! runtime) "next"))
      (let [request (take! summaries)
            estimated-input (c/upper-tokens
                              (into [{:role :user :text c/instructions}
                                     {:role :user :text (or (:previous request) "")}]
                                    (:history request)))]
        (is (> estimated-input (:input-limit (c/budget config))))
        (compact! request "provider-accepted-summary"))
      (let [request (take! models)]
        ((:finish! request) (answer "done")))
      (observe! runtime #(= :waiting (:status %)))
      (is (= "provider-accepted-summary"
             (get-in (store/load-context *db* "s") [:compaction :summary])))
      (finally ((:shutdown! runtime))))))

(deftest model-recovery-does-not-decode-covered-history
  (seed! "s" 6)
  (let [{:keys [options models summaries]} (probe) runtime (start! "s" options)]
    (try
      (await! ((:submit! runtime) "next"))
      (compact! (take! summaries) "durable-summary")
      (take! models)
      ((:shutdown! runtime))
      (let [cut (get-in (store/load-context *db* "s") [:compaction :cut])
            execute jdbc/execute! queries (atom [])]
        (jdbc/execute! *db* ["UPDATE rounds SET round_edn = '{' WHERE session_id = ? AND turn_id <= ?"
                            "s" (:turn-id cut)])
        (jdbc/execute! *db* ["UPDATE turns SET turn_edn = '{' WHERE session_id = ? AND turn_id <= ?"
                            "s" (:turn-id cut)])
        (with-redefs [jdbc/execute! (fn [db query & args]
                                   (swap! queries conj (first query))
                                   (when (and (str/starts-with? (first query) "SELECT * FROM")
                                              (some #(str/includes? (first query) %) ["rounds " "tool_results "]))
                                     (is (str/includes? (first query) "round_id > ?")))
                                   (apply execute db query args))]
          (let [restarted (start! "s" options)]
            (try
              (is (str/includes? (:text (first (:journal (take! models)))) "durable-summary"))
              (is (not-any? #(str/includes? % "turn_id >= ? ORDER BY turn_id, round_id") @queries))
              (finally ((:shutdown! restarted)))))))
      (finally ((:shutdown! runtime))))))

(defn- with-round-ctx
  "The probe's round task, extended to the 3-arity contract, plus the displays
   the loop admitted each round with."
  [options]
  (let [round-task (:round-task options) displays (atom [])]
    {:displays displays
     :options (assoc options
                     :round-ctx (fn [display] display)
                     :round-task (fn [journal emit! display]
                                   (swap! displays conj display)
                                   (round-task journal emit!)))}))

(deftest round-context-reads-the-full-display-without-an-observer
  (seed! "s" 6)
  (let [{:keys [options models summaries]} (probe)
        {:keys [displays options]} (with-round-ctx options)
        runtime (start! "s" options)]
    (await! ((:submit! runtime) "current question"))
    (compact! (take! summaries) "summary-one")
      (let [model (take! models)]
        ;; Admission, not the first observer, delimits a round's context.
        (is (= 7 (count (:turns (peek @displays)))))
        (is (= [{:text "current question" :source {:kind :human}}]
               (get-in (peek @displays) [:turns 6 :user-messages]))
            "the display keeps the sender the send edge stamped")
        ((:finish! model) (answer "done")))
      (observe! runtime #(= :waiting (:status %)))
      ((:shutdown! runtime))
      ;; Recovery from a cut defers the display until something reads it. Nobody
      ;; subscribes here, so only :round-ctx can still see the compacted turns.
      (let [{:keys [options models summaries]} (probe)
            {:keys [displays options]} (with-round-ctx options)
            restarted (start! "s" options)]
        (try
          (await! ((:submit! restarted) "after recovery"))
          (let [model (or (.poll models)
                          (let [summary (take! summaries)]
                            (compact! summary "summary-two")
                            (take! models)))]
            (is (= 8 (count (:turns (peek @displays)))))
            (is (= (apply str (repeat 1800 "0"))
                   (get-in (peek @displays) [:turns 0 :rounds 0 :result :text]))
                "the display carries the durable prefix, not just the recovered suffix")
            (is (< (count (:turns (:state (store/load-context *db* "s")))) 8)
                "the model-side state really does start after the cut")
            ((:finish! model) (answer "done")))
          (observe! restarted #(= :waiting (:status %)))
          (finally ((:shutdown! restarted)))))))

(defn journal-round [journal turn round text tokens]
  (let [result (cond-> (answer text) tokens (assoc :usage {:input-tokens tokens}))]
    (conj journal (c/assistant-message turn round result (count journal) (c/journal-epoch journal)))))

(deftest planner-whole-rounds-users-and-uncertain-usage
  (let [user-a (message/journal-entry 0 {:text "a"}) user-b (message/journal-entry 0 {:text "b"})
        j0 (journal-round [user-a user-b] 0 0 (apply str (repeat 2200 "a")) nil)
        j1 (journal-round j0 0 1 (apply str (repeat 2200 "b")) nil)
        j2 (journal-round j1 0 2 (apply str (repeat 2200 "c")) nil)
        j3 (journal-round j2 0 3 (apply str (repeat 2200 "d")) nil)
        journal (conj j3 (message/journal-entry 1 {:text "new-a"}) (message/journal-entry 1 {:text "new-b"}))
        plan (c/plan config nil journal true)]
    (is (= {:turn-id 0 :round-id 0} (:cut plan)))
    (is (= [user-a user-b] (subvec (:history plan) 0 2)))
    (is (= ["new-a" "new-b"] (mapv :text (take-last 2 (:retained plan)))))
    (is (not-any? #{user-a user-b} (:retained plan)))
    (is (<= 2 (count (filter #(= :assistant (:role %)) (:retained plan))))))
  (testing "usage includes all later output, tools and inputs"
    (let [j (journal-round [(message/journal-entry 0 {:text "q"})] 0 0 "answer" 9000)
          later (conj j {:role :tool :id "t" :text (apply str (repeat 1000 "x"))}
                        (message/journal-entry 1 {:text "later"}))]
      (is (> (c/input-tokens later) 10000))))
  (testing "the latest observation drives compaction despite an earlier decrease"
    (let [below (-> [] (journal-round 0 0 "first" 10000)
                       (journal-round 0 1 "second" 9000))
          above (journal-round below 0 2 "third" 9400)]
      (is (nil? (c/plan config nil below false)))
      (is (= :threshold (:reason (c/plan config nil above false))))))
  (testing "missing or misaligned latest usage is unknown, not estimated"
    (let [j (journal-round [] 0 0 "first" 100)]
      (is (nil? (c/input-tokens (journal-round j 0 1 "second" nil))))
      (is (nil? (c/input-tokens (into [{:role :user :text "different prefix"}] j))))))
  (testing "a journal with no provider observation is never auto-compacted"
    (let [j (reduce (fn [journal round]
                      (journal-round journal 0 round (apply str (repeat 2200 "x")) nil))
                    [(message/journal-entry 0 {:text "q"})]
                    (range 6))]
      (is (nil? (c/input-tokens j)))
      (is (nil? (c/plan config nil j false)))
      (is (some? (c/plan config nil j true)))))
  (is (thrown? clojure.lang.ExceptionInfo (c/plan {} nil [] false)))
  (testing "an oversized unobserved journal only fails on the forced path"
    (let [big [(message/journal-entry 0 {:text (apply str (repeat 20000 "x"))})]]
      (is (nil? (c/plan config nil big false)))
      (is (thrown? clojure.lang.ExceptionInfo (c/plan config nil big true))))))

(deftest restored-usage-matches-live-usage-after-compaction
  (seed! "s" 6)
  (let [{:keys [options models summaries]} (probe)
        runtime (start! "s" options)]
    (try
      (await! ((:submit! runtime) "first question after the cut"))
      (compact! (take! summaries) "summary-one")
      (let [{:keys [journal finish!]} (take! models)
            restored (:journal (store/load-context *db* "s"))]
        (is (some #(= :assistant (:role %)) restored) "a pre-compaction Round survived the cut")
        (is (nil? (c/input-tokens journal)))
        (is (nil? (c/input-tokens restored)))
        (finish! (assoc (answer "new context answer") :usage {:input-tokens 4300})))
      (observe! runtime #(= :waiting (:status %)))
      (await! ((:submit! runtime) "another question"))
      (let [{:keys [journal finish!]} (take! models)
            restored (:journal (store/load-context *db* "s"))
            bound (constantly 17)]
        (is (= 4317 (c/input-tokens journal bound)))
        (is (= 4317 (c/input-tokens restored bound)))
        (finish! (answer "done")))
      (observe! runtime #(= :waiting (:status %)))
      (finally ((:shutdown! runtime))))))

(deftest overflow-gets-one-forced-resend-per-explicit-retry
  (seed! "s" 3)
  (let [{:keys [options models summaries]} (probe) runtime (start! "s" options)
        overflow (ex-info "provider rejected input" {:model/error :context-overflow})]
    (try
      (await! ((:submit! runtime) "next"))
      ((:finish! (take! models)) overflow)
      (compact! (take! summaries) "overflow-summary")
      ((:finish! (take! models)) overflow)
      (observe! runtime #(= :paused (:status %)))
      (is (nil? (.poll models)))
      (is (nil? (.poll summaries)))
      (is (= 1 (get-in (store/load-context *db* "s") [:compaction :sequence])))
      (await! ((:retry-round! runtime) 3 0))
      ((:finish! (take! models)) overflow)
      (compact! (take! summaries) "retry-summary")
      ((:finish! (take! models)) overflow)
      (observe! runtime #(= :paused (:status %)))
      (is (= 2 (get-in (store/load-context *db* "s") [:compaction :sequence])))
      (is (nil? (.poll summaries)))
      ;; Now only the newest complete Round remains: no prefix, no resend.
      (await! ((:retry-round! runtime) 3 0))
      ((:finish! (take! models)) overflow)
      (let [view (observe! runtime #(= :paused (:status %)))]
        (is (= :compaction_no_prefix (get-in view [:turns 3 :rounds 0 :error :code]))))
      (is (nil? (.poll models)))
      (finally ((:shutdown! runtime))))))

(deftest cancelled-summary-cannot-commit-or-revive-a-turn
  (seed! "s" 6)
  (let [{:keys [options models summaries]} (probe)
        ;; Intentionally acknowledges cancellation late, like an uncancellable
        ;; provider transport. The session owns isolation, not that transport.
        options (assoc options :summarize-task
                  (fn [request]
                    (fn [success _]
                      (.add summaries (assoc request :finish! success))
                      (fn []))))
        runtime (start! "s" options)]
    (try
      (await! ((:submit! runtime) "old request"))
      (let [late (take! summaries)]
        (await! ((:submit! runtime) "new request"))
        (await! ((:cancel-turn! runtime) 6))
        (let [current (take! summaries)]
          (compact! late "must-not-commit")
          (is (nil? (:compaction (store/load-context *db* "s"))))
          (compact! current "new-turn-summary")
          (let [model (take! models)]
            (is (= "new request" (:text (peek (:journal model)))))
            ((:finish! model) (answer "new answer"))))
        (let [view (observe! runtime #(= :waiting (:status %)))]
          (is (= :cancelled (get-in view [:turns 6 :status])))
          (is (= :completed (get-in view [:turns 7 :status]))))
        (is (= "new-turn-summary" (get-in (store/load-context *db* "s") [:compaction :summary]))))
      (finally ((:shutdown! runtime))))))

(deftest mid-turn-cut-recovery-preserves-tool-pairs-without-replaying-users
  (store/create! *db* "s" {:user-id "u" :config config})
  (let [messages [{:text "first"} {:text "second"}]]
    (store/commit! *db* "s" {:kind :input/queued :messages messages})
    (store/commit! *db* "s" {:kind :turn/started :turn 0 :messages messages})
    (dotimes [round 6]
      (let [id (str "tool-" round)
            result (assoc (answer (apply str (repeat 1800 "x")))
                          :stop-reason "ToolUse" :tool-calls [{:id id :name "read"}]
                          :usage {:input-tokens (* 3000 (inc round))})]
        (store/commit! *db* "s" {:kind :round/started :turn 0 :round round})
        (store/commit! *db* "s" {:kind :round/completed :turn 0 :round round :result result})
        (store/commit! *db* "s" {:kind :tool/completed :turn 0 :round round :id id :output "tool-output"})))
    (store/commit! *db* "s" {:kind :round/started :turn 0 :round 6})
    (let [{:keys [options summaries models]} (probe) runtime (start! "s" options)]
      (try
        (let [summary (take! summaries)]
          (is (= ["first" "second"] (mapv :text (take 2 (:history summary)))))
          (is (= (count (filter #(= :assistant (:role %)) (:history summary)))
                 (count (filter #(= :tool (:role %)) (:history summary)))))
          (compact! summary "mid-turn-summary"))
        (let [request (take! models)]
          (is (= 1 (count (filter #(= :user (:role %)) (:journal request)))))
          ((:finish! request) (ex-info "timeout" {:model/error :network})))
        (observe! runtime #(= :paused (:status %)))
        ((:shutdown! runtime))
        (let [restarted (start! "s" options)]
          (try
            (await! ((:retry-round! restarted) 0 6))
            (let [request (take! models)]
              (is (= 1 (count (filter #(= :user (:role %)) (:journal request)))))
              ((:finish! request) (answer "done")))
            (let [view (observe! restarted #(= :waiting (:status %)))]
              (is (= messages (get-in view [:turns 0 :user-messages])))
              (is (= 7 (count (get-in view [:turns 0 :rounds])))))
            (finally ((:shutdown! restarted)))))
        (finally ((:shutdown! runtime)))))))

(deftest fork-inherits-only-cumulative-summaries-inside-its-prefix
  (seed! "s" 6)
  ;; Create two immutable, individually cumulative records at known cuts.
  (store/commit! *db* "s" {:kind :input/queued :messages [{:text "next"}]})
  (store/commit! *db* "s" {:kind :turn/started :turn 6 :messages [{:text "next"}]})
  (store/commit! *db* "s" {:kind :round/started :turn 6 :round 0})
  (doseq [[sequence turn] [[1 1] [2 4]]]
    (store/commit! *db* "s" {:kind :context/compacted :turn 6 :round 0
                             :record {:sequence sequence :cut {:turn-id turn :round-id 0}
                                      :summary (str "summary-" sequence)}}))
  (doseq [[id turn mode expected] [["before" 0 :branch nil]
                                  ["at-branch" 1 :branch 1]
                                  ["at-regenerate" 1 :regenerate nil]
                                  ["between" 3 :branch 1]
                                  ["later-branch" 4 :branch 2]
                                  ["later-regenerate" 4 :regenerate 1]]]
    (store/fork! *db* "u" "s" id {:turn-id turn :round-id 0 :mode mode} {})
    (is (= expected (get-in (store/load-context *db* id) [:compaction :sequence])) id))
  ;; Child summaries are self-contained even if the source is deleted later.
  (store/commit! *db* "s" {:kind :loop/ended :status :cancelled})
  (store/delete! *db* "u" "s" {})
  (is (= "summary-2" (get-in (store/load-context *db* "later-branch") [:compaction :summary]))))

(deftest account-hold-keeps-pending-and-needs-manual-resume-after-reenable
  (seed! "s" 0)
  (let [active? (atom false)
        {:keys [options models]} (probe)
        options (assoc options :execution-allowed? #(deref active?))
        runtime (start! "s" options)
        message {:text "" :images [{:asset-id "asset-1"}]}]
    (try
      (await! ((:submit-message! runtime) message))
      (let [saved (store/load-context *db* "s")]
        (is (:held? saved))
        (is (= [(message/human message)] (:pending saved)))
        (is (empty? (get-in saved [:state :turns]))))
      (is (= :account_disabled
             (try (await! ((:resume-execution! runtime)))
                  (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
      ((:shutdown! runtime))
      (reset! active? true)
      (let [restarted (start! "s" (assoc options :context-token-bound
                                   (fn [journal]
                                     (+ (c/upper-tokens (map #(dissoc % :images) journal))
                                        (* 500 (reduce + (map #(count (:images %)) journal)))))))]
        (try
          (is (nil? (.poll models)))
          (is (:held? (store/load-context *db* "s")))
          (await! ((:resume-execution! restarted)))
          (let [request (take! models)]
            (is (= (assoc message :role :user) (peek (:journal request))))
            ((:finish! request) (answer "done")))
          (let [view (observe! restarted #(= :waiting (:status %)))]
            (is (false? (:execution-held? view)))
            (is (= [(message/human message)] (get-in view [:turns 0 :user-messages]))))
          (finally ((:shutdown! restarted)))))
      (finally ((:shutdown! runtime))))))

(deftest hold-stops-new-summary-and-tool-dispatch-without-model-failure
  (seed! "s" 0)
  (let [active? (atom true) {:keys [options models tools]} (probe)
        runtime (start! "s" (assoc options :execution-allowed? #(deref active?)))]
    (try
      (await! ((:submit! runtime) "question"))
      (let [model (take! models)]
        (reset! active? false)
        ((:finish! model) (assoc (answer "tools") :stop-reason "ToolUse"
                                :tool-calls [{:id "a" :name "read"} {:id "b" :name "read"}])))
      (observe! runtime :execution-held?)
      (is (nil? (.poll tools)))
      (is (= :running (get-in (store/load-context *db* "s") [:state :status])))
      (reset! active? true)
      (await! ((:resume-execution! runtime)))
      (let [tool (take! tools)]
        (await! ((:hold-execution! runtime)))
        ((:finish! tool) "real result"))
      (is (nil? (.poll tools)))
      (await! ((:cancel-turn! runtime) 0))
      (is (= :waiting (get-in (store/load-context *db* "s") [:state :status])))
      (is (:held? (store/load-context *db* "s")))
      (finally ((:shutdown! runtime))))))

(deftest metadata-ownership-read-does-not-decode-control-or-history
  (seed! "s" 1)
  (jdbc/execute! *db* ["UPDATE sessions SET control_edn = '{' WHERE id = ?" "s"])
  (is (= config (get-in (store/metadata-for *db* "u" "s") [:metadata :config])))
  (is (= :session_not_found
         (try (store/metadata-for *db* "other" "s")
              (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))))

(deftest summary-storage-failure-is-infrastructure-not-a-model-pause
  (seed! "s" 6)
  (jdbc/execute! *db* ["CREATE TRIGGER reject_summary BEFORE INSERT ON session_compactions BEGIN SELECT RAISE(ABORT, 'storage unavailable'); END"])
  (let [{:keys [options summaries models]} (probe) runtime (start! "s" options)]
    (try
      (await! ((:submit! runtime) "next"))
      (compact! (take! summaries) "cannot-commit")
      (is (:session/infrastructure
            (try (await! (:result runtime))
                 (catch clojure.lang.ExceptionInfo e (ex-data e)))))
      (is (nil? (.poll models)))
      (let [saved (store/load-context *db* "s")]
        (is (= :failed (get-in saved [:state :status])))
        (is (nil? (:compaction saved))))
      (finally ((:shutdown! runtime))))))

(deftest disabled-account-cannot-start-a-needed-summary
  (seed! "s" 6)
  (let [active? (atom false) {:keys [options summaries models]} (probe)
        runtime (start! "s" (assoc options :execution-allowed? #(deref active?)))]
    (try
      (await! ((:submit! runtime) "next"))
      (is (:held? (store/load-context *db* "s")))
      (is (nil? (.poll summaries)))
      (reset! active? true)
      (is (nil? (.poll summaries)))
      (await! ((:resume-execution! runtime)))
      (compact! (take! summaries) "summary-after-resume")
      ((:finish! (take! models)) (answer "done"))
      (observe! runtime #(= :waiting (:status %)))
      (finally ((:shutdown! runtime))))))

(deftest structured-tool-output-is-preserved-through-storage-and-journal
  (store/create! *db* "s" {:user-id "u"})
  (let [output {:text "screenshot" :images [{:asset-id "asset-1" :media-type "image/png"}]}
        result (assoc (answer "tool") :stop-reason "ToolUse" :tool-calls [{:id "a" :name "capture"}])]
    (doseq [event [{:kind :input/queued :messages [{:images ["input-asset"]}]}
                   {:kind :turn/started :turn 0 :messages [{:images ["input-asset"]}]}
                   {:kind :round/started :turn 0 :round 0}
                   {:kind :round/completed :turn 0 :round 0 :result result}
                   {:kind :tool/completed :turn 0 :round 0 :id "a" :output output}
                   {:kind :turn/completed :turn 0}]]
      (store/commit! *db* "s" event))
    ;; A Server payload keeps its structure for readers and its JSON as the
    ;; model text, so the journal and the stored state agree on one envelope.
    (let [saved (store/load-context *db* "s")
          envelope (tool-result/normalize output)]
      (is (= envelope (get-in saved [:state :turns 0 :rounds 0 :tools "a" :output])))
      (is (= output (:value envelope)))
      (is (= (:output envelope) (:text (peek (:journal saved))))))
    (is (thrown? clojure.lang.ExceptionInfo
                 (c/upper-tokens [{:role :tool :text {:images [{:asset-id "asset-1"}]}}])))))
