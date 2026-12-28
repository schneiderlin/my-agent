(ns com.zihao.my-agent-web.rf2.runtime.music-library-test
  (:require [cljs.test :refer [deftest is testing use-fixtures]]
            [com.zihao.my-agent-web.rf2.runtime.music-library :as library]
            [re-frame.adapter.reagent :as reagent-adapter]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent-adapter/adapter}))

(deftest mounted-owners-share-one-read-and-keep-the-cache
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [requests (atom [])
          dispatch #(rf/dispatch-sync % {:fx-overrides {::library/read-index
                                                        (fn [_ reply] (swap! requests conj reply))}})
          entry #(get-in (rf/app-db-value frame) [:resources :music/library])
          track {:id "17" :title "Night Train"}]
      (testing "remounting while the first read is pending does not repeat it"
        (dispatch [library/acquire-id :first-panel])
        (dispatch [library/release-id :first-panel])
        (dispatch [library/acquire-id :second-panel])
        (dispatch [library/refresh-id :second-panel])
        (is (= :loading (:status (entry))))
        (is (= 1 (count @requests)))
        (dispatch (conj (first @requests) :ready [])))
      (testing "an empty snapshot remains cached even after the last owner leaves"
        (dispatch [library/release-id :second-panel])
        (is (empty? (:owners (entry))))
        (dispatch [library/acquire-id :third-panel])
        (is (= [] (:data (entry))))
        (is (= 1 (count @requests))))
      (testing "refresh replaces the cache, but failure and superseded replies do not"
        (dispatch [library/refresh-id :third-panel])
        (dispatch (conj (peek @requests) :ready [track]))
        (dispatch [library/refresh-id :third-panel])
        (dispatch (conj (first @requests) :ready []))
        (is (= 3 (count @requests)))
        (is (= :loading (:status (entry))))
        (dispatch (conj (peek @requests) :error))
        (is (= :error (:status (entry))))
        (is (= [track] (:data (entry))))))))
