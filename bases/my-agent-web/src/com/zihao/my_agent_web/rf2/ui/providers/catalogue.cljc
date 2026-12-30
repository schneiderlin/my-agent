(ns com.zihao.my-agent-web.rf2.ui.providers.catalogue
  (:require [com.zihao.agent-model.interface.provider-presets :as provider-presets]
            [com.zihao.my-agent-web.rf2.ui.providers.go-model :as go]))

(defn missionary-model [model]
  (-> (select-keys model [:id :provider-id :preset-id :context-window :max-output-tokens
                         :reasoning-replay :supports-images :effort-options :default-effort
                         :compaction-template-id])
      (assoc :label (:name model) :model (:remote-model model))))

(defn missionary-provider [provider]
  (cond-> (-> (select-keys provider [:id :name :protocol :base-url :credential-present?])
              (update :protocol #(if (keyword? %) (name %) %)))
    (contains? provider :models) (assoc :models (mapv missionary-model (:models provider)))))

(defn missionary-preset-status [preset provider]
  (cond-> {:provider (:id preset)
           :catalog-id (:id provider)
           :configured (boolean (:credential-present? provider))}
    (and (= go/preset-id (:id preset)) (contains? provider :models))
    (assoc :models (:models provider))))

(defn missionary-catalog [{:keys [chatgpt] :as providers} models]
  (let [by-provider (group-by :provider-id (map missionary-model (:models models)))
        providers (mapv #(assoc (missionary-provider %) :models (vec (get by-provider (:id %))))
                        (:providers providers))
        presets (mapv (fn [preset]
                        (missionary-preset-status
                         preset (provider-presets/matching-provider preset providers)))
                      provider-presets/presets)
        preset-ids (set (keep :catalog-id presets))]
    (cond-> {:missionary? true
             :providers presets
             :custom-providers (into [] (remove #(preset-ids (:id %))) providers)}
      chatgpt (assoc :chatgpt chatgpt))))

(defn- update-provider-models [model-status provider-id f]
  (let [managed? (some #(and (contains? % :models) (= provider-id (:catalog-id %)))
                       (:providers model-status))]
    (update model-status (if managed? :providers :custom-providers)
            (fn [providers]
              (mapv #(if (= provider-id ((if managed? :catalog-id :id) %))
                       (update % :models f)
                       %)
                    providers)))))

(defn update-model [model-status provider-id model]
  (update-provider-models model-status provider-id
                          (fn [models]
                            (let [models (vec models)
                                  index (first (keep-indexed #(when (= (:id model) (:id %2)) %1) models))]
                              (if index (assoc models index model) (conj models model))))))

(defn remove-model [model-status provider-id model-id]
  (update-provider-models model-status provider-id
                          (fn [models] (into [] (remove #(= model-id (:id %))) models))))
