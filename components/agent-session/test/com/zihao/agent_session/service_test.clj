(ns com.zihao.agent-session.service-test
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [missionary.core :as m]
            [com.zihao.agent-net.interface :as channel]
            [next.jdbc :as jdbc]
                        [com.zihao.agent-runner-execution.interface :as execution]
            [com.zihao.agent-runner-wire.interface :as connection]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-session.store :as store])
  (:import [java.nio.file Files]
           [java.util.concurrent Executor LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *path* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "session-service-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))]
      (try
        (binding [*path* (.getPath (io/file dir "server.sqlite"))] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 1 TimeUnit/SECONDS) (throw (ex-info "Expected runtime progress" {}))))

(defn- await-task [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    (try (deref done 1000 [:timeout]) (finally (cancel)))))

(deftest terminal-turn-events-publish-after-commit-without-owning-durability
  (let [db (store/open! *path*)
        published (atom [])
        reports (atom [])
        options {:turn-ended! (fn [user-id event]
                                (if (= "throws" (:session-id event))
                                  (throw (ex-info "live publisher unavailable" {}))
                                  (swap! published conj [user-id event])))
                 :on-turn-event-error! #(swap! reports conj [%1 %2])}]
    (doseq [id ["completed" "failed" "throws"]]
      (store/create! db id {:user-id "test-user" :agent-id "test-agent"})
      (store/commit! db id {:kind :input/queued :messages [{:text "Run"}]} options)
      (store/commit! db id {:kind :turn/started :turn 0 :messages [{:text "Run"}]} options)
      (store/commit! db id {:kind :round/started :turn 0 :round 0} options))
    (store/commit! db "completed"
                   {:kind :round/completed :turn 0 :round 0
                    :result {:text "All done" :content [] :tool-calls []}}
                   options)
    (store/commit! db "completed" {:kind :turn/completed :turn 0} options)
    (store/commit! db "failed"
                   {:kind :loop/ended :status :failed
                    :error {:message "Context length exceeded"}}
                   options)
    (store/commit! db "throws" {:kind :turn/completed :turn 0} options)
    (is (= [["test-user" {:session-id "completed" :turn-id 0
                           :status :completed :summary "All done"}]
            ["test-user" {:session-id "failed" :turn-id 0
                           :status :failed :error-message "Context length exceeded"}]]
           @published))
    (is (= [{:code :turn_event_publish_failed :session-id "throws" :turn 0}]
           (mapv first @reports)))
    (is (= :completed (get-in (store/load-session db "throws")
                              [:state :turns 0 :status]))
        "a live publication failure cannot roll back or fail the durable commit")))

(deftest commit-failures-report-safe-coordinates-without-masking-the-cause
  (let [reported (promise)
        reporting-error (ex-info "Reporter unavailable" {})
        service (sessions/service
                  *path*
                  (fn [_ _]
                    {:round-task (fn [_ _]
                                   (m/sp {:text "Done" :content [] :stop-reason "Complete"
                                          :tool-calls []}))})
                  {:on-commit-error!
                   (fn [context error]
                     (deliver reported [context error])
                     (throw reporting-error))})
        db (store/open! *path*)]
    (try
      ((:create! service) "commit-failure" {:user-id "test-user" :agent-id "test-agent"})
      (jdbc/execute! db
        ["CREATE TRIGGER reject_completed_round BEFORE UPDATE OF round_edn ON rounds
          WHEN NEW.round_edn LIKE '%:status :completed%'
          BEGIN SELECT RAISE(ABORT, 'round persistence unavailable'); END"])
      (let [runtime ((:session-for! service) "commit-failure")
            _ (is (= [:ok :accepted] (await-task ((:submit! runtime) "Run"))))
            [outcome failure] (await-task (:result runtime))
            [context commit-error] (deref reported 1000 ::timeout)]
        (is (= :error outcome))
        (is (= "Session commit failed" (ex-message failure)))
        (is (= :session_recovery_required
               (:code (ex-data (second (await-task ((:submit! runtime) "Do not replay")))))))
        (is (= {:code :session_commit_failed
                :session-id "commit-failure"
                :event-kind :round/completed
                :turn 0
                :round 0}
               context))
        (is (re-find #"round persistence unavailable" (ex-message commit-error)))
        (is (= [reporting-error] (vec (.getSuppressed ^Throwable commit-error))))
        (is (= {:status :failed :error {:message "Session commit failed"}}
               (select-keys (get-in (store/load-session db "commit-failure")
                                    [:state :turns 0 :rounds 0])
                            [:status :error]))))
      (finally ((:shutdown! service))))))

(deftest failed-admission-replaces-the-runtime-without-replaying-accepted-input
  (let [offline? (atom true) journals (LinkedBlockingQueue.)
        service (sessions/service *path*
                  (fn [_ _]
                    {:execution-allowed? #(if @offline? (throw (ex-info "Unavailable" {})) true)
                     :round-task (fn [journal _]
                                   (m/sp (.add journals journal)
                                         {:text "Done" :content [] :stop-reason "Complete" :tool-calls []}))}))]
    (try
      ((:create! service) "s" {:user-id "u" :agent-id "a"})
      (let [handle ((:session-for! service) "s")]
        (is (= [:ok :accepted] (await-task ((:submit! handle) "Queued"))))
        (is (= :error (first (await-task (:result handle)))))
        (is (.isEmpty journals))
        (reset! offline? false)
        (is (= [:ok :accepted] (await-task ((:submit! handle) "Next"))))
        (is (= ["Queued"] (mapv :text (take! journals))))
        (is (= ["Queued" "Next"] (mapv :text (filter #(= :user (:role %)) (take! journals)))))
        (is (.isEmpty journals)))
      (finally ((:shutdown! service))))))

(deftest startup-recovers-work-without-loading-idle-or-terminal-sessions
  (let [db (store/open! *path*) loaded (atom []) models (LinkedBlockingQueue.)]
    (doseq [id ["pending" "idle" "terminal" "stopping" "finishing" "mail"]]
      (store/create! db id {:user-id "test-user" :agent-id "test-agent"}))
    (doseq [[id text] [["mail" "Not woken yet"] ["pending" "Earlier"]]]
      (store/enqueue-mail! db store/default-delivery {:kind :agent :user-id "test-user"
                                                     :session-id id :from-thread "sender" :text text}))
    ;; Old checkpoints can contain both a pre-Inbox prefix and a mirrored suffix.
    (let [later {:text "Later"}
          pending [{:text "Accepted"} later]
          receipt (inbox/enqueue! db "pending" store/default-delivery :human later)]
      (jdbc/execute! db ["UPDATE sessions SET control_edn=? WHERE id='pending'"
                         (pr-str {:state {:status :waiting :pending-inputs pending}
                                  :turn 0 :round 0 :active? false :stopping? false
                                  :pending pending :pending-inbox-ids [(:id receipt)]})]))
    (jdbc/execute! db ["ALTER TABLE agent_inbox DROP COLUMN delivery"])
    (store/open! *path*)
    (is (= [:steer :enqueue :steer] (mapv :delivery (inbox/pending-for db "pending"))))
    (is (= ["Accepted" "Earlier" "Later"]
           (mapv #(get-in % [:message :text]) (inbox/pending-for db "pending"))))
    (store/update-summary! db "test-user" "pending" {:archived? true} {})
    (store/commit! db "terminal" {:kind :loop/ended :status :failed :error {:message "Failed"}})
    (store/commit! db "stopping" {:kind :input/queued :messages [] :stopping? true})
    (doseq [id ["terminal" "stopping"]]
      (is (thrown? clojure.lang.ExceptionInfo
                   (store/enqueue-mail! db store/default-delivery
                                        {:kind :agent :user-id "test-user" :session-id id
                                         :from-thread "sender" :text "Too late"})))
      (is (empty? (inbox/pending-for db id))))
    (store/commit! db "finishing" {:kind :input/queued :messages [{:text "Done"}]})
    (store/commit! db "finishing" {:kind :turn/started :turn 0 :messages [{:text "Done"}]})
    (store/commit! db "finishing" {:kind :turn/completed :turn 0})
    (let [service
          (sessions/service *path*
            (fn [id _]
              (swap! loaded conj id)
              {:round-task (fn [journal _]
                             (m/sp (.add models journal) (m/? (m/dfv))))
               :tool-task (fn [_ _] (m/sp (throw (ex-info "Unexpected tool" {}))))}))]
      (try
        (is (= #{"pending" "stopping" "finishing" "mail"} (set @loaded)))
        (is (= #{["Accepted" "[from sender]\nEarlier" "Later"] ["[from sender]\nNot woken yet"]}
               (set (map #(mapv :text %) [(take! models) (take! models)])))
            "Recovery keeps pre-Inbox input first, then the mixed batch in insertion order")
        (is (empty? (inbox/pending-for (store/open! *path*) "mail")))
        (is (true? (get-in (store/summaries db "test-user") ["pending" :archived?])))
        (is (= :stopped (get-in (store/load-session db "stopping") [:state :status])))
        (is (= :waiting (get-in (store/load-session db "finishing") [:state :status])))
        (is (empty? @(:recovery-errors service)))
        (finally ((:shutdown! service)))))))

(defn- connect-memory! [runners execution drop-ack?]
  (let [server-link (atom nil)
        client-link
        (connection/connection
          (channel/text
            (fn [message success _]
              ((:receive! @server-link) (edn/read-string (pr-str message))) (success))
            (fn []))
          (fn [send-task {:keys [request-id op] :as message}]
            (m/sp
              (let [response ((:handle! execution) message)]
                (if (and (= :ack op) (compare-and-set! drop-ack? true false))
                  ((:fail! @server-link) (ex-info "ACK applied, reply lost" {}))
                  (m/? (send-task {:op :reply :request-id request-id :response response})))))))
        client-cancel ((:task client-link) (fn [_]) (fn [_]))
        link (runner/connect! runners "r"
               (channel/text
                 (fn [message success _]
                   ((:receive! client-link) (edn/read-string (pr-str message))) (success))
                 (fn [])))]
    (reset! server-link link)
    #(do ((:cancel! link)) (client-cancel))))

(deftest cancelled-session-handoff-survives-disconnect-and-server-restart
  (let [calls (LinkedBlockingQueue.) model-count (atom 0) runners (atom {})
        executor (execution/service (str *path* "-runner")
                   (fn [_]
                     (m/sp
                       (let [finish (m/dfv)] (.add calls finish) (m/? finish)))))
        drop-ack? (atom true)
        disconnect (connect-memory! runners executor drop-ack?)
        pauses (LinkedBlockingQueue.)
        options {:runners runners
                 :delivery-options {:pause-task #(m/sp (let [resume (m/dfv)]
                                                        (.add pauses resume) (m/? resume)))}}
        factory (fn [_ _]
                  {:round-task (fn [_ _]
                                 (m/sp
                                   (swap! model-count inc)
                                   {:text "Inspect" :content [] :stop-reason "ToolUse"
                                    :tool-calls [{:id "tool" :name "inspect" :args {}}]}))})
        service (sessions/service *path* factory options)
        db (store/open! *path*)]
    (try
      ((:create! service) "s" {:user-id "test-user" :agent-id "test-agent"
                              :runner-id "r" :workdir "/workspace"})
      (let [session ((:session-for! service) "s")
            _ (is (= [:ok :accepted] (await-task ((:submit! session) "Run"))))
            finish (take! calls)]
        ((:cancel! session))
        (disconnect)
        (is (= :cancelled (get-in (store/load-session db "s") [:state :status])))
        ;; Completion happens with no connection or business waiter attached.
        (finish "Late output")
        (let [deadline (+ (System/nanoTime) 2000000000)]
          (loop []
            (when-not (= :completed (:state ((:handle! executor) {:op :poll :key ["s" 0 0 "tool"]})))
              (when (> (System/nanoTime) deadline) (throw (ex-info "Tool did not finish" {})))
              (Thread/yield)
              (recur))))
        ((:shutdown! service))
        (let [disconnect2 (connect-memory! runners executor drop-ack?)
              resumes (LinkedBlockingQueue.)
              recovered (sessions/service *path* factory
                          (assoc options :delivery-options
                            {:pause-task #(m/sp (let [resume (m/dfv)] (.add resumes resume) (m/? resume)))}))]
          (try
            ;; Recovery asks the same key; result is durable before cleanup.
            ((take! resumes) nil)
            ;; Runner applied ACK but this connection was deliberately lost.
            (take! resumes)
            (is (empty? @runners))
            (is (= :delivered (:state ((:handle! executor) {:op :poll :key ["s" 0 0 "tool"]}))))
            ((:shutdown! recovered))
            (finally ((:shutdown! recovered)) (disconnect2))))
        (let [disconnect3 (connect-memory! runners executor drop-ack?)
              resumes (LinkedBlockingQueue.)
              recovered (sessions/service *path* factory
                          (assoc options :delivery-options
                            {:pause-task #(m/sp (let [resume (m/dfv)] (.add resumes resume) (m/? resume)))}))]
          (try
            ;; Restart retries only ACK, even though the Runner no longer keeps
            ;; the output. A repeated ACK confirms the durable delivered state.
            ((take! resumes) nil)
            (is (= 1 @model-count))
            (is (nil? (.poll calls)))
            (is (= :cancelled (get-in (store/load-session db "s") [:state :status])))
            (is (empty? @(:delivery-failures recovered)))
            (finally ((:shutdown! recovered)) (disconnect3)))))
      (finally ((:shutdown! service)) (disconnect) ((:shutdown! executor))))))

(deftest recovered-session-consumes-delivery-result-even-after-runner-ack-cleanup
  (let [db (store/open! *path*) key ["s" 4 2 "tool"]
        call {:id "tool" :name "read_file" :args {"path" "a"}}
        request {:session-id "s" :runner-id "r" :workdir "/workspace" :call call}
        pauses (LinkedBlockingQueue.)
        pause-task #(m/sp (let [resume (m/dfv)] (.add pauses resume) (m/? resume)))
        requests (atom [])
        runners (atom {"r" {:request-task
                             (fn [{:keys [op] :as message}]
                               (m/sp
                                 (swap! requests conj message)
                                 (case op
                                   :execute {:state :completed :result {:kind "succeeded" :output "Saved output"}}
                                   :ack {:state :delivered})))}})
        handoff (runner/delivery-service db runners {:pause-task pause-task})]
    ;; Durable dispatch/result/ACK can precede the session checkpoint consuming
    ;; that result. This is the crash window the independent delivery row closes.
    (try
      (is (= [:ok {:kind "succeeded" :output "Saved output"}]
             (await-task ((:execute-task handoff) key request))))
      ((take! pauses) nil)
      ((take! pauses) nil)
      (is (= [:execute :ack] (mapv :op @requests)))
      (finally ((:shutdown! handoff))))
    (store/create! db "s" {:user-id "test-user" :agent-id "test-agent"
                           :runner-id "r" :workdir "/workspace"})
    (store/commit! db "s" {:kind :input/queued :messages [{:text "Inspect"}]})
    (store/commit! db "s" {:kind :turn/started :turn 4 :messages [{:text "Inspect"}]})
    (store/commit! db "s" {:kind :round/started :turn 4 :round 2})
    (store/commit! db "s" {:kind :round/completed :turn 4 :round 2
                           :result {:text "Inspect" :content [{"id" "tool"}] :stop-reason "ToolUse"
                                    :tool-calls [call]}})
    (reset! runners {})
    (let [models (LinkedBlockingQueue.)
          service (sessions/service *path*
                    (fn [_ _]
                      {:result->value (fn [execution-key result]
                                        (is (= key execution-key))
                                        (:output result))
                       :round-task (fn [journal _]
                                     (m/sp (.add models journal) (m/? (m/dfv))))})
                    {:runners runners :delivery-options {:pause-task pause-task}})]
      (try
        (is (= {:role :tool :id "tool" :text "Saved output"} (peek (take! models))))
        (is (= #{"tool"} (set (keys (get-in (store/load-session db "s")
                                                    [:state :turns 4 :rounds 2 :tools])))))
        (is (= 2 (count @requests)))
        (is (empty? @(:delivery-failures service)))
        (finally ((:shutdown! service)))))))

(deftest deleted-session-does-not-interrupt-durable-result-or-ack-recovery
  (let [requests (LinkedBlockingQueue.) ticks (LinkedBlockingQueue.) models (atom 0)
        runners (atom {"r" {:request-task
                             (fn [request]
                               (m/sp
                                 (let [reply (m/dfv)]
                                   (.add requests (assoc request :reply! reply))
                                   (m/? reply))))}})
        options {:runners runners
                 :delivery-options {:pause-task #(m/sp (let [resume (m/dfv)]
                                                        (.add ticks resume) (m/? resume)))}}
        factory (fn [_ _]
                  {:round-task (fn [_ _]
                                 (m/sp
                                   (swap! models inc)
                                   {:text "Inspect" :content [] :stop-reason "ToolUse"
                                    :tool-calls [{:id "tool" :name "inspect" :args {}}]}))})
        service (sessions/service *path* factory options)
        db (store/open! *path*) key ["s" 0 0 "tool"]
        values (LinkedBlockingQueue.)
        reader ((m/reduce (fn [_ value] (.add values value)) nil
                  ((:index-signal-for service) "test-user")) (fn [_]) (fn [_]))]
    (try
      (is (= {:kind :snapshot :sessions {}} (take! values)))
      ((:create! service) "s" {:user-id "test-user" :agent-id "test-agent"
                              :runner-id "r" :workdir "/workspace"})
      ((:archive! service) "test-user" "s" true)
      (let [runtime ((:session-for! service) "s")]
        (is (= [:ok :accepted] (await-task ((:submit! runtime) "Run archived session"))))
        (let [issued (take! requests)]
          (is (= :execute (:op issued)))
          (is (true? (get-in (store/summaries db "test-user") ["s" :archived?])))
          (is (= [:ok :accepted] (await-task ((:submit! runtime) "Pending"))))
          ((:cancel! runtime))
          (await-task (:result runtime))
          (is (empty? (:pending (store/load-session db "s"))))
          ((:delete! service) "test-user" "s")
          (is (nil? ((:session-for! service) "s")))
          (.clear values)
          ;; Handoff still owns the request after runtime shutdown and deletion.
          ((:reply! issued) {:state :running})
          ((take! ticks) nil)
          (let [poll (take! requests)]
            (is (= :poll (:op poll)))
            ((:reply! poll) {:state :completed :result {:kind "succeeded" :output "Late output"}}))
          (take! ticks)
          (is (= :ack (:phase (runner/delivery-row db key))))
          (is (nil? (.poll values)))
          ((:shutdown! service))
          ;; Restart resumes ACK directly, with no checkpoint/runtime to load.
          (let [recovered (sessions/service *path* factory options)]
            (try
              (let [ack (take! requests)]
                (is (= :ack (:op ack)))
                ((:reply! ack) {:state :delivered}))
              ((take! ticks) nil)
              (is (= :done (:phase (runner/delivery-row db key))))
              (is (= {} (store/summaries db "test-user")))
              (is (nil? (store/load-session db "s")))
              (is (= 1 @models))
              (is (empty? @(:delivery-failures recovered)))
              (finally ((:shutdown! recovered)))))))
      (finally (reader) ((:shutdown! service))))))

(deftest changing-model-preserves-an-in-flight-pre-upgrade-turn
  (let [db (store/open! *path*)
        original {:user-id "u" :model-id "one" :remote-model "original" :max-output-tokens 1000}]
    (store/create! db "t" {:user-id "u" :agent-id "normal" :config original})
    (store/commit! db "t" {:kind :input/queued :messages [{:text "start"}]})
    (store/commit! db "t" {:kind :turn/started :turn 0 :messages [{:text "start"}]})
    (store/select-model! db "u" "t" {:user-id "u" :model-id "two"} {})
    (let [resume (store/load-context db "t")]
      (is (= original (get-in resume [:execution-snapshot :config])))
      (is (= "two" (get-in resume [:config :model-id]))))))

(deftest execution-snapshots-survive-recovery-and-refresh-only-on-admission
  (let [db (store/open! *path*) calls (LinkedBlockingQueue.)
        cap (atom 1000)
        open! #(sessions/service db
                 (fn [_ {:keys [config]}]
                   {:allowed-tool-names #{(:model-id config)}
                    :tool-task (fn [_ _] (m/sp (:model-id config)))
                    :round-task (fn [journal _]
                                  (m/sp (let [finish (m/dfv)]
                                          (.add calls [(:model-id config) (:max-output-tokens config)
                                                       (:text (peek journal)) finish])
                                          (m/? finish))))})
                 {:resolve-execution! (fn [{:keys [config]}]
                                        (when-not @cap (throw (ex-info "Deleted" {:code :model_not_found})))
                                        (assoc config :context-window 100000 :max-output-tokens @cap))})
        service (open!)
        send! (fn [s text] (await-task ((:submit! ((:session-for! s) "t")) text)))
        done {:stop-reason "Complete" :content [] :text "done" :tool-calls []}]
    (try
      ((:create! service) "t" {:user-id "u" :agent-id "normal" :config {:user-id "u" :model-id "one"}})
      (send! service "start")
      (let [[model limit _ finish] (take! calls)]
        (is (= ["one" 1000] [model limit]))
        ((:select-model! service) "u" "t" {:user-id "u" :model-id "two"})
        (reset! cap 2000)
        (finish {:stop-reason "ToolUse" :content [] :tool-calls [{:id "c" :name "one" :args {}}]})
        (is (= ["one" 1000 "one"] (take 3 (take! calls)))))
      (finally ((:shutdown! service))))
    (let [recovered (open!)]
      (try
        (let [[model limit _ finish] (take! calls)]
          (is (= ["one" 1000] [model limit]))
          (finish {:stop-reason "MaxTokens"}))
        (reset! cap nil)
        (is (= :ok (first (await-task ((:retry-round! recovered) "t" 0 1)))))
        (is (= :model_not_found (get-in (store/load-session db "t") [:state :turns 0 :rounds 1 :error :code])))
        (reset! cap 3000)
        (is (= :ok (first (await-task ((:retry-round! recovered) "t" 0 1)))))
        (let [[model limit _ finish] (take! calls)]
          (is (= ["two" 3000] [model limit]))
          (finish done))
        (reset! cap 4000)
        (send! recovered "next")
        (is (= ["two" 4000 "next"] (take 3 (take! calls))))
        (finally ((:shutdown! recovered)))))))

(deftest idle-eviction-preserves-execution-retry-and-the-next-journal
  (let [db (store/open! *path*) now (atom 0) opens (atom 0) calls (LinkedBlockingQueue.)
        service (sessions/service db
                  (fn [_ _]
                    (swap! opens inc)
                    {:round-task (fn [journal _]
                                   (m/sp (let [finish (m/dfv)]
                                           (.add calls [journal finish]) (m/? finish))))})
                  {:idle-clock #(deref now)})
        ttl (* 48 60 60 1000)
        advance! (fn [ms] (swap! now + ms) ((:sweep! service)))
        loaded? #((:loaded-session-for service) "s")]
    (try
      ((:create! service) "s" {:user-id "u"})
      (let [handle ((:session-for! service) "s")
            later ((:submit! handle) "Next")]
        (is (= [:ok :accepted] (await-task ((:submit! handle) "Original"))))
        (let [[_ finish] (take! calls)]
          (advance! ttl)
          (is (some? (loaded?)))
          (finish {:stop-reason "MaxTokens"}))
        (advance! ttl)
        (is (some? (loaded?)))
        (is (= :ok (first (await-task ((:retry-round! service) "s" 0 0)))))
        (let [[journal finish] (take! calls)]
          (is (= ["Original"] (mapv :text journal)))
          (swap! now + ttl)
          (finish {:stop-reason "Complete" :text "Done" :content [{"text" "Done"}] :tool-calls []}))
        (advance! (dec ttl))
        (is (= 1 @opens))
        (let [reader ((:signal handle) (fn []) (fn []))]
          (try
            (is (= :snapshot (:kind @reader)))
            (is (= 1 @opens) "background completion restarted the idle clock")
            (advance! ttl)
            (is (some? (loaded?)))
            (finally (reader))))
        (advance! ttl)
        (is (nil? (loaded?)))
        (is (= :waiting (get-in (store/load-session db "s") [:state :status])))
        (is (= [:ok :accepted] (await-task later)))
        (is (= 2 @opens))
        ((:cancel! handle))
        (is (= :running (get-in (store/load-session db "s") [:state :status]))
            "a retired handle cannot cancel the replacement writer")
        (is (= :error (first (await-task (:result handle))))
            "a retired result must not follow the replacement writer")
        (is (= ["Original" [{"text" "Done"}] "Next"]
               (mapv #(or (:text %) (:content %)) (first (take! calls))))))
      (finally ((:shutdown! service))))))

(deftest service-recovers-paused-turn-and-exposes-cold-targeted-retry
  (let [db (store/open! *path*) models (LinkedBlockingQueue.)
        factory (fn [_ _]
                  {:round-task (fn [journal _]
                                 (m/sp (let [finish (m/dfv)]
                                         (.add models {:journal journal :finish! finish}) (m/? finish))))})]
    (store/create! db "paused" {:user-id "u"})
    (doseq [event [{:kind :input/queued :messages [{:text "Original"}]}
                   {:kind :turn/started :turn 0 :messages [{:text "Original"}]}
                   {:kind :round/started :turn 0 :round 0}
                   {:kind :round/failed :turn 0 :round 0 :error {:message "Unavailable"}}]]
      (store/commit! db "paused" event))
    (let [service (sessions/service *path* factory)]
      (try
        (is (empty? @(:recovery-errors service)))
        (is (.isEmpty models))
        (is (= :session_not_found
               (:code (ex-data (second (await-task ((:retry-round! service) "missing" 0 0)))))))
        (is (= :turn_not_found
               (:code (ex-data (second (await-task ((:retry-round! service) "paused" 9 0)))))))
        (is (= :round_not_found
               (:code (ex-data (second (await-task ((:retry-round! service) "paused" 0 9)))))))
        (let [task ((:retry-round! service) "paused" 0 0)]
          (is (.isEmpty models))
          (is (= [:ok {:turn-id 0 :round-id 0 :status :running}] (await-task task))))
        (is (= [{:role :user :text "Original"}] (:journal (take! models))))
        (is (= [:ok {:turn-id 0 :round-id 0 :status :running}]
               (await-task ((:retry-round! service) "paused" 0 0))))
        (is (.isEmpty models))
        (finally ((:shutdown! service)))))
    ;; A restart during an accepted retry auto-resumes, while duplicate retry
    ;; requests still return its running state rather than dispatching again.
    (let [restarted (sessions/service *path* factory)]
      (try
        (take! models)
        (is (= [:ok {:turn-id 0 :round-id 0 :status :running}]
               (await-task ((:retry-round! restarted) "paused" 0 0))))
        (is (.isEmpty models))
        (finally ((:shutdown! restarted)))))))

(deftest runner-unknown-outcome-continues-but-delivery-protocol-failure-stops-only-this-turn
  (doseq [mode [:interrupted :protocol]]
    (let [path (str *path* (name mode)) db (store/open! path)
          models (LinkedBlockingQueue.) requests (atom [])
          runners (atom {"r" {:request-task
                               (fn [request]
                                 (m/sp
                                   (swap! requests conj request)
                                   (if (= :interrupted mode)
                                     {:state :completed :result {:kind "failed" :code "execution_interrupted"
                                                                 :message "Side effects are unknown" :retryable false}}
                                     {:state :invalid})))}})
          service (sessions/service path
                    (fn [_ _]
                      {:round-task (fn [journal _]
                                     (m/sp
                                       (if (or (= :tool (:role (peek journal))) (= "Continue" (:text (peek journal))))
                                         (do (.add models journal) (m/? (m/dfv)))
                                         {:stop-reason "ToolUse" :content [{"id" "a"}]
                                          :tool-calls [{:id "a" :name "inspect"}]})))})
                    {:runners runners :delivery-options {:pause-task #(m/dfv)}})]
      (try
        ((:create! service) "s" {:user-id "u" :runner-id "r" :workdir "/fixed"})
        (let [runtime ((:session-for! service) "s")]
          (await-task ((:submit! runtime) "Inspect"))
          (if (= :interrupted mode)
            (let [journal (take! models)]
              (is (= "Tool outcome unknown (execution_interrupted): Side effects are unknown"
                     (:text (peek journal))))
              (is (= :running (get-in (store/summaries db "u") ["s" :status])))
              (is (= 1 (count @requests))))
            (do
              (is (= :ok (first (await-task ((:submit! runtime) "Continue")))))
              (let [journal (take! models)]
                (is (= [:user :assistant :tool :user] (mapv :role journal)))
                (is (= "a" (:id (nth journal 2))))
                (is (= "Continue" (:text (peek journal))))
                (is (= journal (:journal (store/load-context db "s")))))
              (is (= 1 (count @requests)))
              (is (= :failed (get-in (store/load-display db "s") [:turns 0 :status])))
              (is (nil? (get-in (store/load-session db "s") [:state :turns 0 :rounds 0 :tools "a" :output]))))))
        (finally ((:shutdown! service)))))))

(deftest one-message-entry-separates-human-input-from-agent-mail
  (let [journals (LinkedBlockingQueue.)
        first-round (m/dfv)
        tool-result (m/dfv)
        tool-started (promise)
        service (sessions/service *path*
                  (fn [_ _]
                    {:round-task (fn [journal _]
                                   (m/sp
                                     (.add journals journal)
                                     (m/? (if (= 1 (count journal)) first-round (m/dfv)))))
                     :tool-task (fn [_ _] (m/sp (deliver tool-started true) (m/? tool-result)))}))
        db (store/open! *path*)]
    (try
      ((:create! service) "receiver" {:user-id "test-user" :agent-id "test-agent"})
      (testing "human input is admitted to the Thread"
        (is (= [:ok :accepted]
               (await-task ((:send-message! service)
                            {:kind :human :session-id "receiver"
                             :message {:text "from the human" :time -1}}))))
        (is (= [{:role :user :text "from the human"}] (take! journals))))
      (testing "agent input is stored, and a running Turn is not interrupted"
        (is (= [:ok true]
               (let [[outcome receipt] (await-task ((:send-message! service)
                                                    {:kind :agent :user-id "test-user"
                                                     :session-id "receiver"
                                                     :from-thread "sender"
                                                     :text "from an agent"}))]
                 [outcome (string? (:id receipt))])))
        (is (nil? (.poll journals 200 TimeUnit/MILLISECONDS)))
        (is (= ["from an agent"] (mapv #(get-in % [:message :text])
                                       (inbox/pending-for db "receiver")))))
      (testing "human input is durable but waits for the current Round's tools"
        (is (= [:ok :accepted]
               (await-task ((:send-message! service) {:kind :human :session-id "receiver"
                                                      :message {:text "new direction"}}))))
        (is (= [:agent :human] (mapv :kind (inbox/pending-for db "receiver"))))
        (first-round {:stop-reason "ToolUse" :content [{"id" "a"}]
                      :tool-calls [{:id "a" :name "inspect"}]})
        (is (true? (deref tool-started 1000 false)))
        (is (nil? (.poll journals)))
        (is (= :ok (first (await-task ((:send-message! service)
                                       {:kind :agent :user-id "test-user" :session-id "receiver"
                                        :from-thread "sender" :text "follow-up"})))))
        (is (= [:ok :accepted]
               (await-task ((:send-message! service) {:kind :human :session-id "receiver"
                                                      :message {:text "one more thing"}}))))
        (tool-result "tool done")
        (is (= ["[from sender]\nfrom an agent" "new direction"
                "[from sender]\nfollow-up" "one more thing"]
               (mapv :text (take-last 4 (take! journals))))
            "Steering interrupts the Turn without reordering its next batch")
        (let [turns (get-in (store/load-session db "receiver") [:state :turns])]
          (is (= :interrupted (get-in turns [0 :status])))
          (is (every? pos-int? (map :time (mapcat :user-messages (vals turns))))
              "Both sources persist server timestamps, not a caller-supplied time"))
        (is (empty? (inbox/pending-for db "receiver"))))
      (testing "an unknown recipient is refused before anything is stored"
        (is (= :session_not_found
               (:code (ex-data (second (await-task ((:send-message! service)
                                                    {:kind :agent :user-id "test-user"
                                                     :session-id "absent"
                                                     :from-thread "sender" :text "hi"})))))))
        (is (empty? (inbox/pending-for db "absent"))))
      (testing "an unknown source is refused"
        (is (thrown? clojure.lang.ExceptionInfo
                     ((:send-message! service) {:kind :system :session-id "receiver"}))))
      (finally ((:shutdown! service))))))

(deftest thread-deletion-revokes-only-its-own-triggers
  (let [service (sessions/service *path* (constantly {}) {:delivery-by-source {:news :enqueue}})
        {:keys [register! list-for]} (:triggers service)
        runs (atom {}) stopped (atom [])]
    (try
      (doseq [id ["a" "b"]]
        ((:create! service) id {:user-id "u"})
        (register! {:id :watch :thread-id id :source :news :user-id "u"
                    :start! (fn [ctx] (swap! runs assoc id ctx) #(swap! stopped conj id))}))
      ((:delete! service) "u" "a")
      (is (= ["a"] @stopped))
      (is (empty? (list-for "a")))
      (is (= [:running] (mapv :status (list-for "b"))))
      (finally ((:shutdown! service))))
    (is (= ["a" "b"] @stopped))
    (is (thrown? clojure.lang.ExceptionInfo ((get-in @runs ["b" :emit!]) {:text "late"})))))

(deftest timer-preset-wakes-an-idle-thread-through-inbox
  (let [db (store/open! *path*)
        journals (LinkedBlockingQueue.)
        _ (store/create! db "s" {:user-id "u"})
        preset {:thread-id "s" :user-id "u" :id :reminder :source :timer
                :start! (inbox/after 1 {:text "wake" :source {:kind :agent} :delivery :steer})}
        service (sessions/service db
                  (fn [_ _] {:round-task (fn [journal _] (m/sp (.add journals journal) (m/? (m/dfv))))})
                  {:delivery-by-source {:timer :enqueue :agent :enqueue :human :steer}
                   :trigger-presets [preset]})
        {:keys [register! delete!]} (:triggers service)]
    (try
      (is (= [{:role :user :text "wake"}] (take! journals)))
      (is (= {:kind :timer} (get-in (store/load-session db "s") [:state :turns 0 :user-messages 0 :source])))
      (doseq [invalid [{:user-id "other"} {:source :human} {:source :agent} {:source :unknown}]]
        (is (thrown? clojure.lang.ExceptionInfo (register! (merge preset {:id :bad} invalid)))))
      (let [run (promise)]
        (register! (assoc preset :id :watch :start! (fn [ctx] (deliver run ctx) (fn []))))
        (let [receipt ((:emit! @run) {:text "later" :delivery :steer})]
          (delete! "s" :watch)
          (is (= [[(:id receipt) :enqueue]]
                 (mapv (juxt :id :delivery) (inbox/pending-for db "s"))))))
      (finally ((:shutdown! service))))))

(deftest delivery-policy-controls-interruption-independently-of-source
  (let [db (store/open! *path*)
        rounds (LinkedBlockingQueue.)
        factory (fn [_ _]
                  {:round-task (fn [journal _]
                                 (m/sp (let [reply (m/dfv)]
                                         (.add rounds [journal reply])
                                         (m/? reply))))
                   :tool-task (fn [_ _] (m/sp "done"))})
        service (sessions/service db factory {:delivery-by-source {:human :enqueue :qq/group :steer}})
        send! (fn [kind text]
                (m/? ((:send-message! service)
                      {:kind kind :user-id "u" :session-id "s" :delivery :steer
                       :message {:text text :source {:kind :agent :thread-id "fake"}}})))
        tool (fn [id] {:stop-reason "ToolUse" :content [{"id" id}]
                       :tool-calls [{:id id :name "inspect"}]})]
    (try
      ((:create! service) "s" {:user-id "u"})
      (is (thrown? clojure.lang.ExceptionInfo (send! :agent "not registered")))
      (send! :qq/group "start")
      (let [[_ reply] (take! rounds)]
        (send! :human "later")
        (reply (tool "a")))
      (let [[journal reply] (take! rounds)]
        (is (= 0 (:session/turn (meta journal))) "human enqueue does not interrupt")
        (send! :qq/group "now")
        (reply (tool "b")))
      (let [[journal _] (take! rounds)]
        (is (= 1 (:session/turn (meta journal))))
        (is (= ["later" "now"] (mapv :text (take-last 2 journal))))
        (is (= {:kind :qq/group} (get-in (store/load-session db "s")
                                         [:state :turns 1 :user-messages 1 :source]))))
      (send! :qq/group "before restart")
      (finally ((:shutdown! service))))
    (let [restarted (sessions/service db factory {:delivery-by-source {:qq/group :enqueue}})]
      (try
        (let [[_ reply] (take! rounds)]
          (m/? ((:send-message! restarted) {:kind :qq/group :session-id "s" :user-id "u"
                                           :message {:text "after restart"}}))
          (is (= [:steer :enqueue] (mapv :delivery (inbox/pending-for db "s"))))
          (reply (tool "c")))
        (is (= ["before restart" "after restart"] (mapv :text (take-last 2 (first (take! rounds))))))
        (finally ((:shutdown! restarted)))))))

(deftest mail-wakes-a-receiver-on-a-worker-without-a-context-loader
  (let [scheduled (LinkedBlockingQueue.)
        worker (reify Executor
                 (execute [_ runnable] (.add scheduled runnable)))
        journals (LinkedBlockingQueue.)]
    (with-redefs [m/blk worker]
      (let [service (sessions/service *path*
                      (fn [_ _]
                        {:round-task (fn [journal _]
                                       (m/sp
                                         (.add journals [(.loadClass (clojure.lang.RT/baseLoader)
                                                          "clojure.lang.PersistentArrayMap") journal])
                                         (m/? (m/dfv))))}))]
        (try
          ((:create! service) "receiver" {:user-id "test-user" :agent-id "test-agent"})
          (is (= :ok (first (await-task ((:send-message! service)
                                         {:kind :agent :user-id "test-user" :session-id "receiver"
                                          :from-thread "sender" :text "where we left off"})))))
          ;; Run after the sender gets its receipt, so the continuation is
          ;; already parked and can only resume on the worker.
          (doto (Thread. ^Runnable (take! scheduled))
            (.setContextClassLoader nil)
            (.start))
          (is (= [clojure.lang.PersistentArrayMap [{:role :user :text "[from sender]\nwhere we left off"}]]
                 (take! journals)))
          (finally ((:shutdown! service))))))))

(deftest mail-wakes-an-idle-receiver-and-waits-for-a-busy-one
  (let [journals (LinkedBlockingQueue.)
        service (sessions/service *path*
                  (fn [_ _]
                    {:round-task (fn [journal _] (m/sp (.add journals journal) (m/? (m/dfv))))}))
        db (store/open! *path*)
        mail! (fn [text] ((:send-message! service)
                          {:kind :agent :user-id "test-user" :session-id "receiver"
                           :from-thread "sender" :text text}))]
    (try
      ((:create! service) "receiver" {:user-id "test-user" :agent-id "test-agent"})
      (testing "an idle receiver takes the first message as its next Turn"
        (is (= :ok (first (await-task (mail! "one")))))
        (is (= [{:role :user :text "[from sender]\none"}]
               (take! journals))))
      (testing "later messages wait behind the running Turn"
        (is (= :ok (first (await-task (mail! "two")))))
        (is (= :ok (first (await-task (mail! "three")))))
        (is (nil? (.poll journals 200 TimeUnit/MILLISECONDS))
            "queued mail does not reach the running Turn's model")
        (is (= 2 (count (inbox/pending-for db "receiver")))))
      (testing "the next Turn boundary takes the whole batch at once"
        (await-task ((:cancel-turn! service) "receiver" 0))
        (is (= [{:role :user :text "[from sender]\none"}
                {:role :user :text "[from sender]\ntwo"}
                {:role :user :text "[from sender]\nthree"}]
               (take! journals))
            "the journal accumulates, and both queued messages arrive together")
        (is (empty? (inbox/pending-for db "receiver"))))
      (finally ((:shutdown! service))))))

(deftest reading-a-thread-never-loads-or-starts-it
  (let [db (store/open! *path*)
        loaded (atom [])
        messages [{:text "read the parser"
                   :source {:kind :agent :thread-id "parent" :handle "main"}}]]
    (store/create! db "parent" {:user-id "test-user" :title "Parent"})
    (store/create! db "child" {:user-id "test-user" :title "Child" :parent-session-id "parent"})
    (store/commit! db "child" {:kind :input/queued :messages messages :accepted-input? true})
    (store/commit! db "child" {:kind :turn/started :turn 0 :messages messages})
    (store/commit! db "child" {:kind :round/started :turn 0 :round 0})
    (store/commit! db "child" {:kind :round/completed :turn 0 :round 0
                               :result {:text "It parses." :content [] :tool-calls []}})
    (store/commit! db "child" {:kind :turn/completed :turn 0 :answer "It parses."})
    (store/commit! db "child" {:kind :loop/waiting})
    (let [service (sessions/service *path*
                    (fn [id _]
                      (swap! loaded conj id)
                      {:round-task (fn [_ _] (m/sp (m/? (m/dfv))))}))]
      (try
        (is (empty? @loaded) "nothing was loaded to begin with")
        (let [[outcome page] (await-task ((:read-thread! service) "test-user" {:thread "child"}))]
          (is (= :ok outcome))
          (is (= 1 (:turn-count page)))
          (is (= [{:text "read the parser" :from "main"}] (get-in page [:turns 0 :user])))
          (is (= "It parses." (get-in page [:turns 0 :answer])))
          (is (= {:thread "child" :title "Child"} (:ref page))
              "the page is headed by a reference a reader can pass back")
          (is (= "waiting" (:status page)))
          (is (= {:thread "parent" :title "Parent"} (:parent page)))
          (is (not-any? #(get-in page [:ref %]) [:id :thread-id])
              "a read offers names to pass back, not ids to misuse"))
        (is (empty? @loaded) "reading answered from durable rows, not a runtime")
        (let [[outcome page] (await-task ((:list-threads! service) "test-user" {:self "child"}))]
          (is (= :ok outcome))
          (is (= ["child" "parent"] (mapv :thread (:rows page)))
              "the reader is first: it has the newest activity")
          (is (= ["self" "parent"] (mapv :relation (:rows page)))))
        (let [[outcome error] (await-task ((:read-thread! service) "test-user" {:thread "nobody"}))]
          (is (= :error outcome))
          (is (= :unknown_thread (:code (ex-data error)))
              "an unknown name and another account's Thread are the same answer"))
        (finally ((:shutdown! service)))))))

(deftest thread-location-survives-service-restart
  (let [db (store/open! *path*)
        messages [{:text "original"}]
        open #(sessions/service *path* (fn [& _] (throw (ex-info "Unexpected load" {}))))]
    (store/create! db "t" {:user-id "owner"})
    (doseq [event [{:kind :input/queued :messages messages :accepted-input? true}
                   {:kind :turn/started :turn 0 :messages messages}
                   {:kind :round/started :turn 0 :round 0}
                   {:kind :round/completed :turn 0 :round 0 :result {:text "response" :content [] :tool-calls []}}
                   {:kind :turn/completed :turn 0 :answer "response"}
                   {:kind :loop/waiting}]]
      (store/commit! db "t" event))
    (let [service (open)
          saved (try
                  (let [rows (m/? ((:list-threads! service) "owner" {:include-ids? true}))
                        page (m/? ((:read-thread! service) "owner" {:id (get-in rows [:rows 0 :thread-id]) :locations? true}))]
                    (pr-str (get-in page [:turns 0 :answer-location])))
                  (finally ((:shutdown! service))))
          restarted (open)
          {:keys [thread-id row-id]} (edn/read-string saved)
          request {:id thread-id :row-id row-id :locations? true :before 1}]
      (try
        (let [page (m/? ((:read-thread! restarted) "owner" request))]
          (is (= "response" (get-in page [:message :text])))
          (is (= "original" (get-in page [:before 0 :text]))))
        (is (= :session_not_found (:code (ex-data (second (await-task ((:read-thread! restarted) "other" request)))))))
        (finally ((:shutdown! restarted)))))))

(deftest inbox-handoff-recovers-before-and-after-the-turn-commit
  (let [db (store/open! *path*)
        id "receiver"
        human {:text "human input"}
        agent {:text "agent input" :source {:kind :agent :thread-id "sender"}}
        agent-send {:kind :agent :user-id "u" :session-id id :from-thread "sender" :text "agent input"}
        journals (LinkedBlockingQueue.)
        options (fn [_ _]
                  {:round-task (fn [journal _] (m/sp (.add journals journal) (m/? (m/dfv))))})]
    (store/create! db id {:user-id "u"})
    ;; Both receipts are durable, but no runtime has received a wakeup.
    (store/commit! db id {:kind :input/queued :messages [human] :inbox-message human
                          :accepted-input? true})
    (store/enqueue-mail! db store/default-delivery agent-send)
    (let [batch (inbox/pending-for db id)]
      (testing "a caller cannot reorder receipts even if its messages match its batch"
        (is (thrown-with-msg? clojure.lang.ExceptionInfo #"pending Inbox order"
              (store/commit! db id {:kind :turn/started :turn 0 :messages [agent human]
                                    :inbox-batch (vec (reverse batch))}))))
      (testing "failure consuming the second receipt rolls back the first and the Turn"
        (jdbc/execute! db ["CREATE TRIGGER fail_mail BEFORE UPDATE OF consumed ON agent_inbox
                            WHEN OLD.kind='agent' BEGIN SELECT RAISE(ABORT, 'blocked'); END"])
        (is (thrown-with-msg? java.sql.SQLException #"blocked"
              (store/commit! db id {:kind :turn/started :turn 0 :messages [human agent] :inbox-batch batch})))
        (jdbc/execute! db ["DROP TRIGGER fail_mail"])
        (is (= [human agent] (mapv :message (inbox/pending-for db id))))
        (is (empty? (get-in (store/load-session db id) [:state :turns]))))
      (testing "mail arriving after selection stays pending across the handoff"
        (let [late (store/enqueue-mail! db store/default-delivery (assoc agent-send :text "later"))]
          (store/commit! db id {:kind :turn/started :turn 0 :messages [human agent] :inbox-batch batch})
          (is (= [(:id late)] (mapv :id (inbox/pending-for db id)))))
        (let [service (sessions/service db options)]
          (try
            (is (= [{:role :user :text "human input"}
                    {:role :user :text "[from sender]\nagent input"}]
                   (take! journals))
                "both reach the model once, and only the agent message is labelled")
            (is (= [0] (keys (get-in (store/load-session db id) [:state :turns]))))
            (finally ((:shutdown! service)))))))))
