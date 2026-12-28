(ns com.zihao.agent-runner-server.delivery-test
  (:refer-clojure :exclude [run!])
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [missionary.core :as m]
            [com.zihao.agent-net.interface :as channel]
            [next.jdbc :as jdbc]
            [com.zihao.agent-runner-server.interface :as delivery]
            [com.zihao.agent-runner-server.delivery.service :as service]
            [com.zihao.agent-runner-server.delivery.store :as store]
            [com.zihao.agent-runner-server.server :as server]
            [com.zihao.agent-runner-wire.interface :as wire]
            [com.zihao.agent-session.interface :as session-store]
            [com.zihao.agent-sqlite.interface :as sqlite])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *db* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "delivery-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))]
      (try
        (binding [*db* (session-store/open! (.getPath (io/file dir "server.sqlite")))] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 1 TimeUnit/SECONDS) (throw (ex-info "Expected task progress" {}))))

(defn- run! [task]
  (let [done (promise)]
    {:done done :cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))}))

(defn- result [run]
  (deref (:done run) 1000 [:timeout]))

(defn- make-clock []
  (let [ticks (LinkedBlockingQueue.)]
    {:ticks ticks
     :pause-task #(m/sp (let [resume (m/dfv)] (.add ticks resume) (m/? resume)))}))

(defn- tick! [clock] ((take! (:ticks clock)) nil))

(defn- endpoint []
  (let [calls (LinkedBlockingQueue.)]
    {:calls calls
     :request-task (fn [message]
                     (m/sp
                       (let [reply (m/dfv)]
                         (.add calls (assoc message :reply! reply))
                         (let [value (m/? reply)]
                           (if (instance? Throwable value) (throw value) value)))))}))

(defn- reply! [call response] ((:reply! call) response))

(defn- runner-link!
  "A real com.zihao.agent-runner-server.server link over a recording channel: every outbound message is
   decoded into `frames`. The short attempt deadline keeps an unanswered RPC
   from costing a test five seconds."
  [runners runner-id frames request-timeout-ms]
  (server/connect! runners runner-id
    (channel/encode
      (channel/text (fn [text ok _] (.offer frames (wire/decode text)) (ok nil))
                    (fn []))
      wire/encode)
    {:request-timeout-ms request-timeout-ms}))

(def key-a ["s" 2 3 "same-model-id"])
(def request-a {:session-id "s" :runner-id "r" :workdir "/workspace"
                :call {:id "same-model-id" :name "read_file" :args {"path" "a"}}})
(def raw-result {:kind "succeeded" :output "A" :diff {:old "a" :new "b"}
                 :image {:name "image.webp" :media_type "image/webp" :data_base64 "AQID"}
                 :shell {:id "p" :offset 3 :status "completed" :exit-code 0}})

(defn- payload [value] (.getBytes ^String (wire/encode value) "UTF-8"))

(defn- available! [call bytes]
  (reply! call {:state :result-available :size (alength ^bytes bytes)}))

(defn- upload! [service runner call bytes]
  (:status (service/receive-upload! service runner (get-in call [:query :upload_id])
             (alength ^bytes bytes) (java.io.ByteArrayInputStream. bytes))))

(deftest uploads-queue-per-runner-and-release-before-retry
  (let [a (endpoint) b (endpoint) clock (make-clock)
        service (delivery/delivery-service *db* (atom {"r" a "other" b}) clock)
        issue (fn [runner n]
                (run! ((:execute-task service) (assoc key-a 1 n) (assoc request-a :runner-id runner))))
        bytes (payload raw-result)]
    (try
      (issue "r" 1)
      (available! (take! (:calls a)) bytes)
      (let [first-call (take! (:calls a))]
        (is (= :upload (:op first-call)))
        (reply! first-call {:state :uploading})
        (doseq [n [2 3]]
          (issue "r" n)
          (available! (take! (:calls a)) bytes)
          (is (nil? (.poll (:calls a)))))
        (issue "other" 4)
        (available! (take! (:calls b)) bytes)
        (is (= :upload (:op (take! (:calls b)))))
        (let [inline (issue "r" 5)]
          (reply! (take! (:calls a)) {:state :completed :result raw-result})
          (is (= [:ok raw-result] (result inline))))
        (is (= 404 (upload! service "other" first-call bytes)))
        (is (= 400 (upload! service "r" first-call (byte-array 1))))
        (is (= 404 (upload! service "r" first-call bytes))))
      (let [second-call (take! (:calls a))]
        (is (= [:upload key-a] ((juxt :op :key) second-call)))
        (reply! second-call {:state :busy}))
      (is (= (assoc key-a 1 3) (:key (take! (:calls a)))))
      (tick! clock) ;; inline ACK
      (is (= :ack (:op (take! (:calls a)))))
      (tick! clock)
      (is (= [:poll (assoc key-a 1 1)] ((juxt :op :key) (take! (:calls a)))))
      (finally ((:shutdown! service))))))

(deftest timed-out-upload-reprobes-reconnected-runner-and-backs-off-on-busy
  (let [old (endpoint) new (endpoint) runners (atom {"r" old})
        clock (make-clock) deadlines (make-clock)
        service (delivery/delivery-service *db* runners (assoc clock :upload-timeout-task (:pause-task deadlines)))
        wait (run! ((:execute-task service) key-a request-a)) bytes (payload raw-result)]
    (try
      (available! (take! (:calls old)) bytes)
      (let [expired (take! (:calls old))]
        (reply! expired {:state :uploading})
        (reset! runners {"r" new})
        (tick! deadlines)
        (tick! clock)
        (let [poll (take! (:calls new))]
          (is (= :poll (:op poll)))
          (available! poll bytes))
        (let [busy (take! (:calls new))]
          (is (not= (:query expired) (:query busy)))
          (is (= 404 (upload! service "r" expired bytes)))
          (reply! busy {:state :busy})))
      (tick! clock)
      (is (nil? (.poll (:calls new))))
      (tick! clock)
      (available! (take! (:calls new)) bytes)
      (let [retry (take! (:calls new))]
        ;; HTTP can finish before the control reply.
        (is (= 204 (upload! service "r" retry bytes)))
        (is (= [:ok raw-result] (result wait))))
      (tick! clock)
      (is (= :ack (:op (take! (:calls new)))))
      (finally ((:shutdown! service))))))

(deftest invalid-json-invalid-machine-results-and-conflicting-writes-are-not-receipts
  (let [endpoint (endpoint) clock (make-clock)
        service (delivery/delivery-service *db* (atom {"r" endpoint}) clock)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (doseq [[bytes ticks] [[(.getBytes (str (wire/encode raw-result) "{}") "UTF-8") 1]
                             [(payload {:kind "succeeded"}) 2]]]
        (available! (take! (:calls endpoint)) bytes)
        (is (= 400 (upload! service "r" (take! (:calls endpoint)) bytes)))
        (is (= :pending (:phase (store/load! *db* key-a))))
        (dotimes [_ ticks] (tick! clock)))
      (let [bytes (payload (assoc raw-result :output "late"))]
        (available! (take! (:calls endpoint)) bytes)
        (store/complete! *db* key-a raw-result)
        (is (= 409 (upload! service "r" (take! (:calls endpoint)) bytes)))
        (is (= [:ok raw-result] (result wait))))
      (finally ((:shutdown! service))))))

(deftest failed-commit-does-not-publish-or-ack-and-retry-only-polls
  (let [endpoint (endpoint) clock (make-clock) bytes (payload raw-result)
        service (delivery/delivery-service *db* (atom {"r" endpoint}) clock)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (available! (take! (:calls endpoint)) bytes)
      (jdbc/execute! *db* ["CREATE TRIGGER reject_receipt BEFORE UPDATE ON runner_deliveries
                            BEGIN SELECT RAISE(ABORT, 'write failed'); END"])
      (is (= 503 (upload! service "r" (take! (:calls endpoint)) bytes)))
      (is (not (realized? (:done wait))))
      (jdbc/execute! *db* ["DROP TRIGGER reject_receipt"])
      (tick! clock)
      (reply! (take! (:calls endpoint)) {:state :missing})
      (tick! clock)
      (let [poll (take! (:calls endpoint))]
        (is (= :poll (:op poll)))
        (available! poll bytes))
      (is (= 204 (upload! service "r" (take! (:calls endpoint)) bytes)))
      (is (= [:ok raw-result] (result wait)))
      (finally ((:shutdown! service))))))

(deftest uploaded-result-survives-link-loss-and-restarts-with-only-ack
  (let [old (endpoint) new (endpoint) runners (atom {"r" old}) clock (make-clock)
        service (delivery/delivery-service *db* runners clock)
        wait (run! ((:execute-task service) key-a request-a))
        value (assoc raw-result :output "你好") bytes (payload value)]
    (try
      (available! (take! (:calls old)) bytes)
      (let [call (take! (:calls old))]
        (reset! runners {})
        (reply! call (ex-info "lost control reply" {}))
        (is (= 204 (upload! service "r" call bytes)))
        (is (= [:ok value] (result wait)))
        (is (= 404 (upload! service "r" call bytes)))
        (is (= :ack (:phase (store/load! *db* key-a)))))
      (finally ((:shutdown! service))))
    (reset! runners {"r" new})
    (let [clock (make-clock) resumed (delivery/delivery-service *db* runners clock)]
      (try
        (let [ack (take! (:calls new))]
          (is (= [:ack key-a] ((juxt :op :key) ack)))
          (reply! ack (ex-info "lost ACK" {})))
        (tick! clock)
        (let [ack (take! (:calls new))]
          (is (= :ack (:op ack)))
          (reply! ack {:state :delivered}))
        (is (= [:done value] ((juxt :phase :result) (store/load! *db* key-a))))
        (finally ((:shutdown! resumed)))))))

(deftest delivery-writes-share-the-server-writer-gate
  (store/initialize! *db*)
  (store/accept! *db* key-a request-a)
  (jdbc/execute! *db* ["CREATE TABLE writer_probe (value TEXT NOT NULL)"])
  (jdbc/execute! *db* ["INSERT INTO writer_probe VALUES ('before')"])
  (let [snapshot-read (promise)
        delivery-started (promise)
        delivery-finished (promise)
        session-write
        (future
          (try
            (sqlite/with-write-lock *db*
              (jdbc/with-transaction [tx *db*]
                (jdbc/execute-one! tx ["SELECT value FROM writer_probe"])
                (deliver snapshot-read true)
                ;; A correct delivery writer waits outside this transaction.
                ;; The old ungated writer commits here and invalidates this snapshot.
                @delivery-started
                (deref delivery-finished 250 nil)
                (jdbc/execute! tx ["UPDATE writer_probe SET value = 'after'"])))
            :committed
            (catch Throwable error error)))]
    (is (= true (deref snapshot-read 1000 :timeout)))
    (let [delivery-write
          (future
            (deliver delivery-started true)
            (let [outcome (try
                            (store/complete! *db* key-a raw-result)
                            :committed
                            (catch Throwable error error))]
              (deliver delivery-finished true)
              outcome))]
      (is (= :committed (deref session-write 2000 :timeout)))
      (is (= :committed (deref delivery-write 2000 :timeout)))
      (is (= raw-result (:result (store/load! *db* key-a))))
      (is (= "after" (:writer_probe/value
                       (jdbc/execute-one! *db* ["SELECT value FROM writer_probe"])))))))

(deftest cancelled-wait-keeps-handoff-and-lost-ack-recovers-after-server-restart
  (let [endpoint (endpoint) runners (atom {"r" endpoint}) clock (make-clock)
        service (delivery/delivery-service *db* runners clock)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (let [sent (take! (:calls endpoint))]
        (is (= [:execute key-a] ((juxt :op :key) sent)))
        ((:cancel wait))
        (is (= :error (first (result wait))))
        ;; Cancelling business observation does not cancel the issued request.
        (reply! sent {:state :running})
        (tick! clock)
        (let [poll (take! (:calls endpoint))]
          (is (= [:poll key-a] ((juxt :op :key) poll)))
          (reply! poll {:state :completed :result raw-result})))
      (is (= raw-result (:result (store/load! *db* key-a))))
      ;; Business results are available before ACK and while Runner is offline.
      (reset! runners {})
      (let [again (run! ((:execute-task service) key-a request-a))]
        (is (= [:ok raw-result] (result again))))
      ((:shutdown! service))
      (reset! runners {"r" endpoint})
      (let [clock2 (make-clock) resumed (delivery/delivery-service *db* runners clock2)]
        (try
          (let [ack (take! (:calls endpoint))]
            (is (= [:ack key-a] ((juxt :op :key) ack)))
            ;; Runner applied ACK, but the response was lost.
            (reply! ack (ex-info "Lost ACK response" {})))
          (tick! clock2)
          (let [again (take! (:calls endpoint))]
            (is (= [:ack key-a] ((juxt :op :key) again)))
            (reply! again {:state :delivered}))
          (tick! clock2)
          (is (= [:ok raw-result] (result (run! ((:execute-task resumed) key-a request-a)))))
          (is (= raw-result (:result (store/load! *db* key-a))))
          (is (empty? @(:failures resumed)))
          (finally ((:shutdown! resumed)))))
      ;; A completed handoff does not create background requests at startup.
      (let [finished (delivery/delivery-service *db* runners clock)]
        (try (is (nil? (.poll (:calls endpoint))))
             (finally ((:shutdown! finished)))))
      (finally ((:shutdown! service)) ((:cancel wait))))))

(deftest shared-handoff-releases-the-raw-result-after-ack
  (let [endpoint (endpoint) clock (make-clock)
        service (delivery/delivery-service *db* (atom {"r" endpoint}) clock)
        observe #(run! ((:execute-task service) key-a request-a))]
    (try
      (let [first-wait (observe) second-wait (observe)]
        (reply! (take! (:calls endpoint)) {:state :completed :result raw-result})
        (is (= [:ok raw-result] (result first-wait) (result second-wait))))
      (tick! clock)
      (let [ack (take! (:calls endpoint))]
        (is (= :ack (:op ack)))
        (is (= [:ok raw-result] (result (observe))))
        (reply! ack {:state :delivered}))
      (tick! clock)
      ;; SQLite decodes fresh EDN. Neither the original worker nor a synchronous
      ;; :done replay should leave its raw object cached for the next caller.
      (let [[a b] (repeatedly 2 #(result (observe)))]
        (is (= [:ok raw-result] a b))
        (is (not (identical? raw-result (second a))))
        (is (not (identical? (second a) (second b)))))
      (is (nil? (.poll (:calls endpoint))))
      (finally ((:shutdown! service))))))

(deftest shutdown-during-worker-start-cancels-the-late-handle
  (let [runners (atom {})
        service (delivery/delivery-service *db* runners (make-clock))
        shutdown! (:shutdown! service)]
    (try
      (reset! runners {"r" {:request-task (fn [_] (m/sp (shutdown!) (m/? (m/dfv))))}})
      (is (= :error (first (result (run! ((:execute-task service) key-a request-a))))))
      (is (= :pending (:phase (store/load! *db* key-a))))
      (is (empty? @(:failures service)))
      (finally (shutdown!)))))

(deftest lost-runner-result-continues-the-session-and-is-not-redelivered
  (let [endpoint (endpoint) runners (atom {"r" endpoint}) clock (make-clock)
        service (delivery/delivery-service *db* runners clock)
        next-input (promise)
        session (session-store/start!
                  {:tool-task (delivery/tool-task service (dissoc request-a :call) {})
                   :round-task (fn [journal _]
                                 (m/sp
                                   (if-let [tool (first (filter #(= :tool (:role %)) journal))]
                                     (do (deliver next-input tool)
                                         {:stop-reason "Complete" :text "Checked"})
                                     {:stop-reason "ToolUse" :tool-calls [(:call request-a)]})))})]
    (try
      (is (= :ok (first (result (run! ((:submit! session) "Check state"))))))
      (let [{:keys [key request] :as execute} (take! (:calls endpoint))]
        (is (= :execute (:op execute)))
        (reply! execute {:state :running})
        (tick! clock)
        (let [poll (take! (:calls endpoint))]
          (is (= [:poll key] ((juxt :op :key) poll)))
          (reply! poll {:state :delivered}))
        (let [tool (deref next-input 1000 nil)]
          (is (= (get-in request [:call :id]) (:id tool)))
          (is (some-> (:text tool) (.startsWith "Tool outcome unknown (execution_interrupted):"))))
        (tick! clock)
        (is (nil? (.poll (:calls endpoint))) "no resend or ACK on the live service")
        ((:shutdown! service))
        (let [resumed (delivery/delivery-service *db* runners (make-clock))]
          (try
            (let [[status outcome] (result (run! ((:execute-task resumed) key request)))]
              (is (= :ok status))
              (is (= ["failed" "execution_interrupted" false] ((juxt :kind :code :retryable) outcome))))
            (is (nil? (.poll (:calls endpoint))) "no resend or ACK, even after recovery")
            (finally ((:shutdown! resumed))))))
      (finally ((:shutdown! session)) ((:shutdown! service))))))

(deftest runner-rejection-retains-diagnostics-without-fabricating-a-result
  (let [endpoint (endpoint) service (delivery/delivery-service *db* (atom {"r" endpoint}) (make-clock))
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (reply! (take! (:calls endpoint)) {:state :rejected :error {:code "execution_key_conflict"}})
      (let [[status error] (result wait)]
        (is (= :error status))
        (is (= {:code :runner_protocol :operation :execute :runner-code "execution_key_conflict"}
               (select-keys (ex-data error) [:code :operation :runner-code]))))
      (is (nil? (:result (store/load! *db* key-a))))
      (finally ((:shutdown! service)) ((:cancel wait))))))

(deftest runner-execute-rejection-is-a-durable-tool-failure-without-ack
  (let [endpoint (endpoint) clock (make-clock)
        service (delivery/delivery-service *db* (atom {"r" endpoint}) clock)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (reply! (take! (:calls endpoint)) {:state :rejected :error {:code "invalid_execution_request"}})
      (let [[status outcome] (result wait)]
        (is (= :ok status))
        (is (= ["failed" "runner_rejected" false] ((juxt :kind :code :retryable) outcome)))
        (is (= {:phase :done :result outcome} (select-keys (store/load! *db* key-a) [:phase :result]))))
      (tick! clock)
      (is (nil? (.poll (:calls endpoint))))
      (finally ((:shutdown! service)) ((:cancel wait))))))

(deftest offline-undispatched-cancellation-does-not-create-a-recoverable-job
  (let [runners (atom {}) clock (make-clock) service (delivery/delivery-service *db* runners clock)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (take! (:ticks clock))
      ((:cancel wait))
      (is (= :error (first (result wait))))
      ((:shutdown! service))
      (let [endpoint (endpoint) resumed (delivery/delivery-service *db* (atom {"r" endpoint}) clock)]
        (try
          (is (nil? (.poll (:calls endpoint))))
          ;; There is no old request binding left behind by the cancelled wait.
          (let [changed (assoc request-a :workdir "/other")
                next (run! ((:execute-task resumed) key-a changed))]
            (is (= changed (:request (take! (:calls endpoint)))))
            ((:cancel next)))
          (finally ((:shutdown! resumed)))))
      (finally ((:shutdown! service)) ((:cancel wait))))))

(deftest retries-keep-key-and-same-key-cannot-change-request
  (let [endpoint (endpoint) clock (make-clock) service (delivery/delivery-service *db* (atom {"r" endpoint}) clock)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      (reply! (take! (:calls endpoint)) (ex-info "Connection lost" {}))
      (tick! clock)
      (let [poll (take! (:calls endpoint))]
        (is (= [:poll key-a] ((juxt :op :key) poll)))
        (reply! poll {:state :missing}))
      (tick! clock)
      (let [retry (take! (:calls endpoint))]
        (is (= [:execute key-a request-a] ((juxt :op :key :request) retry)))
        (let [[status error] (result (run! ((:execute-task service) key-a (assoc request-a :workdir "/wrong"))))]
          (is (= :error status))
          (is (= :execution_key_conflict (:code (ex-data error)))))
        (let [failed {:kind "failed" :code "execution_interrupted" :message "Unknown effects" :retryable false}]
          (reply! retry {:state :completed :result failed})
          (is (= [:ok failed] (result wait)))
          (is (= :execution_interrupted
                 (try (delivery/machine-value failed)
                      (catch Exception error (:code (ex-data error))))))))
      (finally ((:shutdown! service)) ((:cancel wait))))))

(deftest named-server-tools-receive-the-durable-round-identity
  ;; A Server tool answers for one durable round\/tool, so the host must be able
  ;; to name it without a Runner link or a delivery row being involved.
  (let [received (atom nil)
        call {:id "ask-1" :name "ask_user_question" :args {"question" "Which?"}}
        task ((delivery/tool-task nil nil {"ask_user_question"
                                           (fn [context call]
                                             (reset! received {:context context :call call})
                                             (m/sp "answered"))})
              {:turn 3 :round 1} call)]
    (is (= [:ok "answered"] (result (run! task))))
    (is (= {:turn 3 :round 1} (:context @received)))
    (is (= call (:call @received)))))

(deftest an-rpc-timeout-retires-the-link-and-the-retry-probes-before-re-executing
  ;; A slow reply must neither wedge a waiter nor become a second execution. The
  ;; deadline retires the link; the durable retry probes the Runner first and
  ;; only re-executes on an explicit :missing.
  (let [runners (atom {}) clock (make-clock) service (delivery/delivery-service *db* runners clock)
        frames (LinkedBlockingQueue.)
        link (runner-link! runners "r" frames 40)
        wait (run! ((:execute-task service) key-a request-a))]
    (try
      ;; No reply ever arrives. Taking the delivery's pause is the ordering
      ;; point: the link has retired itself before the retry is attempted.
      (let [sent (take! frames)
            resume (take! (:ticks clock))]
        (is (= [:execute key-a] ((juxt :op :key) sent)))
        (is (nil? (get @runners "r"))
            "a timed-out attempt retires its link instead of leaving it wedged")
        (is (not (realized? (:done wait))) "a lost attempt is not a lost execution")

        ;; The Runner returns on a fresh socket.
        (let [frames2 (LinkedBlockingQueue.)
              link2 (runner-link! runners "r" frames2 200)]
          (try
            (resume nil)
            (let [probe (take! frames2)]
              (is (= [:poll key-a] ((juxt :op :key) probe))
                  "an attempt that may have landed is probed, not repeated")
              (is (not (contains? probe :request)) "a probe carries no request")
              ((:receive! link2) {:op :reply :request-id (:request-id probe)
                                  :response {:state :missing}}))
            (tick! clock)
            (let [retry (take! frames2)]
              (is (= [:execute key-a] ((juxt :op :key) retry))
                  "the durable key, not the transport attempt, identifies the work")
              (is (= (:request sent) (:request retry))
                  "the retry repeats the request the first attempt was accepted with")
              (is (not= (:request-id sent) (:request-id retry)))
              ((:receive! link2) {:op :reply :request-id (:request-id retry)
                                  :response {:state :completed :result raw-result}}))
            (finally ((:cancel! link2))))))
      (is (= [:ok raw-result] (result wait)))
      (is (= raw-result (:result (store/load! *db* key-a))))
      (is (empty? @(:failures service)))
      (finally ((:cancel! link)) ((:shutdown! service)) ((:cancel wait))))))
