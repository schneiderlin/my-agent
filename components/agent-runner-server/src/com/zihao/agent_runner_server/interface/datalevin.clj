(ns com.zihao.agent-runner-server.interface.datalevin
  (:require [clojure.edn :as edn]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn import-catalogue! [tx server pairs]
  (let [rows (jdbc/execute! server ["SELECT * FROM runner_catalogue"]
                            {:builder-fn rs/as-unqualified-lower-maps})
        by-id (into {} (map (juxt :id identity)) rows)]
    (d/transact!
     tx (mapv (fn [id]
                (let [{:keys [user_id name directories_edn] :as row} (get by-id id)
                      paired (get pairs id)]
                  (when (and row paired (not= user_id paired))
                    (throw (ex-info "Runner catalogue and pairing disagree" {})))
                  (cond-> {:runner/id id}
                    row (assoc :runner/owner [:user/id user_id] :runner/name name
                               :runner/directories (edn/read-string directories_edn))
                    paired (assoc :runner/paired-user [:user/id paired]))))
              (distinct (concat (keys by-id) (keys pairs)))))))

(defn- directory [r]
  (let [owner (:runner/owner r)]
    (when (and (:user/active? owner) (= (:db/id owner) (:db/id (:runner/paired-user r))))
      {:user-id (:user/id owner) :id (:runner/id r) :display-name (:runner/name r) :directories (:runner/directories r)})))

(defn catalogue [conn]
  {:lookup #(directory (d/entity @conn [:runner/id %]))
   :rows (fn [uid]
           (let [db @conn]
             (when-let [owner (d/entid db [:user/id uid])]
               (into {} (for [dt (d/datoms db :ave :runner/owner owner)
                              :let [row (directory (d/entity db (:e dt)))] :when row] [(:id row) row])))))
   :report! (fn [uid id display-name dirs]
              (d/with-transaction [tx conn]
                (let [r (d/entity @tx [:runner/id id]) paired (:runner/paired-user r)]
                  (when-not (and (:user/active? paired) (= uid (:user/id paired))
                                 (or (nil? (:runner/owner r)) (= uid (:user/id (:runner/owner r)))))
                    (throw (ex-info "Unpaired Runner" {:code :runner_not_found})))
                  (d/transact! tx [{:db/id (:db/id r) :runner/owner (:db/id paired) :runner/directories dirs
                                    :runner/name (or display-name (:runner/name r) "Runner")}])
                  (directory (d/entity @tx [:runner/id id])))))})

(defn import-deliveries! [conn source]
  (transduce
   (comp (map (fn [{:keys [execution_key request_edn result_edn phase]}]
                (when-not (and (#{"pending" "ack" "done"} phase) (= (= "pending" phase) (nil? result_edn)))
                  (throw (ex-info "Inconsistent delivery" {})))
                (cond-> {:delivery/key execution_key :delivery/request (edn/read-string request_edn)
                         :delivery/phase (keyword phase)}
                  result_edn (assoc :delivery/result (edn/read-string result_edn)))))
         (partition-all 256))
   (completing (fn [n batch] (d/transact! conn batch) (+ n (count batch)))) 0
   (jdbc/plan source ["SELECT * FROM runner_deliveries"] {:builder-fn rs/as-unqualified-lower-maps})))

(defn delivery [snapshot key]
  (when-let [row (d/pull snapshot [:delivery/request :delivery/result :delivery/phase]
                         [:delivery/key (pr-str key)])]
    {:key key :phase (:delivery/phase row) :request (:delivery/request row) :result (:delivery/result row)}))

(defn accept! [conn key request]
  (d/with-transaction [tx conn]
    (if-let [row (delivery @tx key)]
      (if (= request (:request row)) row
          (throw (ex-info "Conflicting request" {:code :execution_key_conflict})))
      (do (d/transact! tx [{:delivery/key (pr-str key) :delivery/request request :delivery/phase :pending}])
          (delivery @tx key)))))

(defn settle! [conn key result ack-required?]
  (d/with-transaction [tx conn]
    (let [row (delivery @tx key)]
      (cond
        (= :pending (:phase row))
        (d/transact! tx [{:db/id [:delivery/key (pr-str key)] :delivery/result result
                          :delivery/phase (if ack-required? :ack :done)}])
        (or (nil? row) (not= result (:result row)))
        (throw (ex-info "Conflicting result" {:code :delivery_settlement_conflict}))))))

(defn acknowledged! [conn key]
  (d/with-transaction [tx conn]
    (when (= :ack (:phase (delivery @tx key)))
      (d/transact! tx [[:db/add [:delivery/key (pr-str key)] :delivery/phase :done]]))))

(defn- authorized! [lease? db [sid turn _ _ :as key] {:keys [session-id runner-id sandbox] :as request}]
  (let [thread (d/entity db [:thread/id sid]) owner (:thread/owner thread)
        generation (:writer-generation (:thread/control thread))
        runner (when runner-id (d/entity db [:runner/id runner-id]))]
    (when-not (and (= sid session-id) (:user/active? owner)
                   (if (= :sandbox (:thread/kind thread))
                     (lease? db thread runner request)
                     (and (nil? sandbox) (= (:db/id owner) (:db/id (:runner/paired-user runner)))
                          (= runner-id (:runner/id (:thread/runner thread)))))
                   (= 4 (count key))
                   (if generation
                     (and (string? turn) (.startsWith ^String turn (str generation ":")))
                     (nat-int? turn)))
      (throw (ex-info "Delivery no longer authorized" {:code :delivery_not_authorized})))))

(defn storage [conn lease?]
  {:authorize! (fn [key request credential-id operation]
                 (let [db @conn credential (when credential-id (d/entity db [:credential/id credential-id]))
                       runner (:credential/runner credential) user (:credential/user credential)]
                   (when-not (and (false? (:credential/revoked? credential)) (:user/active? user)
                                  (= (:runner-id request) (:runner/id runner))
                                  (= (:db/id user) (:db/id (:runner/paired-user runner)))
                                  (or (nil? (:runner/owner runner)) (= (:db/id user) (:db/id (:runner/owner runner)))))
                     (throw (ex-info "Invalid Runner connection" {:code :delivery_not_authorized})))
                   (when-not (= operation :ack) (authorized! lease? db key request))))
   :load! (fn [key]
            (let [db @conn row (delivery db key)]
              ;; Recovery starts directly from pending rows, without a new accept.
              (when (= :pending (:phase row)) (authorized! lease? db key (:request row)))
              row))
   :accept! (fn [key request]
              (d/with-transaction [tx conn]
                (authorized! lease? @tx key request)
                (accept! tx key request)))
   :settle! (partial settle! conn)
   :acknowledged! (partial acknowledged! conn)
   :compact! (fn [key original projected]
               (d/with-transaction [tx conn]
                 (let [row (delivery @tx key)]
                   (when (and (#{:ack :done} (:phase row)) (= original (:result row)))
                     (d/transact! tx [[:db/add [:delivery/key (pr-str key)] :delivery/result projected]])))))
   :unfinished (fn []
                 (let [db @conn]
                   (vec (for [phase [:ack :pending] dt (d/datoms db :ave :delivery/phase phase)]
                          (edn/read-string (:delivery/key (d/entity db (:e dt))))))))})
