(ns com.zihao.agent-runner-wire.connection
  "One task owns a duplex runner socket. Messages are discrete, never combined."
  (:require [missionary.core :as m]))

(defn- mailbox-flow [mailbox]
  (m/ap (loop [] (m/amb (m/? mailbox) (recur)))))

(defn connection
  "Build a connection; execute :task exactly once. `channel` is a value channel
   (`com.zihao.agent-net.channel/encode`): :send! takes one protocol message and reports a
   completed local write, :close! tears the link down. handle-task takes
   [send-task message]. :send-task is cold; :receive!/:fail! adapt socket
   callbacks. Both flows have one consumer, owned by :task. No replay or
   reconnect here."
  [channel handle-task]
  (let [incoming (m/mbx) outgoing (m/mbx) ended (m/dfv) failed (m/dfv)
        inbound (mailbox-flow incoming)
        outbound (mailbox-flow outgoing)
        send-task (fn [message]
                    (m/sp
                      (let [result (m/? (m/race
                                         (m/attempt
                                           (m/sp
                                             (let [ack (m/dfv)]
                                               (outgoing [message ack])
                                               (m/? ack))))
                                         (m/sp (let [error (m/? ended)] #(throw error)))))]
                        (result))))
        receive-task
        (m/reduce (fn [_ _]) nil
          (m/ap
            (m/? (handle-task send-task (m/?> inbound)))))
        write-task
        (m/reduce (fn [_ _]) nil
          (m/ap
            (let [[message ack] (m/?> outbound)
                  written (m/dfv)]
              ((:send! channel) message (fn [& _] (written [:ok nil])) #(written [:error %]))
              (let [[outcome value] (m/? written)]
                (when (= :error outcome) (throw value)))
              (ack nil))))]
    {:receive! incoming
     :fail! failed
     :send-task send-task
     :task (m/sp
             (try
               (let [result (m/? (m/race (m/attempt (m/join vector receive-task write-task))
                                   (m/sp (let [error (m/? failed)] #(throw error)))))]
                 (result))
               (finally
                 (ended (ex-info "Runner connection closed" {:code :runner_disconnected}))
                 ((:close! channel)))))}))
