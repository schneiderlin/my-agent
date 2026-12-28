(ns com.zihao.agent-session.summary-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-session.store :as store])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *path* nil)
(def ^:dynamic *db* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "session-summary-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))
          path (.getPath (io/file dir "sessions.sqlite"))]
      (try
        (binding [*path* path *db* (store/open! path)] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(def metadata {:user-id "u" :agent-id "agent" :runner-id "runner" :workdir "/workspace"})

(defn- await! [p]
  (let [value (deref p 3000 ::timeout)]
    (when (= ::timeout value) (throw (ex-info "Expected progress" {})))
    value))

(defn- await-task [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    (try (await! done) (finally (cancel)))))

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 3 TimeUnit/SECONDS) (throw (ex-info "Expected update" {}))))

(defn- observe! [service user-id]
  (let [values (LinkedBlockingQueue.)]
    {:values values
     :cancel! ((m/reduce (fn [_ value] (.offer values value)) nil
                 ((:index-signal-for service) user-id))
               (fn [_]) #(.offer values %))}))

(defn- error-code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))

(deftest summaries-have-explicit-ownership-and-immutable-directory-binding
  (is (= :user_required (error-code #(store/create! *db* "missing" {}))))
  (store/create! *db* "s" metadata {:clock (constantly 100)})
  (store/create! *db* "other" (assoc metadata :user-id "v" :runner-id "another"))
  (let [row (get (store/summaries *db* "u") "s")]
    (is (= {:id "s" :title nil :created-at 100 :activity-at 100 :status :waiting
            :tags [] :handle "thread" :waiting-for-answer? false
            :stopping? false :agent-id "agent" :model-id nil :model-label nil
            :runner-id "runner" :workdir "/workspace"
            :parent-session-id nil :archived? false :forked? false} row))
    (is (= #{"s"} (set (keys (store/summaries *db* "u")))))
    (is (= #{"other"} (set (keys (store/summaries *db* "v")))))
    (is (= :session_not_found
           (error-code #(store/update-summary! *db* "v" "s" {:title "No"} {}))))
    (is (= :session_not_found
           (error-code #(store/create! *db* "s" (assoc metadata :user-id "v")))))
    (doseq [patch [{:runner-id "another"} {:workdir "/elsewhere"}]]
      (is (= :session_binding_conflict
             (error-code #(store/create! *db* "s" (merge metadata patch))))))
    (is (= row (get (store/summaries *db* "u") "s"))))
  ;; Index reads never decode execution storage.
  (jdbc/execute! *db* ["UPDATE sessions SET control_edn = 'invalid ['"])
  (is (= #{"s"} (set (keys (store/summaries *db* "u"))))))

(defn- park! [id]
  (doseq [event [{:kind :turn/started :turn 0 :messages []}
                 {:kind :round/started :turn 0 :round 0}
                 {:kind :round/completed :turn 0 :round 0
                  :result {:content [] :tool-calls [{:id "q" :name "ask_user_question" :args {}}]}}]]
    (sessions/commit! *db* id event)))

(deftest answer-committed-outside-the-runtime-updates-live-index
  (let [service (sessions/service *db* (fn [_ _] {}))]
    (try
      ((:create! service) "lesson" metadata)
      (park! "lesson")
      (let [{:keys [values cancel!]} (observe! service "u")]
        (try
          (is (= {:status :running :waiting-for-answer? true}
                 (select-keys (get-in (take! values) [:sessions "lesson"]) [:status :waiting-for-answer?])))
          (sessions/commit! *db* "lesson" {:kind :tool/completed :turn 0 :round 0 :id "q" :output "answer"})
          (is (false? (get-in (take! values) [:sessions "lesson" :waiting-for-answer?])))
          (let [state (:state (store/load-session *db* "lesson"))]
            (is (= :running (:status state) (get-in state [:turns 0 :status]))))
          (finally (cancel!))))
      (finally ((:shutdown! service))))))

(deftest legacy-parked-work-and-private-chat-on-reopen
  (doseq [kind [:server :sandbox :native :private :conversation]]
    (store/create! *db* (name kind)
      (assoc metadata :hidden? (= :private kind) :config {:collaboration {:kind kind :bot "bot"}})))
  (park! "server")
  (park! "native")
  (is (= "bot" (get-in (store/summaries *db* "u") ["sandbox" :bot-id])))
  (doseq [[id row] (store/summaries *db* "u")]
    (jdbc/execute! *db* ["UPDATE session_summaries SET summary_edn=? WHERE id=?"
                         (pr-str (dissoc row :waiting-for-answer? :bot-id :tags)) id]))
  (let [db (store/open! *path*) rows (store/summaries db "u")]
    (is (= #{"server" "sandbox" "native"} (set (keep (fn [[id row]] (when (= "bot" (:bot-id row)) id)) rows))))
    (is (true? (get-in rows ["private" :hidden?])))
    (is (true? (get-in rows ["server" :waiting-for-answer?])))
    (store/commit! db "server" {:kind :loop/ended :status :failed})
    (store/commit! db "native" {:kind :turn/cancelled :turn 0 :turn-state {:status :cancelled}})
    (is (every? (comp false? :waiting-for-answer?) (vals (store/summaries (store/open! *path*) "u"))))))

(deftest accepted-input-and-ownership-survive-reopening
  (store/create! *db* "s" metadata {:clock (constantly 100)})
  (store/commit! *db* "s" {:kind :input/queued :messages [{:text "Already accepted"}]})
  (let [saved (store/load-session *db* "s")
        reopened (store/open! *path*)]
    (is (= saved (store/load-session reopened "s")))
    (is (= 100 (get-in (store/summaries reopened "u") ["s" :created-at])))
    (is (= {} (store/summaries reopened "other-user")))))

(deftest execution-and-organization-have-distinct-activity-boundaries
  (let [clock (atom 100) changes (atom [])
        options {:clock #(deref clock) :changed! #(swap! changes conj [%1 %2])}]
    (store/create! *db* "s" metadata options)
    (is (= [["u" {"s" (get (store/summaries *db* "u") "s")}]] @changes))
    (reset! changes [])
    (reset! clock 110)
    (store/update-summary! *db* "u" "s" {:title "Title" :archived? true} options)
    (store/update-summary! *db* "u" "s" {:title nil} options)
    (is (= [["u" {"s" {:title "Title" :archived? true}}] ["u" {"s" {:title nil}}]] @changes))
    (is (= 100 (get-in (store/summaries *db* "u") ["s" :activity-at])))
    (let [p (store/session *db* "s" options) commit! (:commit! p)]
      (commit! {:kind :input/queued :messages [{:text "Run"}] :accepted-input? true}
        {:pending-inputs [{:text "Run"}]})
      (is (= 110 (get-in (store/summaries *db* "u") ["s" :activity-at])))
      (reset! clock 120)
      (commit! {:kind :turn/started :turn 0 :messages [{:text "Run"}]} {})
      (commit! {:kind :round/started :turn 0 :round 0} {})
      (commit! {:kind :round/event} {:text "Preview"})
      (is (= 110 (get-in (store/summaries *db* "u") ["s" :activity-at])))
      (commit! {:kind :round/completed :turn 0 :round 0
                :result {:text "Done" :content [] :tool-calls [{:id "tool"}]}} {})
      (is (= 120 (get-in (store/summaries *db* "u") ["s" :activity-at])))
      (reset! clock 130)
      (commit! {:kind :tool/completed :turn 0 :round 0 :id "tool" :output "Result"} {})
      (is (= 130 (get-in (store/summaries *db* "u") ["s" :activity-at])))
      (reset! clock 140)
      (commit! {:kind :input/queued :messages [] :stopping? true} {:stopping? true})
      (is (= 130 (get-in (store/summaries *db* "u") ["s" :activity-at])))
      (is (true? (get-in (store/summaries *db* "u") ["s" :stopping?])))
      (commit! {:kind :loop/ended :status :stopped} {})
      (is (= 140 (get-in (store/summaries *db* "u") ["s" :activity-at])))
      (is (true? (get-in (store/summaries *db* "u") ["s" :archived?])))
      (is (false? (get-in (store/summaries *db* "u") ["s" :stopping?]))))))

(deftest summary-failure-rolls-back-event-and-publishes-nothing
  (store/create! *db* "s" metadata)
  (let [changes (atom []) before (store/load-session *db* "s")
        summaries (store/summaries *db* "u")]
    (jdbc/execute! *db* ["CREATE TRIGGER reject_summary BEFORE UPDATE ON session_summaries
                         BEGIN SELECT RAISE(ABORT, 'disk failed'); END"])
    (is (thrown? Exception
          (store/commit! *db* "s" {:kind :turn/started :turn 0 :messages []}
            {:changed! #(swap! changes conj [%1 %2])})))
    (is (= before (store/load-session *db* "s")))
    (is (= summaries (store/summaries *db* "u")))
    (is (empty? @changes))))

(deftest only-committed-values-are-visible-to-notification-consumers
  (store/create! *db* "s" metadata)
  (let [observed (atom nil)]
    (store/commit! *db* "s" {:kind :turn/started :turn 0 :messages []}
      {:changed! (fn [user patch]
                   (reset! observed [user patch (store/load-session *db* "s")
                                     (store/summaries *db* "u")]))})
    (is (= ["u" {"s" {:status :running}}] (take 2 @observed)))
    (is (= :running (get-in @observed [2 :state :status])))
    (is (= :running (get-in @observed [3 "s" :status])))))

(deftest delete-checks-pending-and-status-and-rejects-late-writes-and-id-reuse
  (doseq [status [:waiting :stopped :cancelled :failed :running]
          pending? [false true]]
    (let [id (str (name status) pending?)
          changes (atom []) options {:changed! #(swap! changes conj [%1 %2])}]
      (store/create! *db* id metadata)
      (case status
        :waiting nil
        :running (store/commit! *db* id {:kind :turn/started :turn 0 :messages []})
        (store/commit! *db* id {:kind :loop/ended :status status}))
      (when pending?
        (store/commit! *db* id {:kind :input/queued :messages [{:text "Queued"}]}))
      (let [saved (store/load-session *db* id)]
        (if (or pending? (= :running status))
          (do
            (is (= :session_busy (error-code #(store/delete! *db* "u" id options))))
            (is (= saved (store/load-session *db* id))))
          (do
            (is (= :session_not_found (error-code #(store/delete! *db* "v" id options))))
            (store/delete! *db* "u" id options)
            (is (nil? (store/load-session *db* id)))
            (is (not (contains? (store/summaries *db* "u") id)))
            (is (= [["u" {id nil}]] @changes))
            (is (= :session_deleted
                   (error-code #(store/commit! *db* id {:kind :input/queued :messages []} options))))
            (is (= :session_deleted (error-code #(store/create! *db* id metadata))))))))))

(deftest facade-index-organization-and-delete-do-not-load-idle-sessions
  (let [loads (atom [])
        service (sessions/service *path* (fn [id _] (swap! loads conj id) {}))]
    (try
      (is (nil? ((:session-for! service) "s")))
      ((:create! service) "s" metadata)
      ((:archive! service) "u" "s" true)
      (let [reader (observe! service "u")]
        (try
          (is (true? (get-in (take! (:values reader)) [:sessions "s" :archived?])))
          ((:rename! service) "u" "s" "Title")
          (is (= {:kind :delta :sessions {"s" {:title "Title"}}} (take! (:values reader))))
          ((:rename! service) "u" "s" nil)
          (is (= {:kind :delta :sessions {"s" {:title nil}}} (take! (:values reader))))
          ((:delete! service) "u" "s")
          (is (= {:kind :delta :sessions {"s" nil}} (take! (:values reader))))
          (is (nil? ((:session-for! service) "s")))
          (is (empty? @loads))
          (finally ((:cancel! reader)))))
      (finally ((:shutdown! service))))))

(defn- blocked-model-options [models]
  {:round-task (fn [_ _] (m/sp (.offer models true) (m/? (m/dfv))))
   :tool-task (fn [_ _] (m/sp "Unused"))})

(deftest submit-winning-commit-forces-concurrent-delete-to-reject
  (let [entered (promise) release (promise) block? (atom false) models (LinkedBlockingQueue.)
        service (sessions/service *path* (fn [_ _] (blocked-model-options models))
                  {:clock (fn [] (when @block? (deliver entered true) (await! release)) 100)})]
    (try
      ((:create! service) "s" metadata)
      (let [runtime ((:session-for! service) "s")]
        (reset! block? true)
        (let [sending (future (await-task ((:submit! runtime) "Run")))]
          (await! entered)
          (let [deleting (future (error-code #((:delete! service) "u" "s")))]
            (deliver release true)
            (is (= [:ok :accepted] (await! sending)))
            (is (= :session_busy (await! deleting)))))
        ((:cancel! runtime))
        (await-task (:result runtime))
        ((:delete! service) "u" "s")
        (is (nil? ((:session-for! service) "s"))))
      (finally (deliver release true) ((:shutdown! service))))))

(deftest deletion-winning-before-input-commit-rejects-submit-and-stops-runtime
  (let [entered (promise) release (promise) models (LinkedBlockingQueue.)
        service (sessions/service *path* (fn [_ _] (blocked-model-options models)))
        commit! store/commit!]
    (try
      ((:create! service) "s" metadata)
      (let [runtime ((:session-for! service) "s")]
        ;; Hold only the synchronous input commit boundary; deletion remains free
        ;; to judge the previous durable waiting state and win the race.
        (with-redefs [store/commit! (fn [db id event options]
                                  (when (and (= :input/queued (:kind event)) (:accepted-input? event))
                                    (deliver entered true) (await! release))
                                  (commit! db id event options))]
          (let [sending (future (await-task ((:submit! runtime) "Too late")))]
            (await! entered)
            ((:delete! service) "u" "s")
            (deliver release true)
            (is (= :error (first (await! sending))))))
        (is (= :error (first (await-task (:result runtime)))))
        (is (.isEmpty models))
        (is (nil? ((:session-for! service) "s")))
        (is (= {} (store/summaries *db* "u"))))
      (finally (deliver release true) ((:shutdown! service))))))

(deftest administrator-reads-span-owners-without-loosening-ownership
  (store/create! *db* "mine" metadata {:clock (constantly 100)})
  (store/create! *db* "theirs" (assoc metadata :user-id "v" :runner-id "another")
                 {:clock (constantly 200)})
  (store/update-summary! *db* "v" "theirs" {:title "Other work"} {})
  (let [rows (store/all-summaries *db*)]
    ;; The administrator read reports every owner and never loses the owner.
    (is (= {"mine" "u" "theirs" "v"}
           (into {} (map (juxt :id :user-id)) rows)))
    (is (= "Other work" (:title (some #(when (= "theirs" (:id %)) %) rows)))))
  ;; The user-scoped reads keep their ownership predicate.
  (is (= #{"mine"} (set (keys (store/summaries *db* "u")))))
  (is (= :session_not_found
         (error-code #(store/metadata-for *db* "u" "theirs"))))
  ;; The administrator read resolves the session's own owner.
  (let [{:keys [user-id metadata summary]} (store/metadata-for-any *db* "theirs")]
    (is (= "v" user-id))
    (is (= "another" (get-in metadata [:binding :runner-id])))
    (is (= "Other work" (:title summary))))
  ;; Unknown ids stay a 404 for the administrator read as well.
  (is (= :session_not_found (error-code #(store/metadata-for-any *db* "missing")))))

(deftest a-generated-title-only-lands-while-the-thread-is-unnamed
  (store/create! *db* "s" metadata)
  (let [changes (atom []) options {:changed! #(swap! changes conj [%1 %2])}]
    (is (true? (store/replace-title-if! *db* "u" "s" nil "Generated" options)))
    (is (= "Generated" (:title (get (store/summaries *db* "u") "s"))))
    (is (= [["u" {"s" {:title "Generated"}}]] @changes)
        "the write publishes one index delta, like any other summary change")
    (reset! changes [])
    ;; A user rename during the model call wins: the late result is a no-op.
    (store/update-summary! *db* "u" "s" {:title "Manual"} options)
    (is (false? (store/replace-title-if! *db* "u" "s" nil "Late" options)))
    (is (= "Manual" (:title (get (store/summaries *db* "u") "s"))))
    (is (= [["u" {"s" {:title "Manual"}}]] @changes))
    (testing "the compare is the whole guard, so an expected title that still holds writes"
      (is (true? (store/replace-title-if! *db* "u" "s" "Manual" "Regenerated" options)))
      (is (= "Regenerated" (:title (get (store/summaries *db* "u") "s")))))
    (testing "ownership and blank titles keep their usual rejections"
      (is (= :session_not_found
             (error-code #(store/replace-title-if! *db* "v" "s" nil "Theirs" options))))
      (is (= :invalid_title
             (error-code #(store/replace-title-if! *db* "u" "s" nil "  " options)))))))

(deftest progress-reads-the-first-turn-without-reading-the-conversation
  (store/create! *db* "s" metadata)
  (is (= {:user-id "u" :control {:turn 0 :round 0 :active? false}
          :turn-count 0 :first-turn nil}
         (select-keys (store/read-progress *db* "s")
                      [:user-id :control :turn-count :first-turn])))
  (is (nil? (get-in (store/read-progress *db* "s") [:summary :title])))
  (store/commit! *db* "s" {:kind :input/queued :messages [{:text "Run"}]})
  (store/commit! *db* "s" {:kind :turn/started :turn 0 :messages [{:text "Run"}]})
  (store/commit! *db* "s" {:kind :round/started :turn 0 :round 0})
  (store/commit! *db* "s" {:kind :round/completed :turn 0 :round 0
                           :result {:text "First" :content [] :tool-calls []}})
  (store/commit! *db* "s" {:kind :round/started :turn 0 :round 1})
  (let [progress (store/read-progress *db* "s")]
    (is (= {:turn 0 :round 1 :active? true} (:control progress)))
    (is (= 1 (:turn-count progress)))
    (is (= {:number 0 :status :running :responses 1} (:first-turn progress))
        "a started Round is not an accepted model response")
    (is (= #{:user-id :summary :control :turn-count :first-turn} (set (keys progress)))
        "the read stops at the execution head: no journal, text or tool output"))
  (store/commit! *db* "s" {:kind :round/completed :turn 0 :round 1
                           :result {:text "Second" :content [] :tool-calls []}})
  (store/commit! *db* "s" {:kind :turn/completed :turn 0 :round 1 :answer "Second"})
  (is (= {:number 0 :status :completed :responses 2}
         (:first-turn (store/read-progress *db* "s"))))
  (testing "an unknown Thread is nil, not an error"
    (is (nil? (store/read-progress *db* "missing")))))
