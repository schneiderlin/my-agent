(ns com.zihao.re-frame-runtime.flow.runtime-test
  (:require [cljs.test :refer [async deftest is use-fixtures]]
            [com.zihao.flow-transport.interface.browser :as transport]
            [com.zihao.re-frame-runtime.flow.runtime :as runtime]
            [com.zihao.re-frame-runtime.interface.flow :as flow]
            [missionary.core :as m]
            [re-frame.adapter.reagent :as reagent]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter :async? true}))

(defmethod flow/ingest ::counter [[_ _ {:keys [scale]}] old {:keys [kind n]}]
  (if (= :snapshot kind) n (+ old (* scale n))))

(rf/reg-event ::unrelated (fn [_ _] {}))

(deftest a-burst-and-an-isolated-final-update-survive-a-busy-frame
  (async done
    (let [key [:rf.scope/global ::counter {:scale 3}]
          data #(:data (flow/resource (rf/app-db-value :rf/default) key))
          inbox (m/mbx)]
      (with-redefs [transport/remote-flow (fn [_ _ _] (m/ap (loop [] (m/amb (m/? inbox) (recur)))))]
        (rf/dispatch-sync [flow/acquire-id {:key key :owner :panel :url "ws://test/flow" :mode :batched}]))
      (inbox {:kind :snapshot :n 10})
      (dotimes [_ 100] (inbox {:kind :delta :n 1}))
      (inbox {:kind :snapshot :n 2})
      (dotimes [_ 207] (inbox {:kind :delta :n 1}))
      (-> (ts/poll-until #(= 623 (data)) {:label :after-burst})
          (.then (fn [_]
                   ;; No subsequent input will reveal a lost final value.
                   (dotimes [_ 100] (rf/dispatch [::unrelated]))
                   (inbox {:kind :delta :n 7})
                   (ts/poll-until #(= 644 (data)) {:label :after-final-update})))
          (.catch (fn [e] (is false (str (ex-message e) ", got " (data)))))
          (.then (fn [_]
                   (is (= 644 (data)))
                   (rf/dispatch-sync [flow/release-owner-id :panel])
                   (done)))))))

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
