(ns com.zihao.my-agent-missionary.model-http
  (:require [com.zihao.agent-model.interface :as models]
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
  (let [[_ resource id action] (re-matches #"/api/(providers|models)(?:/([^/]+))?(?:/(credentials))?" uri)]
    (when resource
      (http/response
       (if (and (= request-method :post) (nil? id)) 201 200)
       (case [resource request-method (boolean id) action]
         ["providers" :get false nil] {:providers (models/list-providers catalogue uid)}
         ["models" :get false nil] {:models (mapv model-output (models/list-models catalogue uid))}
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
