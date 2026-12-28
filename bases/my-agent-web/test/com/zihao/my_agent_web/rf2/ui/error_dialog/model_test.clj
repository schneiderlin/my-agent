(ns com.zihao.my-agent-web.rf2.ui.error-dialog.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.interface :as command-model]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.model :as model]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.paths :as paths]))

(defn- failed-state
  [message updated-at-ms]
  (command-model/mark-failed
   {}
   {:source :thread-list
    :action "thread-list/create-thread"
    :op "threads/new"}
   {:message message
    :http-status 400
    :response-body {:error {:message message}}}
   updated-at-ms))

(deftest error-dialog-render-model
  (testing "latest command failure becomes an open dialog render model"
    (let [render-model (model/build-render-model (failed-state "Unknown workdir" 10))]
      (is (= true (:open? render-model)))
      (is (= "Unknown workdir" (:message render-model)))
      (is (= "thread-list/create-thread" (:action render-model)))
      (is (= "threads/new" (:op render-model)))
      (is (= 400 (:http-status render-model)))))

  (testing "dismissal hides only the acknowledged command failure"
    (let [state (failed-state "Unknown workdir" 10)
          render-model (model/build-render-model state)
          dismissed (model/dismiss state render-model)]
      (is (= (:signature render-model)
             (get-in dismissed paths/dismissed-signature-path)))
      (is (= false (:open? (model/build-render-model dismissed))))
      (is (= true (:open? (model/build-render-model
                           (command-model/mark-failed dismissed
                                                      {:source :thread-list
                                                       :action "thread-list/create-thread"
                                                       :op "threads/new"}
                                                      {:message "Still unknown"}
                                                      11))))))))

(deftest command-error-message-selection
  (testing "structured backend errors take precedence over the generic HTTP fallback"
    (doseq [code [:session_busy "runner_offline"]]
      (is (= (name code)
             (model/command-error-message
              {:error {:message "HTTP 409"
                       :response-body {:error {:code code}}}})))))
  (testing "response-body error message is displayed when the Error message is absent"
    (is (= "Backend returned this"
           (model/command-error-message
            {:error {:response-body {:error {:message "Backend returned this"}}}}))))
  (testing "string response bodies remain visible as concrete protocol payloads"
    (is (= "plain failure"
           (model/command-error-message
            {:error {:response-body "plain failure"}})))))
