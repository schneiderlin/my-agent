(ns my-agent-runner.login-flow-test
  (:require [clojure.test :refer [deftest is]]
            [my-agent-runner.login-flow :as login]))

(deftest active-authorization-reopens-without-creating-another-grant
  (let [flow (login/create)
        starts (atom 0)
        opened (atom [])
        entered (promise)
        publish (promise)
        waiting (promise)
        finish (promise)
        authorize (fn [on-url]
                    (swap! starts inc)
                    (deliver entered true)
                    @publish
                    (on-url "https://server.example/authorize?grant=fixture")
                    (deliver waiting true)
                    @finish)
        ;; A failed shell launch must not create a second grant on retry.
        open #(do (swap! opened conj %) false)
        worker (login/start-or-reopen! flow authorize open)]
    (is (= true (deref entered 2000 :timeout)))
    (is (= :starting (login/start-or-reopen! flow authorize open)))
    (deliver publish true)
    (is (= true (deref waiting 2000 :timeout)))
    (is (= :reopened (login/start-or-reopen! flow authorize open)))
    (is (= 1 @starts))
    (is (= ["https://server.example/authorize?grant=fixture"
            "https://server.example/authorize?grant=fixture"] @opened))
    (deliver finish :approved)
    (is (= :approved (deref worker 2000 :timeout)))
    (let [retry (login/start-or-reopen! flow (fn [_] :next-grant) open)]
      (is (future? retry))
      (is (= :next-grant (deref retry 2000 :timeout))))))

(deftest failed-or-expired-authorization-clears-url-and-allows-retry
  (let [flow (login/create)
        opened (atom [])]
    (doseq [reason [:failed :expired]]
      (let [worker (login/start-or-reopen!
                    flow
                    (fn [on-url]
                      (on-url "https://server.example/expired-fixture")
                      (throw (ex-info "Authorization ended" {:code reason})))
                    #(swap! opened conj %))]
        (is (future? worker))
        (is (= :ended (try @worker (catch Throwable _ :ended))))))
    (let [worker (login/start-or-reopen! flow (fn [_] :retried) #(swap! opened conj %))]
      (is (future? worker))
      (is (= :retried (deref worker 2000 :timeout))))
    (is (= 2 (count @opened)))))

(deftest replacement-cancels-active-authorization-and-starts-a-new-grant
  (let [flow (login/create)
        first-entered (promise)
        first-finish (promise)
        first-interrupted (promise)
        second-entered (promise)
        first-worker (login/start-or-reopen!
                      flow
                      (fn [_]
                        (deliver first-entered true)
                        (try
                          @first-finish
                          (catch InterruptedException _
                            (deliver first-interrupted true))))
                      (constantly nil))]
    (is (= true (deref first-entered 2000 :timeout)))
    (let [second-worker (login/replace!
                         flow
                         (fn [_]
                           (deliver second-entered true)
                           :replacement)
                         (constantly nil))]
      (is (= true (deref first-interrupted 2000 :timeout)))
      (is (= true (deref second-entered 2000 :timeout)))
      (is (= :replacement (deref second-worker 2000 :timeout)))
      (is (future-done? first-worker)))))
