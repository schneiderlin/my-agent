(ns com.zihao.my-agent-missionary.hooks-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-missionary.hooks :as hooks]))

(defn- capturing
  "Holds submitted work until the test releases it. `:schedule!` captures the
   deadline instead of waiting for it."
  []
  (let [work (atom []) deadlines (atom [])]
    {:work work
     :deadlines deadlines
     :execute! (fn [f] (swap! work conj f))
     :schedule! (fn [f _ms] (swap! deadlines conj f) nil)}))

(defn- run-work! [{:keys [work]}]
  (doseq [f @work] (f))
  (reset! work []))

(def ^:private naming-hook
  {:id :naming
   :kinds #{:round/completed :turn/completed}
   :judge (fn [{:keys [title]}] (when (nil? title) {:reason :fake}))
   :run (fn [_ _] nil)})

(deftest the-background-hook-can-resolve-clojure-classes
  (let [result (promise)
        service (hooks/service
                  {:hooks [(assoc naming-hook :run
                                  (fn [_ _]
                                    (deliver result (clojure.lang.RT/classForName
                                                      "clojure.lang.PersistentArrayMap"))))]
                   :context-for (fn [_ _] {:title nil})
                   :on-error! (fn [_ error] (deliver result error))})
        emitter (Thread/currentThread)
        original-loader (.getContextClassLoader emitter)]
    (try
      (try
        ;; Pool threads are created lazily and would inherit this loader.
        (.setContextClassLoader emitter (ClassLoader/getPlatformClassLoader))
        ((:emit! service) "u" {:session-id "t" :kind :turn/completed})
        (finally (.setContextClassLoader emitter original-loader)))
      (is (= clojure.lang.PersistentArrayMap (deref result 3000 ::timeout)))
      (finally ((:shutdown! service))))))

(deftest only-the-kinds-and-facts-a-hook-declares-reach-it
  (let [ran (atom [])
        hook (assoc naming-hook :run (fn [context action] (swap! ran conj [context action])))
        executors (capturing)
        service (hooks/service {:hooks [hook]
                                :execute! (:execute! executors)
                                :schedule! (:schedule! executors)
                                :context-for (fn [user-id event]
                                               (when-not (:skip event)
                                                 {:user-id user-id :title (:title event)}))})
        emit! (:emit! service)]
    (testing "an unsubscribed event does nothing"
      (emit! "u" {:session-id "t" :kind :input/queued})
      (is (empty? @(:work executors))))
    (testing "a subscribed event with no judgement does nothing"
      (emit! "u" {:session-id "t" :kind :turn/completed :title "Named"})
      (run-work! executors)
      (is (empty? @ran)))
    (testing "a judgement runs once and sees the context the host built"
      (emit! "u" {:session-id "t" :kind :round/completed :title nil})
      (run-work! executors)
      (is (= [[{:user-id "u" :title nil} {:reason :fake}]] @ran)))
    (testing "a context the host declines to build skips the hook"
      (emit! "u" {:session-id "t" :kind :turn/completed :skip true})
      (run-work! executors)
      (is (= 1 (count @ran))))
    ((:shutdown! service))))

(deftest one-run-per-hook-and-thread-at-a-time
  (let [ran (atom []) work (atom []) emit-holder (atom nil)
        hook {:id :naming
              :kinds #{:turn/completed}
              :judge (constantly {:reason :fake})
              ;; Re-entrancy is the case that matters: a hook that reads state a
              ;; commit just changed must not pile a second run onto the first.
              :run (fn [_ _] (swap! ran conj :run) ((deref emit-holder) "u" {:session-id "t" :kind :turn/completed}))}
        service (hooks/service {:hooks [hook]
                                :execute! (fn [f] (swap! work conj f))
                                :schedule! (fn [_ _] nil)
                                :context-for (fn [user-id _] {:user-id user-id})})]
    (reset! emit-holder (:emit! service))
    ((:emit! service) "u" {:session-id "t" :kind :turn/completed})
    (is (= 1 (count @work)) "the second event is latched, not queued")
    (doseq [f @work] (f))
    (is (= [:run] @ran))
    (testing "another Thread is a different latch"
      (reset! work [])
      ((:emit! service) "u" {:session-id "other" :kind :turn/completed})
      (is (= 1 (count @work))))
    ((:shutdown! service))))

(deftest a-failing-hook-is-reported-and-its-latch-comes-back
  (let [errors (atom []) work (atom []) attempt (atom 0)
        hook {:id :naming
              :kinds #{:turn/completed}
              :judge (constantly {:reason :fake})
              :run (fn [_ _] (swap! attempt inc) (throw (ex-info "boom" {:code :boom})))}
        service (hooks/service {:hooks [hook]
                                :execute! (fn [f] (swap! work conj f))
                                :schedule! (fn [_ _] nil)
                                :context-for (fn [user-id _] {:user-id user-id})
                                :on-error! (fn [record error] (swap! errors conj [record error]))})]
    ((:emit! service) "u" {:session-id "t" :kind :turn/completed})
    (doseq [f @work] (f))
    (is (= 1 @attempt))
    (is (= {:code :hook_failed :hook :naming :session-id "t" :kind :turn/completed}
           (first (first @errors))))
    (testing "the latch is released, so the next event is a fresh attempt"
      (reset! work [])
      ((:emit! service) "u" {:session-id "t" :kind :turn/completed})
      (doseq [f @work] (f))
      (is (= 2 @attempt)))
    ((:shutdown! service))))

(deftest a-hook-that-overruns-stops-holding-its-thread
  (let [errors (atom []) work (atom []) deadlines (atom [])
        started (promise) release (promise)
        hook {:id :naming
              :kinds #{:turn/completed}
              :judge (constantly {:reason :fake})
              ;; A run that is still inside a slow model call when the deadline
              ;; passes: the latch, not the call, is what the deadline frees.
              :run (fn [_ _] (deliver started true) (deref release 5000 ::timeout))}
        service (hooks/service {:hooks [hook]
                                :execute! (fn [f] (swap! work conj f))
                                :schedule! (fn [f ms] (swap! deadlines conj [f ms]) nil)
                                :context-for (fn [user-id _] {:user-id user-id})
                                :on-error! (fn [record error] (swap! errors conj [record error]))})
        emit! (:emit! service)
        event {:session-id "t" :kind :turn/completed}]
    (emit! "u" event)
    (is (= 1 (count @work)))
    (future ((first @work)))
    (is (true? (deref started 5000 false)))
    (testing "a run in flight latches its Thread"
      (emit! "u" event)
      (is (= 1 (count @work))))
    (testing "the deadline frees the latch and says so"
      (let [[deadline ms] (first @deadlines)]
        (is (= 120000 ms))
        (deadline)
        (is (= {:code :hook_deadline_exceeded :hook :naming :session-id "t"
                :timeout-ms 120000}
               (first (first @errors))))))
    (emit! "u" event)
    (is (= 2 (count @work)) "a later event may try again")
    (testing "the run that was given up on cannot free the latch that replaced it"
      (deliver release true)
      (Thread/sleep 50)
      (emit! "u" event)
      (is (= 2 (count @work))
          "the replacement run still holds its Thread, so nothing new is queued"))
    ((:shutdown! service))))
