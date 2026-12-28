(ns com.zihao.my-agent-web.rf2.ui.runner-picker.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as model]))

(def runners
  [{:id "runner-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa12345678"
    :display-name "Windows workstation"
    :online? false}
   {:id "runner-bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb87654321"
    :display-name "Mac mini"
    :online? true}
   {:id "runner-third"
    :display-name "Runner"
    :online? true}])

(deftest runner-labels-use-the-tail-of-long-ids
  (is (= "…87654321" (model/short-id (:id (second runners))))))

(deftest picker-navigation-skips-offline-runners
  (is (= (:id (second runners)) (model/first-selectable-id runners)))
  (is (= 1 (model/selectable-index runners (:id (first runners)))))
  (is (= 2 (model/move-index runners 1 1)))
  (is (= 1 (model/move-index runners 2 1)))
  (is (nil? (model/move-index [(first runners)] nil 1))))
