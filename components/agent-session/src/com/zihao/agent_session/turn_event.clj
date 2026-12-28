(ns com.zihao.agent-session.turn-event
  "Online-only per-user Turn events. Each live reader gets its own mailbox;
   readers that are absent or disconnected miss events by design."
  (:require [missionary.core :as m]))

(defn- mailbox-flow [mailbox]
  (m/ap (loop [] (m/amb (m/? mailbox) (recur)))))

(defn service
  "Return a live fan-out with :flow-for(user-id) and :publish!(user-id,event).
   There is no retained value, replay cursor, acknowledgement, or offline queue."
  []
  (let [readers (atom {})]
    (letfn [(release! [user-id mailbox]
              (locking readers
                (swap! readers
                       (fn [current]
                         (let [remaining (disj (get current user-id #{}) mailbox)]
                           (if (seq remaining)
                             (assoc current user-id remaining)
                             (dissoc current user-id)))))))
            (flow-for [user-id]
              (when (nil? user-id)
                (throw (ex-info "Turn events require a user id" {})))
              (fn [notify terminate]
                (let [mailbox (m/mbx)
                      released? (atom false)
                      release #(when (compare-and-set! released? false true)
                                 (release! user-id mailbox))]
                  (locking readers
                    (swap! readers update user-id (fnil conj #{}) mailbox))
                  (try
                    (let [source ((mailbox-flow mailbox)
                                  notify #(do (release) (terminate)))]
                      (reify
                        clojure.lang.IFn
                        (invoke [_] (try (source) (finally (release))))
                        clojure.lang.IDeref
                        (deref [_]
                          (try @source
                               (catch Throwable error
                                 (release)
                                 (throw error))))))
                    (catch Throwable error
                      (release)
                      (throw error))))))]
      {:flow-for flow-for
       :publish! (fn [user-id event]
                   ;; Posting to a Missionary mailbox is immediate. Snapshot the
                   ;; current readers under the same lock as acquire/release, so
                   ;; an event can only enter mailboxes that were online now.
                   (locking readers
                     (doseq [mailbox (get @readers user-id)]
                       (mailbox event))))})))
