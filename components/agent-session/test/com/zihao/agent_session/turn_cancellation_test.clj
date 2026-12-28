(ns com.zihao.agent-session.turn-cancellation-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [com.zihao.agent-runner-server.interface :as deliveries]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-session.loop.runtime :as loop]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session.store :as store])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *path* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "turn-cancel-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))]
      (try
        (binding [*path* (.getPath (io/file dir "sessions.sqlite"))] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 2 TimeUnit/SECONDS) (throw (ex-info "Expected progress" {}))))

(defn- await! [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    (try
      (let [[outcome value] (deref done 2000 [:timeout])]
        (case outcome :ok value :error (throw value) (throw (ex-info "Task timed out" {}))))
      (finally (cancel)))))

(defn- await-state! [runtime pred]
  (await! (m/reduce (fn [_ value] (when (pred value) (reduced value))) nil
            (m/reductions state/ingest-session nil (:signal runtime)))))

(defn- model-task [models]
  (fn [journal emit!]
    (m/sp
      (let [finish (m/dfv)]
        (.add models {:journal journal :emit! emit! :finish! finish})
        (m/? finish)))))

(defn- call [id] {:id id :name "inspect" :args {}})

(defn- tool-result [ids]
  {:text "Plan" :model "fixture" :stop-reason "ToolUse"
   :content (into [{"text" "Plan"}] (map #(hash-map "id" % "name" "inspect" "args" {}) ids))
   :tool-calls (mapv call ids)})

(def final-result
  {:text "Answer" :model "fixture" :stop-reason "Complete"
   :content [{"text" "Answer"}] :tool-calls []})

(deftest model-cancellation-is-targeted-durable-and-keeps-the-session-usable
  (let [models (LinkedBlockingQueue.) clock (atom 10)
        service (sessions/service *path* (fn [_ _] {:round-task (model-task models)})
                  {:clock #(deref clock)})
        db (store/open! *path*)]
    (try
      ((:create! service) "s" {:user-id "u"})
      (let [runtime ((:session-for! service) "s")]
        (await! ((:submit! runtime) "First"))
        (let [old (take! models)]
          ((:emit! old) {:kind :text-delta :text "Partial answer"})
          ((:emit! old) {:kind :reasoning-delta :thinking "Partial thinking"})
          (reset! clock 20)
          (let [cancelled (await! ((:cancel-turn! service) "s" 0))]
            (is (= {:turn-id 0 :status :cancelled} cancelled))
            (is (= :cancelled (get-in (store/load-session db "s") [:state :turns 0 :rounds 0 :status])))
            (is (= cancelled (await! ((:cancel-turn! service) "s" 0)))))
          (await-state! runtime #(= :waiting (:status %)))
          (let [saved (store/load-session db "s")]
            (is (= [{:role :user :text "First"}] (:journal saved)))
            (is (= [1 false nil []] ((juxt :turn :active? :batch :pending) saved)))
            (is (= 20 (get-in (store/summaries db "u") ["s" :activity-at]))))
          (await! ((:submit! runtime) "Second"))
          (let [next (take! models)]
            (is (= ["First" "Second"] (mapv :text (:journal next))))
            ;; A stale provider callback cannot write into the cancelled turn.
            ((:emit! old) {:kind :text-delta :text "Late preview"})
            ((:finish! old) final-result)
            (is (= :cancelled (:status (await! ((:cancel-turn! service) "s" 0)))))
            (is (= :running (get-in (store/load-session db "s") [:state :turns 1 :status])))
            ((:finish! next) final-result))
          (await-state! runtime #(= :waiting (:status %)))
          (let [saved (store/load-session db "s")]
            (is (= {:turn-id 1 :status :completed} (await! ((:cancel-turn! service) "s" 1))))
            (is (= saved (store/load-session db "s"))))
          (is (= :turn_not_found
                (try (await! ((:cancel-turn! service) "s" 999))
                     (catch Exception error (:code (ex-data error)))))))
        (is (= :session_not_found
              (try (await! ((:cancel-turn! service) "missing" 0))
                   (catch Exception error (:code (ex-data error)))))))
      (finally ((:shutdown! service))))))

(deftest cancelled-tool-batch-advances-without-waiting-for-independent-delivery
  (let [models (LinkedBlockingQueue.) requests (LinkedBlockingQueue.) ticks (LinkedBlockingQueue.)
        runners (atom {"r" {:request-task
                             (fn [request]
                               (m/sp (let [reply (m/dfv)]
                                       (.add requests (assoc request :reply! reply))
                                       (m/? reply))))}})
        service (sessions/service *path* (fn [_ _] {:round-task (model-task models)})
                  {:runners runners
                   :delivery-options {:pause-task #(m/sp (let [tick (m/dfv)]
                                                          (.add ticks tick) (m/? tick)))}})
        db (store/open! *path*)]
    (try
      ((:create! service) "s" {:user-id "u" :runner-id "r" :workdir "/work"})
      (let [runtime ((:session-for! service) "s")]
        (await! ((:submit! runtime) "First"))
        ((:finish! (take! models)) (tool-result ["a" "b" "c"]))
        (let [a (take! requests)]
          (is (= ["s" 0 0 "a"] (:key a)))
          ((:reply! a) {:state :completed :result {:kind "succeeded" :output "Actual A"}}))
        (let [b (take! requests)]
          (is (= ["s" 0 0 "b"] (:key b)))
          (await! ((:submit! runtime) "Second"))
          (await! ((:submit! runtime) "Third"))
          (is (= :cancelled (:status (await! ((:cancel-turn! service) "s" 0)))))
          (let [next (take! models)
                journal (:journal next)
                outputs (into {} (keep #(when (= :tool (:role %)) [(:id %) (:text %)])) journal)]
            (is (= ["First" "Second" "Third"]
                  (mapv :text (filter #(= :user (:role %)) journal))))
            (is (= "Actual A" (outputs "a")))
            (is (re-find #"may still be running" (outputs "b")))
            (is (re-find #"not executed" (outputs "c")))
            (let [reopened (store/open! *path*) saved (store/load-session reopened "s")]
              (is (= {:round-id 0 :unresolved-tools {"b" :dispatched "c" :not-dispatched}}
                     (get-in saved [:state :turns 0 :cancellation])))
              (is (= journal (:journal saved)))
              (is (= ["a"] (mapv :tool_results/tool_id
                             (jdbc/execute! reopened
                               ["SELECT tool_id FROM tool_results WHERE session_id = 's' ORDER BY tool_id"])))))
            (is (= :completed (get-in (store/load-session db "s") [:state :turns 0 :rounds 0 :tools "a" :status])))
            (is (nil? (deliveries/delivery-row db ["s" 0 0 "c"])))
            ;; Next-turn dispatch overlaps the still-unanswered old request.
            ((:finish! next) (tool-result ["d"]))
            (let [d (take! requests)]
              (is (= ["s" 1 0 "d"] (:key d)))
              (let [before (store/load-session db "s")]
                ((:reply! b) {:state :completed :result {:kind "succeeded" :output "Late actual B"}})
                (is (= "Late actual B" (get-in (deliveries/delivery-row db ["s" 0 0 "b"]) [:result :output])))
                (is (= before (store/load-session (store/open! *path*) "s")))
                (is (= :cancelled (:status (await! ((:cancel-turn! service) "s" 0)))))
                (is (nil? (.poll models))))
              ;; First tick resumes A's ACK; second resumes B's ACK.
              ((take! ticks) nil)
              (let [ack (take! requests)]
                (is (= [:ack ["s" 0 0 "a"]] ((juxt :op :key) ack)))
                ((:reply! ack) {:state :delivered}))
              ((take! ticks) nil)
              (let [ack (take! requests)]
                (is (= [:ack ["s" 0 0 "b"]] ((juxt :op :key) ack)))
                ((:reply! ack) {:state :delivered}))
              (is (= :done (:phase (deliveries/delivery-row db ["s" 0 0 "b"]))))))))
      (finally ((:shutdown! service))))))

(deftest offline-unissued-tools-are-not-described-as-dispatched-on-recovery
  (let [db (store/open! *path*) models (LinkedBlockingQueue.) ticks (LinkedBlockingQueue.)
        runners (atom {}) reconnect-during-commit (atom nil) dispatches (atom [])]
    (store/create! db "s" {:user-id "u" :runner-id "r" :workdir "/work"})
    (doseq [event [{:kind :input/queued :messages [{:text "First"}]}
                  {:kind :turn/started :turn 0 :messages [{:text "First"}]}
                  {:kind :round/started :turn 0 :round 0}
                  {:kind :round/completed :turn 0 :round 0 :result (tool-result ["a" "b" "c"])}
                  {:kind :tool/completed :turn 0 :round 0 :id "a" :output "Actual A"}]]
      (store/commit! db "s" event))
    (let [service (sessions/service *path* (fn [_ _] {:round-task (model-task models)})
                    {:runners runners
                     :clock (fn []
                              (when-let [reconnect @reconnect-during-commit]
                                (reset! reconnect-during-commit nil)
                                (reconnect))
                              100)
                     :delivery-options {:pause-task #(m/sp (let [tick (m/dfv)] (.add ticks tick) (m/? tick)))}})]
      (try
        (let [resume (take! ticks)] ; B is waiting offline, with no intent
          (reset! reconnect-during-commit
            #(do (reset! runners {"r" {:request-task (fn [request]
                                                       (m/sp (swap! dispatches conj request)
                                                             (m/? (m/dfv))))}})
                 (resume nil))))
        (await! ((:cancel-turn! service) "s" 0))
        (let [saved (store/load-session db "s")
              outputs (mapv :text (filter #(= :tool (:role %)) (:journal saved)))]
          (is (= "Actual A" (first outputs)))
          (is (every? #(re-find #"not executed" %) (rest outputs)))
          (is (empty? @dispatches))
          (is (nil? (deliveries/delivery-row db ["s" 0 0 "b"])))
          (is (= [1 false] ((juxt :turn :active?) saved))))
        ((:shutdown! service))
        (let [restarted (sessions/service *path* (fn [_ _] {:round-task (model-task models)}))]
          (try
            (is (nil? (.poll models)))
            (let [runtime ((:session-for! restarted) "s")]
              (await! ((:submit! runtime) "Next"))
              (is (= [:user :assistant :tool :tool :tool :user]
                    (mapv :role (:journal (take! models))))))
            (finally ((:shutdown! restarted)))))
        (finally ((:shutdown! service)))))))

(deftest cancellation-does-not-wait-for-tool-cancellation-acknowledgement
  (let [models (LinkedBlockingQueue.) tools (LinkedBlockingQueue.) cancelled (atom 0)
        runtime (loop/start!
                  {:round-task (model-task models)
                   :tool-task (fn [_ call]
                                (fn [success _failure]
                                  (.add tools {:call call :finish! success})
                                  ;; Deliberately return without acknowledging cancellation.
                                  #(swap! cancelled inc)))})]
    (try
      (await! ((:submit! runtime) "First"))
      ((:finish! (take! models)) (tool-result ["a" "b"]))
      (let [old (take! tools)]
        (await! ((:submit! runtime) "Second"))
        (is (= {:turn-id 0 :status :cancelled} (await! ((:cancel-turn! runtime) 0))))
        (is (= 1 @cancelled))
        (let [next (take! models)]
          (is (= "Second" (:text (peek (:journal next)))))
          ((:finish! old) "Late local result")
          (is (nil? (.poll tools)))
          ((:finish! next) final-result))
        (let [view (await-state! runtime #(= :waiting (:status %)))]
          (is (= :cancelled (get-in view [:turns 0 :status])))
          (is (= :completed (get-in view [:turns 1 :status])))))
      (finally ((:shutdown! runtime))))))

(deftest cancellation-releases-the-session-while-stopping-the-child
  (let [models (LinkedBlockingQueue.) callback-completed? (promise)
        runtime (loop/start!
                  {:round-task (fn [_ emit!]
                                 (fn [_ _]
                                   (.add models :started)
                                   (fn []
                                     ;; A model worker can still be publishing when
                                     ;; its observer is asked to stop.
                                     (let [worker (future (emit! {:kind :text-delta :text "Late"}) :ok)]
                                       (deliver callback-completed? (deref worker 1000 :blocked))))))})]
    (try
      (await! ((:submit! runtime) "First"))
      (take! models)
      (is (= {:turn-id 0 :status :cancelled} (await! ((:cancel-turn! runtime) 0))))
      (is (= :ok (deref callback-completed? 1000 :missing)))
      (finally ((:shutdown! runtime))))))

(deftest cancellation-commit-retains-the-entire-pending-batch-before-next-turn
  (let [db (store/open! *path*) models (LinkedBlockingQueue.) boundary (atom nil)
        clock (atom 100)
        storage-options {:clock #(deref clock)}
        first-batch [{:text "First" :source {:kind :human}}]
        pending [{:text "Second" :source {:kind :human}} {:text "Third" :source {:kind :human}}]
        options {:round-task (model-task models)}]
    (store/create! db "s" {:user-id "u"})
    (let [persistence (store/session db "s" storage-options)
          runtime (loop/start!
                    (assoc options :persistence
                      (update persistence :commit!
                        (fn [commit!]
                          (fn [event patch]
                            (commit! event patch)
                            (when (= :turn/cancelled (:kind event))
                              (reset! boundary (store/load-session db "s"))))))))]
      (try
        (await! ((:submit! runtime) "First"))
        (take! models)
        (doseq [text ["Second" "Third"]] (await! ((:submit! runtime) text)))
        (reset! clock 150)
        (await! ((:cancel-turn! runtime) 0))
        (take! models)
        (let [saved @boundary]
          (is (= :cancelled (get-in saved [:state :turns 0 :status])))
          (is (= 150 (get-in saved [:state :turns 0 :ended-at])
                     (get-in saved [:state :turns 0 :rounds 0 :ended-at])))
          (is (= :waiting (get-in saved [:state :status])))
          (is (= [1 false nil] ((juxt :turn :active? :batch) saved)))
          (is (= pending (:pending saved)))
          (is (= (:pending saved) (get-in saved [:state :pending-inputs])))
          (is (= [{:role :user :text "First"}] (:journal saved))))
        ((:shutdown! runtime))
        ;; Prepare a second session at that boundary via actual durable events.
        (store/create! db "boundary" {:user-id "u"})
        (doseq [event [{:kind :input/queued :messages first-batch}
                      {:kind :turn/started :turn 0 :messages first-batch}
                      {:kind :round/started :turn 0 :round 0}
                      {:kind :input/queued :messages pending}
                      {:kind :turn/cancelled :turn 0
                       :turn-state {:status :cancelled :cancellation {:round-id 0 :unresolved-tools {}}}}]]
          (store/commit! db "boundary" event {:clock (constantly (if (= :turn/cancelled (:kind event)) 150 100))}))
        (is (= (update @boundary :metadata dissoc :handle)
               (update (store/load-session db "boundary") :metadata dissoc :handle))
            "the boundary is reproducible; each Thread keeps its own handle")
        (let [restarted (loop/start! (assoc options :persistence (store/session db "boundary")))]
          (try
            (is (= ["First" "Second" "Third"] (mapv :text (:journal (take! models)))))
            (is (= 1 (:turn (store/load-session db "boundary"))))
            (is (empty? (:pending (store/load-session db "boundary"))))
            (is (= :cancelled (get-in (store/load-session db "boundary") [:state :turns 0 :status])))
            (finally ((:shutdown! restarted)))))
        (finally ((:shutdown! runtime)))))))

(deftest cancelling-a-later-model-round-keeps-earlier-committed-rounds
  (let [db (store/open! *path*) models (LinkedBlockingQueue.)
        options {:round-task (model-task models) :tool-task (fn [_ _] (m/sp "Actual output"))}]
    (store/create! db "s" {:user-id "u"})
    (let [runtime (loop/start! (assoc options :persistence (store/session db "s")))]
      (try
        (await! ((:submit! runtime) "First"))
        ((:finish! (take! models)) (tool-result ["a"]))
        (let [model (take! models)]
          ((:emit! model) {:kind :text-delta :text "Uncommitted preview"})
          (await! ((:cancel-turn! runtime) 0))
          (let [saved (store/load-session (store/open! *path*) "s")]
            (is (= (:journal model) (:journal saved)))
            (is (= [:user :assistant :tool] (mapv :role (:journal saved))))
            (is (= {:round-id 1 :unresolved-tools {}}
                   (get-in saved [:state :turns 0 :cancellation])))
            (is (= "" (get-in saved [:state :turns 0 :rounds 1 :text])))
            ((:shutdown! runtime))
            (let [restarted (loop/start! (assoc options :persistence
                                          (store/session (store/open! *path*) "s")))]
              (try
                (await! ((:submit! restarted) "Next"))
                (is (= (conj (:journal model) {:role :user :text "Next"})
                       (:journal (take! models))))
                (finally ((:shutdown! restarted)))))))
        (finally ((:shutdown! runtime)))))))
