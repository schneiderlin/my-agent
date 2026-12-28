(ns com.zihao.agent-session.fork-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]
            [com.zihao.agent-runner-server.interface :as deliveries]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.store :as store])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *path* nil)
(def ^:dynamic *db* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "session-fork-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))
          path (.getPath (io/file dir "sessions.sqlite"))]
      (try
        (binding [*path* path *db* (store/open! path)] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- await! [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    (try
      (let [[outcome value] (deref done 3000 [:timeout])]
        (case outcome :ok value :error (throw value) (throw (ex-info "Task timed out" {}))))
      (finally (cancel)))))

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 3 TimeUnit/SECONDS) (throw (ex-info "Expected model request" {}))))

(defn- code [f] (try (f) nil (catch Exception error (:code (ex-data error)))))

(defn- factory [models tools]
  (fn [id context]
    {:round-task (fn [journal _]
                   (m/sp
                     (let [finish (m/dfv)]
                       (.add models {:id id :context context :journal journal :finish! finish})
                       (m/? finish))))
     :tool-task (fn [context call]
                  (m/sp (.add tools [id context call]) (m/? (m/dfv))))}))

(defn- commit! [event] (store/commit! *db* "source" event))

(def messages [{:text "First"} {:text "Second"}])
(def config {:model "fixed-model" :system "fixed-instructions"
             :context-window 100000 :max-output-tokens 1000})
(def tool-result
  {:text "Plan" :model "fixture" :content [{"id" "a"} {"id" "b"}]
   :stop-reason "ToolUse" :tool-calls [{:id "a" :name "inspect"} {:id "b" :name "inspect"}]})
(def final-result
  {:text "Answer" :model "fixture" :content [{"text" "Answer"}]
   :stop-reason "Complete" :tool-calls []})

(defn- start-source! []
  (store/create! *db* "source" {:user-id "u" :runner-id "offline-runner" :workdir "/fixed"
                               :agent-id "agent" :model-id "model-a" :model-label "Kimi"
                               :config config})
  (commit! {:kind :input/queued :messages messages})
  (commit! {:kind :turn/started :turn 0 :messages messages})
  (commit! {:kind :round/started :turn 0 :round 0})
  (commit! {:kind :round/completed :turn 0 :round 0 :result tool-result}))

(defn- complete-history! []
  (start-source!)
  (doseq [id ["a" "b"]]
    (commit! {:kind :tool/completed :turn 0 :round 0 :id id :output (str "Output " id)}))
  (commit! {:kind :round/started :turn 0 :round 1})
  (commit! {:kind :round/completed :turn 0 :round 1 :result final-result})
  (commit! {:kind :turn/completed :turn 0 :answer "Answer"})
  (commit! {:kind :input/queued :messages [{:text "Later"}]})
  (commit! {:kind :turn/started :turn 1 :messages [{:text "Later"}]})
  (commit! {:kind :round/started :turn 1 :round 0})
  (commit! {:kind :round/completed :turn 1 :round 0 :result final-result})
  (commit! {:kind :turn/completed :turn 1 :answer "Answer"})
  (commit! {:kind :loop/waiting}))

