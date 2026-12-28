(ns com.zihao.my-agent-missionary.thread-history
  "Synchronous account-bound readers for programmatic clients."
  (:require [com.zihao.agent-session-state.interface.thread-location :as location]
            [malli.core :as schema]
            [missionary.core :as m]))

(def ^:private valid-location? (schema/validator location/ThreadLocation))

(defn callbacks
  "Bind the account once. Never forward arbitrary options as Session requests."
  [sessions-ref user-id]
  (letfn [(read-owned [id opts]
            (when-not (string? id)
              (throw (ex-info "Expected Thread id" {:code :invalid_thread_id})))
            (try
              (m/? ((:read-thread! @sessions-ref) user-id (assoc opts :id id :locations? true)))
              (catch clojure.lang.ExceptionInfo e
                (if (= :session_not_found (:code (ex-data e)))
                  {:error :thread_not_found}
                  (throw e)))))]
    {:threads (fn [opts]
                (m/? ((:list-threads! @sessions-ref) user-id
                      (assoc (select-keys opts [:include-archived :include-forks :max-rows])
                             :include-ids? true))))
     :read-thread (fn [id opts]
                    (read-owned id (select-keys opts [:detail :turn :round :since :max-turns :max-chars])))
     :resolve-location (fn [address opts]
                         (if-not (valid-location? address)
                           {:error :invalid_thread_location}
                           (read-owned (:thread-id address)
                                       (assoc (select-keys opts [:before :after :max-chars])
                                              :row-id (:row-id address)))))}))
