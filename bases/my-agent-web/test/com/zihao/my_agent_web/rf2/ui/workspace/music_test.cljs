(ns com.zihao.my-agent-web.rf2.ui.workspace.music-test
  (:require [cljs.test :refer [deftest is testing use-fixtures]]
            [com.zihao.my-agent-web.rf2.ui.native-host.event :as native]
            [com.zihao.my-agent-web.rf2.ui.workspace.music :as music]
            [re-frame.adapter.reagent :as reagent-adapter]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent-adapter/adapter}))

(deftest audius-only-offers-publicly-streamable-tracks
  (let [track {:id "9aB" :title "Public" :user {:name "Artist"} :is_streamable true}]
    (is (= [{:id "audius:9aB" :title "Public" :artist "Artist" :available? true}]
           (music/audius-results [(assoc track :id "9G" :is_stream_gated true)
                                 track
                                 (assoc track :id "9U" :is_unlisted true)
                                 (assoc track :id "9K" :allowed_api_keys ["restricted"])
                                 (assoc track :id "9N" :is_streamable false)])))))

(deftest a-late-audius-result-does-not-replace-a-newer-search
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [requests (atom [])
          dispatch #(rf/dispatch-sync % {:fx-overrides {::music/search-audius (fn [_ request] (swap! requests conj request))}})]
      (dispatch [::music/search "  jazz  "])
      (dispatch [::music/search "ambient"])
      (let [[[first-query first-token] [_ second-token]] @requests
            latest [{:id "audius:5R"}]]
        (is (= "jazz" first-query))
        (dispatch [::music/search-received second-token :ready latest])
        (dispatch [::music/search-received first-token :error])
        (is (= {:query "ambient" :status :ready :tracks latest}
               (get-in (rf/app-db-value frame) [:ui :music :search])))))))

(deftest newer-native-playback-wins-with-one-progress-poll
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [timers (atom [])
          requests (atom [])
          dispatch #(rf/dispatch-sync % {:fx-overrides {::music/poll-after-delay (fn [_ token] (swap! timers conj token))
                                                       ::music/request (fn [_ request] (swap! requests conj request))}})
          playback (fn [sequence track-id playing?]
                     {:sequence sequence :track-id track-id :playing? playing?})
          music-state #(get-in (rf/app-db-value frame) [:ui :music])
          push (fn [sequence track-id playing?]
                 (dispatch [native/music-playback-received-id (playback sequence track-id playing?)]))]
      (testing "hardware pause wins over an older command reply without clearing the pending command"
        (push 10 "4" true)
        (dispatch [::music/control {:op "pause"}])
        (push 12 "4" false)
        (is (true? (:pending? (music-state))))
        (dispatch (conj (second (peek @requests)) true (playback 11 "4" true)))
        (is (false? (:pending? (music-state))))
        (is (= (playback 12 "4" false) (:playback (music-state))))
        (is (= 1 (count @timers))))
      (testing "hardware resume restarts polling; an automatic track change does not start a second chain"
        (push 13 "4" true)
        (dispatch [::music/poll (first @timers)])
        (is (= 1 (count @requests)))
        (dispatch [::music/poll (peek @timers)])
        (is (= {:op "status"} (first (peek @requests))))
        (push 15 "9" true)
        (is (= 2 (count @timers)))
        (dispatch (conj (second (peek @requests)) true (playback 14 "4" true)))
        (is (= (playback 15 "9" true) (:playback (music-state))))
        (is (= 3 (count @timers)))))))
