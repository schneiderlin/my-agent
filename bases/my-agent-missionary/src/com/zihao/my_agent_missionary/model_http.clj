(ns com.zihao.my-agent-missionary.model-http
  (:require [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.desktop-plan :as plan]
            [com.zihao.my-agent-missionary.http :as http]))

(defn- provider-input [request]
  (let [{:keys [name protocol base_url]} (http/input request 16384)]
    {:name name :protocol (when (string? protocol) (keyword protocol)) :base-url base_url}))

(defn- model-input [data]
  (when-not (map? data)
    (throw (ex-info "Invalid model" {:status 422 :code :invalid_model})))
  (when (contains? data :preset_id)
    (throw (ex-info "Invalid model fields" {:code :invalid_model_fields})))
  (reduce-kv (fn [m source target]
               (cond-> m (contains? data source) (assoc target (get data source))))
             {} {:name :name :provider_id :provider-id :remote_model :remote-model
                 :context_window :context-window :max_output_tokens :max-output-tokens
                 :supports_images :supports-images :effort_options :effort-options
                 :default_effort :default-effort :reasoning_replay :reasoning-replay
                 :compaction_template_id :compaction-template-id}))

(defn- model-output [model]
  (if-let [id (:preset-id model)]
    (-> model (dissoc :preset-id) (assoc :preset_id id))
    model))

(defn handler
  "Actor is authenticated by com.zihao.my-agent-missionary.http; writes already passed Origin checks."
  [catalogue uid {:keys [uri request-method] :as request}]
  (let [[_ resource id action] (re-matches #"/api/(providers|models)(?:/([^/]+))?(?:/(credentials))?" uri)
        desktop (:desktop-plan catalogue)
        local? (and (:local-desktop? request) uid (= uid (some-> desktop :owner deref)))]
    (when resource
      (http/response
       (if (and (= request-method :post) (nil? id)) 201 200)
       (case [resource request-method (boolean id) action]
         ["providers" :get false nil]
         (cond-> {:providers (models/list-providers catalogue uid)}
           local? (assoc :chatgpt (plan/command! desktop {:op "status"})))
         ["providers" :post true nil]
         (do
           (when-not (and local? (= id "chatgpt"))
             (throw (ex-info "Unavailable" {:status 403 :code :forbidden})))
           (let [data (http/input request 4096)
                 command (select-keys data (if (= "rename" (:op data)) [:op :id :label] [:op :id]))
                 {:keys [url] :as result} (plan/command! desktop command)]
             ;; The authorization URL may contain an ID-token hint. Never return it to Web.
             (if (and url (not ((:open-browser! desktop) url)))
               (assoc (plan/command! desktop {:op "cancel"}) :error :browser-unavailable)
               (select-keys result [:accounts :pending :error]))))
         ["models" :get false nil]
         (cond-> {:models (mapv model-output (models/list-models catalogue uid))
                  :providers (mapv #(select-keys % [:id :name :credential-present?]) (models/list-providers catalogue uid))}
           local? (assoc :plan-accounts (mapv #(select-keys % [:id :label :email])
                                              (:accounts (plan/command! desktop {:op "status"})))))
         ["providers" :post false nil]
         (let [{:keys [name protocol base_url api_key preset_id] :as data} (http/input request 16384)]
           (if (contains? data :preset_id)
             (do
               (when-not (every? #{:preset_id :api_key} (keys data))
                 (throw (ex-info "Invalid preset fields" {:code :invalid_model_fields})))
               (update (models/create-provider! catalogue uid {:preset-id preset_id} api_key)
                       :models #(mapv model-output %)))
             (models/create-provider! catalogue uid
               {:name name :protocol (when (string? protocol) (keyword protocol)) :base-url base_url} api_key
               (when (contains? data :initial_model) (model-input (:initial_model data))))))
         ["providers" :put true nil] (models/update-provider! catalogue uid id (provider-input request))
         ["providers" :delete true nil] (do (models/delete-provider! catalogue uid id) {:deleted true})
         ["providers" :post true "credentials"]
         (do (models/set-credential! catalogue uid id (get (http/input request 16384) :api_key "")) {:updated true})
         ["models" :post false nil] (models/create-model! catalogue uid (model-input (http/input request 16384)))
         ["models" :put true nil] (models/update-model! catalogue uid id (model-input (http/input request 16384)))
         ["models" :delete true nil] (do (models/delete-model! catalogue uid id) {:deleted true})
         (throw (ex-info "Unsupported model operation" {:status 405 :code :method_not_allowed})))))))
