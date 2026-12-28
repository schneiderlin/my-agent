(ns com.zihao.my-agent-graphite-ui.annotation.view-test
  (:require
   [cljs.test :refer [deftest is testing]]
   [com.zihao.my-agent-graphite-ui.annotation :as annotation]))

(deftest a-marker-hangs-off-the-end-of-the-passage-inside-the-text-block
  (testing "a wrapped passage hangs its marker on its last line, not its first"
    (is (= {:left 128 :top 30}
           (annotation/marker-center
            [{:left 0 :top 0 :width 300 :height 20}
             {:left 0 :top 20 :width 120 :height 20}]
            400))))
  (testing "a line that ends at the block's edge pulls its marker back inside"
    (is (= 392 (:left (annotation/marker-center
                       [{:left 0 :top 0 :width 400 :height 20}]
                       400)))))
  (testing "an unmeasured block still places the marker, it just cannot clamp it"
    (is (= 308 (:left (annotation/marker-center
                       [{:left 0 :top 0 :width 300 :height 20}]
                       nil))))))
