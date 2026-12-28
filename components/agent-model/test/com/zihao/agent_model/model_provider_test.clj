(ns com.zihao.agent-model.model-provider-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-model.interface.provider-presets :as presets]
            [com.zihao.agent-model.model-provider :as p]))

(defn with-catalogue [f]
  (let [file (java.io.File/createTempFile "missionary-models-" ".sqlite")
        path (.getPath file)]
    (try (f (p/service path) path)
         (finally (doseq [suffix ["" "-wal" "-shm"]] (io/delete-file (str path suffix) true))))))
(def provider {:name "Private endpoint" :protocol :openai-chat-completions :base-url "https://example.invalid/v1"})
(defn model [provider-id]
  {:name "My model" :provider-id provider-id :remote-model "remote-1"
   :context-window 10000 :max-output-tokens 1000 :supports-images true
   :effort-options ["low" "high"] :default-effort "high"})
(defn code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))

(deftest official-model-follows-code-without-changing-custom-or-frozen-selections
  (with-catalogue
    (fn [s path]
      (let [preset (first presets/presets)
            ref-data {:preset-id (:id preset)}
            created (p/create-provider! s "alice" ref-data "key")
            pid (:id created)
            official (first (:models created))
            mid (:id official)
            params (assoc (:initial-model preset) :provider-id pid)
            custom (p/create-model! s "alice" params)
            frozen (p/resolve-config s "alice" mid nil)
            revised (update params :max-output-tokens dec)]
        (is (= (merge params ref-data {:id mid}) official))
        (is (= :invalid_model_fields (code #(p/update-model! s "alice" mid revised))))
        (is (= :invalid_provider (code #(p/update-provider! s "alice" pid provider))))
        (is (= :invalid_model_fields (code #(p/create-model! s "alice" (merge params ref-data)))))
        (with-redefs [presets/presets [(update-in preset [:initial-model :max-output-tokens] dec)]]
          (let [reopened (p/service path)]
            (is (= #{(merge official revised) custom} (set (p/list-models reopened "alice"))))
            (is (= (update frozen :max-output-tokens dec) (p/resolve-config reopened "alice" mid nil)))
            (is (= (assoc revised :id (:id custom)) (p/update-model! s "alice" (:id custom) revised)))))
        (p/delete-model! s "alice" mid)
        (p/set-credential! s "alice" pid "rotated")
        (is (= [(:id custom)] (mapv :id (p/list-models s "alice"))))))))

(deftest persistent-isolated-catalogue-and-secret-free-dtos
  (with-catalogue
    (fn [s path]
      (let [provider-id (:id (p/create-provider! s "alice" provider "test-secret"))
            model-id (:id (p/create-model! s "alice" (model provider-id)))
            restarted (p/service path)]
        (is (= provider-id (:id (first (p/list-providers restarted "alice")))))
        (is (= model-id (:id (first (p/list-models restarted "alice")))))
        (is (empty? (p/list-providers s "bob")))
        (is (empty? (p/list-models s "bob")))
        (doseq [operation [#(p/current-credential s "bob" provider-id)
                           #(p/set-credential! s "bob" provider-id "stolen")
                           #(p/delete-provider! s "bob" provider-id)
                           #(p/update-provider! s "bob" provider-id provider)]]
          (is (= :provider_not_found (code operation))))
        (is (= :model_not_found (code #(p/resolve-config s "bob" model-id nil))))
        (is (= :provider_not_found (code #(p/create-model! s "bob" (model provider-id)))))
        (is (= :model_not_found (code #(p/delete-model! s "bob" model-id))))
        (is (= :invalid_model_fields
               (code #(p/create-provider! s "bob" (assoc provider :id provider-id :user-id "alice") "x"))))
        (is (= :user_required (code #(p/list-models s nil))))
        (is (not (str/includes? (pr-str [(p/list-models s "alice") (p/list-providers s "alice")
                                        (p/resolve-config s "alice" model-id nil)]) "test-secret")))))))

(deftest frozen-execution-survives-edits-and-model-deletion-with-current-credentials
  (with-catalogue
    (fn [s _]
      (let [pid (:id (p/create-provider! s "alice" provider "first-key"))
            mid (:id (p/create-model! s "alice" (model pid)))
            frozen (p/resolve-config s "alice" mid nil)]
        (is (= "high" (:effort frozen)))
        (p/update-provider! s "alice" pid (assoc provider :base-url "https://changed.invalid"))
        (p/update-model! s "alice" mid (assoc (model pid) :remote-model "remote-2" :context-window 20000))
        (is (= "remote-2" (:remote-model (p/resolve-config s "alice" mid "low"))))
        (p/set-credential! s "alice" pid nil)
        (is (= :provider_credential_missing (code #(p/current-credential s "alice" pid))))
        (is (= pid (:id (first (p/list-providers s "alice")))))
        (is (false? (:credential-present? (first (p/list-providers s "alice")))))
        (is (= [mid] (mapv :id (p/list-models s "alice"))))
        (p/delete-model! s "alice" mid)
        (is (= :model_not_found (code #(p/resolve-config s "alice" mid nil))))
        (is (= "remote-1" (:remote-model frozen)))
        (is (= (:base-url provider) (:base-url frozen)))
        (is (= 10000 (:context-window frozen)))
        (p/set-credential! s "alice" pid "rotated-key")
        (is (= "rotated-key" (p/current-credential s "alice" (:provider-id frozen))))
        (p/delete-provider! s "alice" pid)
        (is (= :provider_credential_missing (code #(p/current-credential s "alice" pid))))
        (is (empty? (p/list-providers s "alice")))
        (p/set-credential! s "alice" pid "repaired-key")
        (is (= "repaired-key" (p/current-credential s "alice" pid)))
        (is (empty? (p/list-providers s "alice")))
        (is (not= pid (:id (p/create-provider! s "alice" provider "new-key"))))))))

(deftest declaration-validation-and-deleted-provider-selection
  (with-catalogue
    (fn [s _]
      (let [pid (:id (p/create-provider! s "alice" provider "key"))
            mid (:id (p/create-model! s "alice" (assoc (model pid) :effort-options [] :default-effort nil)))]
        (is (not (contains? (p/resolve-config s "alice" mid nil) :effort)))
        (is (= :invalid_effort (code #(p/resolve-config s "alice" mid "high"))))
        (doseq [patch [{:context-window 0} {:max-output-tokens -1} {:max-output-tokens 10000}
                       {:supports-images nil} {:effort-options ["low" "low"]} {:default-effort "unknown"}
                       {:api-key "must-not-store"}]]
          (is (some? (code #(p/create-model! s "alice" (merge (model pid) patch))))))
        (p/delete-provider! s "alice" pid)
        (is (empty? (p/list-models s "alice")))
        (is (= :provider_not_found (code #(p/resolve-config s "alice" mid nil))))))))

(deftest provider-and-initial-model-are-created-atomically
  (with-catalogue
    (fn [s path]
      (is (= :invalid_model
             (code #(p/create-provider! s "alice" provider "test-key"
                      (assoc (model "ignored") :context-window 0)))))
      (is (empty? (p/list-providers s "alice")))
      (is (empty? (p/list-models s "alice")))
      (let [created (p/create-provider! s "alice" provider "test-key" (model "untrusted-provider"))
            initial (first (:models created))
            reopened (p/service path)]
        (is (= (:id created) (:provider-id initial)))
        (is (= "high" (:effort (p/resolve-config reopened "alice" (:id initial) nil))))
        (is (= [initial] (p/list-models reopened "alice")))
        (is (empty? (p/list-models reopened "bob")))
        (is (not (str/includes? (pr-str created) "test-key")))))))
