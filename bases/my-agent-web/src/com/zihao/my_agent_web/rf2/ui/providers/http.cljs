(ns com.zihao.my-agent-web.rf2.ui.providers.http
  "Provider settings transport. The existing BAML commands remain unchanged."
  (:require [com.zihao.agent-model.interface.provider-presets :as provider-presets]
            [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
            [com.zihao.my-agent-web.rf2.ui.providers.catalogue :as catalogue]))

(defn- resource-path [resource id]
  (str "/api/" resource "/" (js/encodeURIComponent id)))

(defn load! [missionary?]
  (if missionary?
    (-> (js/Promise.all #js [(chat-surface/get-json! "/api/providers")
                            (chat-surface/get-json! "/api/models")])
        (.then (fn [results]
                 (catalogue/missionary-catalog (aget results 0) (aget results 1)))))
    (chat-surface/get-json! "/api/models")))

(defn save!
  [missionary? path payload]
  (if-not missionary?
    (chat-surface/post-json! path payload)
    (let [id (:id payload)
          request! (fn [method url body]
                     (chat-surface/request! {:method method :url url :body body}))]
      (case path
        "/api/models/custom-provider"
        (-> (request! (if id :put :post)
                      (if id (resource-path "providers" id) "/api/providers")
                      (cond-> (select-keys payload [:name :base-url :protocol])
                        (not id) (assoc :api-key (:api-key payload))))
            (.then (fn [provider]
                     (if (and id (:api-key payload))
                       (-> (request! :post (str (resource-path "providers" id) "/credentials")
                                     {:api-key (:api-key payload)})
                           (.then (fn [_] (catalogue/missionary-provider
                                          (assoc provider :credential-present? true)))))
                       (catalogue/missionary-provider provider)))))

        "/api/models/custom-model"
        (-> (request! (if id :put :post)
                      (if id (resource-path "models" id) "/api/models")
                      payload)
            (.then catalogue/missionary-model))

        "/api/models/custom-provider/delete"
        (request! :delete (resource-path "providers" (:provider-id payload)) nil)

        "/api/models/custom-model/delete"
        (request! :delete (resource-path "models" (:model-id payload)) nil)

        "/api/models/api-key"
        (let [preset (some #(when (= (:provider payload) (:id %)) %) provider-presets/presets)
              catalog-id (:catalog-id payload)]
          (cond
            (nil? preset) (js/Promise.reject (js/Error. "Unknown provider preset"))
            catalog-id
            (-> (request! :post (str (resource-path "providers" catalog-id) "/credentials")
                          {:api-key (:api-key payload)})
                (.then (fn [_]
                         (catalogue/missionary-preset-status
                          preset {:id catalog-id :credential-present? (some? (:api-key payload))}))))
            (:api-key payload)
            (-> (request! :post "/api/providers"
                          {:preset-id (:id preset) :api-key (:api-key payload)})
                (.then #(catalogue/missionary-preset-status preset (catalogue/missionary-provider %))))
            :else (js/Promise.resolve (catalogue/missionary-preset-status preset nil))))

        (js/Promise.reject (js/Error. "Unsupported provider operation"))))))
