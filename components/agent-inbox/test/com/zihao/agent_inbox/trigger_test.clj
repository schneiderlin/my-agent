(ns com.zihao.agent-inbox.trigger-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-inbox.interface :as inbox]))

(deftest callbacks-belong-to-one-run-only
  (let [runs (atom []) stops (atom 0) messages (atom [])
        {:keys [register! pause! resume! delete! list-for shutdown!]}
        (inbox/trigger-registry identity (fn [_ message] (swap! messages conj message)))
        preset {:id "watch" :thread-id "a" :source :news
                :start! (fn [ctx] (swap! runs conj ctx) #(swap! stops inc))}]
    (try
      (register! preset)
      (is (thrown? clojure.lang.ExceptionInfo (register! preset)))
      (let [old (first @runs)]
        ((:emit! old) :before)
        (pause! "a" "watch")
        (is (= :paused (:status (first (list-for "a")))))
        (resume! "a" "watch")
        (is (thrown? clojure.lang.ExceptionInfo ((:emit! old) :late)))
        ((:complete! old))
        ((:fail! old) (ex-info "late" {}))
        ((:emit! (peek @runs)) :after)
        (is (= [:before :after] @messages)))
      (register! (assoc preset :thread-id "b"))
      (delete! "a" "watch")
      (is (empty? (list-for "a")))
      (is (= [:running] (mapv :status (list-for "b"))))
      (finally (shutdown!)))
    (is (= 3 @stops))
    (is (thrown? clojure.lang.ExceptionInfo ((:emit! (peek @runs)) :closed)))
    (is (thrown? clojure.lang.ExceptionInfo (register! preset)))))

(deftest failed-run-waits-for-manual-restart
  (let [starts (atom 0) stops (atom 0) failure (ex-info "unavailable" {})
        {:keys [register! list-for resume! shutdown!]}
        (inbox/trigger-registry identity (fn [_ _] (throw failure)))]
    (try
      (register! {:id :news :thread-id "a" :source :news
                  :start! (fn [{:keys [emit! complete!]}]
                            (if (= 1 (swap! starts inc)) (emit! :first) (complete!))
                            #(swap! stops inc))})
      (is (= [:failed failure] ((juxt :status :error) (first (list-for "a")))))
      (testing "completion during start still releases the returned resource"
        (resume! "a" :news)
        (is (empty? (list-for "a")))
        (is (= 1 @stops)))
      (finally (shutdown!)))))
