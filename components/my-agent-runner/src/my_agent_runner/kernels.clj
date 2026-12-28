(ns my-agent-runner.kernels
  "Runner-owned independent kernel processes and generation-fenced serial cells."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.edn :as edn]
            [jolt.process :as process]
            [my-agent-runner.kernel-host :as host]
            [my-agent-runner.kernel-socket :as socket]
            [my-agent-runner.logging :as log]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.tools :as tools])
  (:import [java.util UUID]
           [java.util.concurrent ArrayBlockingQueue TimeUnit]))

(declare pump! lose! receive! control!)

(defn- uuid [] (str (UUID/randomUUID)))
(defn- now [] (str (java.time.Instant/now)))
(defn- failure [entry code message]
  (assoc (tools/failed message)
         :kernel {:generation (:generation entry) :kernel_id (:kernel-id entry)
                  :status "lost" :error_code code}))

(defn emit! [rt event]
  ;; Best effort, with one bounded sender rather than a future per event.
  (let [payload (dissoc event :kind)
        field (case (:kind event)
                "kernel_event" :kernel_event
                "kernel_attachment" :kernel_attachment
                "kernel_process_completed" :kernel_process)]
    (.offer (:events rt) {:kind (:kind event) field payload})))

(defn runtime [{:keys [data-dir process-registry transport] :as config}]
  (let [path (str (fs/path data-dir "kernel-generations.edn"))
        seen (if (fs/exists? path) (edn/read-string (slurp path)) #{})
        rt {:config config :process-registry process-registry :transport transport
            :gate (Object.) :state (atom {:accepting? true :threads {} :retired seen :pending {} :hosts {}})
            :generations-path path :events (ArrayBlockingQueue. 128) :stopped (atom false)}
        sender (future
                 (while (not @(:stopped rt))
                   (when-let [event (.poll (:events rt) 100 TimeUnit/MILLISECONDS)]
                     (when-let [send! (:send-kernel! @transport)]
                       (try (send! event) (catch Throwable _))))))]
    (assoc rt :sender sender)))

(defn- remember! [rt generation]
  ;; A Runner crash must never make an old token eligible for a new heap.
  (let [seen (conj (:retired @(:state rt)) generation)
        path (:generations-path rt) temp (str path ".tmp")]
    (spit temp (pr-str seen))
    (fs/move temp path {:replace-existing true})
    (swap! (:state rt) assoc :retired seen)))

(defn- lifecycle! [rt entry status reason]
  (let [index (swap! (:event-index entry) inc)]
    (try
      (log/log! :kernel-lifecycle
                (cond-> {:kernel-id (:kernel-id entry) :thread-id (:thread-id entry)
                         :generation (:generation entry) :status status :event-index index}
                  @(:process entry) (assoc :pid (.pid (:proc @(:process entry))))))
      (catch Throwable _))
    (emit! rt (cond-> {:kind "kernel_event" :event_id (str (:kernel-id entry) ":" index)
                      :thread_id (:thread-id entry) :generation (:generation entry)
                      :kernel_id (:kernel-id entry) :event_index index :status status
                      :created_at (:created-at entry) :observed_at (now)
                      :last_execution_at @(:last-execution entry)
                      :active_cell_id (some-> @(:active entry) :id)}
                @(:process entry) (assoc :pid (.pid (:proc @(:process entry))))
                reason (assoc :reason reason)))))

(defn- drain! [stream]
  (future
    (try
      (let [buffer (byte-array 8192)]
        (loop [] (when (pos? (.read stream buffer)) (recur))))
      (catch Throwable _)
      (finally (try (.close stream) (catch Throwable _))))))

(defn- current? [rt entry]
  (identical? entry (get-in @(:state rt) [:threads (:thread-id entry)])))

(defn- send! [entry message]
  (when-let [peer @(:socket entry)] (socket/send! peer message)))

(defn- stop-process! [entry]
  (when-let [listener @(:listener entry)] (socket/close! (:fd listener)))
  ;; EOF is the ownership signal. Never wait for the write gate here: a large
  ;; host reply can be blocked in send while the kernel no longer reads.
  (when-let [peer @(:socket entry)] (socket/close! (:fd peer)))
  (when-let [p @(:process entry)]
    (try
      (.destroyForcibly (:proc p))
      (.waitFor (:proc p))
      (catch Throwable _))))

(defn lose! [rt entry code message]
  (let [changed?
        (locking (:gate rt)
          (when (and (current? rt entry) (not @(:lost entry)))
            (reset! (:lost entry) true)
            ;; Keep generation admission fenced until the old address space is
            ;; confirmed gone. No socket send/write lock participates in stop.
            (stop-process! entry)
            (doseq [item (concat (when-let [active @(:active entry)] [active])
                                (vals (:items @(:queue entry))))]
              (when-let [result (:result item)] (deliver result (failure entry code message))))
            (reset! (:active entry) nil)
            (reset! (:queue entry) {:batch nil :next 0 :items {}})
            true))]
    (when changed?
      (lifecycle! rt entry (if (= code "restarted") "restarting" "crashed") message))
    nil))

(defn attachment-result!
  "Only the captured Server connection can confirm the original image event."
  [rt connection {:keys [event_id sequence generation cell_id result]}]
  (locking (:gate rt)
    (when-let [pending (get-in @(:state rt) [:images event_id])]
      (when (and (identical? connection (:connection pending))
                 (= sequence (:sequence pending)) (= generation (:generation pending))
                 (= cell_id (:cell-id pending)))
        (deliver (:result pending) result)))))

(defn- deliver-image! [rt envelope]
  (let [connection @(:transport rt) result (promise) event-id (:event_id envelope)
        send-image! (:send-kernel! connection)]
    (when-not send-image!
      (throw (ex-info "Server disconnected; image was not delivered" {:code :attachment-delivery-unavailable})))
    (locking (:gate rt)
      (swap! (:state rt) assoc-in [:images event-id]
             {:connection connection :result result :sequence (:sequence envelope)
              :generation (:generation envelope) :cell-id (:cell_id envelope)}))
    (try
      (try (send-image! {:kind "kernel_attachment" :kernel_attachment envelope})
           (catch Throwable _
             (throw (ex-info "Image delivery is unknown after connection send failure; not retried"
                             {:code :attachment-delivery-unknown}))))
      (let [reply (deref result (or (get-in rt [:config :host-timeout-ms]) 60000)
                         {:kind "error" :code "attachment-delivery-unknown"
                          :message "Server image receipt timed out; delivery is unknown and not retried"})]
        (if (and (contains? #{:ok "ok"} (:kind reply)) (string? (get-in reply [:media :id])))
          {:media-id (get-in reply [:media :id]) :delivered? true}
          (throw (ex-info (or (:message reply) "Server did not confirm image delivery")
                          {:code (or (:code reply) :attachment-delivery-unavailable)}))))
      (finally
        (locking (:gate rt) (swap! (:state rt) update :images dissoc event-id))))))

(defn- attach! [rt entry context attachment]
  (let [admitted?
        (locking (:gate rt)
          (let [usage @(:attachments context)
                image? (= "image" (:kind attachment))
                bytes (if (= "diff" (:kind attachment))
                        (+ (alength (.getBytes (:old attachment) "UTF-8"))
                           (alength (.getBytes (:new attachment) "UTF-8"))) 0)]
            (when (and (or (not image?) (< (:images usage) 8))
                       (<= (+ bytes (:diff-bytes usage)) (* 256 1024)))
              (swap! (:attachments context) #(-> % (update :images + (if image? 1 0))
                                                  (update :diff-bytes + bytes)))
              true)))]
    (if-not admitted?
      (if (= "image" (:kind attachment))
        (throw (ex-info "Cell image budget exceeded; image not delivered" {:code :attachment-limit}))
        {:omitted? true :reason :attachment-limit})
      (let [ordinal (swap! (:attachment-index context) inc)
            envelope {:event_id (str (:kernel-id entry) ":" (:id context) ":" ordinal)
                      :sequence (str (:seq context)) :generation (:generation entry) :cell_id (:id context)
                      :ordinal ordinal :attachment attachment}]
        (if (= "image" (:kind attachment))
          (deliver-image! rt envelope)
          (if (and (:send-kernel! @(:transport rt))
                   (emit! rt (assoc envelope :kind "kernel_attachment")))
            {:queued? true :best-effort? true}
            {:omitted? true :reason :attachment-delivery-unavailable}))))))

(defn- server-request! [rt entry context request-id request]
  (let [connection @(:transport rt) result (promise)
        {:keys [kind args]} request
        server-request (assoc args :kind (get {:web/search "web_search" :web/fetch "web_fetch"
                                              :skills/load "skills_load" :rlm/request "rlm" :compact/request "compact"} kind))
        key [(:generation entry) (:id context) request-id]]
    (when-not (:send-kernel! connection)
      (throw (ex-info "Server disconnected" {:code :server-disconnected})))
    (locking (:gate rt)
      (swap! (:state rt) assoc-in [:pending key] {:connection connection :result result :sequence (str (:seq context))}))
    (try
      ;; Preserve the originating host ID. A transport redelivery must reuse
      ;; this envelope, never call user code again or mint another request ID.
      (let [send-request! (:send-kernel! connection)]
        (send-request!
       {:kind "kernel_host_request"
        :kernel_host {:sequence (str (:seq context)) :generation (:generation entry)
                      :cell_id (:id context) :request_id request-id :request server-request}}))
      (let [reply (deref result (or (get-in rt [:config :host-timeout-ms]) 60000)
                         {:kind "error" :code "host-timeout" :message "Server host request timed out; not retried"})]
        (if (contains? #{:ok "ok"} (:kind reply)) (:value reply)
          (throw (ex-info (or (:message reply) "Server host request failed") {:code (:code reply)}))))
      (catch Throwable error
        (if (= :rlm/request kind)
          (throw (ex-info (or (ex-message error) "RLM request outcome unknown; query its receipt before any new action")
                          (assoc (ex-data error) :operation_id
                                 (json/write-str [(get-in rt [:config :runner-id]) (str (:seq context))
                                                  (:generation entry) (:id context) request-id]))
                          error))
          (throw error)))
      (finally (locking (:gate rt) (swap! (:state rt) update :pending dissoc key))))))

(defn host-reply! [rt connection {:keys [generation cell_id request_id sequence result]}]
  (locking (:gate rt)
    (when-let [pending (get-in @(:state rt) [:pending [generation cell_id request_id]])]
      (when (and (identical? connection (:connection pending)) (= sequence (:sequence pending)))
        (deliver (:result pending) result)))))

(defn disconnected! [rt connection]
  (locking (:gate rt)
    (doseq [pending (vals (:pending @(:state rt)))]
      (when (identical? connection (:connection pending))
        (deliver (:result pending) {:kind "error" :code "server-disconnected" :message "Server disconnected; host request not retried"})))
    (doseq [pending (vals (:images @(:state rt)))]
      (when (identical? connection (:connection pending))
        (deliver (:result pending) {:kind "error" :code "attachment-delivery-unknown"
                                   :message "Server disconnected before image receipt; delivery is unknown and not retried"})))))

(defn- host-request! [rt entry {:keys [id request-id request]}]
  (let [context
        (locking (:gate rt)
          (let [active @(:active entry)]
            (when (and (current? rt entry) (not @(:lost entry)) (= id (:id active))
                       (< (count @(:host-requests entry)) 128)
                       (not (contains? @(:host-requests entry) request-id)))
              (swap! (:host-requests entry) conj request-id)
              (swap! (:state rt) assoc-in [:hosts [(:kernel-id entry) request-id]] (promise))
              active)))]
    (if-not context
      (send! entry {:op :reply :id id :request-id request-id
                    :result {:kind :error :code :inactive-cell :message "Host request is not from the active cell"}})
      (future
        (let [result
              (try
                {:kind :ok
                 :value (if (contains? #{:web/search :web/fetch :skills/load :rlm/request :compact/request} (:kind request))
                          (server-request! rt entry context request-id request)
                          (host/execute!
                           {:process-registry (:process-registry rt)
                            :attach! #(attach! rt entry %1 %2)
                            :completed! (fn [origin completion]
                                          (emit! rt (merge completion
                                                           {:kind "kernel_process_completed"
                                                            :event_id (str (:kernel-id entry) ":" (:process_id completion) ":completed")
                                                            :thread_id (:thread-id origin) :origin_sequence (str (:seq origin))
                                                            :cell_id (:id origin) :generation (:generation entry)})))}
                           context request))}
                (catch Throwable error
                  (cond-> {:kind :error :code (or (:code (ex-data error)) :host-error)
                           :message (host/utf8-prefix (or (ex-message error) "Host operation failed") 4096)}
                    (:operation_id (ex-data error)) (assoc :operation_id (:operation_id (ex-data error))))))]
          (locking (:gate rt)
            (swap! (:host-requests entry) disj request-id)
            (when-let [finished (get-in @(:state rt) [:hosts [(:kernel-id entry) request-id]])]
              (deliver finished true))
            (swap! (:state rt) update :hosts dissoc [(:kernel-id entry) request-id]))
          ;; Accepted side effects finish, but never feed their reply into a new cell/heap.
          (when (and (not @(:lost entry)) (= id (:id @(:active entry))))
            (try (send! entry {:op :reply :id id :request-id request-id :result result})
                 (catch Throwable error
                   (try (send! entry {:op :reply :id id :request-id request-id
                                      :result {:kind :error :code (or (:code (ex-data error)) :ipc-error)
                                               :message "Host reply exceeds 4 MiB IPC limit; not retried or truncated. Request a smaller skill reference file or bounded resource."}})
                        (catch Throwable _
                          (lose! rt entry "kernel_lost" "Kernel host reply transport failed; accepted side effects are not retried")))))))))))

(defn receive! [rt entry message]
  (case (:kind message)
    :host-request (host-request! rt entry message)
    (:done :error)
    (do
      (locking (:gate rt)
        (when-let [active @(:active entry)]
          (when (= (:id active) (:id message))
            (let [output (:output message)
                  success? (= :done (:kind message))
                  result (if success? (tools/succeeded (:text output))
                           (tools/failed (or (:text output) (:message message) "Cell failed")))]
              (deliver (:result active)
                       (assoc result :truncated (boolean (:truncated output))
                              :kernel {:generation (:generation entry) :kernel_id (:kernel-id entry)
                                       :status "ready" :error_code (when-not success? (if-let [code (:code message)] (if (keyword? code) (name code) (str code)) "cell_error"))
                                       :total_bytes (:total-bytes output) :dropped_bytes (:dropped-bytes output)})))
            (reset! (:active entry) nil)
            (swap! (:queue entry) update :next inc))))
      (pump! rt entry))
    :restart (locking (:gate rt)
               (when (and (current? rt entry) (= (:id message) (:id @(:active entry))))
                 (lose! rt entry "restarted" "Kernel restart requested; heap lost and queued cells cancelled")))
    nil))

(defn- start-entry! [rt entry]
  (future
    (try
      (let [listener (socket/listener!)
            _ (reset! (:listener entry) listener)
            command (or (get-in rt [:config :executable]) (System/getenv "MY_AGENT_KERNEL_EXECUTABLE")
                        (str (fs/path (fs/parent (socket/executable-path))
                                      (if platform/windows? "my-agent-kernel.exe" "my-agent-kernel"))))
            ;; Publish the process under the same gate that destroys it. Close
            ;; cannot confirm absence while a launch is still becoming visible.
            p (locking (:gate rt)
                (locking platform/process-launch-lock
                  (when @(:lost entry) (throw (ex-info "Kernel cancelled before launch" {})))
                  (let [p (process/process [command (str (:port listener)) (:token entry) (:workdir entry)
                                            (:kernel-id entry) (:generation entry)] {:dir (:workdir entry)})]
                    (reset! (:process entry) p)
                    p)))
            _ (when @(:lost entry) (stop-process! entry) (throw (ex-info "Kernel cancelled during launch" {})))
            _ (.close (:in p))
            _ (drain! (:out p)) _ (drain! (:err p))
            accepted (future (socket/accept! listener))
            peer (deref accepted 10000 ::timeout)]
        (when (= peer ::timeout) (throw (ex-info "Kernel connection timed out" {})))
        (reset! (:socket entry) peer)
        (socket/close! (:fd listener))
        (reset! (:listener entry) nil)
        (socket/set-read-timeout! peer 10000)
        (let [ready (socket/read! peer)]
          (when-not (and (= :ready (:kind ready)) (= (:token entry) (:token ready))
                         (= (:kernel-id entry) (:kernel-id ready)) (= (:generation entry) (:generation ready)))
            (throw (ex-info "Kernel bootstrap authentication failed" {}))))
        (socket/set-read-timeout! peer 0)
        (when @(:lost entry) (stop-process! entry) (throw (ex-info "Kernel cancelled during bootstrap" {})))
        (reset! (:ready entry) true)
        (lifecycle! rt entry "ready" nil)
        (pump! rt entry)
        (future
          (let [exit (.waitFor (:proc p))]
            (lose! rt entry "kernel_lost" (str "Kernel exited (" exit "); heap lost; side effects may already have occurred"))))
        (loop []
          (if-let [message (socket/read! peer)]
            (do (receive! rt entry message) (when-not @(:lost entry) (recur)))
            (lose! rt entry "kernel_lost" "Kernel socket closed; heap lost; side effects may already have occurred"))))
      (catch Throwable error
        (lose! rt entry "kernel_lost" (str "Kernel unavailable: " (host/utf8-prefix (ex-message error) 2048)))))))

(defn pump! [rt entry]
  (locking (:gate rt)
    (when (and (current? rt entry) (not @(:lost entry)) (nil? @(:active entry)))
      (let [{:keys [next items]} @(:queue entry)]
        (when-let [item (get items next)]
          (cond
            (:skip? item)
            (do (swap! (:queue entry) #(-> % (update :items dissoc next) (update :next inc)))
                (pump! rt entry))
            @(:ready entry)
            (do (swap! (:queue entry) update :items dissoc next)
                (reset! (:active entry) item)
                (reset! (:last-execution entry) (now))
                (try (send! entry {:op :eval :id (:id item) :code (get-in item [:tool :code])})
                     (catch Throwable _ (lose! rt entry "kernel_lost" "Kernel send failed; execution is not retried"))))))))))

(defn enqueue!
  "Returns one result promise. Full batch metadata is trusted Server dispatch data.
   Arriving ordinal n never executes before 0..n-1, including skipped cells."
  [rt {:keys [thread-id workdir execution seq] :as request} skip?]
  (let [{:keys [generation batch-id ordinal batch-size]} execution result (promise)]
    (locking (:gate rt)
      (let [previous (get-in @(:state rt) [:threads thread-id])
            valid? (and (:accepting? @(:state rt)) (not (contains? (:deleted @(:state rt)) thread-id))
                        (string? generation) (clojure.core/seq generation) (string? batch-id)
                        (integer? ordinal) (integer? batch-size) (<= 0 ordinal) (< ordinal batch-size))]
        (cond
          (not valid?) (deliver result (failure {:generation generation} "invalid_execution" "Invalid kernel execution metadata or deleted Thread"))
          (and previous (not @(:lost previous)) (not= generation (:generation previous)))
          (deliver result (assoc (failure {:generation generation} "generation_mismatch" "A different live generation owns this Thread; refusing to replace its heap")
                                 :kernel {:generation generation :kernel_id nil :status "rejected" :error_code "generation_mismatch"}))
          (and (or (nil? previous) @(:lost previous)) (contains? (:retired @(:state rt)) generation))
          (deliver result (failure {:generation generation} "generation_cancelled" "Kernel generation was lost; queued code is not executed in a new heap"))
          :else
          (let [entry (if (and previous (not @(:lost previous))) previous
                        (let [entry {:thread-id thread-id :workdir workdir :generation generation
                                     :kernel-id (str "kernel_" (uuid)) :token (uuid) :created-at (now)
                                     :process (atom nil) :socket (atom nil) :listener (atom nil)
                                     :ready (atom false) :started (atom false) :lost (atom false) :active (atom nil)
                                     :queue (atom {:batch nil :next 0 :items {}}) :host-requests (atom #{})
                                     :last-execution (atom nil) :event-index (atom 0)}]
                          (remember! rt generation)
                          (swap! (:state rt) assoc-in [:threads thread-id] entry)
                          entry))
                queue @(:queue entry)
                new-batch? (not= batch-id (:batch queue))]
            (if (or (not= workdir (:workdir entry))
                    (and new-batch? (or @(:active entry) (clojure.core/seq (:items queue))
                                               (and (:batch queue) (< (:next queue) (:size queue)))))
                    (and (not new-batch?) (or (not= batch-size (:size queue)) (< ordinal (:next queue))
                                                      (= ordinal (:ordinal (:execution @(:active entry))))
                                                      (contains? (:items queue) ordinal))))
              (deliver result (failure entry "invalid_batch" "Conflicting or overlapping kernel batch"))
              (do
                (when new-batch? (reset! (:queue entry) {:batch batch-id :size batch-size :next 0 :items {}}))
                (swap! (:queue entry) assoc-in [:items ordinal]
                       (assoc request :id (str seq) :result result :skip? skip?
                              :attachments (atom {:images 0 :diff-bytes 0}) :attachment-index (atom -1)))
                (when skip? (deliver result (tools/failed "Cell skipped before acceptance; code not executed")))
                (when (and (not skip?) (compare-and-set! (:started entry) false true))
                  (lifecycle! rt entry "created" nil)
                  (start-entry! rt entry))
                (pump! rt entry)))))))
    result))

(defn control!
  ([rt control] (control! rt @(:transport rt) control))
  ([rt connection {:keys [control_id thread_id generation action cell_id]}]
   (let [acknowledgement
         (locking (:gate rt)
           (let [entry (get-in @(:state rt) [:threads thread_id])
                 matching? (and entry (= generation (:generation entry)))
                 first? (not (contains? (:controls @(:state rt)) control_id))]
             (when first?
               (swap! (:state rt) update :controls (fnil conj #{}) control_id))
             (if (= action "destroy")
               (do
                 (when (or (nil? entry) matching?)
                   (swap! (:state rt) update :deleted (fnil conj #{}) thread_id))
                 (when matching?
                   (when-not @(:lost entry)
                     (lose! rt entry "generation_cancelled" "Thread closed; kernel destroyed")
                     (lifecycle! rt entry "exited" "Thread closed"))
                   ;; A previous interrupted wait or failed kill must not become
                   ;; a false ACK. Repeated destroy can finish physical cleanup.
                   (when-let [p @(:process entry)]
                     (when (.isAlive (:proc p)) (stop-process! entry))))
                 (when (or (not matching?)
                           (nil? @(:process entry))
                           (not (.isAlive (:proc @(:process entry)))))
                   {:control_id control_id :thread_id thread_id :generation generation
                    :action "destroy" :status (if matching? "destroyed" "absent")}))
               (when (and first? matching?)
                 (case action
                   "interrupt" (when (= cell_id (:id @(:active entry)))
                                 (send! entry {:op :interrupt :id cell_id}))
                   "restart" (lose! rt entry "restarted" "Kernel restarted; heap lost; queued cells cancelled")
                   nil)
                 nil))))]
     ;; Do not hold admission gates or rely on the best-effort event queue. The
     ;; Server resends an unconfirmed destroy; every duplicate returns an ACK.
     (when acknowledgement
       (when-let [transmit! (:send-kernel! connection)]
         (try (transmit! {:kind "kernel_control_ack" :kernel_control_ack acknowledgement})
              (catch Throwable _))))
     nil)))

(defn snapshot [rt]
  (locking (:gate rt)
    (mapv (fn [entry] {:thread-id (:thread-id entry) :kernel-id (:kernel-id entry) :generation (:generation entry)
                       :status (cond @(:lost entry) :lost @(:ready entry) :ready @(:started entry) :starting :else :not-created)
                       :created-at (:created-at entry) :last-execution-at @(:last-execution entry)
                       :pid (when-let [p @(:process entry)] (.pid (:proc p)))
                       :active-cell-id (:id @(:active entry))}) (vals (:threads @(:state rt))))))

(defn shutdown! [rt]
  (locking (:gate rt) (swap! (:state rt) assoc :accepting? false))
  (doseq [entry (vals (:threads @(:state rt)))]
    (lose! rt entry "kernel_lost" "Runner shutting down; kernel heap lost")
    (lifecycle! rt entry "exited" "Runner shutdown"))
  (disconnected! rt @(:transport rt))
  (doseq [finished (vals (:hosts @(:state rt)))] @finished)
  (reset! (:stopped rt) true)
  @(:sender rt)
  nil)
