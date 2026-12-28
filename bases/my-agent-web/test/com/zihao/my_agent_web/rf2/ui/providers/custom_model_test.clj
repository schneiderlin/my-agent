(ns com.zihao.my-agent-web.rf2.ui.providers.custom-model-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-model.interface.provider-presets :as provider-presets]
            [com.zihao.my-agent-web.rf2.ui.providers.catalogue :as catalogue]
            [com.zihao.my-agent-web.rf2.ui.providers.custom-model :as model]
            [com.zihao.my-agent-web.rf2.ui.providers.model :as state]))

(deftest open-code-go-models-use-the-account-provider-and-survive-key-changes
  (let [preset (some #(when (= "opencode-go" (:id %)) %) provider-presets/presets)
        provider (assoc (select-keys preset [:name :base-url :protocol])
                        :id "real-go" :credential-present? true)
        other (assoc provider :id "other" :base-url "https://other.example/v1")
        seed {:id "seed" :provider-id "real-go" :remote-model "deepseek-v4.1-flash"}
        sibling (assoc seed :id "other-model" :provider-id "other")
        initial (catalogue/missionary-catalog {:providers []} {:models []})
        seed-status (->> (assoc provider :models [seed])
                         catalogue/missionary-provider
                         (catalogue/missionary-preset-status preset))
        after-key (state/replace-provider-status initial seed-status)
        loaded (catalogue/missionary-catalog {:providers [other provider]} {:models [seed sibling]})
        go-item (some #(when (:go-models? %) %) (state/provider-items nil loaded))
        editing (state/edit-model {:model-status loaded} go-item nil)
        draft (state/model-save-draft editing "kimi-k3.1-pro")
        payload (model/missionary-model-payload draft)
        saved (state/model-saved editing (catalogue/missionary-model (assoc payload :id "new-model")))
        live (:model-status saved)
        rotated (state/replace-provider-status live (dissoc seed-status :models))
        removed (state/replace-provider-status rotated (assoc (dissoc seed-status :models) :configured false))
        go-model-ids (fn [s] (->> (:providers s) (some #(when (= "real-go" (:catalog-id %)) %))
                                  :models (mapv :id)))]
    (is (= ["seed"] (go-model-ids after-key)))
    (is (= ["other-model"] (mapv :id (:models (first (:custom-providers loaded))))))
    (is (nil? (state/model-save-draft editing "deepseek-v4.1-flash")))
    (is (nil? (state/model-save-draft editing "gpt-6-luna")))
    (is (= {:provider-id "real-go" :remote-model "kimi-k3.1-pro" :supports-images true
            :effort-options ["low" "high" "max"] :default-effort nil}
           (select-keys payload [:provider-id :remote-model :supports-images :effort-options :default-effort])))
    (is (model/missionary-model-valid? draft))
    (is (= ["seed" "new-model"] (go-model-ids rotated) (go-model-ids removed)))
    (is (nil? (state/model-save-draft (assoc editing :model-status removed) "glm-5.3")))
    (is (= ["new-model"] (go-model-ids (catalogue/remove-model removed "real-go" "seed"))))
    (is (empty? (go-model-ids (-> removed (catalogue/remove-model "real-go" "seed")
                                 (catalogue/remove-model "real-go" "new-model")))))))

(deftest custom-provider-payload-keeps-secrets-out-of-existing-key-edits
  (let [payload (model/provider-payload
                 {:id "provider-1" :name " Gateway " :base-url " https://gateway.test/v1/// "
                  :protocol "anthropic-messages" :api-key ""})]
    (is (= {:id "provider-1" :name "Gateway" :base-url "https://gateway.test/v1"
            :protocol "anthropic-messages"}
           payload))
    (is (not (contains? payload :api-key)))))

(deftest custom-provider-validation-requires-a-key-only-when-creating
  (let [draft {:name "Gateway"
               :base-url "https://gateway.test/v1/"
               :protocol "openai-responses"
               :api-key-present? false}]
    (is (not (model/provider-valid? draft)))
    (is (model/provider-valid? (assoc draft :api-key-present? true)))
    (is (model/provider-valid? (assoc draft :id "provider-1")))
    (is (not (model/provider-valid? (assoc draft :protocol "unknown"))))))

(deftest custom-model-updates-preserve-other-provider-models
  (let [status {:custom-providers
                [{:id "a" :models [{:id "a-1" :model "one"}]}
                 {:id "b" :models [{:id "b-1" :model "two"}]}]}
        updated (catalogue/update-model status "b" {:id "b-2" :model "three"})]
    (is (= [{:id "a-1" :model "one"}]
           (get-in updated [:custom-providers 0 :models])))
    (is (= ["b-1" "b-2"]
           (mapv :id (get-in updated [:custom-providers 1 :models]))))
    (is (= {:custom-providers []}
           (model/remove-provider (model/remove-provider status "a") "b")))))

(deftest custom-model-reasoning-replay-is-a-model-option
  (let [draft (model/model-draft "provider-1" nil)
        enabled (model/assoc-draft draft :reasoning-replay true)]
    (is (false? (:reasoning-replay draft)))
    (is (true? (:reasoning-replay (model/model-payload enabled))))))

(deftest model-budgets-validate-the-safety-boundary-and-round-trip-edits
  (let [draft (model/model-draft "provider-1"
                                {:model "vendor/model" :context-window 79153 :max-output-tokens 10000})]
    (is (model/model-valid? draft))
    (is (= {:provider-id "provider-1" :model "vendor/model" :label ""
            :reasoning-replay false :context-window 79153 :max-output-tokens 10000}
           (model/model-payload draft)))
    (is (not (model/model-valid? (assoc draft :context-window "79152"))))
    (doseq [invalid [nil "" "-1" "0" "10000.5" "1e5" "999999999999999999999999"]]
      (is (not (model/model-valid? (assoc draft :max-output-tokens invalid)))))))

(deftest missionary-models-keep-server-identity-separate-from-remote-name
  (let [stored {:id "server-model-id" :provider-id "provider-b"
                :name "Vision model" :remote-model "vendor/remote-name"
                :context-window 32000 :max-output-tokens 8192
                :supports-images true :effort-options ["low" "high"]
                :default-effort "high" :reasoning-replay true}
        catalog (catalogue/missionary-catalog
                 {:providers [{:id "provider-a" :protocol "anthropic-messages"}
                              {:id "provider-b" :protocol "openai-chat-completions"}]}
                 {:models [stored]})
        loaded (get-in catalog [:custom-providers 1 :models 0])]
    (is (empty? (get-in catalog [:custom-providers 0 :models])))
    (is (= "server-model-id" (:id loaded)))
    (is (= "vendor/remote-name" (:model loaded)))
    (is (= stored (model/missionary-model-payload loaded)))))

(deftest missionary-presets-bind-to-server-identities-without-hiding-custom-endpoints
  (let [preset (first provider-presets/presets)
        provider (assoc (select-keys preset [:name :base-url :protocol])
                        :id "server-id" :credential-present? true)
        custom (assoc provider :id "custom-id" :base-url "https://gateway.test/v1")
        catalog (catalogue/missionary-catalog {:providers [custom provider]} {:models []})
        status (first (:providers catalog))
        removed (catalogue/missionary-catalog {:providers [(assoc provider :credential-present? false)]}
                                         {:models []})]
    (is (= {:provider (:id preset) :catalog-id "server-id" :configured true} status))
    (is (= ["custom-id"] (mapv :id (:custom-providers catalog))))
    (is (= "server-id" (:catalog-id (first (:providers removed)))))
    (is (false? (:configured (first (:providers removed)))))
    (is (every? #(and (nil? (:catalog-id %)) (false? (:configured %)))
                (rest (:providers catalog))))))

(deftest preset-model-ids-satisfy-the-budget-boundary
  (doseq [preset model/model-presets]
    (is (model/model-valid? (assoc preset :provider-id "provider-1"))
        (str "invalid preset " (:model preset)))
    (is (boolean? (:supports-images preset)))
    (is (= (count (:effort-options preset))
           (count (distinct (:effort-options preset)))))))

(deftest model-presets-cover-the-built-in-provider-models
  (doseq [{:keys [initial-model]} provider-presets/presets]
    (let [preset (model/model-preset (:remote-model initial-model))]
      (is (= (:name initial-model) (:label preset)))
      (is (= (select-keys initial-model [:context-window :max-output-tokens
                                        :effort-options :default-effort
                                        :supports-images])
             (select-keys preset [:context-window :max-output-tokens
                                  :effort-options :default-effort
                                  :supports-images]))))))

(deftest choosing-an-upstream-model-fills-the-budgets-but-stays-editable
  (let [empty-draft (model/model-draft "provider-1" nil)
        filled (model/update-draft empty-draft :model "gpt-5.6-sol")]
    (is (= {:model "gpt-5.6-sol" :label "GPT-5.6 Sol"
            :context-window 500000 :max-output-tokens 32768}
           (select-keys filled [:model :label :context-window :max-output-tokens])))
    (is (model/model-valid? filled))
    (is (= "64000" (:context-window (model/update-draft filled :context-window "64000"))))
    (is (= "Free-form" (:label (model/update-draft filled :label "Free-form"))))
    (let [free-form (model/update-draft (model/update-draft filled :model "vendor/custom-model")
                                        :context-window "")]
      (is (= "" (:context-window free-form)))
      (is (= 32768 (:max-output-tokens free-form))))))

(deftest switching-presets-refreshes-budgets-and-keeps-hand-written-names
  (let [draft (-> (model/model-draft "provider-1" nil)
                  (model/update-draft :model "gpt-6.1-sol")
                  (model/update-draft :context-window "123456"))]
    (is (= "123456" (:context-window draft)))
    (let [switched (model/update-draft draft :model "gpt-6-luna")]
      (is (= "gpt-6-luna" (:model switched)))
      (is (= 500000 (:context-window switched)))
      (is (= "GPT-6 Luna" (:label switched))))
    (let [named (-> draft
                    (model/update-draft :label "Gateway GPT")
                    (model/update-draft :model "gpt-6-luna"))]
      (is (= "Gateway GPT" (:label named)))))
  (let [empty-draft (model/model-draft "provider-1" nil)
        free-form (model/update-draft empty-draft :model "vendor/custom-model")]
    (is (= {:model "vendor/custom-model" :label "" :context-window "" :max-output-tokens ""}
           (select-keys free-form [:model :label :context-window :max-output-tokens])))
    (is (= {:context-window 1000000 :max-output-tokens 16384}
           (select-keys (model/update-draft empty-draft :model " MiniMax-M3 ")
                        [:context-window :max-output-tokens]))
        "preset matching ignores surrounding whitespace")))

(deftest presets-carry-effort-options-and-image-support
  (let [gpt (model/update-draft (model/model-draft "provider-1" nil) :model "gpt-5.6-sol")
        minimax (model/update-draft (model/model-draft "provider-1" nil) :model "MiniMax-M3")]
    (is (= {:effort-options "low, medium, high, xhigh" :default-effort "xhigh"
            :supports-images true}
           (select-keys gpt [:effort-options :default-effort :supports-images])))
    (is (= {:effort-options "" :default-effort "" :supports-images false}
           (select-keys minimax [:effort-options :default-effort :supports-images])))
    (is (= {:effort-options ["low" "medium" "high" "xhigh"] :default-effort "xhigh"
            :supports-images true}
           (select-keys (model/missionary-model-payload gpt)
                        [:effort-options :default-effort :supports-images])))))

(deftest missionary-payload-sends-editor-text-as-server-types
  (let [draft (model/update-draft (model/model-draft "provider-1" nil)
                                  :model "gpt-5.6-sol")]
    (is (= {:name "GPT-5.6 Sol" :provider-id "provider-1" :remote-model "gpt-5.6-sol"
            :context-window 500000 :max-output-tokens 32768
            :reasoning-replay false :supports-images true
            :effort-options ["low" "medium" "high" "xhigh"] :default-effort "xhigh"}
           (model/missionary-model-payload draft)))
    (testing "editing keeps the model id so the request updates instead of creating"
      (is (= "model-1" (:id (model/missionary-model-payload
                             (assoc draft :id "model-1"))))))))

(deftest effort-settings-round-trip-between-editor-text-and-storage
  (let [draft (model/model-draft "provider-1"
                                {:model "vendor/model" :context-window 200000
                                 :max-output-tokens 8192
                                 :effort-options ["low" "high" "max"]
                                 :default-effort "max"
                                 :supports-images true})]
    (is (= "low, high, max" (:effort-options draft)))
    (is (= {:effort-options ["low" "high" "max"] :default-effort "max"
            :supports-images true}
           (select-keys (model/missionary-model-payload draft)
                        [:effort-options :default-effort :supports-images]))))
  (is (= ["low" "high"] (model/parse-effort-options " low,high ,,  ")))
  (is (= ["low" "high"] (model/parse-effort-options [" low" "high " "high"])))
  (is (= [] (model/parse-effort-options "")))
  (is (= "" (model/format-effort-options nil))))

(deftest effort-default-must-come-from-the-options
  (let [draft (model/update-draft (model/model-draft "provider-1" nil)
                                  :model "gpt-6.1-sol")]
    (is (model/effort-valid? draft))
    (is (not (model/effort-valid? (assoc draft :default-effort "ultra"))))
    (is (not (model/model-valid? (assoc draft :default-effort "ultra"))))
    (testing "editing the options drops a default that is no longer offered"
      (let [narrowed (model/update-draft draft :effort-options "low, high")]
        (is (= "" (:default-effort narrowed)))
        (is (model/effort-valid? narrowed))))
    (testing "free-form models may send no effort at all"
      (let [cleared (model/update-draft draft :effort-options "")]
        (is (= {:effort-options "" :default-effort ""}
               (select-keys cleared [:effort-options :default-effort])))
        (is (model/effort-valid? cleared))
        (is (nil? (:default-effort (model/missionary-model-payload cleared))))))))
