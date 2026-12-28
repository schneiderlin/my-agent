(ns com.zihao.my-agent-missionary.spaces.observation
  (:require [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [missionary.core :as m]))

(defn snapshot [db thread]
  (let [saved (session/load-session db thread)]
    (store/require! saved :unknown_thread)
    (chat/shared-conversation thread (:state saved))))

(defn changes [revision relevant?]
  (m/relieve (fn [_ latest] latest)
    (m/observe
      (fn [notify]
        (let [key (Object.)]
          (add-watch revision key (fn [_ _ _ changed]
                                    (when (relevant? changed)
                                      (notify :refresh))))
          (notify :refresh)
          #(remove-watch revision key))))))

(defn observe [{:keys [db revision active?]} uid space thread generation]
  (let [link (sqlite/with-write-lock db (store/visible! db space uid thread))]
    (store/require! (= generation (:generation link)) :unknown_thread)
    (m/ap
      (m/?> (changes revision #{[:revoked space] [:deleted thread] thread}))
      (m/? (m/via m/blk
             (sqlite/with-write-lock db
               (store/require! (active? uid) :account_disabled)
               (store/require! (= link (store/visible! db space uid thread)) :unknown_thread)
               (assoc (snapshot db thread) :kind :snapshot)))))))

(defn posts [{:keys [db revision active?]} uid space]
  (let [membership #(or (:generation (store/one db "SELECT generation FROM space_members WHERE space=? AND member=?" space uid))
                        (store/reject! :unknown_space))
        admitted (membership)]
    (m/ap
      (let [cursor (volatile! nil)]
        (m/?> (changes revision #{[:revoked space] [:post space]}))
        ;; Notifications may coalesce. Drain the durable sequence in bounded batches.
        (loop []
          (let [after @cursor
                rows (m/? (m/via m/blk
                            (sqlite/with-write-lock db
                              (store/require! (active? uid) :account_disabled)
                              (store/require! (= admitted (membership)) :unknown_space)
                              (store/history db space (or after 0)))))]
            (vreset! cursor (or (:seq (peek rows)) after 0))
            (m/amb (if (or (nil? after) (seq rows))
                     {:kind (if after :delta :snapshot) :posts rows}
                     (m/amb))
                   (if (= 200 (count rows)) (recur) (m/amb)))))))))
