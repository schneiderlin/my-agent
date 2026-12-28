(ns com.zihao.my-agent-web.rf2.ui.providers.go-model
  (:require [com.zihao.agent-model.interface.opencode-go :as go]))

(def preset-id "opencode-go")

(defn candidates [provider]
  (let [added (set (map :model (:models provider)))]
    (into [] (remove #(added (:model %))) go/catalog)))

(defn addable? [candidate]
  (= :chat (:protocol candidate)))

(defn model-draft
  [{:keys [configured catalog-id] :as provider} slug]
  (when (and configured catalog-id)
    (when-let [{:keys [context-window max-output-tokens] :as candidate}
               (some #(when (and (addable? %) (= slug (:model %))) %)
                     (candidates provider))]
      ;; Some upstream output limits equal the whole context. Leave room for input.
      (let [reserve (max 64 (min 4096 (quot context-window 20)))]
        (-> (select-keys candidate [:model :label :context-window :supports-images
                                    :effort-options :reasoning-replay])
            (assoc :provider-id catalog-id
                   :max-output-tokens (min max-output-tokens (- context-window reserve 1))))))))
