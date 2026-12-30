(ns com.zihao.agent-model.interface.datalevin
  (:require [clojure.edn :as edn]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn import-catalogue! [conn source]
  (let [opts {:builder-fn rs/as-unqualified-lower-maps}
        providers (jdbc/execute! source ["SELECT * FROM model_providers"] opts)
        models (jdbc/execute! source ["SELECT * FROM user_models"] opts)
        owners (into {} (map (juxt :id :user_id)) providers)]
    (d/with-transaction [tx conn]
      (d/transact! tx (mapv (fn [{:keys [id user_id config_edn credential deleted]}]
                              (cond-> {:provider/id id :provider/owner [:user/id user_id]
                                       :provider/config (edn/read-string config_edn)
                                       :provider/deleted? (case deleted 0 false 1 true)}
                                credential (assoc :provider/credential credential))) providers))
      (d/transact! tx (mapv (fn [{:keys [id user_id provider_id config_edn]}]
                              (when-not (= user_id (owners provider_id))
                                (throw (ex-info "Missing or foreign provider" {})))
                              {:model/id id :model/owner [:user/id user_id]
                               :model/provider [:provider/id provider_id]
                               :model/config (edn/read-string config_edn)}) models)))
    {:providers (count providers) :models (count models)}))

(defn- owned [db uid attr id owner]
  (when-let [e (and id (d/entity db [attr id]))]
    (when (and (:user/active? (owner e)) (= uid (:user/id (owner e)))) e)))

(defn- provider-row [p]
  (when p {:id (:provider/id p) :config_edn (pr-str (:provider/config p))
           :credential (:provider/credential p) :deleted (if (:provider/deleted? p) 1 0)}))

(defn- model-row [m]
  (when m {:id (:model/id m) :config_edn (pr-str (:model/config m))
           :provider_id (:provider/id (:model/provider m))}))

(defn- provider! [db uid id]
  (or (owned db uid :provider/id id :provider/owner)
      (throw (ex-info "Unknown provider" {:code :provider_not_found}))))

(defn- visible [db uid attr]
  (let [owner (d/entity db [:user/id uid])]
    (when (:user/active? owner)
      (for [dt (d/datoms db :ave attr (:db/id owner))
            :let [e (d/entity db (:e dt)) p (if (= attr :model/owner) (:model/provider e) e)]
            :when (and (= uid (:user/id (:provider/owner p))) (not (:provider/deleted? p)))] e))))

(defn catalogue [conn]
  {:transaction (fn [f] (d/with-transaction [tx conn] (f (catalogue tx))))
   :provider #(provider-row (owned @conn %1 :provider/id %2 :provider/owner))
   :model #(model-row (owned @conn %1 :model/id %2 :model/owner))
   :providers #(sort-by :id (map provider-row (visible @conn % :provider/owner)))
   :models #(sort-by :id (map model-row (visible @conn % :model/owner)))
   :insert-provider! (fn [uid id config credential]
                       (when-not (:user/active? (d/entity @conn [:user/id uid]))
                         (throw (ex-info "Inactive account" {:code :user_required})))
                       (d/transact! conn [{:provider/id id :provider/owner [:user/id uid] :provider/config config
                                           :provider/credential credential :provider/deleted? false}]))
   :update-provider! (fn [uid id config]
                       (d/with-transaction [tx conn]
                         (let [p (provider! @tx uid id)]
                           (when (some #(:preset-id (:model/config (d/entity @tx (:e %))))
                                       (d/datoms @tx :ave :model/provider (:db/id p)))
                             (throw (ex-info "Official provider" {:code :invalid_provider})))
                           (when-not (:provider/deleted? p)
                             (d/transact! tx [[:db/add (:db/id p) :provider/config config]])))))
   :credential! (fn [uid id key delete?]
                  (d/with-transaction [tx conn]
                    (let [eid (:db/id (provider! @tx uid id))]
                      (d/transact! tx (cond-> [(if key [:db/add eid :provider/credential key]
                                                 [:db/retract eid :provider/credential])]
                                        delete? (conj [:db/add eid :provider/deleted? true]))))))
   :save-model! (fn [uid id pid config new?]
                  (d/with-transaction [tx conn]
                    (let [p (provider! @tx uid pid)]
                      (when (:provider/deleted? p) (throw (ex-info "Deleted provider" {:code :provider_not_found})))
                      (when-not (if new? (not (d/entid @tx [:model/id id])) (owned @tx uid :model/id id :model/owner))
                        (throw (ex-info "Invalid model" {:code :model_not_found})))
                      (d/transact! tx [{:model/id id :model/owner [:user/id uid] :model/provider (:db/id p)
                                        :model/config config}]))))
   :delete-model! (fn [uid id]
                    (d/with-transaction [tx conn]
                      (when-let [m (owned @tx uid :model/id id :model/owner)]
                        (d/transact! tx [[:db/retractEntity (:db/id m)]]))))})
