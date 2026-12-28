(ns com.zihao.re-frame-runtime.interface.view-test-support)

(defmacro with-view-test [opts & body]
  `(com.zihao.re-frame-runtime.interface.view-test-support/call-with-view-test
    ~opts (fn [] ~@body)))
