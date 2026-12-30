(ns com.zihao.my-agent-missionary.model-http-test
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.desktop-plan :as plan]
            [com.zihao.my-agent-missionary.http :as http]
            [com.zihao.my-agent-missionary.model-http :as model-http]))

(deftest only-direct-desktop-owner-can-open-authorization
  (let [opened (atom [])
        store {:desktop-plan {:owner (atom "owner") :open-browser! #(swap! opened conj %)}}
        request #(model-http/handler store %1 {:request-method :post :uri "/api/providers/chatgpt"
                                                :local-desktop? %2 :headers {"content-type" "application/json"}
                                                :body (json/write-str {:op "authorize"})})]
    (with-redefs [plan/command! (fn [_ _] {:url "private-url" :pending true :accounts []})]
      (is (thrown? clojure.lang.ExceptionInfo (request "owner" false)))
      (is (thrown? clojure.lang.ExceptionInfo (request "other" true)))
      (is (empty? @opened))
      (is (= {:pending true :accounts []} (json/read-str (:body (request "owner" true)) :key-fn keyword)))
      (is (= ["private-url"] @opened)))))

(deftest preset-creation-and-list-wire-contract
  (let [file (java.io.File/createTempFile "model-http-" ".sqlite")]
    (try
      (let [store (models/service (.getPath file))
            request (fn [method uri data]
                      (try
                        (model-http/handler store "alice" {:request-method method :uri uri
                                                           :headers {"content-type" "application/json"}
                                                           :body (json/write-str data)})
                        (catch clojure.lang.ExceptionInfo e (http/error-response e))))
            create #(request :post "/api/providers" %)
            payload {:preset_id "minimax" :api_key "test-secret"}
            models #(get (json/read-str (:body %) :key-fn keyword) :models)]
        (is (= 422 (:status (create (assoc payload :initial_model {:max_output_tokens 1})))))
        (is (= 422 (:status (create (assoc payload :preset_id "unknown")))))
        (let [response (create payload)
              [model] (models response)]
          (is (= 201 (:status response)))
          (is (= (:preset_id payload) (:preset_id model)))
          (is (= [model] (models (request :get "/api/models" nil))))
          (is (= 422 (:status (request :put (str "/api/models/" (:id model)) {}))))))
      (finally (.delete file)))))
