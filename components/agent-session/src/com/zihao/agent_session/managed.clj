(ns com.zihao.agent-session.managed
  "Session-specific policy and stable capabilities. A handle never captures a writer."
  (:require [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-session.runtime-pool :as pool]
            [com.zihao.agent-session.store :as store]
            [missionary.core :as m]))

(defn- close! [runtime]
  ((:shutdown! runtime))
  ;; Normal shutdown completes the loop result with Cancelled. Either outcome
  ;; means the writer exited. External shutdown is synchronous.
  (when-let [result (:result runtime)] (m/attempt result)))

(defn start! [db open! now]
  (let [hour (* 60 60 1000)
        pool (pool/create {:now now :ttl (* 48 hour) :close! close!
                           :open! open! :idle? (fn [id _ _] (store/idle? db id))})
        executor (async/executor m/blk)
        sweep (m/sp
                (loop []
                  (m/? (async/task (m/sleep hour)))
                  (m/? (m/via executor
                         (try (pool/sweep! pool)
                              (catch Exception error
                                (binding [*out* *err*]
                                  (prn {:event :session-sweep-failed :class (.getName (class error))}))))))
                  (recur)))
        cancel (sweep (fn [_]) (fn [_]))]
    (assoc pool :shutdown! #(do (cancel) (pool/shutdown! pool)))))

(defn- capability [pool id target generation k]
  (case k
    (:signal :chat-index) (pool/flow pool id target k)
    :result (pool/task pool id generation k)
    (:cancel! :external-report! :external-title!)
    (fn [& args] (pool/call! pool id generation #(apply (k %) args)))
    (fn [& args] (pool/task pool id target #(apply (k %) args)))))

(defn handle [pool id loaded-only?]
  (pool/bind! pool id (if loaded-only? :loaded :any)
    (fn [runtime generation]
      (let [target (if loaded-only? generation :any)]
        (into {} (for [k (keys (dissoc runtime :shutdown! :restartable?))]
                   [k (capability pool id target generation k)]))))))
