(ns com.zihao.re-frame-runtime.flow.runtime-test
  (:require [cljs.test :refer [deftest is use-fixtures]]
            [com.zihao.re-frame-runtime.flow.runtime :as runtime]
            [com.zihao.re-frame-runtime.interface.flow :as flow]
            [re-frame.adapter.reagent :as reagent]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter}))

(defmethod flow/ingest ::counter [[_ _ {:keys [scale]}] old {:keys [kind n]}]
  (if (= :snapshot kind) n (+ old (* scale n))))

(deftest reacquiring-a-key-does-not-accept-its-retired-stream
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [key [:rf.scope/global ::counter {:scale 3}]
          send! #(rf/dispatch-sync % {:fx-overrides {runtime/sync-fx-id (fn [_ _])}})
          entry #(flow/resource (rf/app-db-value frame) key)
          start! (fn []
                   (send! [flow/acquire-id {:key key :owner :panel :url "ws://test/flow"}])
                   (let [lease (:lease (entry))]
                     (send! [runtime/connecting-id key lease :generation])
                     lease))
          receive! #(send! [runtime/received-id key %1 :generation {:kind %2 :n %3}])
          old (start!)]
      (receive! old :snapshot 20)
      (send! [flow/release-owner-id :panel])
      (let [current (start!)]
        (receive! old :snapshot 45)
        (receive! current :delta 7)
        (is (nil? (:data (entry))))
        (receive! current :snapshot 2)
        (receive! current :delta 5)
        (is (= 17 (:data (entry))))))))
