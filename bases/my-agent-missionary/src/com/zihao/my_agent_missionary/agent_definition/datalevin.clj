(ns com.zihao.my-agent-missionary.agent-definition.datalevin
  (:require [clojure.string :as str]
            [com.zihao.my-agent-missionary.agent-definition :as host]
            [datalevin.core :as d]))

(defn- owner! [db uid]
  (let [user (d/entity db [:user/id uid])]
    (when-not (:user/active? user)
      (throw (ex-info "Account disabled" {:status 403 :code :account_disabled})))
    (:db/id user)))

(defn- record-of [e]
  (when e
    {:id (:definition/id e) :name (:definition/name e) :prompt (:definition/prompt e)
     :tool-ids (:definition/tool-ids e)}))

(defn- referenced? [db owner id]
  (or (some #(= id (:bot/definition-id (d/entity db (:e %)))) (d/datoms db :ave :bot/owner owner))
      (some (fn [dt]
              (let [t (d/entity db (:e dt)) metadata (:thread/metadata t)]
                (or (= id (:thread/agent-id t)) (= id (:agent-id metadata))
                    (= id (get-in metadata [:config :agent-definition :id])))))
            (d/datoms db :ave :thread/owner owner))))

(defn- write! [conn uid id {:keys [name prompt tool-ids]} op]
  (d/with-transaction [tx conn]
    (let [db @tx owner (owner! db uid) eid (d/entid db [:definition/key [owner id]])]
      (when-not (= (= op :create) (nil? eid))
        (throw (ex-info "Agent not found" {:status 404 :code :agent_not_found})))
      (when (and (= op :delete) (referenced? db owner id))
        (throw (ex-info "Agent in use" {:status 409 :code :agent_in_use})))
      (d/transact! tx [(if (= op :delete) [:db/retractEntity eid]
                         (cond-> {:definition/owner owner :definition/id id :definition/name name
                                  :definition/prompt prompt :definition/tool-ids tool-ids}
                           eid (assoc :db/id eid)))]))))

(defn directory [conn]
  (host/directory
   {:definitions
    {:lookup (fn [uid id]
               (let [db @conn]
                 (record-of (d/entity db [:definition/key [(owner! db uid) id]]))))
     :rows (fn [uid]
             (let [db @conn]
               (sort-by (juxt (comp str/lower-case :name) :id)
                        (map #(record-of (d/entity db (:e %)))
                             (d/datoms db :ave :definition/owner (owner! db uid))))))
     :write! (partial write! conn)}} host/definition))
