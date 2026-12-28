(ns com.zihao.my-agent-web.rf2.ui.mobile.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.mobile.model :as model]
   [com.zihao.my-agent-web.rf2.ui.mobile.paths :as paths]))

(def default-state
  {:threads []
   :workdirs []
   :running-thread-ids #{}
   :active-thread-id nil
   :active-thread nil
   :thread-details-by-id {}
   :ui {:layout-mode :desktop
        :mobile {:thread-view? false
                 :details-open? false}}})

(deftest layout-mode-normalization
  (is (= :mobile (get-in (model/set-layout-mode default-state "mobile")
                         paths/layout-mode-path)))
  (is (= :desktop (get-in (model/set-layout-mode default-state :unknown)
                          paths/layout-mode-path))))

(deftest mobile-thread-view-is-ui-state
  (testing "opening a thread does not locally replace backend-authoritative active thread"
    (let [opened (model/open-thread-view default-state "t-2")]
      (is (true? (get-in opened paths/thread-view-path)))
      (is (false? (get-in opened paths/details-open-path)))
      (is (nil? (:active-thread-id opened)))))
  (testing "blank thread ids do not alter mobile view state"
    (is (= default-state
           (model/open-thread-view default-state "")))))

(deftest mobile-drawer-transitions
  (let [opened (model/open-details default-state)
        closed (model/close-details opened)
        thread-view (-> opened
                        (assoc-in paths/thread-view-path true)
                        model/back-to-thread-list)]
    (is (true? (get-in opened paths/details-open-path)))
    (is (false? (get-in closed paths/details-open-path)))
    (is (false? (get-in thread-view paths/thread-view-path)))
    (is (false? (get-in thread-view paths/details-open-path)))))
