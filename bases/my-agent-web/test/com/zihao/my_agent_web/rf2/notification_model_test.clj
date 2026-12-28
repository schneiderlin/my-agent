(ns com.zihao.my-agent-web.rf2.notification-model-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.my-agent-web.rf2.notification-model :as model]))

(defn- indexed-state
  "App db with the live flow index resource for one Thread."
  [thread-id title]
  {:resources {session/index-key
               {:data {:sessions {thread-id {:title title}}}}}})

(deftest notification-decision-matrix
  (testing "only completed/failed turns on a hidden page with granted permission notify"
    (doseq [outcome [:completed :failed]]
      (is (= :notify (model/notification-decision {:permission "granted"
                                                   :hidden? true
                                                   :outcome outcome})))
      (is (nil? (model/notification-decision {:permission "granted"
                                              :hidden? false
                                              :outcome outcome}))))
    (doseq [outcome [:interrupted :cancelled :steered nil]]
      (is (nil? (model/notification-decision {:permission "granted"
                                              :hidden? true
                                              :outcome outcome}))))
    (is (nil? (model/notification-decision {:permission "denied"
                                            :hidden? true
                                            :outcome :completed})))
    (is (= :request-permission (model/notification-decision {:permission "default"
                                                             :hidden? true
                                                             :outcome :completed})))
    (is (= :notify-native
           (model/notification-decision {:native? true
                                         :native-enabled? true
                                         :native-permission :granted
                                         :hidden? false
                                         :outcome :completed})))
    (is (nil? (model/notification-decision {:native? true
                                            :native-enabled? false
                                            :native-permission :granted
                                            :hidden? true
                                            :outcome :completed})))
    (is (nil? (model/notification-decision {:native? true
                                            :native-enabled? true
                                            :native-permission :denied
                                            :hidden? true
                                            :outcome :completed})))))

(deftest normalize-outcome-accepts-sente-and-sse-shapes
  (is (= :completed (model/normalize-outcome :completed)))
  (is (= :failed (model/normalize-outcome "failed")))
  (is (nil? (model/normalize-outcome nil))))

(deftest notification-content-prefers-error-message-for-failures
  (let [state {:threads [{:id "t1" :title "Build the thing"}]}]
    (is (= {:thread-id "t1"
            :title "Build the thing"
            :body "all done"}
           (model/notification-content state {:thread-id "t1"
                                              :outcome :completed
                                              :summary "all done"})))
    (is (= {:thread-id "t1"
            :title "Build the thing — turn failed"
            :body "model exploded"}
           (model/notification-content state {:thread-id "t1"
                                              :outcome :failed
                                              :summary "ignored"
                                              :error-message "model exploded"})))
    (is (= "Turn completed"
           (:body (model/notification-content state {:thread-id "t1"
                                                     :outcome :completed}))))
    (is (= "My Agent"
           (:title (model/notification-content state {:thread-id "missing"
                                                      :outcome :completed}))))
    (is (= 9
           (:event-seq (model/notification-content state {:thread-id "t1"
                                                          :event-seq 9
                                                          :outcome :completed}))))))

(deftest notification-title-reads-the-live-thread-index
  (let [state (indexed-state "t1" "Build the thing")]
    (is (= "Build the thing"
           (:title (model/notification-content state {:thread-id "t1"
                                                      :outcome :completed
                                                      :summary "all done"}))))
    (is (= "My Agent"
           (:title (model/notification-content state {:thread-id "t2"
                                                      :outcome :completed}))))))

(deftest turn-ended-payload-keeps-the-turn-as-delivery-identity
  (is (= {:thread-id "t1"
          :outcome :completed
          :event-seq 7
          :summary "all done"}
         (model/turn-ended-payload {:session-id "t1"
                                    :turn-id 7
                                    :status :completed
                                    :summary "all done"
                                    :error-message nil})))
  (testing "empty summary and error slots stay out of the notification body"
    (is (= {:thread-id "t1" :outcome :failed :event-seq 3 :error-message "boom"}
           (model/turn-ended-payload {:session-id "t1"
                                      :turn-id 3
                                      :status :failed
                                      :summary ""
                                      :error-message "boom"}))))
  (testing "a non-numeric turn id still notifies, without a replaceable identity"
    (is (= {:thread-id "t1" :outcome :completed}
           (model/turn-ended-payload {:session-id "t1"
                                      :turn-id "turn-a"
                                      :status :completed})))))
