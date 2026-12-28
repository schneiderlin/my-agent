(ns com.zihao.agent-runner-execution.client-test
  "Fake WebSocket boundary for `com.zihao.agent-runner-execution.client`. The adapter, the JSON codec and
   the v2 handshake are exercised without a network or a real socket."
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-runner-execution.client :as client])
  (:import [java.net.http WebSocket WebSocket$Listener]
           [java.util.concurrent CompletableFuture LinkedBlockingQueue TimeUnit]))

(def ^:private timeout-ms 4000)

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue timeout-ms TimeUnit/MILLISECONDS)
      (throw (ex-info "Expected a written frame" {}))))

(defn- fake-socket
  "Records every frame the adapter writes and reports that the local write
   completed, like Ring and java.net.http both do."
  [^LinkedBlockingQueue sent aborted?]
  (reify WebSocket
    (abort [_] (reset! aborted? true))
    (isInputClosed [_] false)
    (isOutputClosed [_] false)
    (getSubprotocol [_] nil)
    (request [_ _] nil)
    (sendBinary [_ _ _] (CompletableFuture/completedFuture nil))
    (sendClose [_ _ _] (CompletableFuture/completedFuture nil))
    (sendPing [_ _] (CompletableFuture/completedFuture nil))
    (sendPong [_ _] (CompletableFuture/completedFuture nil))
    (sendText [_ data _]
      (.offer sent (json/read-str (str data) :key-fn keyword))
      (CompletableFuture/completedFuture nil))))

(defn- start!
  "Start one connection task against a fake socket. onOpen runs before the
   connect future completes, which is the platform ordering guarantee."
  [execution socket listener-atom]
  (let [done (promise)
        task (client/connection-task
               "ws://runner.test/runners/fixture" execution
               {:connect-ws
                (fn [_ listener]
                  (reset! listener-atom listener)
                  (.onOpen ^WebSocket$Listener listener socket)
                  (CompletableFuture/completedFuture socket))})
        cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))]
    {:done done :cancel cancel}))

(defn- finish!
  "The connection task is expected to end; return its outcome."
  [{:keys [done cancel]}]
  (let [result (deref done timeout-ms ::timeout)]
    (cancel)
    (if (= ::timeout result)
      (throw (ex-info "Connection task did not finish" {}))
      result)))

(defn- receive-frame! [listener socket text last?]
  (.onText ^WebSocket$Listener listener socket text last?)
  nil)

(deftest hello-then-fragmented-frames-and-one-reply-per-request
  (let [sent (LinkedBlockingQueue.) aborted? (atom false)
        socket (fake-socket sent aborted?) listener (atom nil) handled (atom [])
        execution {:handle! (fn [message] (swap! handled conj message) {:state :running})}
        connection (start! execution socket listener)]
    (try
      (is (= {:kind "hello" :protocol 2 :name "Fixture Runner" :directories []}
             (take! sent))
          "the Runner announces protocol 2 before anything else")

      ;; A welcome split across two frames decodes once, not twice.
      (receive-frame! @listener socket "{\"kind\":\"wel" false)
      (receive-frame! @listener socket "come\",\"protocol\":2}" true)

      ;; A request arriving in fragments reaches the execution service whole.
      (let [request (json/write-str {:kind "request" :request_id "a1" :op "poll"
                                     :execution_key ["s" 1 0 "tool"]})]
        (receive-frame! @listener socket (subs request 0 20) false)
        (receive-frame! @listener socket (subs request 20) true))
      (is (= {:kind "reply" :request_id "a1" :response {:state "running"}} (take! sent)))

      ;; A later message must not inherit the previous buffer.
      (receive-frame! @listener socket
                      (json/write-str {:kind "request" :request_id "a2" :op "ack"
                                       :execution_key ["s" 1 0 "tool"]}) true)
      (is (= {:kind "reply" :request_id "a2" :response {:state "running"}} (take! sent)))
      (is (= [[:poll ["s" 1 0 "tool"]] [:ack ["s" 1 0 "tool"]]]
             (mapv (juxt :op :key) @handled))
          "each decoded request reached the execution service exactly once")
      (is (not @aborted?))
      (finally ((:cancel connection))))))

(deftest a-message-before-welcome-rejects-a-stale-peer
  (let [sent (LinkedBlockingQueue.) aborted? (atom false)
        socket (fake-socket sent aborted?) listener (atom nil)
        connection (start! {:handle! (fn [_] {:state :running})} socket listener)]
    (take! sent)
    (receive-frame! @listener socket (json/write-str {:kind "hello" :protocol 1}) true)
    (let [[outcome error] (finish! connection)]
      (is (= :error outcome))
      (is (= :runner_upgrade_required (:code (ex-data error))))
      (is @aborted? "a failed adapter must still tear its own socket down"))))

(deftest a-server-close-fails-the-connection-and-aborts
  (let [sent (LinkedBlockingQueue.) aborted? (atom false)
        socket (fake-socket sent aborted?) listener (atom nil)
        connection (start! {:handle! (fn [_] {:state :running})} socket listener)]
    (take! sent)
    (receive-frame! @listener socket (json/write-str {:kind "welcome" :protocol 2}) true)
    (.onClose ^WebSocket$Listener @listener socket 1001 "server going away")
    (let [[outcome error] (finish! connection)]
      (is (= :error outcome))
      (is (= "Server closed runner connection" (ex-message error)))
      (is (= 1001 (:status (ex-data error))))
      (is @aborted?))))

(deftest a-rejected-execution-is-reported-as-a-protocol-reply
  (let [sent (LinkedBlockingQueue.) aborted? (atom false)
        socket (fake-socket sent aborted?) listener (atom nil)
        execution {:handle! (fn [_] (throw (ex-info "key reused" {:code :invalid_execution_key})))}
        connection (start! execution socket listener)]
    (try
      (take! sent)
      (receive-frame! @listener socket (json/write-str {:kind "welcome" :protocol 2}) true)
      (receive-frame! @listener socket
                      (json/write-str {:kind "request" :request_id "b1" :op "execute"
                                       :execution_key ["s" 1 0 "tool"]}) true)
      (is (= {:kind "reply" :request_id "b1"
              :response {:state "rejected"
                         :error {:message "key reused" :code "invalid_execution_key"}}}
             (take! sent))
          "a rejected call stays a reply, so the Server sees a protocol answer")
      (finally ((:cancel connection))))))
