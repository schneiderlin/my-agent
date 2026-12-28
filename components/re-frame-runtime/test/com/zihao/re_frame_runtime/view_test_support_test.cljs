(ns com.zihao.re-frame-runtime.view-test-support-test
  (:require [cljs.test :refer [deftest is use-fixtures]]
            [com.zihao.re-frame-runtime.interface.view-test-support :as vt]
            [re-frame.adapter.reagent :as reagent]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]
            [re-frame.views]
            [reagent.core :as r]))

(defn editor [_] (throw (js/Error. "Child was rendered")))

(rf/reg-view row [{:keys [id t]}]
  (let [locked? @(subscribe [::locked? id])]
    [:div
     [:button {:aria-label (t :row/retry) :on-click #(dispatch [::retry id])}]
     [:button.stop {:aria-label (t :row/stop) :disabled locked?
                    :on-click #(dispatch [::cancel id])}]
     [editor {:on-change #(dispatch [::edit id %])}]]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter}))

(deftest stopping-targets-the-selected-row
  (vt/with-view-test {:subs {[::locked? 7] false}}
    (let [ui (vt/render [row {:id 7 :t str}])]
      (vt/click! (vt/by-role ui :button {:name :row/stop}))
      (is (= [[::cancel 7]] (vt/dispatched-events))))))

(deftest parent-translates-the-editor-callback-without-running-the-child
  (vt/with-view-test {:subs {[::locked? 7] false}}
    (let [ui (vt/render [row {:id 7 :t str}])]
      (vt/invoke! (vt/by-component ui editor) :on-change "new")
      (is (= [[::edit 7 "new"]] (vt/dispatched-events))))))

(deftest missing-query-is-distinct-from-nil-and-failure-restores-rf
  (let [subscribe rf/subscribe-impl
        dispatch rf/dispatch-impl]
    (is (thrown-with-msg? js/Error #"Missing subscription"
          (vt/with-view-test {:subs {[::locked? 1] nil}}
            (is (nil? @(rf/subscribe [::locked? 1])))
            (rf/dispatch [::attempt])
            (rf/subscribe [::locked? 2]))))
    (is (identical? subscribe rf/subscribe-impl))
    (is (identical? dispatch rf/dispatch-impl)))
  (vt/with-view-test {}
    (is (empty? (vt/dispatched-events)))
    (rf/dispatch [::first])
    ((:dispatch (rf/capture-frame)) [::second])
    (rf/dispatch-sync [::third])
    (is (= [[::first] [::second] [::third]] (vt/dispatched-events)))))

(deftest queries-stop-at-component-boundaries-and-require-a-unique-match
  (vt/with-view-test {}
    (let [ui (vt/render [identity [:<> (for [id [1 2]] [editor {:id id} [:button]])
                                   [:div [:button {:disabled true}]]]])]
      (is (= 2 (:id (vt/props (vt/by-component ui editor {:id 2})))))
      (is (thrown-with-msg? js/Error #"Ambiguous" (vt/props (vt/by-component ui editor))))
      (is (thrown-with-msg? js/Error #"Missing" (vt/props (vt/by-role ui :textbox))))
      (is (thrown-with-msg? js/Error #"disabled" (vt/click! (vt/by-role ui :button)))))))

(defn- counter [on-dispose]
  (r/with-let [n (r/atom 0)]
    (let [value @n]
      [:div [editor {:value value}]
       [:button {:on-click #(reset! n (inc value))}]])
    (finally (on-dispose @n))))

(deftest locators-read-current-props-and-callbacks-of-one-instance
  (let [disposed (atom [])
        component [counter #(swap! disposed conj %)]]
    (vt/with-view-test {}
      (let [ui (vt/render component)
            button (vt/by-role ui :button)
            field (vt/by-component ui editor)
            other (vt/render component)]
        (is (= 0 (:value (vt/props field))))
        (vt/click! button)
        (vt/click! button)
        (is (= 2 (:value (vt/props field))))
        (is (= 0 (:value (vt/props (vt/by-component other editor)))))
        (is (empty? @disposed))))
    (is (= [0 2] (sort @disposed)))))

(deftest failed-test-disposes-before-dispatch-capture-ends
  (let [events (atom nil)]
    (is (thrown-with-msg? js/Error #"abort"
          (vt/with-view-test {}
            (vt/render [counter (fn [value]
                                  (rf/dispatch [::checkpoint value])
                                  (reset! events (vt/dispatched-events)))])
            (throw (js/Error. "abort")))))
    (is (= [[::checkpoint 0]] @events))))
