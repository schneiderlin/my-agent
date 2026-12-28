(ns com.zihao.my-agent-web.rf2.ui.chatgpt-account.model
  (:require
   [clojure.string :as str]))

(def status-resource ::status)
(def ui-path [:ui :chatgpt-account])

(defn resource-query
  []
  {:resource status-resource
   :params {}})

(def start-login-action "chatgpt-account/start-device-login")
(def cancel-login-action "chatgpt-account/cancel-device-login")
(def logout-action "chatgpt-account/logout")
(def relogin-action "chatgpt-account/relogin")
(def retry-action "chatgpt-account/retry-status")
(def copy-code-action "chatgpt-account/copy-user-code")
(def open-verification-action "chatgpt-account/open-verification")

(defn- lookup
  [m & keys]
  (some #(when (contains? m %) (get m %)) keys))

(defn- payload
  [response]
  (or (:auth response)
      (:account-status response)
      (:account_status response)
      response
      {}))

(defn- normalize-domain-status
  [value]
  (let [status (some-> value name str/lower-case (str/replace "-" "_"))]
    (case status
      "signed_out" :signed_out
      "logged_out" :signed_out
      "device_authorization_pending" :device_authorization_pending
      "pending" :device_authorization_pending
      "signed_in" :signed_in
      "logged_in" :signed_in
      "reauth_required" :reauth_required
      "error" :reauth_required
      nil)))

(defn- present-value
  [value]
  (when (and (some? value) (not (str/blank? (str value))))
    (str value)))

(defn- pending-model
  [data]
  (let [device (or (:device-authorization data)
                   (:device_authorization data)
                   (:device data)
                   data)]
    {:verification-uri (present-value
                        (lookup device :verification-uri :verification_uri
                                :verification-url :verification_url :url))
     :user-code (present-value (lookup device :user-code :user_code :code))
     :expires-at (present-value (lookup device :expires-at :expires_at))
     :expires-in-seconds (lookup device :expires-in-seconds :expires_in_seconds
                                 :expires-in :expires_in)}))

(def ^:private account-fields
  [[:display-name "Name" [:display-name :display_name :name]]
   [:email "Email" [:email]]
   [:plan "Plan" [:plan :plan-type :plan_type :subscription]]
   [:account-id "Account ID" [:account-id :account_id :id]]
   [:auth-mode "Authentication" [:auth-mode :auth_mode]]])

(defn- account-model
  [data]
  (let [account (or (:account data) (:user data) data)]
    (into []
          (keep (fn [[id label keys]]
                  (when-let [value (present-value (apply lookup account keys))]
                    {:id id :label label :value value})))
          account-fields)))

(defn render-model
  "Normalize the status resource into UI-safe data. Only explicitly allowed
  account fields survive this boundary; authentication tokens never do."
  [resource-state ui-state]
  (let [{:keys [status data error]} (or resource-state {})
        data* (payload data)
        domain-status (normalize-domain-status
                       (lookup data* :status :state :auth-status :auth_status))
        page-state (cond
                     (= :error status) :error
                     domain-status domain-status
                     (or (nil? status) (#{:idle :loading :fetching} status)) :loading
                     :else :error)]
    (merge
     (cond-> {:state page-state
              :refreshing? (and (= :fetching status) (some? domain-status))
              :command-pending (:command-pending ui-state)
              :command-error (:command-error ui-state)}
       (= :error page-state)
       (assoc :error
              (or error {:code "invalid_status"
                         :message "The account status response was not recognized."})))
     (case page-state
       :device_authorization_pending (pending-model data*)
       :signed_in {:account-fields (account-model data*)}
       :reauth_required {:reason (present-value
                                  (lookup data* :reason :message :detail :error))}
       {}))))
