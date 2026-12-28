(ns com.zihao.agent-async.interface-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-async.interface :as async]
            [missionary.core :as m])
  (:import [java.util.concurrent Executor]))

(defn- loaders []
  [(.getContextClassLoader (Thread/currentThread)) (clojure.lang.RT/baseLoader)])

(defn- application-visible? []
  (every? #(and % (.getResource ^ClassLoader % "clojure/core.clj")
                (= clojure.lang.PersistentArrayMap
                   (.loadClass ^ClassLoader % "clojure.lang.PersistentArrayMap")))
          (loaders)))

(deftest blocking-task-protects-resumption-and-restores-worker
  (doseq [old [nil (ClassLoader/getPlatformClassLoader)]
          outcome [:ok :error :cancel]]
    (let [scheduled (promise)
          executor (async/executor (reify Executor (execute [_ work] (deliver scheduled work))))
          result (promise)
          failure (ex-info "failed" {})
          cancel ((m/via executor
                    (case outcome
                      :error (throw failure)
                      :cancel (Thread/sleep 0)
                      (application-visible?)))
                  #(deliver result [% (application-visible?)])
                  #(deliver result [% (application-visible?)]))
          after (promise)]
      (when (= :cancel outcome) (cancel))
      (doto (Thread. ^Runnable
              (fn []
                (with-bindings {clojure.lang.Compiler/LOADER old}
                  (.run ^Runnable @scheduled)
                  (deliver after (loaders)))))
        (.setContextClassLoader old)
        (.start))
      (let [[value visible?] (deref result 2000 nil)]
        (is visible?)
        (is (case outcome :ok (true? value) :error (identical? failure value)
                  :cancel (instance? InterruptedException value))))
      (is (= [old old] (deref after 2000 nil))))))

(deftest foreign-task-keeps-cancellation-and-restores-context-on-throw
  (doseq [callback [first second]]
    (let [callbacks (promise)
          cancel (fn [])
          task (async/task (fn [& handlers] (deliver callbacks handlers) cancel))
          resume (fn [error] (when (application-visible?) (throw error)))
          worker (Thread/currentThread)
          original (.getContextClassLoader worker)]
      (is (identical? cancel (task resume resume)))
      (try
        (.setContextClassLoader worker nil)
        (with-bindings {clojure.lang.Compiler/LOADER nil}
          (is (thrown? ExceptionInInitializerError
                ((callback @callbacks) (ExceptionInInitializerError.))))
          (is (= [nil nil] (loaders))))
        (finally (.setContextClassLoader worker original))))))
