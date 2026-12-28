(ns com.zihao.agent-async.interface
  "Class loading at JVM entry points that can resume an agent coroutine."
  (:import [java.util.concurrent Executor]))

;; Capture during application loading, not on a native callback or a pool worker.
(def ^:private loader (clojure.lang.RT/baseLoader))

(defn call
  "Run f with the application's Java resource and Clojure class loaders.
   Restore the caller's context even on cancellation or initialization errors."
  [f]
  (let [worker (Thread/currentThread)
        previous (.getContextClassLoader worker)]
    (try
      (.setContextClassLoader worker loader)
      (with-bindings {clojure.lang.Compiler/LOADER loader} (f))
      (finally (.setContextClassLoader worker previous)))))

(defn executor
  "Wrap the full Runnable: Missionary resumes the caller after the thunk returns."
  ^Executor [^Executor delegate]
  (reify Executor
    (execute [_ work]
      (.execute delegate (fn [] (call #(.run ^Runnable work)))))))

(defn task
  "Protect both continuations of a foreign cold task, retaining its cancel handle."
  [source]
  (fn [success failure]
    (source (fn [value] (call #(success value)))
            (fn [error] (call #(failure error))))))
