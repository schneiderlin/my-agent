(ns com.zihao.agent-session.loop-test
  (:require [com.zihao.agent-session.loop.runtime :as agent]
            [com.zihao.agent-session.loop :as loop]
            [com.zihao.agent-session.context-revision :as revision]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-model.interface :as model]
            [clojure.pprint :as pprint]
            [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [clojure.test :refer [deftest is testing]]
            [missionary.core :as m])
  (:import [missionary Cancelled]))

(defn- await-task
  ([task] (await-task task 5000))
  ([task timeout-ms]
   (let [done (promise)
         cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
     (try (deref done timeout-ms [:timeout])
          (finally (cancel))))))

(defn- await-state [session pred]
  (await-task
    (m/reduce (fn [_ value] (when (pred value) (reduced value))) nil
      (m/reductions state/ingest-session nil (:signal session)))))

(defn- observer
  "Subscribe to a session signal for reads that cannot block forever.

   `@subscription` blocks until the runtime publishes, so a broken publication
   path would hang the whole run until the waiter deadline. Reads here return
   ::timeout instead, which turns that bug into a normal test failure."
  ([session] (observer session 3000))
  ([session timeout-ms]
   (let [notified? (atom false)
         subscription ((:signal session)
                       (fn [] (reset! notified? true))
                       (fn [] (reset! notified? true)))]
     {:read! (fn []
               (let [deadline (+ (System/currentTimeMillis) timeout-ms)]
                 (loop []
                   (cond
                     @notified? (do (reset! notified? false) (deref subscription))
                     (< deadline (System/currentTimeMillis)) ::timeout
                     :else (do (Thread/sleep 1) (recur))))))
      :close! (fn [] (subscription))})))

(defn- controlled-session []
  (let [rounds (atom [])
        tools (atom [])
        session
        (agent/start!
          {:round-task (fn [journal emit!]
                         (m/sp
                           (let [finish (m/dfv)]
                             (swap! rounds conj {:journal journal :emit! emit! :finish! finish})
                             (m/? finish))))
           :tool-task (fn [_context call]
                        (m/sp
                          (let [finish (m/dfv)]
                            (swap! tools conj {:call call :finish! finish})
                            (let [output (m/? finish)]
                              (if (instance? Throwable output) (throw output) output)))))})]
    {:session session :rounds rounds :tools tools}))

(defn- finish-round! [rounds index result]
  (let [finish (:finish! (nth @rounds index))] (finish result)))

(defn- finish-tool! [tools index output]
  (let [finish (:finish! (nth @tools index))] (finish output)))

(def tool-round
  {:text "Inspect both" :stop-reason "ToolUse"
   :content [{"id" "a" "name" "inspect" "args" {"path" "a.clj"}}
             {"id" "b" "name" "inspect" "args" {"path" "b.clj"}}]
   :tool-calls [{:id "a" :name "inspect" :args {"path" "a.clj"}}
                {:id "b" :name "inspect" :args {"path" "b.clj"}}]})

(def final-round
  {:text "Final" :content [{"text" "Final"}] :stop-reason "Complete" :tool-calls []})

(deftest only-a-successful-host-finish-ends-the-complete-batch
  (doseq [[authorized? failed recovery? expected]
          [[true nil false 1] [false nil false 2] [true "a" false 2]
           [true "b" false 2] [true nil true 0] [false nil true 1]]]
    (let [batch (assoc-in tool-round [:tool-calls 0 :name] "finish")
          outputs {"a" (state/tool-result-succeeded "done") "b" (state/tool-result-succeeded "done")}
          histories (atom [])
          calls (atom [])
          run (fn [_ call] (m/sp (swap! calls conj (:id call))
                                 (if (= failed (:id call)) (throw (ex-info "failed" {})) "done")))
          session (agent/start!
                    {:finish-tool-name (when authorized? "finish") :server-tools {"finish" run}
                     :tool-task run
                     :round-task (fn [journal _]
                                   (m/sp (swap! histories conj journal)
                                         (if (= :user (:role (peek journal))) batch final-round)))
                     :persistence (when recovery?
                                    {:resume {:turn 0 :round 0 :active? true
                                              :batch {:result batch :outputs outputs}}})})]
      (try
        (when-not recovery? (await-task ((:submit! session) "start")))
        (is (= :ok (first (await-state session #(= :completed (get-in % [:turns 0 :status]))))))
        (is (= expected (count @histories)))
        (is (= (if recovery? [] ["a" "b"]) @calls))
        (await-task ((:stop! session)))
        (is (= 2 (count (filter #(= :tool (:role %)) (:journal (second (await-task (:result session))))))))
        (finally ((:cancel! session)))))))

(deftest inspection-reaches-the-model-but-rendering-only-advertises-the-asset
  (let [{:keys [session rounds tools]} (controlled-session)
        calls [{:id "a" :name "render_media"} {:id "b" :name "view_media"}]
        result (assoc tool-round :tool-calls calls :content [])
        output {:kind "succeeded" :output "ok" :media [{:id "tool-abc"}]}]
    (try
      (await-task ((:submit! session) "Inspect"))
      (finish-round! rounds 0 result)
      (finish-tool! tools 0 output)
      (finish-tool! tools 1 output)
      (doseq [journal [(:journal (second @rounds))
                       (state/append-round [] result {"a" output "b" output} {})]]
        (let [read-ids (atom [])
              log (.log (model/journal->java
                          (fn [id] (swap! read-ids conj id) {:media_type "image/png" :data_base64 "YQ=="})
                          (filterv #(= :tool (:role %)) journal)))
              [render view] (mapv #(.content (.value %)) log)]
          (is (= ["tool-abc"] @read-ids))
          (is (= 1 (count render)))
          (is (re-find #"tool-abc" (.text (.value (first render)))))
          (is (= ["Text" "Media"] (mapv #(.getSimpleName (class (.value %))) view)))))
      (finally ((:cancel! session))))))

(defspec replay-preserves-exactly-the-inspected-images-in-call-order 100
  (prop/for-all [entries (gen/vector (gen/tuple (gen/elements ["render_media" "view_media" "bash"])
                                               (gen/elements ["succeeded" "failed" "cancelled"])
                                               (gen/vector (gen/choose 1 9) 0 3)) 1 12)]
    (let [calls (mapv (fn [i [tool]] {:id (str i) :name tool}) (range) entries)
          outputs (into {} (map (fn [{:keys [id]} [_ kind assets]]
                                  [id {:kind kind :output id :media (mapv #(hash-map :id (str %)) assets)}])
                                calls entries))
          journal (state/append-round [] (assoc tool-round :tool-calls calls :content []) outputs {})
          expected (for [[tool kind assets] entries
                         :when (= [tool kind] ["view_media" "succeeded"]) asset assets] (str asset))]
      (= expected (map :id (mapcat :images journal))))))

(deftest concurrent-inputs-cannot-exceed-the-pending-limit
  (let [{:keys [session rounds]} (controlled-session)]
    (try
      (await-task ((:submit! session) "Active"))
      (let [senders (mapv #(future [% (await-task ((:submit! session) (str %)) 1000)]) (range 125))
            results (mapv deref senders)
            accepted (filter #(= :ok (first (second %))) results)
            rejected (filter #(= :error (first (second %))) results)
            source ((:signal session) (fn []) (fn []))]
        (try
          (let [pending (:pending-inputs @source)]
            (is (= 100 (count accepted) (count pending)))
            (is (= 25 (count rejected)))
            (is (every? #(= :pending_queue_full (:code (ex-data (second (second %))))) rejected))
            (is (= (set (map (comp str first) accepted)) (set (map :text pending))))
            (finish-round! rounds 0 final-round)
            (is (= (mapv :text pending)
                   (mapv :text (rest (filter #(= :user (:role %)) (:journal (second @rounds))))))))
          (finally (source))))
      (finally ((:cancel! session))))))

(deftest new-input-waits-for-the-entire-round-tool-batch
  (doseq [phase [:model :first-tool]]
    (testing phase
      (let [{:keys [session rounds tools]} (controlled-session)
            cancel-loop! (:cancel! session)
            source ((:signal session) (fn []) (fn []))]
        (try
          (await-task ((:submit! session) "Original"))
          (when (= phase :first-tool) (finish-round! rounds 0 tool-round))
          (let [accepted (await-task ((:submit! session) "New direction") 500)]
            (is (= :ok (first accepted)))
            (when (= :ok (first accepted))
              (await-task ((:submit! session) "And check tests"))
              (is (= [{:text "New direction" :source {:kind :human}}
                      {:text "And check tests" :source {:kind :human}}]
                     (:pending-inputs @source)))
              (when (= phase :model) (finish-round! rounds 0 tool-round))
              (is (= 1 (count @rounds)))
              (finish-tool! tools 0 "Result A")
              ;; Input must not skip a second tool from the same model reply.
              (is (= "b" (:id (:call (second @tools)))))
              (is (= 1 (count @rounds)))
              (finish-tool! tools 1 "Result B")
              (is (= [:user :assistant :tool :tool :user :user]
                     (mapv :role (:journal (second @rounds)))))
              (is (= ["New direction" "And check tests"]
                     (mapv :text (take-last 2 (:journal (second @rounds))))))
              (is (= ["Result A" "Result B"]
                     (mapv :text (filter #(= :tool (:role %)) (:journal (second @rounds))))))
              (let [late ((:signal session) (fn []) (fn []))]
                (try
                  (let [snapshot @late]
                    (is (= :interrupted (get-in snapshot [:turns 0 :status])))
                    (is (= #{0} (set (keys (get-in snapshot [:turns 0 :rounds])))))
                    (is (= #{0} (set (keys (get-in snapshot [:turns 1 :rounds])))))
                    (is (= :completed (get-in snapshot [:turns 0 :rounds 0 :tools "b" :status])))
                    (is (empty? (:pending-inputs snapshot))))
                  (finally (late))))
              (finish-round! rounds 1 final-round)
              (await-task ((:stop! session)))
              (is (= :ok (first (await-task (:result session)))))))
          (finally (source) (cancel-loop!)))))))

(deftest queued-inputs-form-one-turn-and-a-final-answer-still-completes-its-turn
  (let [{:keys [session rounds tools]} (controlled-session)
        cancel-loop! (:cancel! session)]
    (try
      (await-task ((:submit! session) "First"))
      (let [accepted (await-task ((:submit! session) "Second") 500)]
        (is (= :ok (first accepted)))
        (when (= :ok (first accepted))
          (let [third (promise)
                send-third ((:submit! session) "Third")
                cancel-send (send-third (fn [_] (deliver third :accepted)) #(deliver third %))]
            (try
              (is (= :accepted (deref third 500 ::timeout)))
              (finish-round! rounds 0 tool-round)
              (finish-tool! tools 0 "A")
              (is (= 1 (count @rounds)))
              (finish-tool! tools 1 "B")
              (is (= :accepted (deref third 1000 ::timeout)))
              (await-task ((:submit! session) "Fourth"))
              ;; The second turn has a final answer, so it completes normally.
              (finish-round! rounds 1 final-round)
              (is (= ["First" "Second" "Third" "Fourth"]
                     (mapv :text (filter #(= :user (:role %)) (:journal (nth @rounds 2))))))
              (finish-round! rounds 2 final-round)
              (await-task ((:stop! session)))
              (let [source ((:signal session) (fn []) (fn []))]
                (try
                  (let [snapshot @source]
                    (is (= [:interrupted :completed :completed]
                           (mapv #(get-in snapshot [:turns % :status]) [0 1 2]))))
                  (finally (source))))
              (finally (cancel-send))))))
      (finally (cancel-loop!)))))

(deftest terminal-tool-error-preserves-diagnostics-without-a-message
  (let [failure (java.sql.SQLException.)
        reported (atom nil)
        session (agent/start!
                  {:round-task (fn [_ _] (m/sp tool-round))
                   :tool-task (fn [_ call] (m/sp (if (= "a" (:id call)) "ok" (throw failure))))
                   :report-loop-failure! (fn [context error] (reset! reported [context error]))})]
    (try
      (await-task ((:submit! session) "Inspect"))
      (is (= [:error failure] (await-task (:result session))))
      (is (= [{:turn 0 :round 0 :tool "inspect" :tool-id "b"} failure] @reported))
      (is (= "java.sql.SQLException"
             (get-in (await-state session #(= :failed (:status %))) [1 :error :message])))
      (finally ((:cancel! session))))))

(defspec closing-a-partial-batch-preserves-receipts-and-pairs-every-call 250
  (prop/for-all [facts (gen/vector (gen/elements [:ok :error :sent :unsent]) 0 16)
                 status (gen/elements [:failed :cancelled])]
    (let [ids (mapv #(str "call-" %) (range (count facts)))
          calls (mapv #(hash-map :id % :name "inspect") ids)
          result {:content (mapv #(hash-map "id" %) ids) :tool-calls calls}
          receipts (into {} (keep (fn [[id fact]]
                                    (case fact :ok [id (state/tool-result-succeeded id)]
                                               :error [id (state/tool-result-failed id)] nil)))
                         (map vector ids facts))
          skipped (set (keep-indexed #(when (= :unsent %2) (ids %1)) facts))
          cursor {:turn 3 :round 2 :journal [] :batch {:result result :outputs receipts}}
          node {:status :running :rounds {2 {:status :completed :result result
                                            :tools (state/round-tools result receipts {} :running)}}}
          {:keys [turn-state journal]} (revision/finalize-turn cursor node status skipped)
          delta {:turns {3 turn-state}}
          live (state/combine-session {:turns {3 node}} delta)
          rows (rest (chat/turn-items "s" 3 (get-in live [:turns 3])))
          reasons (get-in turn-state [:cancellation :unresolved-tools])]
      (and (= live (state/combine-session live delta))
           (= ids (mapv :id (rest journal)) (mapv :tool-use-id rows))
           (= (mapv #(if (#{:ok :error} %) :completed status) facts) (mapv :status rows))
           (= (get-in live [:turns 3 :rounds 2 :tools]) (state/round-tools result receipts reasons status))
           (every? true? (map (fn [id fact entry]
                                (case fact
                                  :ok (= id (:text entry))
                                  :error (and (.contains (:text entry) id) (not= id (:text entry)))
                                  :sent (and (seq (:text entry)) (= (if (= status :failed) :unknown :dispatched) (reasons id)))
                                  :unsent (and (seq (:text entry)) (= (if (= status :failed) :skipped :not-dispatched) (reasons id)))))
                              ids facts (rest journal)))))))

(defspec isolated-faults-never-hide-unsafe-causes 250
  (prop/for-all [kind (gen/elements [:codec :sql :vm :commit :conflict :unknown])
                 wrappers (gen/vector gen/boolean 0 5)]
    (let [cause (case kind
                  :codec (NoSuchMethodError. "Toolkit.getDefaultToolkit")
                  :sql (java.sql.SQLException. "storage")
                  :vm (OutOfMemoryError. "VM")
                  :commit (ex-info "commit" {:session/commit-failed true})
                  :conflict (ex-info "conflict" {:code :tool_result_conflict})
                  :unknown (Error. "unsafe"))
          isolated (ex-info "adapter" {:session/isolated true} cause)
          wrapped (reduce #(ex-info "delivery" {:session/infrastructure %2} %1) isolated wrappers)]
      (and (= :session (loop/failure-scope cause))
           (= (if (= kind :codec) (if (some true? wrappers) :turn :local) :session)
              (loop/failure-scope wrapped))))))

(defspec retrying-image-preparation-never-replays-tools 60
  (prop/for-all [failures (gen/choose 1 4) cancel? gen/boolean]
    (let [attempts (atom 0) tools (atom [])
          session (agent/start!
                    {:round-task (fn [_ _]
                                   (m/sp
                                     (let [n (swap! attempts inc)]
                                       (cond
                                         (= n 1) tool-round
                                         (<= n (inc failures))
                                         (throw (ex-info "Image unavailable" {:session/isolated true}
                                                         (NoSuchMethodError. "Toolkit.getDefaultToolkit")))
                                         :else final-round))))
                     :tool-task (fn [_ call] (m/sp (swap! tools conj (:id call)) "ok"))})]
      (try
        (await-task ((:submit! session) "Inspect"))
        (and (every? (fn [n]
                       (and (= :ok (first (await-state session #(= :paused (:status %)))))
                            (= :ok (first (await-task (if (and cancel? (= n failures))
                                                       ((:cancel-turn! session) 0)
                                                       ((:retry-round! session) 0 1)))))))
                     (range 1 (inc failures)))
             (= :ok (first (await-task ((:submit! session) "Next"))))
             (= :ok (first (await-state session #(= :completed (get-in % [:turns 1 :status])))))
             (= (mapv :id (:tool-calls tool-round)) @tools))
        (finally ((:shutdown! session)))))))

(defspec resumed-tools-run-at-most-once-and-failure-allows-another-turn 100
  (prop/for-all [prefix (gen/choose 0 5) before (gen/choose 0 5) after (gen/choose 0 5)
                 abort? gen/boolean]
    (let [boundary (+ prefix before)
          ids (mapv str (range (+ boundary 1 after)))
          calls (mapv #(hash-map :id % :name "inspect") ids)
          result (assoc tool-round :tool-calls calls :content (mapv #(hash-map "id" %) ids))
          outputs (into {} (map (fn [id] [id (state/tool-result-succeeded id)])) (take prefix ids))
          runs (atom []) histories (atom [])
          session (agent/start!
                    {:persistence {:initial-state {:status :running :turns {0 {:status :running :rounds
                                                                              {0 {:status :completed :result result}}}}}
                                   :resume {:turn 0 :round 0 :active? true :batch {:result result :outputs outputs}}}
                     :tool-task (fn [_ {:keys [id]}]
                                  (m/sp (swap! runs conj id)
                                        (if (= id (ids boundary))
                                          (throw (ex-info "failure" {:session/infrastructure abort?})) id)))
                     :round-task (fn [journal _] (m/sp (swap! histories conj journal) final-round))})]
      (try
        (and (= :ok (first (await-task ((:submit! session) "next") 500)))
             (= (subvec ids prefix (if abort? (inc boundary) (count ids))) @runs)
             (= (if abort? 1 2) (count @histories))
             (= "next" (:text (peek (peek @histories))))
             (= ids (mapv :id (filter #(= :tool (:role %)) (peek @histories)))))
        (finally ((:shutdown! session)))))))

(deftest graceful-stop-finishes-the-turn-and-execution-failure-preserves-the-queue
  (doseq [mode [:stop :failure]]
    (testing mode
      (let [{:keys [session rounds tools]} (controlled-session)
            cancel-loop! (:cancel! session)]
        (try
          (await-task ((:submit! session) "First"))
          (when (= :stop mode)
            (await-task ((:submit! session) "Queued second"))
            (await-task ((:submit! session) "Queued third")))
          (is (= :ok (first (await-task (if (= :stop mode)
                                         ((:stop! session))
                                         ((:submit! session) "Next")) 500))))
          (when (= :stop mode)
            (let [[outcome error] (await-task ((:submit! session) "After stop") 500)]
              (is (= :error outcome))
              (is (= :session_stopping (:code (ex-data error))))))
          (finish-round! rounds 0 tool-round)
          (finish-tool! tools 0 "A")
          (if (= :stop mode)
            (do
              (finish-tool! tools 1 "B")
              ;; Stop is graceful, so the old turn still gets its final round.
              (is (= 2 (count @rounds)))
              (finish-round! rounds 1 final-round)
              (is (= ["Queued second" "Queued third"]
                     (mapv :text (take-last 2 (:journal (nth @rounds 2))))))
              (finish-round! rounds 2 final-round)
              (is (= :ok (first (await-task (:result session))))))
            (do
              (finish-tool! tools 1 (ex-info "Tool failed" {:session/infrastructure true}))
              (let [journal (:journal (nth @rounds 1))]
                (is (= ["a" "b"] (mapv :id (filter #(= :tool (:role %)) journal))))
                (is (= "Next" (:text (peek journal)))))
              (finish-round! rounds 1 final-round)
              (is (= :ok (first (await-task ((:submit! session) "Still here")))))
              (finish-round! rounds 2 final-round)
              (is (= 2 (count @tools)))))
          (let [source ((:signal session) (fn []) (fn []))]
            (try
              (let [snapshot @source]
                (is (= (if (= :stop mode) :stopped :waiting) (:status snapshot)))
                (is (= (if (= :stop mode) :completed :failed)
                       (get-in snapshot [:turns 0 :status]))))
              (finally (source))))
          (finally (cancel-loop!)))))))

(deftest two-turns-through-real-baml-rounds-with-a-slow-observer
  (let [histories (atom [])
        loop-instance
        (agent/start!
          {:round-task
           (partial model/round-task
             (fn [journal]
               (swap! histories conj journal)
               (model/fixture-request
                 (if (= :tool (:role (peek journal)))
                   {:text (str "Answer: " (:text (peek journal))) :thinking "Check output"}
                   {:text "Need tool" :tool-name "inspect"
                    :tool-args-json "{\"path\":\"a.clj\"}"}))))
           :tool-task (fn [_context call] (m/sp (str "contents of " (get-in call [:args "path"]))))})
        source ((:signal loop-instance) (fn []) (fn []))]
    (try
      ;; Do not deref this observer until both turns complete.
      (is (= :ok (first (await-task ((:submit! loop-instance) "First question")))))
      (is (= :ok (first (await-state loop-instance
                         #(= :completed (get-in % [:turns 0 :status]))))))
      (is (= :ok (first (await-task ((:submit! loop-instance) "Follow up")))))
      (await-task ((:stop! loop-instance)))
      (let [[outcome result] (await-task (:result loop-instance))
            state @source]
        (is (= :ok outcome) (pr-str result))
        (is (= :stopped (:status state)))
        (is (= ["First question" "Follow up"]
               (mapv #(get-in state [:turns % :user-messages 0 :text]) [0 1])))
        (is (= [2 2] (mapv #(count (:rounds %)) (vals (:turns state)))))
        (is (= [:completed :completed] (mapv :status (vals (:turns state)))))
        (is (= ["Answer: contents of a.clj" "Answer: contents of a.clj"]
               (mapv #(get-in state [:turns % :answer]) [0 1])))
        (is (= "Need tool" (get-in state [:turns 0 :rounds 0 :text])))
        (is (= "Check output" (get-in state [:turns 1 :rounds 1 :thinking])))
        (is (= {:status :completed
                :call {:id "fixture-tool-1" :name "inspect" :args {"path" "a.clj"}}
                :output {:kind "succeeded" :output "contents of a.clj"}}
               (get-in state [:turns 1 :rounds 0 :tools "fixture-tool-1"])))
        (is (= 11 (get-in state [:turns 1 :rounds 1 :usage :input-tokens])))
        (is (= 11 (get-in state [:last-usage :input-tokens])))
        (is (= [:user :assistant :tool :assistant :user :assistant :tool :assistant]
               (mapv :role (:journal result))))
        (is (= [1 3 5 7] (mapv count @histories)))
        (is (= "contents of a.clj" (:text (peek (second @histories)))))
        ;; New observers after stop still see the final state.
        (let [late ((:signal loop-instance) (fn []) (fn []))]
          (try (is (= state @late)) (finally (late)))))
      (finally (source) ((:cancel! loop-instance))))))

(deftest observer-release-and-busy-input-do-not-own-the-active-tool
  (let [entered (promise)
        tool-cancelled (promise)
        finish-tool (m/dfv)
        loop-instance
        (agent/start!
          {:round-task
           (fn [journal emit!]
             (m/sp
               (emit! {:kind :text-delta :text "streamed"})
               (if (= :tool (:role (peek journal)))
                 {:text "done" :content [{"text" "done"}]
                  :stop-reason "Complete" :tool-calls []}
                 {:content [{"id" "t" "name" "wait" "args" {}}]
                  :stop-reason "ToolUse" :tool-calls [{:id "t" :name "wait" :args {}}]})))
           :tool-task
           (fn [_context _call]
             (m/sp
               (deliver entered true)
               (try (m/? finish-tool)
                    (finally (deliver tool-cancelled true)))))})
        source ((:signal loop-instance) (fn []) (fn []))]
    (try
      (await-task ((:submit! loop-instance) "Start"))
      (is (= true (deref entered 1000 ::timeout)))
      (is (= :running (get-in @source [:turns 0 :rounds 0 :tools "t" :status])))
      (source)
      (is (not (realized? tool-cancelled)))
      (is (= :ok (first (await-task ((:submit! loop-instance) "Accepted pending input")))))
      (is (not (realized? tool-cancelled)))
      (let [accepted (promise)
            send-task ((:submit! loop-instance) "Also accepted")
            cancel-loop! (:cancel! loop-instance)
            cancel-send (send-task #(deliver accepted [:ok %]) #(deliver accepted [:error %]))]
        (try
          (is (= :ok (first (deref accepted 500 [:timeout]))))
          (cancel-loop!)
          (is (= true (deref tool-cancelled 1000 ::timeout)))
          (is (= :error (first (await-task ((:submit! loop-instance) "Too late")))))
          (finally (cancel-send))))
      (let [[outcome error] (await-task (:result loop-instance))
            late ((:signal loop-instance) (fn []) (fn []))]
        (try
          (is (= :error outcome))
          (is (instance? Cancelled error))
          (let [state @late]
            (is (= :cancelled (:status state)))
            (is (= :cancelled (get-in state [:turns 0 :status])))
            (is (= :cancelled (get-in state [:turns 0 :rounds 0 :tools "t" :status]))))
          (finally (late))))
      (finally ((:cancel! loop-instance))))))

(deftest abnormal-round-does-not-complete-a-turn-or-execute-tools
  (doseq [stop-reason ["MaxTokens" "Refused"]]
    (testing stop-reason
      (let [executed (atom [])
            loop-instance
            (agent/start!
              {:round-task (fn [_ emit!]
                             (m/sp
                               (emit! {:kind :text-delta :text "partial"})
                               {:text "partial" :content [{"text" "partial"}]
                                :stop-reason stop-reason
                                :tool-calls [{:id "unfinished"}]}))
               :tool-task (fn [_context call] (m/sp (swap! executed conj call)))})]
        (try
          (await-task ((:submit! loop-instance) "Question"))
          (is (empty? @executed))
          (let [source ((:signal loop-instance) (fn []) (fn []))]
            (try
              (let [state @source]
                (is (= :paused (:status state)))
                (is (= :failed (get-in state [:turns 0 :rounds 0 :status])))
                (is (= "partial" (get-in state [:turns 0 :rounds 0 :text]))))
              (finally (source))))
          (finally ((:cancel! loop-instance))))))))

(deftest round-failure-is-classified-for-readers-and-reported-in-full
  (let [trusted {:message "Incorrect API key provided: sk-…" :provider "openai"}
        reported (atom [])
        loop-instance
        (agent/start!
          {:round-task (fn [_ _]
                         (m/sp
                           (throw (ex-info "Model request failed"
                                           {:code :model_call_failed
                                            :error {:category :Authentication :status-code 401
                                                    :retryable? false :provider "openai"}
                                            state/failure-trusted-key trusted
                                            :model/error :Authentication}))))
           :report-round-failure! #(swap! reported conj %)
           :tool-task (fn [_context _call] (m/sp nil))})]
    (try
      (let [submit ((:submit! loop-instance) "Question")
            cancel-submit (submit (fn [_]) (fn [_]))]
        (try
          (let [[_ state] (await-state loop-instance #(= :paused (:status %)))
                error (get-in state [:turns 0 :rounds 0 :error])]
            (testing "a reader sees the classification, never the diagnostics"
              (is (= :model_call_failed (:code error)))
              (is (= :Authentication (:category error)))
              (is (= 401 (:status-code error)))
              (is (not (contains? error state/failure-trusted-key))))
            (testing "the host observer sees the trusted half and where it happened"
              (is (= 1 (count @reported)))
              (is (= 0 (:turn (first @reported))))
              (is (= 0 (:round (first @reported))))
              (is (= trusted (state/trusted-error (:error (first @reported)))))))
          (finally (cancel-submit))))
      (finally ((:cancel! loop-instance))))))

(deftest a-raised-image-budget-reaches-readers-with-its-accounting
  (let [budget {:limits {:max-side 8192 :crowded-from 15 :crowded-max-side 4096 :max-parts 600}
                :totals {:images 15 :parts 15}
                :images [{:name "wide.png" :width 6000 :height 3000 :parts 1}]
                :conflicts [{:name "wide.png" :width 6000 :height 3000 :allowed-side 4096}]
                :effective {:max-side 4096 :because :crowded}
                :over? true}
        loop-instance
        (agent/start!
          {:round-task (fn [_ _]
                         (m/sp
                           (throw (ex-info "This request's images exceed the model's image budget"
                                           {:code :image_budget_exceeded :image/budget budget}))))
           :tool-task (fn [_context _call] (m/sp nil))})]
    (try
      (let [cancel-submit (((:submit! loop-instance) "Question") (fn [_]) (fn [_]))]
        (try
          (let [[_ state] (await-state loop-instance #(= :paused (:status %)))
                error (get-in state [:turns 0 :rounds 0 :error])]
            (testing "the numbers a person needs travel with the failure"
              (is (= :image_budget_exceeded (:code error)))
              (is (= budget (:image/budget error))))
            (testing "and it is clearly not something a plain retry fixes"
              (is (false? (:retryable? (state/classify-failure error))))
              (is (= :image-budget (:kind (state/classify-failure error))))))
          (finally (cancel-submit))))
      (finally ((:cancel! loop-instance))))))

(deftest cancel-loop-during-a-real-baml-round-without-observers
  (let [{:keys [cancel!] :as loop-instance}
        (agent/start!
          {:round-task (partial model/round-task
                         (fn [_] (model/fixture-request {:failures 100})))
           :tool-task (fn [_context _call] (m/sp "unused"))})]
    (try
      (is (= :ok (first (await-task ((:submit! loop-instance) "Start model")))))
      (cancel!)
      (let [[outcome error] (await-task (:result loop-instance))]
        (is (= :error outcome))
        (is (instance? Cancelled error)))
      (let [late ((:signal loop-instance) (fn []) (fn []))]
        (try
          (is (= :cancelled (get-in @late [:turns 0 :rounds 0 :status])))
          (finally (late))))
      (is (= :error (first (await-task ((:submit! loop-instance) "Too late")))))
      (finally (cancel!)))))

(deftest fast-slow-and-mid-turn-observers-share-snapshot-delta-semantics
  (let [rounds (atom [])
        loop-instance
        (agent/start!
          {:round-task (fn [_ emit!]
                         (m/sp
                           (let [result (m/dfv)]
                             (swap! rounds conj {:emit! emit! :finish! result})
                             (m/? result))))
           :tool-task (fn [_context _call] (m/sp "tool output"))})
        fast ((:signal loop-instance) (fn []) (fn []))
        slow ((:signal loop-instance) (fn []) (fn []))
        cancel-loop! (:cancel! loop-instance)
        emit! (fn [round event]
                (let [emit (:emit! (nth @rounds round))] (emit event)))
        finish! (fn [round result]
                  (let [finish (:finish! (nth @rounds round))] (finish result)))
        fast-state (atom nil)
        read-fast! (fn []
                     (let [value @fast]
                       (swap! fast-state state/ingest-session value)
                       value))]
    (try
      (is (= {:kind :snapshot :status :waiting :pending-inputs [] :turns {}} (read-fast!)))
      (is (= {:kind :snapshot :status :waiting :pending-inputs [] :turns {}} @slow))
      (await-task ((:submit! loop-instance) "First"))
      (let [started (read-fast!)]
        (is (= :delta (:kind started)))
        (is (= {:status :running :text "" :thinking "" :tool-calls {} :tools {}}
               (get-in started [:turns 0 :rounds 0]))))
      (emit! 0 {:kind :reasoning-delta :thinking "think"})
      (is (= "think" (get-in (read-fast!) [:turns 0 :rounds 0 :thinking])))
      (emit! 0 {:kind :text-delta :text "A"})
      (is (= "A" (get-in (read-fast!) [:turns 0 :rounds 0 :text])))
      (emit! 0 {:kind :text-delta :text "BC"})
      (let [delta (read-fast!)]
        (is (= "BC" (get-in delta [:turns 0 :rounds 0 :text])))
        (is (not (contains? (get-in delta [:turns 0]) :user-text))))
      ;; Subscribe mid-round, while this round is still streaming.
      (let [late ((:signal loop-instance) (fn []) (fn []))
            initial @late]
        (try
          (is (= :snapshot (:kind initial)))
          (is (= "ABC" (get-in initial [:turns 0 :rounds 0 :text])))
          (is (= "think" (get-in initial [:turns 0 :rounds 0 :thinking])))
          (finish! 0
           {:text "ABC" :content [{"text" "ABC"}] :stop-reason "ToolUse"
            :tool-calls [{:id "call-1" :name "inspect" :args {}}]})
          (let [delta (read-fast!)]
            (is (= "" (get-in delta [:turns 0 :rounds 1 :text])))
            (is (not (contains? (get-in delta [:turns 0 :rounds 0]) :text))))
          (emit! 1 {:kind :text-delta :text "Final"})
          (let [delta (read-fast!)]
            (is (= #{1} (set (keys (get-in delta [:turns 0 :rounds])))))
            (is (= "Final" (get-in delta [:turns 0 :rounds 1 :text]))))
          (finish! 1
           {:text "Final" :content [{"text" "Final"}]
            :stop-reason "Complete" :tool-calls []})
          (read-fast!)
          ;; Another turn must not overwrite the previous turn's round 0.
          (await-task ((:submit! loop-instance) "Second"))
          (read-fast!)
          (emit! 2 {:kind :text-delta :text "Other"})
          (read-fast!)
          (finish! 2
           {:text "Other" :content [{"text" "Other"}]
            :stop-reason "Complete" :tool-calls []})
          (read-fast!)
          (await-task ((:stop! loop-instance)))
          (read-fast!)
          (let [slow-delta @slow
                late-delta @late
                full @fast-state]
            (is (= :delta (:kind slow-delta)))
            (is (= "ABC" (get-in slow-delta [:turns 0 :rounds 0 :text])))
            (is (= "Final" (get-in slow-delta [:turns 0 :rounds 1 :text])))
            (is (= "Other" (get-in slow-delta [:turns 1 :rounds 0 :text])))
            ;; This subscriber already received ABC in its snapshot.
            (is (not (contains? (get-in late-delta [:turns 0 :rounds 0]) :text)))
            (is (= full (state/ingest-session {:status :waiting :turns {}} slow-delta)))
            (is (= full (state/ingest-session (state/ingest-session nil initial) late-delta)))
            (is (= :stopped (:status full))))
          (finally (late))))
      (finally (fast) (slow) (cancel-loop!)))))

(deftest last-usage-is-the-latest-round-usage
  (is (= {:input-tokens 5}
         (state/last-usage
          {:turns {0 {:rounds {0 {:result {:usage {:input-tokens 1}}}
                               1 {:usage {:input-tokens 5}}}}}})))
  (is (nil? (state/last-usage nil)))
  (is (nil? (state/last-usage {:turns {}}))))

(deftest sparse-updates-are-associative-across-rounds-and-terminal-status
  (let [a {:status :running
           :turns {0 {:status :running
                      :rounds {0 {:status :running :text "A" :thinking "x"}}}}}
        b {:turns {0 {:rounds {0 {:text "BC" :thinking "yz" :status :completed}
                               1 {:status :running :text "D"}}}
                   1 {:status :running :rounds {0 {:status :running :text "EF"}}}}}
        c {:status :cancelled}
        left (state/combine-session (state/combine-session a b) c)
        right (state/combine-session a (state/combine-session b c))]
    (is (= left right))
    (is (= "ABC" (get-in left [:turns 0 :rounds 0 :text])))
    (is (= "xyz" (get-in left [:turns 0 :rounds 0 :thinking])))
    (is (= :completed (get-in left [:turns 0 :rounds 0 :status])))
    (is (= :cancelled (get-in left [:turns 0 :rounds 1 :status])))
    (is (= "EF" (get-in left [:turns 1 :rounds 0 :text])))))

(deftest repl-printing-a-subscription-does-not-consume-its-values
  (let [blocked (m/dfv)
        {:keys [signal submit! cancel!]}
        (agent/start!
          {:round-task (fn [_ emit!]
                         (m/sp
                           (emit! {:kind :reasoning-delta :thinking "pending thinking"})
                           (m/? blocked)))
           :tool-task (fn [_context _call] (m/sp "unused"))})
        source (signal (fn []) (fn []))]
    (try
      ;; REPL value display, including pprint, must leave the snapshot unread.
      (pr-str source)
      (with-out-str (pprint/pprint source))
      (is (= {:kind :snapshot :status :waiting :pending-inputs [] :turns {}} @source))
      ;; Printing with no pending value must not transfer either.
      (pr-str source)
      (await-task (submit! "Start"))
      (pr-str source)
      (with-out-str (pprint/pprint source))
      (let [delta @source]
        (is (= :delta (:kind delta)))
        (is (= "pending thinking" (get-in delta [:turns 0 :rounds 0 :thinking]))))
      (cancel!)
      (is (= :cancelled (:status @source)))
      (finally (source) (cancel!)))))

;; --- Runtime contract tests -------------------------------------------------
;; These pin Missionary usage from the outside: execution must not depend on an
;; observer, a published chunk must be applied once, and cancellation must reach
;; in-flight work rather than only relabel a turn.

(deftest a-finished-turn-is-visible-to-the-first-late-observer
  (let [{:keys [session rounds]} (controlled-session)
        cancel-loop! (:cancel! session)]
    (try
      ;; Execution is server-owned: nobody subscribes while this turn runs.
      (await-task ((:submit! session) "First"))
      (finish-round! rounds 0 final-round)
      (await-task ((:stop! session)))
      (is (= :ok (first (await-task (:result session)))))
      (let [{:keys [read! close!]} (observer session)]
        (try
          (let [snapshot (read!)]
            (is (= :snapshot (:kind snapshot)))
            (is (= :completed (get-in snapshot [:turns 0 :status])))
            ;; The answer is the authoritative final text; :text only carries
            ;; what was actually streamed into that round.
            (is (= "Final" (get-in snapshot [:turns 0 :answer])))
            (is (= "Final" (get-in snapshot [:turns 0 :rounds 0 :result :text])))
            (is (= :stopped (:status snapshot))))
          (finally (close!))))
      (finally (cancel-loop!)))))

(deftest append-only-text-reflects-exactly-what-was-published
  (let [{:keys [session rounds]} (controlled-session)
        cancel-loop! (:cancel! session)
        {:keys [read! close!]} (observer session)
        merged (atom nil)
        read-state! (fn []
                      (let [value (read!)]
                        (when-not (= ::timeout value) (swap! merged state/ingest-session value))
                        value))]
    (try
      (is (= :snapshot (:kind (read-state!))))
      (await-task ((:submit! session) "First"))
      (read-state!)
      (let [emit! (:emit! (first @rounds))]
        (emit! {:kind :text-delta :text "A"})
        (read-state!)
        (emit! {:kind :text-delta :text "BC"})
        (is (not= ::timeout (read-state!))))
      (finish-round! rounds 0 final-round)
      (is (not= ::timeout (read-state!)))
      (await-task ((:stop! session)))
      (is (= :ok (first (await-task (:result session)))))
      (is (not= ::timeout (read-state!)))
      ;; Text appends, so a chunk published twice would appear twice.
      (is (= "ABC" (get-in @merged [:turns 0 :rounds 0 :text])))
      (is (= "Final" (get-in @merged [:turns 0 :rounds 0 :result :text])))
      (is (= :stopped (:status @merged)))
      (finally (close!) (cancel-loop!)))))

(deftest a-cancelled-turn-reaches-its-in-flight-work-and-stays-usable
  (let [observed (promise)
        starts (atom 0)
        session
        (agent/start!
          {:round-task (fn [_journal _emit!]
                         (m/sp
                           (swap! starts inc)
                           ;; Only cancellation can end this round.
                           (try (m/? (m/dfv))
                                (catch Cancelled _ (deliver observed :cancelled) ::cancelled))))
           :tool-task (fn [_context _call] (m/sp "unused"))})]
    (try
      (await-task ((:submit! session) "Work"))
      (is (= [:ok {:turn-id 0 :status :cancelled}]
             (await-task ((:cancel-turn! session) 0))))
      ;; The in-flight child observed cancellation instead of being abandoned.
      (is (= :cancelled (deref observed 3000 ::timeout)))
      ;; The loop remains usable after the cancelled turn.
      (await-task ((:submit! session) "Again"))
      (is (= 2 @starts))
      (finally ((:shutdown! session))))))
