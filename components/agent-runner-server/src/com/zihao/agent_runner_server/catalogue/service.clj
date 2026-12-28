(ns com.zihao.agent-runner-server.catalogue.service
  "Trusted host capabilities; hosts bind user identity before exposing signals.
   Own one service per database/registry pair and shut it down on host stop."
  (:require [clojure.string :as str]
            [missionary.core :as m]
            [com.zihao.agent-runner-server.catalogue.store :as store]
            [com.zihao.agent-runner-server.registry :as registry]
            [com.zihao.agent-runner-server.server :as server]
            [com.zihao.agent-session-index.interface :as index]))

(defn- user! [user-id]
  (when-not (and (string? user-id) (not (str/blank? user-id)))
    (throw (ex-info "Runner catalogue requires a user id" {:code :user_required}))))

(defn service
  "db is a Server JDBC datasource, shared with delivery if desired. No socket
   protocol or authentication is added. :for-user binds a TRUSTED host identity.
   Its report! [id metadata] commits before publish;
   connect! [id wire-channel] admits a previously reported, owned Runner.
   validate-directory! [id path] is for session CREATION only and requires a live
   Runner; never call it during execution of an existing binding.
   signal emits {:kind :snapshot|:delta :runners {id metadata-or-patch}}.
   Stop observers before shutdown!, which detaches registry notifications."
  [db runners]
  (store/initialize! db)
  (let [presence (fn [row] (assoc row :online? (boolean (registry/lookup runners (:id row)))))
        query (fn [user-id]
                (locking runners
                  (update-vals (store/rows db user-id) presence)))
        index (index/service (fn [user-id] (m/sp (query user-id))))
        watch-key (Object.)
        stopped? (atom false)
        running! #(when @stopped?
                    (throw (ex-info "Runner catalogue stopped" {:code :catalogue_stopped})))
        owned! (fn [user-id id]
                 (let [row (store/lookup db id)]
                   (when-not (and row (= user-id (:user-id row)))
                     (throw (ex-info "Unknown user Runner" {:code :runner_not_found :runner-id id})))
                   row))]
    (add-watch runners watch-key
      (fn [_ _ before after]
        (locking runners
          (doseq [id (into (set (keys before)) (keys after))
                  :when (not= (contains? before id) (contains? after id))]
            (when-let [row (store/lookup db id)]
              ((:changed! index) (:user-id row) {id {:online? (:online? (presence row))}}))))))
    {:for-user
     (fn [user-id]
       (user! user-id)
       (running!)
       {:snapshot (fn [] (running!) (query user-id))
        :signal (fn [notify terminate]
                  (running!)
                  (let [source (((:signal-for index) user-id) notify terminate)]
                    (reify
                      clojure.lang.IFn
                      (invoke [_] (source))
                      clojure.lang.IDeref
                      (deref [_]
                        (let [{:keys [kind sessions]} @source]
                          {:kind kind :runners sessions})))))
        :report! (fn [id report]
                   (locking runners
                     (running!)
                     (let [row (presence (store/report! db user-id id report))]
                       ((:changed! index) user-id {id row})
                       row)))
        :connect! (fn [id wire-channel]
                    (locking runners
                      (running!)
                      (owned! user-id id)
                      (server/connect! runners id wire-channel)))
        :validate-directory!
        (fn [id path]
          (locking runners
            (running!)
            (let [row (owned! user-id id)]
              (when-not (registry/lookup runners id)
                (throw (ex-info "Runner must be online to create a session"
                         {:code :runner_offline :runner-id id})))
              (when-not (some #{path} (:directories row))
                (throw (ex-info "Directory was not reported by Runner"
                         {:code :runner_directory_not_allowed :runner-id id :workdir path})))
              {:runner-id id :workdir path})))})
     :shutdown! #(locking runners
                   (reset! stopped? true)
                   (remove-watch runners watch-key))}))
