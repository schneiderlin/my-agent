(ns com.zihao.agent-flow.flow-transport
  "Multiplexed EDN flows. Local write completion gates transfer, never peer ACK."
  (:require [missionary.core :as m])
  (:import (missionary Cancelled)
           (java.util.concurrent ConcurrentLinkedQueue)))

(defn serve!
  "One serial task owns every slot on one socket. `text-channel` is a
   `com.zihao.agent-net.channel` link: its :send! reports local write completion and its :close!
   tears the socket down. Conditions sit below the channel, so this protocol
   never learns why a write was slow or failed.
   receive! accepts {:acks n :ops [{:op :subscribe/:unsubscribe :slot s :key k}]}.
   ACK counts non-pure-ACK packets, not values. No replay or remote read credit."
  [flow-for text-channel]
  (let [send! (fn [packet success failure]
                ((:send! text-channel) (pr-str packet) success failure))
        close! (:close! text-channel)
        wake (m/mbx)
        queue (ConcurrentLinkedQueue.)
        waking? (atom false)
        live? (atom true)
        state (atom {:slots {} :acks 0 :unacked 0 :writable? true :errors {}})
        post! (fn [event]
                (when @live?
                  (.add queue event)
                  (when (compare-and-set! waking? false true) (wake nil))))]
    (letfn [(remove-slot! [slot]
              (when-let [source (get-in @state [:slots slot :source])] (source))
              (swap! state update :slots dissoc slot))
            (operation! [{:keys [op slot key input]}]
              (case op
                :unsubscribe (remove-slot! slot)
                :input (when-let [update! (get-in @state [:slots slot :input!])]
                         (update! input))
                :subscribe
                (do
                  (remove-slot! slot)
                  (swap! state update :errors dissoc slot)
                  (let [token (Object.)]
                    (try
                      (let [resource (flow-for key)
                            source ((if (map? resource) (:flow resource) resource)
                                    #(post! {:type :ready :slot slot :token token})
                                    #(post! {:type :end :slot slot :token token}))]
                        (swap! state assoc-in [:slots slot]
                               {:source source :token token :input! (:input! resource)}))
                      (catch Throwable e
                        (swap! state assoc-in [:errors slot] (ex-message e))))))
                (throw (ex-info "Unknown transport operation" {:op op}))))
            (event! [{:keys [type slot token packet error]}]
              (case type
                :message
                (let [{:keys [acks ops] :or {acks 0}} packet]
                  (when-not (<= 0 acks (:unacked @state))
                    (throw (ex-info "Unexpected ACK" {:acks acks})))
                  (swap! state update :unacked - acks)
                  (when (seq ops) (swap! state update :acks inc))
                  (run! operation! ops))
                :written (swap! state assoc :writable? true)
                :failed (throw error)
                (:ready :end)
                (when (identical? token (get-in @state [:slots slot :token]))
                  (swap! state assoc-in [:slots slot (if (= type :ready) :ready? :end?)] true))))
            (packet! []
              ;; Sample each ready slot once. In particular, never overwrite two
              ;; discrete values or append-only deltas with last-write-wins.
              (let [values (volatile! {}) ends (volatile! #{})]
                (doseq [[slot {:keys [source ready? end?]}] (:slots @state)]
                  (cond
                    ready?
                    (do
                      (swap! state assoc-in [:slots slot :ready?] false)
                      (try (vswap! values assoc slot @source)
                           (catch Throwable e
                             (remove-slot! slot)
                             (swap! state assoc-in [:errors slot] (ex-message e)))))
                    end? (do (vswap! ends conj slot) (remove-slot! slot))))
                (let [{:keys [acks errors]} @state
                      packet {:acks acks :values @values :ends @ends :errors errors}
                      data? (or (seq (:values packet)) (seq (:ends packet)) (seq errors))]
                  (when (or (pos? acks) data?)
                    (swap! state #(cond-> (assoc % :acks 0 :errors {} :writable? false)
                                   data? (update :unacked inc)))
                    ;; Empty tickets need only a count on this producer-only
                    ;; endpoint. The client retains subscription-operation tickets.
                    (send! packet #(post! {:type :written})
                           #(post! {:type :failed :error %}))))))]
      (let [task (m/sp
                   (try
                     (loop []
                       (m/? wake)
                       (reset! waking? false)
                       (loop []
                         (when-let [event (.poll queue)] (event! event) (recur)))
                       (when (:writable? @state) (packet!))
                       (recur))
                     (catch Cancelled _)
                     (finally
                       (reset! live? false)
                       (run! (fn [[_ {:keys [source]}]] (source)) (:slots @state))
                       (.clear queue)
                       (close!))))
            cancel (task (fn [_]) (fn [_]))]
        {:receive! #(post! {:type :message :packet %}) :cancel! cancel}))))
