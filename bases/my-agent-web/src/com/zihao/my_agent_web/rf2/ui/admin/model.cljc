(ns com.zihao.my-agent-web.rf2.ui.admin.model
  (:require
   [clojure.string :as str]))

(def state-path [:ui :admin])

(defn loading
  [state request-id]
  (assoc state :status :loading :request-id request-id))

(defn loaded
  [state request-id accounts]
  (if (= request-id (:request-id state))
    {:status :ready :accounts (vec accounts)}
    state))

(defn load-failed
  [state request-id http-status]
  (if (= request-id (:request-id state))
    (-> state
        (dissoc :request-id)
        (assoc :status (if (= 403 http-status) :forbidden :error)))
    state))

(defn add-account
  [state account]
  (if (some #(= (:user-id %) (:user-id account)) (:accounts state))
    state
    (update state :accounts (fnil conj []) account)))

(defn patch-account
  [state patch]
  (update state :accounts
          (fn [accounts]
            (mapv #(if (= (:user-id %) (:user-id patch)) (merge % patch) %) accounts))))

(defn provider-row-id [status]
  (or (:preset-id status) (:provider status)))

(defn replace-provider-status
  [state user-id status]
  (update state :accounts
          (fn [accounts]
            (mapv (fn [account]
                    (if (= user-id (:user-id account))
                      (update account :providers
                              #(mapv (fn [row]
                                       (if (= (provider-row-id row) (provider-row-id status)) status row))
                                     %))
                      account))
                  accounts))))

(defn render-model
  [state]
  {:state (or (:status state) :loading)
   :accounts (or (:accounts state) [])})

(defn account-state
  [account]
  (if (:active account) :active :disabled))

(defn filter-accounts
  [accounts query]
  (let [needle (some-> query str/trim str/lower-case)]
    (if (str/blank? needle)
      (vec accounts)
      (filterv (fn [{:keys [admin-label identity-type identity-value]}]
                 (or (str/includes? (str/lower-case (or identity-value "")) needle)
                     (str/includes? (str/lower-case (or admin-label "")) needle)
                     (str/includes? (str/lower-case (or identity-type "")) needle)))
               accounts))))
