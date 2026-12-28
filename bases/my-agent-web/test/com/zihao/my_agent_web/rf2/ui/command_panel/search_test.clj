(ns com.zihao.my-agent-web.rf2.ui.command-panel.search-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-web.rf2.ui.command-panel.search :as search]))

(deftest late-search-cannot-repopulate-a-revoked-page
  (let [state {:ticket :current :options {:query "q"} :rows [{:text "shared"}] :selected 1
               :revision "old" :next 42 :preview {:text "private"}}
        late {:status "ready" :rows [{:text "shared"}]}]
    (is (= state (search/receive state :previous late)))
    (is (= {:options {:query "q"} :status :unavailable}
           (-> state (search/receive :current {:status "stale"}) (search/receive :current late))))
    (is (nil? (search/receive nil :current late)))
    (is (= "new" (get-in (search/receive {:preview-ticket :current} :current {:status "ready" :preview {:text "new"}}) [:preview :text])))))

(deftest preview-and-pagination-are-independent
  (let [opts {:query "q"} state {:options opts :rows [1] :revision "r" :next 1 :selected 0}
        more #(search/start % opts {:revision "r" :offset 1} 0 :more)
        select #(search/start % opts {:revision "r" :locate {:message "second"}} 0 :select)
        page #(search/receive % :more {:status "ready" :revision "r" :rows [2]})
        preview #(search/receive % :select {:status "ready" :preview {:message "second"}})]
    (doseq [s [(-> state select preview more page) (-> state more select page preview) (-> state select more preview page)]]
      (is (= [[1 2] 0 "second" "second"] [(:rows s) (:selected s) (:selected-message s) (get-in s [:preview :message])])))
    (is (= {:options opts :status :unavailable}
           (-> state more select (search/receive :more {:status "stale"}) preview)))))

(deftest unavailable-preview-keeps-the-list-but-logout-discards-every-response
  (let [rows [{:id "mine"} {:id "shared"}]
        pending (-> {:rows rows}
                    (search/start {} {:offset 2} 0 :more)
                    (search/start {} {:locate {:id "shared"}} 1 :preview))
        result (search/receive pending :preview {:status "unavailable"})]
    (is (= [:unavailable rows] ((juxt :status :rows) result)))
    (doseq [cleared [nil (search/start nil {:query "new"} nil 0 :new)]]
      (is (= cleared (-> cleared
                         (search/receive :preview {:status "ready" :preview {:text "private"}})
                         (search/receive :more {:status "ready" :rows rows})))))))

(deftest command-panel-search
  (let [commands [{:value "music" :names {:zh "音乐" :en "Music"}}
                  {:value "changes" :names {:zh "改动" :en "Changes"}}]
        threads [{:id "1" :title "Music notes"}
                 {:id "2" :title "音乐笔记"}
                 {:id "3" :title "Café > layout"}]
        search-in (fn [locale query]
                    (let [{:keys [items]} (search/build-search-items
                                           {:locale locale :commands commands :threads threads})]
                      (-> (search/parse-query {:raw-query query})
                          (assoc :items items)
                          search/match-search-items
                          :results)))
        values (fn [locale query] (mapv :value (search-in locale query)))]
    (testing "scope changes with the prefix and never searches the prefix itself"
      (is (= ["music" "thread:1"] (values :zh "mUs")))
      (is (= ["music"] (values :zh "> mUs")))
      (is (= ["music" "changes"] (values :zh ">")))
      (is (= ["music" "changes" "thread:1" "thread:2" "thread:3"] (values :zh "")))
      (is (= ["thread:3"] (values :en "cafe >")))
      (is (= [] (values :en ">> music"))))
    (testing "the other language matches commands without changing their display or translating threads"
      (is (= ["music" "thread:2"] (values :en "音乐")))
      (is (= ["Music"] (mapv :label (search-in :en ">音乐"))))
      (is (= ["音乐"] (mapv :label (search-in :zh ">mus")))))))
