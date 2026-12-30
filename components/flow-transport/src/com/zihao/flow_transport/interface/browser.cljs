(ns com.zihao.flow-transport.interface.browser
  "Shared browser transport: cold discrete slots on one EDN WebSocket per URL.
   Resource owners decide whether to reconnect; the transport never replays."
  (:require [clojure.string :as str]
            [com.zihao.flow-transport.wire-edn :as edn]
            [missionary.core :as m]))

(defonce ^:private connections (atom {}))

(defmulti opening-message
  "Optional first text frame by endpoint, resolved at open so credentials never enter resource keys."
  identity)
(defmethod opening-message :default [_] nil)

(defn- connection! [url]
  (or (get @connections url)
      (let [_ (when (str/blank? (str url))
                ;; A missing endpoint is host wiring, not a network event: name
                ;; it instead of opening `new WebSocket(null)`, whose only
                ;; symptom is an opaque "WebSocket failed" retry loop.
                (throw (ex-info "flow endpoint is not configured"
                                {:kind :transport/unconfigured})))
            socket (js/WebSocket. url)
            schedule js/queueMicrotask
            state (atom {:open? false :closed? false :scheduled? false
                         :slots {} :next-slot 0 :pending []
                         :tickets cljs.core/PersistentQueue.EMPTY :acks 0})]
        (letfn [(close! []
                  (when-not (:closed? @state)
                    (swap! state assoc :closed? true)
                    (swap! connections dissoc url)
                    (.close socket)))
                (fail! [message]
                  (let [slots (:slots @state)]
                    (close!)
                    (doseq [[_ {:keys [inbox]}] slots :when inbox]
                      (inbox {:op :error :message message}))))
                (flush! []
                  (swap! state assoc :scheduled? false)
                  (when (and (:open? @state) (not (:closed? @state)))
                    (try
                      (let [{:keys [acks pending]} @state]
                        (when (or (pos? acks) (seq pending))
                          ;; Tickets contain only subscription operations and local
                          ;; tokens. Payloads never enter the receipt FIFO.
                          (swap! state #(cond-> (assoc % :acks 0 :pending [])
                                          (seq pending) (update :tickets conj pending)))
                          (.send socket (pr-str {:acks acks :ops (mapv #(dissoc % :token) pending)})))
                        (when (and (empty? (:slots @state)) (empty? (:tickets @state)))
                          (close!)))
                      (catch :default e (fail! (ex-message e))))))
                (schedule! []
                  (when-not (or (:closed? @state) (:scheduled? @state))
                    (swap! state assoc :scheduled? true)
                    (schedule flush!)))
                (ack! [n]
                  (when-not (<= 0 n (count (:tickets @state)))
                    (throw (ex-info "Unexpected ACK" {:acks n})))
                  (dotimes [_ n]
                    (let [ticket (peek (:tickets @state))]
                      (swap! state update :tickets pop)
                      (doseq [{:keys [op slot token]} ticket]
                        (when (identical? token (get-in @state [:slots slot :token]))
                          (case op
                            :subscribe
                            (when (get-in @state [:slots slot :inbox])
                              (swap! state assoc-in [:slots slot :accepting?] true))
                            :unsubscribe
                            (when-not (get-in @state [:slots slot :inbox])
                              (swap! state update :slots dissoc slot))
                            :input nil))))))
                (receive! [packet]
                  ;; ACKs establish the new subscription boundary BEFORE the
                  ;; snapshot in this same packet is routed to a slot.
                  (ack! (or (:acks packet) 0))
                  (when (or (seq (:values packet)) (seq (:ends packet)) (seq (:errors packet)))
                    (swap! state update :acks inc))
                  (doseq [[slot value] (:values packet)]
                    (let [{:keys [accepting? inbox]} (get-in @state [:slots slot])]
                      (when (and accepting? inbox) (inbox {:op :value :value value}))))
                  (doseq [[slot message] (:errors packet)]
                    (let [{:keys [accepting? inbox]} (get-in @state [:slots slot])]
                      (when (and accepting? inbox) (inbox {:op :error :message message}))))
                  (doseq [slot (:ends packet)]
                    (let [{:keys [accepting? inbox]} (get-in @state [:slots slot])]
                      (when (and accepting? inbox) (inbox {:op :end}))))
                  (schedule!))
                (subscribe! [key inbox]
                  (let [slot (or (some (fn [[s entry]]
                                        (when (and (= key (:key entry)) (nil? (:inbox entry))) s))
                                      (:slots @state))
                                 (:next-slot @state))
                        token (js-obj)]
                    (swap! state #(-> %
                                      (update :next-slot max (inc slot))
                                      (assoc-in [:slots slot] {:key key :token token :inbox inbox
                                                              :accepting? false})
                                      (update :pending conj {:op :subscribe :slot slot :key key :token token})))
                    (schedule!)
                    {:input! (fn [input]
                               (when (and (not (:closed? @state))
                                          (identical? token (get-in @state [:slots slot :token]))
                                          (get-in @state [:slots slot :inbox]))
                                 (swap! state update :pending conj {:op :input :slot slot :token token :input input})
                                 (schedule!)))
                     :release! (fn []
                      (when (and (not (:closed? @state))
                                 (identical? token (get-in @state [:slots slot :token]))
                                 (get-in @state [:slots slot :inbox]))
                        (if-not (:open? @state)
                          (do (swap! state update :slots dissoc slot)
                              (swap! state update :pending
                                     #(into [] (remove (fn [op] (identical? token (:token op)))) %))
                              (when (empty? (:slots @state)) (close!)))
                          (do
                            (swap! state #(-> %
                                              (assoc-in [:slots slot :inbox] nil)
                                              (assoc-in [:slots slot :accepting?] false)
                                              (update :pending conj {:op :unsubscribe :slot slot :token token})))
                            (schedule!)))))}))]
          (set! (.-onopen socket)
                #(when-not (:closed? @state)
                   (when-let [text (opening-message url)] (.send socket text))
                   (swap! state assoc :open? true)
                   (schedule!)))
          (set! (.-onmessage socket)
                (fn [event]
                  (when-not (:closed? @state)
                    (try (receive! (edn/read-string (.-data event)))
                         (catch :default e (fail! (ex-message e)))))))
          (set! (.-onerror socket) #(when-not (:closed? @state) (fail! "WebSocket failed")))
          (set! (.-onclose socket) #(when-not (:closed? @state) (fail! "WebSocket disconnected")))
          (let [connection {:subscribe! subscribe!}]
            (swap! connections assoc url connection)
            connection)))))

(defn remote-flow
  "Each execution owns a cold slot; other slots at this URL share its socket.
   Cancellation retires this epoch immediately, then sends unsubscribe. A fresh
   epoch discards old data until its subscribe is ACKed (snapshot may share ACK).
   Reads do not ACK values or grant credit. Slow JS consumers can accumulate data."
  ([url key] (remote-flow url key nil))
  ([url key on-input!]
   (fn [notify terminate]
     (let [inbox (m/mbx)
           {:keys [release! input!]} ((:subscribe! (connection! url)) key inbox)
           _ (when on-input! (on-input! input!))
          source ((m/ap
                    (loop []
                      (let [{:keys [op value message]} (m/? inbox)]
                        (case op
                          :value (m/amb value (recur))
                          :end (m/amb)
                          :error (throw (ex-info message {:kind :transport/failed}))))))
                  notify #(do (release!) (terminate)))]
      (reify
        IFn
        (-invoke [_] (release!) (source))
        IDeref
        (-deref [_] @source))))))
