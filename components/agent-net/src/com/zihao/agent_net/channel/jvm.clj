(ns com.zihao.agent-net.channel.jvm
  "java.net.http WebSocket -> text channel. Used by the Runner client, which
   owns its socket and must not depend on Ring."
  (:import [java.net.http WebSocket]
           [java.util.function BiConsumer]))

(defn future-task
  "Adapt one CompletableFuture to the cold [ok fail] task contract. Cancelling
   the task cancels the future."
  [future]
  (fn [success failure]
    (.whenComplete future
      (reify BiConsumer
        (accept [_ value error] (if error (failure error) (success value)))))
    #(.cancel future true)))

(defn channel
  "`socket` is an atom because WebSocket$Listener supplies the socket on open,
   after this channel already exists. A send before open fails instead of
   blocking a caller. Closing aborts, which is the only teardown a bare client
   socket has."
  [socket]
  {:send! (fn [text ok fail]
            (if-let [^WebSocket ws @socket]
              ((future-task (.sendText ws text true)) ok fail)
              (fail (ex-info "WebSocket is not open" {:code :socket_not_open}))))
   :close! (fn [] (when-let [^WebSocket ws @socket] (.abort ws)))})
