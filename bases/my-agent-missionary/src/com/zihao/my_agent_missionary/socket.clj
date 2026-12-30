(ns com.zihao.my-agent-missionary.socket
  "Authenticated, bounded WS ingress. Socket lifetime never owns session execution."
  (:require [com.zihao.agent-account.interface :as accounts]
            [clojure.edn :as edn]
            [com.zihao.flow-transport.interface :as flow]
            [com.zihao.flow-transport.interface.ring :as flow-ring]
            [com.zihao.agent-net.interface :as net]
            [missionary.core :as m]
            [ring.websocket :as ws]
            [com.zihao.agent-runner-server.interface :as runner])
  (:import [java.util.concurrent ThreadPoolExecutor TimeUnit ArrayBlockingQueue
            ThreadFactory RejectedExecutionException]))

(defn- response
  "One authenticated, bounded WS link. `profile` holds this connection kind's
   conditions. They wrap the outbound write and the inbound handoff, so neither
   protocol above them learns that the link is simulated."
  [accounts kind token make-link max-text profile]
  (let [link (atom nil) registration (atom nil) socket (atom nil)
        closed? (atom false)
        conditions (net/conditions profile)
        deliver! (:deliver! conditions)
        worker (ThreadPoolExecutor. 1 1 0 TimeUnit/MILLISECONDS (ArrayBlockingQueue. 64)
                 (reify ThreadFactory
                   (newThread [_ runnable]
                     (doto (Thread. runnable "product-ws-ingress") (.setDaemon true)))))
        close! (fn []
                 (when (compare-and-set! closed? false true)
                   (when-let [cancel (:cancel! @link)] (cancel))
                   (when-let [unregister (:unregister! @registration)] (unregister))
                   (.shutdownNow worker)
                   (when-let [s @socket] (ws/close s))))]
    {::ws/listener
     {:on-open
      (fn [s]
        (reset! socket s)
        (try
          (let [registered (accounts/register-connection! accounts kind token (fn [_] (close!)))]
            (reset! registration registered)
            (if @closed?
              ((:unregister! registered))
              (let [created (make-link (:identity registered)
                             (update (flow-ring/channel s close!)
                                     :send! (:wrap-send conditions)))]
                (reset! link created)
                (when @closed? ((:cancel! created))))))
          (catch Exception _ (close!))))
      :on-message
      (fn [_ message]
        (if (or (not (string? message)) (> (count message) max-text) @closed?)
          (close!)
          ;; A delayed frame must still enter this same bounded worker: a slow
          ;; link may not silently remove the backpressure this queue provides.
          (deliver!
            (fn []
              (try
                (.execute worker
                  (reify Runnable
                    (run [_]
                      (when-not @closed?
                        (try ((:receive-text! @link) message)
                             (catch Exception _ (close!)))))))
                (catch RejectedExecutionException _ (close!)))))))
      :on-close (fn [_ _ _] (close!))
      :on-error (fn [_ _] (close!))}}))

(defn browser-response [accounts product profile request]
  (accounts/browser-ws-identity! accounts request)
  (when-not (ws/upgrade-request? request) (accounts/fail! 400 :websocket_required))
  (response accounts :browser (accounts/cookie-token request "server-session")
    (fn [identity text-channel]
      (let [product-flow (partial (:flow-for product) (select-keys identity [:user_id :role]))
            release (:web-release request)
            transport (flow/serve! (fn [key]
                                     (if (and release (= key [:rf.scope/global :desktop/web-version {}]))
                                       (m/latest #(get % "version") (m/watch release))
                                       (product-flow key)))
                                   text-channel)]
        (assoc transport :receive-text! #(let [packet (edn/read-string %)]
                                          (when-not (map? packet) (accounts/fail! 400 :invalid_packet))
                                          ((:receive! transport) packet)))))
    (* 1024 1024)
    profile))

(defn runner-response
  ([accounts catalogue sessions profile request]
   (runner-response accounts catalogue sessions profile nil request))
  ([accounts catalogue sessions profile agent-mcp! request]
   (accounts/runner-identity! accounts request)
   (when-not (ws/upgrade-request? request) (accounts/fail! 400 :websocket_required))
   (let [token (subs (get-in request [:headers "authorization"]) 7)]
     (response accounts :runner token
       (fn [{:keys [user_id runner_id id]} text-channel]
         (let [host ((:for-user catalogue) user_id)]
           (runner/json-connection {:connect! #((:connect! host) runner_id (assoc % :credential-id id))
                                    :report! (partial (:report! host) runner_id)
                                    :agent-mcp! (when agent-mcp!
                                                  (partial agent-mcp! {:user-id user_id :runner-id runner_id}))
                                    :agent-report!
                                    (fn [{:keys [session_id execution_id item] :as report}]
                                      (when-let [runtime ((:loaded-session-for sessions) session_id)]
                                        (when-let [receive! (:external-report! runtime)]
                                          (let [metadata (:metadata ((:metadata-for sessions) user_id session_id))]
                                            (when (= runner_id (get-in metadata [:binding :runner-id]))
                                              (if (= "thread.title" (:kind item))
                                                (when (nat-int? (:revision item))
                                                  ((:external-title! runtime) execution_id (:title item)
                                                   #((:rename-external! sessions) user_id session_id % (:revision item))))
                                                (receive! report)))))))}
                                   text-channel)))
       (* 32 1024 1024)
       profile))))
