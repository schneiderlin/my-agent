(ns com.zihao.agent-session-index.service-test
  "Demand-owned per-user summary processes over committed row patches."
  (:require [clojure.test :refer [deftest is]]
            [missionary.core :as m]
            [com.zihao.agent-session-index.interface :as index])
  (:import [missionary Cancelled]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 1000 TimeUnit/MILLISECONDS)
      (throw (ex-info "Expected a query or value" {}))))

(defn- controlled-index []
  (let [data (atom {:a {"s" {:id "s" :title "Old"}} :b {}})
        queries (LinkedBlockingQueue.) cancelled (LinkedBlockingQueue.)]
    {:data data :queries queries :cancelled cancelled
     :service (index/service
                (fn [user-id]
                  (m/sp
                    (let [snapshot (get @data user-id) finish (m/dfv)]
                      (.offer queries {:user-id user-id :finish! finish})
                      (try
                        (let [result (m/? finish)]
                          (when (instance? Throwable result) (throw result))
                          snapshot)
                        (catch Cancelled error
                          (.offer cancelled user-id)
                          (throw error)))))))}))

(defn- observe! [service user-id]
  (let [values (LinkedBlockingQueue.) done (promise)]
    {:values values :done done
     :cancel! ((m/reduce (fn [_ value] (.offer values value)) nil
                 ((:signal-for service) user-id))
               #(deliver done [:ok %]) #(deliver done [:error %]))}))

(deftest initialization-applies-buffer-in-order-without-requery
  (let [{:keys [service queries]} (controlled-index)
        a (observe! service :a)]
    (try
      (let [initial (take! queries)]
        (is (nil? (.poll (:values a))))
        ((:changed! service) :a {"s" {:title "Changed" :archived? true}})
        ((:changed! service) :a {"s" {:title nil} "new" {:id "new"}})
        ((:changed! service) :a {"new" nil})
        ((:finish! initial) nil)
        (is (= {:kind :snapshot :sessions {"s" {:id "s" :title nil :archived? true}}}
               (take! (:values a))))
        ((:changed! service) :a {"s" {:status :running}})
        (is (= {:kind :delta :sessions {"s" {:status :running}}} (take! (:values a))))
        (is (nil? (.poll queries))))
      (finally ((:cancel! a))))))

(deftest slow-readers-retain-deletion-and-field-clearing-without-baseline-diffs
  (let [{:keys [service queries]} (controlled-index)
        fast (observe! service :a)
        ready (LinkedBlockingQueue.)
        slow (((:signal-for service) :a) #(.offer ready true) (fn []))]
    (try
      ((:finish! (take! queries)) nil)
      (take! (:values fast))
      (take! ready)
      (is (= :snapshot (:kind @slow)))
      ((:changed! service) :a {"s" {:title "First"} "x" {:id "x" :title "X"}})
      (take! (:values fast))
      ((:changed! service) :a {"s" {:title nil} "x" nil})
      (take! (:values fast))
      ;; A forbidden late patch must not undo the tombstone even in aggregation.
      ((:changed! service) :a {"x" {:title "Too late"} "s" {:archived? true}})
      (is (= {:kind :delta :sessions {"s" {:archived? true}}} (take! (:values fast))))
      (take! ready)
      (is (= {:kind :delta :sessions {"s" {:title nil :archived? true} "x" nil}} @slow))
      (let [late (observe! service :a)]
        (try
          (is (= {:kind :snapshot :sessions {"s" {:id "s" :title nil :archived? true}}}
                 (take! (:values late))))
          (finally ((:cancel! late)))))
      (is (nil? (.poll queries)))
      (finally (slow) ((:cancel! fast))))))

(deftest first-transfer-is-a-current-snapshot-even-if-reader-was-slow
  (let [{:keys [service queries]} (controlled-index)
        fast (observe! service :a)
        ready (LinkedBlockingQueue.)
        slow (((:signal-for service) :a) #(.offer ready true) (fn []))]
    (try
      ((:finish! (take! queries)) nil)
      (take! (:values fast))
      ((:changed! service) :a {"s" nil "new" {:id "new" :title nil}})
      (take! (:values fast))
      (take! ready)
      (is (= {:kind :snapshot :sessions {"new" {:id "new" :title nil}}} @slow))
      (finally (slow) ((:cancel! fast))))))

(deftest readers-share-and-last-release-destroys-the-process
  (let [{:keys [service data queries cancelled]} (controlled-index)
        flow ((:signal-for service) :a)]
    ((:changed! service) :a {"ignored" {:id "ignored"}})
    (is (nil? (.poll queries)))
    (let [a (observe! service :a) b (observe! service :a)]
      (try
        (let [initial (take! queries)]
          (is (nil? (.poll queries)))
          ((:finish! initial) nil)
          (is (= (take! (:values a)) (take! (:values b)))))
        ((:cancel! a))
        ((:changed! service) :a {"s" {:title nil}})
        (is (= {:kind :delta :sessions {"s" {:title nil}}} (take! (:values b))))
        ((:cancel! b))
        (reset! data {:a {"fresh" {:id "fresh"}}})
        ((:changed! service) :a {"ignored" {:id "ignored"}})
        (let [values (LinkedBlockingQueue.)
              cancel ((m/reduce (fn [_ v] (.offer values v)) nil flow) (fn [_]) (fn [_]))]
          (try
            (let [query (take! queries)]
              ((:cancel! a))
              ((:finish! query) nil)
              (is (= {:kind :snapshot :sessions {"fresh" {:id "fresh"}}} (take! values))))
            (finally (cancel))))
        ;; Last release cancels initialization, too.
        (let [c (observe! service :a)]
          (take! queries)
          ((:cancel! c))
          (is (= :a (take! cancelled))))
        (finally ((:cancel! a)) ((:cancel! b)))))))

(deftest independent-users-and-query-failure-reacquisition
  (let [{:keys [service queries]} (controlled-index)
        a (observe! service :a) b (observe! service :b)]
    (try
      (let [requests (into {} (repeatedly 2 #(let [q (take! queries)] [(:user-id q) q])))
            error (ex-info "Read unavailable" {})]
        ((:finish! (get requests :b)) nil)
        (is (= {:kind :snapshot :sessions {}} (take! (:values b))))
        ((:finish! (get requests :a)) error)
        (is (= [:error error] (deref (:done a) 1000 :timeout)))
        (let [again (observe! service :a)]
          (try
            ((:finish! (take! queries)) nil)
            (is (= {"s" {:id "s" :title "Old"}} (:sessions (take! (:values again)))))
            (finally ((:cancel! again))))))
      (finally ((:cancel! a)) ((:cancel! b))))))

(deftest blocked-query-does-not-hold-the-user-registry-lock
  (let [entered (promise) release (promise)
        service (index/service (fn [user-id]
                                 (when (= :a user-id)
                                   (deliver entered true)
                                   (when (= :timeout (deref release 3000 :timeout))
                                     (throw (ex-info "Query release timed out" {}))))
                                 (m/sp {})))
        a (future (observe! service :a))]
    (try
      (is (= true (deref entered 1000 :timeout)))
      (let [b (observe! service :b)]
        (try
          (is (= {:kind :snapshot :sessions {}} (take! (:values b))))
          (finally ((:cancel! b)))))
      (finally
        (deliver release true)
        (when-let [reader (deref a 3000 nil)] ((:cancel! reader)))
        (future-cancel a)))))
