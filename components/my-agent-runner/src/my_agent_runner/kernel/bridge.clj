(ns my-agent-runner.kernel.bridge
  "Kernel-local typed calls. Authority and admission remain in the Runner."
  (:import [java.util UUID]))

(def ^:dynamic *cell* nil)
(defonce config (atom nil))

(defn configure! [settings] (reset! config settings))

(defn request! [kind args]
  (let [{:keys [send! pending]} @config
        cell *cell*]
    (when-not (and cell @(:open? cell))
      (throw (ex-info "The originating cell has ended; use Runner managed processes for background work."
                      {:code :cell-closed})))
    (let [request-id (str (UUID/randomUUID))
          reply (promise)]
      (swap! pending assoc request-id {:cell-id (:id cell) :reply reply})
      (try
        (send! {:kind :host-request :id (:id cell) :request-id request-id
                :request {:kind kind :args args}})
        (let [result @reply]
          (if (= :ok (:kind result))
            (:value result)
            (throw (ex-info (or (:message result) "Host request failed")
                            (cond-> {:code (or (:code result) :host-error)}
                              (:operation_id result) (assoc :operation_id (:operation_id result)))))))
        (finally (swap! pending dissoc request-id))))))

(defn reply! [{:keys [id request-id result]}]
  (let [{:keys [cell-id reply]} (get @(:pending @config) request-id)]
    (when (and reply (= id cell-id)) (deliver reply result)))
  nil)

(defn restart! []
  (let [cell *cell*]
    (when-not (and cell @(:open? cell))
      (throw (ex-info "The originating cell has ended" {:code :cell-closed})))
    ((:send! @config) {:kind :restart :id (:id cell)})
    ;; Only host process termination completes restart. Interrupt/catch cannot
    ;; turn this control request into a normal return to user code.
    (loop [] (try (Thread/sleep 60000) (catch Throwable _)) (recur))))
