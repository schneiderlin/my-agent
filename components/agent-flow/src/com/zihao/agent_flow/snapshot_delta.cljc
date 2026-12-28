(ns com.zihao.agent-flow.snapshot-delta
  "Tag a shared aggregating signal at transfer time, without prefetching."
  #?(:clj (:require [clojure.pprint :as pprint])))

(deftype Subscription [source first?]
  #?(:clj clojure.lang.IFn :cljs IFn)
  (#?(:clj invoke :cljs -invoke) [_] (source))
  #?(:clj clojure.lang.IDeref :cljs IDeref)
  (#?(:clj deref :cljs -deref) [_]
    (let [value @source kind (if @first? :snapshot :delta)]
      (vreset! first? false)
      (assoc value :kind kind)))
  #?@(:cljs [IPrintWithWriter
             (-pr-writer [_ writer _]
               (-write writer "#<com.zihao.agent-flow.snapshot-delta/subscription>"))]))

;; Clojure's default IDeref printer reads its value. A flow transfer is an
;; operation, not an atom inspection: printing must never consume a ready value.
#?(:clj
   (defmethod print-method Subscription [_ ^java.io.Writer writer]
     (.write writer "#<com.zihao.agent-flow.snapshot-delta/subscription>")))

#?(:clj
   (defmethod pprint/simple-dispatch Subscription [value]
     (print-method value *out*)))

(defn flow [signal]
  (fn [notify terminate]
    (Subscription. (signal notify terminate) (volatile! true))))
