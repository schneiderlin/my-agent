(ns com.zihao.agent-model.model-request-server
  "Model-request aggregates; independent of clients and transport."
  (:require [com.zihao.agent-model.baml-relay :as relay]
            [missionary.core :as m]
            [com.zihao.agent-session-state.interface :as model]
            [com.zihao.agent-flow.interface :as snapshot])
  (:import [baml_sdk RelayRequest]
           [missionary Cancelled]))

(defn model-request!
  "With a RelayRequest, start one BAML task and expose its :result task.
   No argument keeps the manual append demo. The request owns keep-reading;
   cancel! stops the actual BAML invocation even if clients still subscribe."
  ([] (model-request! nil))
  ([^RelayRequest request]
   (let [request-id (if request (.request_id request) (str (random-uuid)))
         revision (atom 0)
         seed (cond-> {:request-id request-id :revision 0 :text ""}
                request (assoc :thinking "" :tool-calls {} :status :running))
         store (m/store model/combine-request seed)
         signal (m/signal model/combine-request store)
         keep-reading ((m/reduce (fn [_ _]) nil signal) (fn [_]) (fn [_]))
         active? (atom true)
         completed (m/dfv)
         publish! (fn [value]
                    (store (assoc value :request-id request-id)))
         finish! (fn [ok? value]
                   (locking active?
                     (when (compare-and-set! active? true false)
                       (publish! (if ok?
                                   {:status (if (:ok? value) :completed :failed)
                                    :result value :usage (:usage value)
                                    :stop-reason (:stop-reason value) :error (:error value)}
                                   {:status (if (instance? Cancelled value) :cancelled :failed)
                                    :error {:message (ex-message value)}}))
                       (completed [ok? value]))))
         cancel-call (when request
                       ((relay/invoke-task request
                          (fn [event]
                            (locking active?
                              (when @active?
                                ;; Done is metadata; only the returned result finishes the request.
                                (publish!
                                  (if (= :tool-use-done (:kind event))
                                    (let [tool (:tool-call event)]
                                      {:tool-calls {(:id tool) tool}})
                                    (dissoc event :kind)))))))
                        #(finish! true %) #(finish! false %)))]
     (cond->
       {:signal signal
        :cancel! (fn []
                   (finish! false (Cancelled. "Model request cancelled"))
                   (when cancel-call (cancel-call))
                   ;; Let signal terminate with its aggregate before losing its driver.
                   (store)
                   (keep-reading))}
       request
       (assoc :result (m/sp (let [[ok? value] (m/? completed)]
                             (if ok? value (throw value)))))
       (nil? request)
       (assoc :append! (fn [text]
                        (locking active?
                          (when @active?
                            (publish! {:revision (swap! revision inc) :text text})))))))))

(defn flow-for
  "First transfer is a snapshot; later transfers are deltas, possibly batched."
  [{:keys [signal]}]
  (snapshot/flow signal))

(comment
  ;; From the repo root: clojure -M:dev, then eval this block.
  #_{:clj-kondo/ignore [:duplicate-require]}
  (require '[com.zihao.agent-model.model-request-server :as models]
           '[com.zihao.agent-model.baml-relay :as relay]
           '[missionary.core :as m])

  ;; Starts one real BAML Fixture request, without a provider or transport.
  (def request
    (models/model-request!
      (relay/fixture-request
        {:text "Answer: 42" :thinking "Check 6 × 7"
         :chunk-size 2 :tool-name "read_file"
         :tool-args-json "{\"path\":\"src/main.clj\"}"})))

  ;; First value is a snapshot; later values are aggregated deltas.
  ;; Fixture is fast: it may already be complete at subscription time.
  (def stop-client!
    ((m/reduce (fn [_ value] (prn value)) nil (models/flow-for request))
     (fn [_] (println :client-ended)) prn))

  ;; This task observes the SAME request's final result, not another invocation.
  (def final-result (promise))
  (def stop-result!
    ((:result request)
     #(deliver final-result [:ok %]) #(deliver final-result [:error %])))
  @final-result                 ; [:ok {:ok? true :turn-json ... :usage ...}]

  (stop-client!)                ; releases only this subscriber
  (stop-result!)
  ((:cancel! request))          ; stops the model request and its keep-reading

  ;; Use flow-for directly, without m/reduce. A manual source makes reads
  ;; deterministic; a Fixture request exposes the same subscription interface.
  (def manual-request (models/model-request!))
  (def flow (models/flow-for manual-request))
  (def subscription
    (flow #(println :ready) #(println :terminated)))

  ;; :ready means deref is allowed; do not deref again until notified again.
  @subscription                ; {:kind :snapshot, :text "", ...}

  ((:append! manual-request) "Hello")
  ((:append! manual-request) " world")
  @subscription                ; {:kind :delta, :text "Hello world", ...}

  ;; Pending updates are combined even though this subscriber did not read.
  ((:append! manual-request) "!")
  @subscription                ; {:kind :delta, :text "!", ...}

  (subscription)               ; cancel only this subscription
  (try @subscription (catch Cancelled _ :cancelled))
  ((:cancel! manual-request))
  :rcf)
