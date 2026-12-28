(ns com.zihao.my-agent-web.rf2.ui.desktop.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.desktop.model :as model]
   [com.zihao.my-agent-web.rf2.ui.desktop.paths :as paths]))

(deftest details-drawer-state-remains-frontend-local
  (let [db {:threads [{:id "thread-1"}]}
        opened (model/open-details db)
        closed (model/close-details opened)]
    (is (true? (get-in opened paths/details-open-path)))
    (is (false? (get-in closed paths/details-open-path)))
    (is (= (:threads db) (:threads closed)))))

(deftest rail-width-falls-back-to-the-default
  (testing "an unset rail width renders the layout default"
    (is (= model/rail-width-default (model/rail-width {})))
    (is (= model/rail-width-default (model/rail-width {:ui {:desktop {}}}))))
  (testing "unusable persisted values fall back to the default"
    (is (= model/rail-width-default (model/clamp-rail-width nil)))
    (is (= model/rail-width-default (model/clamp-rail-width "320")))
    (is (= model/rail-width-default (model/clamp-rail-width Double/NaN)))))

(deftest rail-width-is-clamped-to-the-supported-range
  (is (= model/rail-width-min (model/clamp-rail-width 10)))
  (is (= model/rail-width-max (model/clamp-rail-width 5000)))
  (is (= 320 (model/clamp-rail-width 320)))
  (testing "dragged fractional widths become whole pixels"
    (is (= 321 (model/clamp-rail-width 320.6)))))

(deftest set-rail-width-stores-the-clamped-width-at-the-desktop-path
  (let [db (model/set-rail-width {:threads []} 9000)]
    (is (= model/rail-width-max (get-in db paths/rail-width-path)))
    (is (= model/rail-width-max (model/rail-width db)))
    (is (= [] (:threads db)))))
