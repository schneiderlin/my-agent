(ns com.zihao.agent-rf2-chat-surface.command-test
  (:require
   [cljs.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.command :as command]
   [com.zihao.agent-rf2-chat-surface.command-model :as command-model]
   [re-frame.registrar :as registrar]))

(defn- event-handler
  [id]
  (registrar/handler :event id))

(defn- status
  [db intent]
  (get-in db (command-model/status-path intent)))

(defn- cofx
  [db now-ms]
  {:db db
   command/current-time-ms-cofx-id now-ms})

(deftest command-feedback-stays-with-the-originating-thread
  (let [start (fn [db intent time]
                ((event-handler command/execute-id) (cofx db time) [command/execute-id {:intent intent}]))
        reply (fn [db start-result error time]
                (let [id (if error command/failed-id command/succeeded-id)
                      intent (get-in start-result [:fx 0 1 :intent])]
                  ((event-handler id) (cofx db time) [id {:intent intent :error error}])))
        latest #(get-in (command-model/latest-error-status %1) [:error :message])
        send {:op "session/submit" :request {:url "/send"}}
        a (start {:active-thread-id "a"} (assoc send :thread-id "a") 1)
        b (start (assoc (:db a) :active-thread-id "b") (assoc send :thread-id "b") 2)
        late-a (:db (reply (:db b) a {:message "a failed"} 3))
        global (start late-a {:op "session/create" :request {:url "/create"}} 4)
        global-error (:db (reply (:db global) global {:message "global failed"} 5))
        retry-b (start global-error (assoc send :thread-id "b") 6)
        b-done (:db (reply (:db retry-b) retry-b nil 8))]
    (is (nil? (latest late-a)))
    (is (= "a failed" (latest (assoc late-a :active-thread-id "a"))))
    (is (= "global failed" (latest global-error)))
    (is (= "global failed" (latest (:db retry-b))))
    (is (nil? (:db (reply (:db retry-b) b {:message "old b failed"} 7))))
    (is (= :success (:state (status b-done (assoc send :thread-id "b")))))
    (is (= "global failed" (latest b-done)))))

(deftest command-events-use-injected-time-ms
  (let [intent {:source :thread-list
                :action "thread-list/create-thread"
                :op "session/create"
                :request {:url "/api/sessions" :method :post}}]
    (testing "execute marks a command pending with the injected clock"
      (let [result ((event-handler command/execute-id)
                    (cofx {} 101)
                    [command/execute-id {:intent intent}])]
        (is (= {:state :pending
                :status-key "thread-list/create-thread"
                :op "session/create"
                :updated-at-ms 101
                :source :thread-list
                :action "thread-list/create-thread"}
               (dissoc (status (:db result) intent) :command-id)))))

    (testing "succeeded marks a command complete with the injected clock"
      (let [result ((event-handler command/succeeded-id)
                    (cofx {} 202)
                    [command/succeeded-id {:intent intent
                                           :result {:ok? true}}])]
        (is (= :success (get-in (status (:db result) intent) [:state])))
        (is (= 202 (get-in (status (:db result) intent) [:updated-at-ms])))))

    (testing "failed marks a command error with the injected clock"
      (let [result ((event-handler command/failed-id)
                    (cofx {} 303)
                    [command/failed-id {:intent intent
                                        :error {:message "boom"}}])]
        (is (= :error (get-in (status (:db result) intent) [:state])))
        (is (= 303 (get-in (status (:db result) intent) [:updated-at-ms])))
        (is (= "boom"
               (get-in (status (:db result) intent)
                       [:error :message])))))))
