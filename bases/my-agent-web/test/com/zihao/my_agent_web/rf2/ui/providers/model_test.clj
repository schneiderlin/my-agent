(ns com.zihao.my-agent-web.rf2.ui.providers.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.ui.providers.catalogue :as catalogue]
   [com.zihao.my-agent-web.rf2.ui.providers.model :as model]))

(deftest official-model-parameters-are-read-only
  (let [official (catalogue/missionary-model {:id "m" :preset-id "official"})]
    (is (nil? (:model-editor (model/edit-model {} {:id "p"} official))))
    (is (some? (:model-editor (model/edit-model {} {:id "p"} (assoc official :preset-id "")))))))

(deftest provider-items-unify-account-and-api-key-status
  (let [items (model/provider-items
               {:state :signed_in}
               {:providers [{:provider "kimi"
                             :configured true
                             :key-suffix "a9F2"}
                            {:provider "minimax"
                             :configured false}
                            {:provider "opencode-go"
                             :configured false}]})]
    (is (= ["chatgpt" "kimi" "minimax" "opencode-go"] (mapv :id items)))
    (is (= [:account :api-key :api-key :api-key] (mapv :kind items)))
    (is (= [:signed_in :configured :unconfigured :unconfigured] (mapv :state items)))
    (is (= "a9F2" (:key-suffix (second items))))
    (is (= "OpenCode Go" (:label (last items))))))

(deftest provider-status-replacement-keeps-the-overview-current
  (let [result (model/replace-provider-status
                {:providers [{:provider "kimi" :configured false}
                             {:provider "minimax" :configured true}
                             {:provider "opencode-go" :configured false}]}
                {:provider "opencode-go" :configured true :key-suffix "4F1a"})]
    (is (= [{:provider "kimi" :configured false}
            {:provider "minimax" :configured true}
            {:provider "opencode-go" :configured true :key-suffix "4F1a"}]
           (:providers result)))))

(deftest missionary-reuses-key-panels-and-preserves-selection-after-loading
  (let [catalog {:missionary? true
                 :providers [{:provider "preset" :catalog-id "server-id" :configured true}]
                 :custom-providers [{:id "custom-id" :name "Custom" :models []}]}
        state (model/loaded model/initial-state catalog)]
    (is (= [:api-key :custom] (mapv :kind (model/provider-items nil catalog))))
    (is (= "preset" (:selected-provider state)))
    (is (= "custom-id" (:selected-provider
                        (model/loaded (assoc state :selected-provider "custom-id") catalog))))
    (is (= "server-id" (get-in (model/provider-key-saved state "preset"
                                {:provider "preset" :catalog-id "server-id" :configured false})
                              [:model-status :providers 0 :catalog-id])))))
