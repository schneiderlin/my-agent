(ns com.zihao.cell-missionary.interface-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.cell.interface :as cell]
            [com.zihao.cell-missionary.interface :as runtime]
            [missionary.core :as m]))

(deftest execution-is-declared-not-inferred-from-the-value
  (let [starts (atom 0)
        work (m/sp (swap! starts inc))
        prepare {:id :prepare :schema {:input :any :output ifn?}
                 :impl (fn [_ _] work)}
        perform (-> prepare (assoc :id :perform :execution :missionary/task)
                    (assoc-in [:schema :output] :int))
        root {:id :root :execution :missionary/task
              :schema {:input :any :output :any}
              :impl (fn [{:keys [call]} _]
                      (m/sp [(call :plan prepare nil) (m/? (call :run perform nil))]))}
        task (runtime/task root {} nil)]
    (is (identical? work (cell/invoke prepare nil)))
    (is (zero? @starts))
    (is (= [work 1] (m/? task)))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Invalid execution"
                          (m/? (runtime/task prepare {} nil))))
    (is (= 1 @starts))))