(deftest historical-branches-are-self-contained-and-source-hiding-is-permanent
  (complete-history!)
  (store/update-summary! *db* "u" "source" {:archived? true} {})
  (let [patches (atom []) options {:changed! #(swap! patches conj [%1 %2])}]
    (store/fork! *db* "u" "source" "middle" {:turn-id 0 :round-id 0 :mode :branch} options)
    (store/fork! *db* "u" "source" "whole" {:turn-id 0 :round-id 1 :mode :branch} {})
    (let [middle (store/load-session *db* "middle") whole (store/load-session *db* "whole")]
      (is (= [:user :user :assistant :tool :tool] (mapv :role (:journal middle))))
      (is (= #{0} (set (keys (get-in middle [:state :turns])))))
      (is (= :interrupted (get-in middle [:state :turns 0 :status])))
      (is (= :completed (get-in whole [:state :turns 0 :status])))
      (is (= config (:config middle)))
      (is (= {:turn-id 0 :round-id 0 :mode :branch} (get-in middle [:metadata :fork-position])))
      (is (= "source" (get-in middle [:metadata :parent-session-id])))
      (is (empty? (:pending middle)))
      (is (false? (:active? middle)))
      (is (= {:archived? false :forked? false}
             (select-keys (get (store/summaries *db* "u") "middle") [:archived? :forked?])))
      (is (= {:model-id "model-a" :model-label "Kimi"}
             (select-keys (get (store/summaries *db* "u") "middle") [:model-id :model-label]))
          "a fork inherits the frozen model selection")
      (let [handles (mapv :handle (vals (store/summaries *db* "u")))]
        (is (every? string? handles) "a fork is addressable on its own")
        (is (= (count handles) (count (distinct handles))) "fork handles stay unique"))
      (is (= {:archived? true :forked? true}
             (select-keys (get (store/summaries *db* "u") "source") [:archived? :forked?])))
      (is (= {:forked? true} (get-in @patches [0 1 "source"])))
      (store/delete! *db* "u" "whole" {})
      (is (true? (get-in (store/summaries *db* "u") ["source" :forked?])))
      (store/delete! *db* "u" "source" {})
      (is (= middle (store/load-session (store/open! *path*) "middle"))))))

(deftest branch-validates-ownership-and-completeness-with-transactional-rollback
  (start-source!)
  (let [request {:turn-id 0 :round-id 0 :mode :branch}
        patches (atom []) options {:changed! #(swap! patches conj [%1 %2])}]
    (is (= :session_not_found (code #(store/fork! *db* "other-user" "source" "bad" request options))))
    (is (= :fork_incomplete_tools (code #(store/fork! *db* "u" "source" "bad" request options))))
    (is (nil? (store/load-session *db* "bad")))
    (is (false? (get-in (store/summaries *db* "u") ["source" :forked?])))
    (is (empty? @patches))
    ;; Abort AFTER child rows were inserted: neither visibility nor notifications
    ;; may escape the failed transaction.
    (jdbc/execute! *db* ["CREATE TRIGGER reject_fork BEFORE UPDATE ON sessions
                         WHEN NEW.id = 'source' BEGIN SELECT RAISE(ABORT, 'forced failure'); END"])
    (is (some? (try (store/fork! *db* "u" "source" "rollback" (assoc request :mode :regenerate) options)
                   nil (catch Exception error error))))
    (is (nil? (store/load-session *db* "rollback")))
    (is (false? (get-in (store/summaries *db* "u") ["source" :forked?])))
    (is (empty? @patches))
    (jdbc/execute! *db* ["DROP TRIGGER reject_fork"])
    ;; Regenerate is legal while tools run, and changes no source execution rows.
    (deliveries/initialize-deliveries! *db*)
    (let [key ["source" 0 0 "a"]
          delivery (deliveries/accept-delivery! *db* key {:session-id "source" :runner-id "offline-runner"})
          before (store/load-session *db* "source")]
      (store/fork! *db* "u" "source" "regen" (assoc request :mode :regenerate) {})
      (is (= (dissoc before :metadata) (dissoc (store/load-session *db* "source") :metadata)))
      (is (nil? (:batch (store/load-session *db* "regen"))))
      (is (= delivery (deliveries/delivery-row *db* key)))
      (is (nil? (deliveries/delivery-row *db* ["regen" 0 0 "a"])))
      (is (= [:user :user] (mapv :role (:journal (store/load-session *db* "regen"))))))))

(deftest cancelled-branch-reconstructs-explanations-without-synthetic-results
  (start-source!)
  (commit! {:kind :tool/completed :turn 0 :round 0 :id "a" :output "Real A"})
  (commit! {:kind :turn/cancelled :turn 0
            :turn-state {:status :cancelled :cancellation {:round-id 0 :unresolved-tools {"b" :dispatched}}}})
  (store/fork! *db* "u" "source" "child" {:turn-id 0 :round-id 0 :mode :branch} {})
  (let [source (store/load-session *db* "source") child (store/load-session *db* "child")]
    (is (= (:journal source) (:journal child)))
    (is (= (get state/cancellation-explanations :dispatched) (:text (peek (:journal child)))))
    (is (= :cancelled (get-in child [:state :turns 0 :status])))
    (is (= 1 (:n (jdbc/execute-one! *db* ["SELECT COUNT(*) AS n FROM tool_results WHERE session_id = 'child'"]
                                   {:builder-fn rs/as-unqualified-lower-maps}))))
    (store/delete! *db* "u" "source" {})
    (is (= child (store/load-session (store/open! *path*) "child")))))

(deftest committed-regenerate-intent-recovers-after-crash-before-runtime-start
  (complete-history!)
  (let [original (store/load-session *db* "source")
        models (LinkedBlockingQueue.) tools (LinkedBlockingQueue.)]
    ;; Store commit is the crash boundary: no runtime starts in this process.
    (store/fork! *db* "u" "source" "regen" {:turn-id 0 :round-id 1 :mode :regenerate} {})
    (is (= ["regen"] (store/recoverable-ids *db*)))
    (store/delete! *db* "u" "source" {})
    (let [service (sessions/service *path* (factory models tools))]
      (try
        (let [model (take! models)]
          (is (= "regen" (:id model)))
          (is (= config (get-in model [:context :config])))
          (is (= {:runner-id "offline-runner" :workdir "/fixed"}
                 (select-keys (:context model) [:runner-id :workdir]))
              "a recovered runtime keeps the Thread's frozen binding")
          (is (= (vec (take 5 (:journal original))) (:journal model)))
          (is (= messages (get-in (store/load-session *db* "regen") [:state :turns 0 :user-messages])))
          (is (.isEmpty tools))
          ((:finish! model) final-result))
        (let [runtime ((:session-for! service) "regen")]
          (await! (m/reduce (fn [_ value] (when (= :waiting (:status value)) (reduced value))) nil
                    (m/reductions state/ingest-session nil (:signal runtime)))))
        (is (= :completed (get-in (store/load-session *db* "regen") [:state :turns 0 :status])))
        (is (empty? @(:recovery-errors service)))
        (finally ((:shutdown! service)))))))

(deftest service-branch-load-observation-and-restart-never-execute-copied-turn
  (complete-history!)
  (let [models (LinkedBlockingQueue.) tools (LinkedBlockingQueue.)
        service (sessions/service *path* (factory models tools))]
    (try
      (let [task ((:fork! service) "u" "source" {:turn-id 0 :round-id 0 :mode :branch :session-id "child"})]
        (is (nil? (store/load-session *db* "child")))
        (is (= "child" (await! task))))
      (let [runtime ((:session-for! service) "child")]
        (await! (m/reduce (fn [_ value] (reduced value)) nil (:signal runtime)))
        (is (.isEmpty models))
        (is (.isEmpty tools)))
      ((:shutdown! service))
      (let [restarted (sessions/service *path* (factory models tools))]
        (try
          (is (.isEmpty models))
          (let [runtime ((:session-for! restarted) "child")]
            (await! ((:submit! runtime) "Continue"))
            (let [model (take! models)]
              (is (= "Continue" (:text (peek (:journal model)))))
              (is (= :interrupted (get-in (store/load-session *db* "child") [:state :turns 0 :status])))
              (is (= :running (get-in (store/load-session *db* "child") [:state :turns 1 :status])))))
          (finally ((:shutdown! restarted)))))
      (finally ((:shutdown! service))))))

(deftest service-regenerate-keeps-source-execution-and-pending-independent
  (start-source!)
  (let [models (LinkedBlockingQueue.) tools (LinkedBlockingQueue.)
        service (sessions/service *path* (factory models tools))]
    (try
      (let [[source-id context call] (take! tools)
            source ((:session-for! service) "source")]
        (is (= ["source" {:turn 0 :round 0} "a"] [source-id context (:id call)]))
        (await! ((:submit! source) "Source pending"))
        (let [before (store/load-session *db* "source")]
          (is (= "child" (await! ((:fork! service) "u" "source"
                                  {:turn-id 0 :round-id 0 :mode :regenerate :session-id "child"}))))
          (let [model (take! models)]
            (is (= "child" (:id model)))
            (is (= ["First" "Second"] (mapv :text (:journal model))))
            (is (empty? (:pending (store/load-session *db* "child"))))
            (is (= (dissoc before :metadata) (dissoc (store/load-session *db* "source") :metadata)))
            ((:finish! model) tool-result))
          ;; Same turn/round/tool identity is scoped by the NEW session id.
          (let [[id context call] (take! tools)]
            (is (= ["child" {:turn 0 :round 0} "a"] [id context (:id call)])))
          (is (= [{:text "Source pending" :source {:kind :human}}]
               (:pending (store/load-session *db* "source"))))
          (is (= :running (get-in (store/load-session *db* "source") [:state :turns 0 :status])))))
      (finally ((:shutdown! service))))))
