(ns my-agent-runner.kernels-test
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.kernels :as kernels]
            [my-agent-runner.kernel-socket :as socket]
            [jolt.http.net :as net]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.protocol :as protocol]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.locks :as locks]))

(def executable (atom nil))
(defn- until [f]
  (let [deadline (+ (System/nanoTime) 5000000000)]
    (loop [] (if-let [value (f)] value
               (if (> (System/nanoTime) deadline) (throw (ex-info "Timed out" {}))
                   (do (Thread/sleep 10) (recur)))))))
(defn- with-kernels [f]
  (let [dir (str (fs/create-temp-dir {:prefix "runner-kernels-"}))
        events (atom []) transport (atom nil)
        rt (kernels/runtime {:data-dir dir :executable @executable
                             :transport transport :process-registry (processes/registry)})
        connection {:send-kernel! #(swap! events conj %)}]
    (reset! transport connection)
    (try (f dir rt events connection)
         (finally (kernels/shutdown! rt) (processes/shutdown! (:process-registry rt)) (fs/delete-tree dir)))))
(defn- request [dir n generation batch ordinal size code]
  {:seq n :thread-id "thread" :turn-id "turn" :workdir dir
   :execution {:generation generation :batch-id batch :ordinal ordinal :batch-size size}
   :tool {:kind :clojure-eval :code code}})
(defn- cell! [rt dir n code]
  (kernels/enqueue! rt (request dir n "g" (str "b" n) 0 1 code) false))
(defn- result [p] (deref p 10000 {:kind "timeout"}))

(deftest v2-does-not-advertise-legacy-kernel-execution
  (is (thrown? Exception
               (protocol/request {:session-id "s" :workdir "/tmp"
                                  :call {:name "clojure_eval" :id "c" :args {:code "(+ 1 2)"}}}))))

(deftest reverse-arrival-ordinary-error-and-settle-gap
  (with-kernels
    (fn [dir rt _ _]
      (let [later (kernels/enqueue! rt (request dir 3 "g" "b" 2 3 "(inc x)") false)
            error (kernels/enqueue! rt (request dir 2 "g" "b" 1 3 "(throw (ex-info \"ordinary\" {}))") false)
            first (kernels/enqueue! rt (request dir 1 "g" "b" 0 3 "(do (def x 41) x)") false)]
        (is (= "41\n" (:output (result first))))
        (is (= "failed" (:kind (result error))))
        (is (= "42\n" (:output (result later)))))
      (let [later (kernels/enqueue! rt (request dir 5 "g" "next" 1 2 "x") false)
            skipped (kernels/enqueue! rt (request dir 4 "g" "next" 0 2 "(def x 999)") true)]
        (is (= "failed" (:kind (result skipped))))
        (is (= "41\n" (:output (result later))))))))

(deftest interrupt-preserves-heap-restart-cancels-queue-and-fences-old-token
  (with-kernels
    (fn [dir rt _ _]
      (let [initial (result (cell! rt dir 1 "(do (def retained 7) retained)"))]
        (is (= "7\n" (:output initial)) (pr-str initial)))
      (let [sleeping (kernels/enqueue! rt (request dir 2 "g" "two" 0 2 "(Thread/sleep 30000)") false)
            queued (kernels/enqueue! rt (request dir 3 "g" "two" 1 2 "retained") false)]
        (until #(= "2" (:active-cell-id (first (kernels/snapshot rt)))))
        (kernels/control! rt {:control_id "stop" :thread_id "thread" :generation "g" :action "interrupt" :cell_id "wrong"})
        (is (not (realized? sleeping)))
        (kernels/control! rt {:control_id "stop2" :thread_id "thread" :generation "g" :action "interrupt" :cell_id "2"})
        (is (= "failed" (:kind (result sleeping))))
        (is (= "7\n" (:output (result queued)))))
      (let [sleeping (kernels/enqueue! rt (request dir 4 "g" "four" 0 2 "(Thread/sleep 30000)") false)
            queued (kernels/enqueue! rt (request dir 5 "g" "four" 1 2 "(spit \"should-not-exist\" \"bad\")") false)]
        (until #(= "4" (:active-cell-id (first (kernels/snapshot rt)))))
        (kernels/control! rt {:control_id "restart" :thread_id "thread" :generation "g" :action "restart"})
        (is (= "restarted" (get-in (result sleeping) [:kernel :error_code])))
        (is (= "restarted" (get-in (result queued) [:kernel :error_code])))
        (is (not (fs/exists? (fs/path dir "should-not-exist"))))
        (is (= "generation_cancelled" (get-in (result (cell! rt dir 6 "1")) [:kernel :error_code])))
        (is (= "8\n" (:output (result (kernels/enqueue! rt (request dir 7 "g2" "new" 0 1 "8") false)))))
        (kernels/control! rt {:control_id "restart-again" :thread_id "thread" :generation "g" :action "restart"})
        (is (= "8\n" (:output (result (kernels/enqueue! rt (request dir 8 "g2" "new2" 0 1 "8") false)))))))))

(deftest host-edit-identity-server-replies-and-process-completion
  (with-kernels
    (fn [dir rt events connection]
      (spit (str (fs/path dir "target")) "before")
      (let [edited (result (cell! rt dir 1 "(agent.files/edit! {:path \"target\" :old-str \"before\" :new-str \"after\"})"))]
        (is (= "succeeded" (:kind edited)))
        ;; The cell value is the change summary; no file content, no diff attachment.
        (is (str/includes? (:output edited) ":changed? true")))
      (is (= "after" (slurp (str (fs/path dir "target")))))
      (let [p (cell! rt dir 2 "(agent.web/search {:query \"query\"})")
            message (until #(some :kernel_host @events))]
        (kernels/host-reply! rt {:send-kernel! identity} (assoc message :result {:kind "ok" :value {:bad true}}))
        (is (not (realized? p)))
        (kernels/host-reply! rt connection (assoc message :result {:kind "ok" :value {:hits [1 2]}}))
        (is (= "{:hits [1 2]}\n" (:output (result p)))))
      (is (= "succeeded" (:kind (result (cell! rt dir 3 "(def proc (agent.process/start! {:command \"printf done\"})) (agent.process/wait! {:id (:id proc) :timeout-ms 5000})")))))
      (let [completion (until #(some :kernel_process @events))]
        (is (= "done" (:tail completion)))
        (is (= "3" (:cell_id completion)))
        (is (= 0 (:exit_code completion))))
      (result (cell! rt dir 4 "(future (Thread/sleep 100) (try (agent.files/edit! {:path \"target\" :old-str \"after\" :new-str \"late\"}) (catch Exception _ nil))) :returned"))
      (result (cell! rt dir 5 "(Thread/sleep 200) :after"))
      (is (= "after" (slurp (str (fs/path dir "target"))))))))

(deftest compaction-host-requests-keep-the-kernel-heap-and-origin
  (with-kernels
    (fn [dir rt events connection]
      (is (= "succeeded" (:kind (result (cell! rt dir 1 "(def retained 41)")))))
      (doseq [[n code operation instructions]
              [[2 "(agent.compact/status)" "status" nil]
               [3 "(agent.compact/request! {:instructions \"keep constraints\"})" "request" "keep constraints"]]]
        (reset! events [])
        (let [cell (cell! rt dir n code)
              envelope (until #(some :kernel_host @events))]
          (is (= (str n) (:cell_id envelope)))
          (is (= "g" (:generation envelope)))
          (is (= {:kind "compact" :operation operation :instructions instructions}
                 (:request envelope)))
          (kernels/host-reply! rt connection
                               (assoc envelope :result {:kind "ok" :value {:status "scheduled"}}))
          (is (= "succeeded" (:kind (result cell))))))
      (is (= "42\n" (:output (result (cell! rt dir 4 "(inc retained)"))))))))

(deftest runner-restart-token-never-recreates-heap
  (let [dir (str (fs/create-temp-dir {:prefix "runner-token-"}))
        opts {:data-dir dir :executable @executable :transport (atom nil) :process-registry (processes/registry)}
        first (kernels/runtime opts)]
    (try
      (is (= "1\n" (:output (result (cell! first dir 1 "1")))))
      (kernels/shutdown! first)
      (let [second (kernels/runtime opts)]
        (try
          (is (= "generation_cancelled" (get-in (result (cell! second dir 2 "2")) [:kernel :error_code])))
          (finally (kernels/shutdown! second))))
      (finally (kernels/shutdown! first) (processes/shutdown! (:process-registry opts)) (fs/delete-tree dir)))))

(deftest settle-does-not-start-a-kernel-and-next-batch-still-runs
  (with-kernels
    (fn [dir rt events _]
      (result (kernels/enqueue! rt (request dir 1 "g" "skipped" 0 1 "(spit \"bad\" \"bad\")") true))
      (is (= :not-created (:status (first (kernels/snapshot rt)))))
      (is (nil? (:pid (first (kernels/snapshot rt)))))
      (is (empty? @events))
      (is (= "2\n" (:output (result (cell! rt dir 2 "2")))))
      (is (not (fs/exists? (fs/path dir "bad")))))))

(deftest execution-ledger-recovers-eval-as-loss-without-reexecution
  (let [dir (str (fs/create-temp-dir {:prefix "kernel-ledger-"}))]
    (with-redefs [locks/runner-lock-path (constantly (str (fs/path dir "runner.lock")))]
      (try
        (let [store (records/open (records/ledger-path dir "runner") "runner")]
          (records/accept! store ["s" 1 0 "c"] (request dir 1 "lost" "batch" 0 1 "(spit \"never\" \"run\")"))
          (records/close! store))
        (let [rt (runtime/start! {:data-dir dir :runner-id "runner" :interval-ms 20
                                  :kernel-config {:executable @executable}})]
          (try
            (let [recovered (:result (first (runtime/pending-results rt)))]
              (is (= "execution_interrupted" (:code recovered)))
              (is (nil? (:kernels rt)))
              (is (not (fs/exists? (fs/path dir "never")))))
            (finally (runtime/stop! rt))))
        (finally (fs/delete-tree dir))))))

(deftest kernel-crash-cancels-old-generation-without-replay
  (with-kernels
    (fn [dir rt _ _]
      (let [later (kernels/enqueue! rt (request dir 2 "g" "crash" 1 2 "(spit \"not-replayed\" \"bad\")") false)
            crashing (kernels/enqueue! rt (request dir 1 "g" "crash" 0 2 "(System/exit 17)") false)]
        (is (= "kernel_lost" (get-in (result crashing) [:kernel :error_code])))
        (is (= "kernel_lost" (get-in (result later) [:kernel :error_code])))
        (is (not (fs/exists? (fs/path dir "not-replayed")))))
      (is (= "generation_cancelled" (get-in (result (cell! rt dir 3 "3")) [:kernel :error_code]))))))

(deftest restart-terminates-an-uncooperative-cell-before-new-heap
  (with-kernels
    (fn [dir rt _ _]
      (let [spinning (cell! rt dir 1 "(loop [] (recur))")]
        (until #(= "1" (:active-cell-id (first (kernels/snapshot rt)))))
        (kernels/control! rt {:control_id "cpu-restart" :thread_id "thread" :generation "g" :action "restart"})
        (is (= "restarted" (get-in (result spinning) [:kernel :error_code])))
        (is (= "9\n" (:output (result (kernels/enqueue! rt (request dir 2 "fresh" "next" 0 1 "9") false)))))))))

(deftest stale-restart-generation-mismatch-and-duplicate-control-are-fenced
  (with-kernels
    (fn [dir rt events _]
      (is (= "1\n" (:output (result (cell! rt dir 1 "(do (def heap 1) heap)")))))
      (let [rejected (result (kernels/enqueue! rt (request dir 2 "wrong" "wrong-batch" 0 1 "999") false))]
        (is (= "wrong" (get-in rejected [:kernel :generation])))
        (is (= "rejected" (get-in rejected [:kernel :status]))))
      (let [sleeping (cell! rt dir 3 "(do (Thread/sleep 100) heap)")
            entry (get-in @(:state rt) [:threads "thread"])]
        (until #(= "3" (:active-cell-id (first (kernels/snapshot rt)))))
        (kernels/receive! rt entry {:kind :restart :id "1"})
        (is (= "1\n" (:output (result sleeping)))))
      (let [control {:control_id "one-destroy" :thread_id "thread" :generation "g" :action "destroy"}]
        (kernels/control! rt control)
        (until #(some (fn [event] (= "exited" (get-in event [:kernel_event :status]))) @events))
        (reset! events [])
        (kernels/control! rt control)
        (is (= [{:kind "kernel_control_ack"
                 :kernel_control_ack (assoc control :status "destroyed")}]
               @events))))))

(deftest oversized-host-reply-is-explicit-error-not-a-hung-cell
  (with-kernels
    (fn [dir rt events connection]
      (let [cell (cell! rt dir 1 "(try (agent.skills/load {:name \"huge\"}) (catch Exception e (:code (ex-data e))))")
            request (until #(some :kernel_host @events))]
        (kernels/host-reply! rt connection
                             (assoc request :result {:kind "ok" :value {:content (apply str (repeat (* 5 1024 1024) "x"))}}))
        (let [outcome (result cell)]
          (is (= "succeeded" (:kind outcome)))
          (is (= ":reply-limit\n" (:output outcome))))))))

(deftest ipc-wire-ignores-user-print-bindings
  (let [listener (socket/listener!)
        client (net/connect "127.0.0.1" (:port listener))
        peer (socket/accept! listener)]
    (try
      (binding [*print-readably* false *print-dup* true *print-length* 1 *print-level* 1]
        (socket/send! peer {:op :reply :id "cell-id" :result {:kind :ok :value [1 2 3]}}))
      (let [message (edn/read-string (String. (net/recv-bytes client) "UTF-8"))]
        (is (= "cell-id" (:id message)))
        (is (= [1 2 3] (get-in message [:result :value]))))
      (finally (socket/close! (:fd peer)) (socket/close! client) (socket/close! (:fd listener))))))

(deftest failed-host-reply-and-fallback-settle-the-lost-generation
  (with-kernels
    (fn [dir rt events connection]
      (let [cell (cell! rt dir 1 "(agent.skills/load {:name \"skill\"})")
            request (until #(some :kernel_host @events))]
        (with-redefs [socket/send! (fn [_ _] (throw (ex-info "transport failed" {})))]
          (kernels/host-reply! rt connection (assoc request :result {:kind "ok" :value {:content "value"}}))
          (is (= "kernel_lost" (get-in (result cell) [:kernel :error_code]))))))))

(deftest image-delivery-requires-captured-server-receipt-even-when-event-queue-is-full
  (let [queue (java.util.concurrent.ArrayBlockingQueue. 1)
        sent (promise) connection {:send-kernel! #(deliver sent %)}
        rt {:gate (Object.) :state (atom {}) :events queue :transport (atom connection)}
        entry {:kernel-id "kernel" :generation "g"}
        context {:id "1" :seq 1 :attachments (atom {:images 0 :diff-bytes 0}) :attachment-index (atom -1)}
        attach! #'kernels/attach!]
    (is (true? (kernels/emit! rt {:kind "kernel_event"})))
    (is (false? (kernels/emit! rt {:kind "kernel_event"})))
    (let [image (future (attach! rt entry context {:kind "image" :image {}}))
          envelope (:kernel_attachment @sent)
          reply (assoc (select-keys envelope [:event_id :sequence :generation :cell_id])
                       :result {:kind "ok" :media {:id "media" :name "image.png" :media_type "image/png"}})]
      (kernels/attachment-result! rt {:send-kernel! identity} reply)
      (is (not (realized? image)))
      (kernels/attachment-result! rt connection (assoc reply :generation "wrong"))
      (is (not (realized? image)))
      (kernels/attachment-result! rt connection reply)
      (is (= {:media-id "media" :delivered? true} @image)))
    (is (= {:omitted? true :reason :attachment-delivery-unavailable}
           (attach! rt entry context {:kind "diff" :old "before" :new "after"})))
    (reset! (:transport rt) nil)
    (is (= :attachment-delivery-unavailable
           (try (attach! rt entry context {:kind "image" :image {}})
                nil (catch Exception error (:code (ex-data error))))))))

(deftest image-receipt-disconnect-timeout-and-server-failure-are-not-success
  (doseq [outcome [:disconnect :timeout :server-error]]
    (let [sent (promise) connection {:send-kernel! #(deliver sent %)}
          rt {:gate (Object.) :config {:host-timeout-ms 20} :state (atom {})
              :events (java.util.concurrent.ArrayBlockingQueue. 1) :transport (atom connection)}
          attach! #'kernels/attach!
          delivery (future
                     (try (attach! rt {:kernel-id "kernel" :generation "g"}
                                   {:id "1" :seq 1 :attachments (atom {:images 0 :diff-bytes 0}) :attachment-index (atom -1)}
                                   {:kind "image" :image {}})
                          (catch Exception error (:code (ex-data error)))))
          envelope (:kernel_attachment @sent)]
      (case outcome
        :disconnect (kernels/disconnected! rt connection)
        :server-error (kernels/attachment-result! rt connection
                                                 (assoc envelope :result {:kind "error" :code "image-rejected" :message "Rejected"}))
        nil)
      (is (= (if (= outcome :server-error) "image-rejected" "attachment-delivery-unknown") @delivery)))))

(deftest native-show-image-returns-only-after-server-receipt
  (with-kernels
    (fn [dir rt events connection]
      (let [path (str (fs/path dir "image.png"))
            image (.decode (java.util.Base64/getDecoder) "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+y4xQAAAAASUVORK5CYII=")]
        (with-open [out (io/output-stream path)] (.write out image))
        (let [cell (cell! rt dir 1 "(agent.media/show-image! {:path \"image.png\"})")
              attachment (until #(some (fn [event] (when (= "image" (get-in event [:kernel_attachment :attachment :kind]))
                                                      (:kernel_attachment event))) @events))]
          (is (not (realized? cell)))
          (is (= (.encodeToString (java.util.Base64/getEncoder) image)
                 (get-in attachment [:attachment :image :data_base64])))
          (kernels/attachment-result! rt connection
                                     (assoc attachment :result {:kind "ok" :media {:id "saved-image" :name "image.png" :media_type "image/png"}}))
          (is (str/includes? (:output (result cell)) ":media-id \"saved-image\""))
          (is (str/includes? (:output (result cell)) ":delivered? true")))))))

(deftest late-image-receipt-cannot-complete-another-generation
  (let [sent (atom []) connection {:send-kernel! #(swap! sent conj %)}
        rt {:gate (Object.) :config {:host-timeout-ms 1000} :state (atom {})
            :transport (atom connection) :events (java.util.concurrent.ArrayBlockingQueue. 1)}
        attach! #'kernels/attach!
        context (fn [] {:id "1" :seq 1 :attachments (atom {:images 0 :diff-bytes 0}) :attachment-index (atom -1)})
        first (future (try (attach! rt {:kernel-id "old" :generation "old-generation"} (context) {:kind "image" :image {}})
                           (catch Exception error (:code (ex-data error)))))
        old (until #(some :kernel_attachment @sent))]
    (kernels/disconnected! rt connection)
    (is (= "attachment-delivery-unknown" @first))
    (let [second (future (attach! rt {:kernel-id "new" :generation "new-generation"} (context) {:kind "image" :image {}}))
          current (until #(some (fn [event] (when (= "new-generation" (get-in event [:kernel_attachment :generation]))
                                             (:kernel_attachment event))) @sent))]
      (kernels/attachment-result! rt connection (assoc old :result {:kind "ok" :media {:id "stale"}}))
      (is (not (realized? second)))
      (kernels/attachment-result! rt connection (assoc current :result {:kind "ok" :media {:id "new-media"}}))
      (is (= {:media-id "new-media" :delivered? true} @second)))))

(defn -main [companion]
  (reset! executable companion)
  (let [result (run-tests 'my-agent-runner.kernels-test)]
    (shutdown-agents)
    (System/exit (if (zero? (+ (:fail result) (:error result))) 0 1))))
