(ns com.zihao.my-agent-web.rf2.ui.workspace.epub-model-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-web.rf2.ui.workspace.epub-model :as epub]))

(deftest resume-block-ids-distinguish-nested-paragraphs
  (let [p {:tag "p" :children ["Repeated paragraph"]}
        [first-block quote last-block] (epub/index-chapter [p {:tag "blockquote" :children [" " p]} p])]
    (is (= ["0" "1.1" "2"] (mapv :block [first-block (get-in quote [:children 1]) last-block])))
    (is (= (:children p) (get-in quote [:children 1 :children])))))

(deftest font-adjustment-stays-in-reading-range
  (is (= 20 (epub/adjust-font 18 :increase)))
  (is (= 32 (epub/adjust-font 31 :increase)))
  (is (= 14 (epub/adjust-font 15 :decrease)))
  (is (= epub/default-font-size (epub/adjust-font 26 :reset)))
  (is (= epub/default-font-size (epub/font-size "26"))))

(deftest contents-selection-follows-navigation
  (let [toc [{:chapter 2 :fragment "later"}
             {:chapter 4 :fragment "later"}
             {:chapter 2 :fragment ""}
             {:chapter 2 :fragment "last"}]]
    (is (= 1 (epub/toc-index toc {:chapter 4 :fragment "later"})))
    (is (= 2 (epub/toc-index toc {:chapter 2})))
    (is (= 3 (epub/toc-index toc {:chapter 2 :fragment "last"})))
    (is (= 0 (epub/toc-index toc {:chapter 2 :fragment "footnote"})))
    (is (nil? (epub/toc-index toc {:chapter 3})))))
