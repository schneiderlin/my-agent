(ns com.zihao.my-agent-web.rf2.ui.spaces.model-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as live]
            [com.zihao.my-agent-web.rf2.ui.spaces.model :as model]))

(def workspace
  {:page [:space :a]
   :spaces {:a {:members [:me :alice :bot :peer]} :b {:members [:me :bot]}}
   :bots {:bot {:owner :me} :peer {:owner :alice}}
   :threads {:work {:bot :bot :owner :me :sandbox? true}
             :native {:bot :bot :owner :me}
             :ordinary {:owner :me :sandbox? true}
             :other {:bot :bot :owner :me :sandbox? true :space :b}
             :shared {:bot :peer :owner :alice :sandbox? true :space :a}}})

(deftest sharing-requires-both-members-and-an-unlinked-sandbox-bot-thread
  (is (= [:work] (:eligible (model/project workspace))))
  (doseq [members [[:me] [:bot]]]
    (let [state (assoc-in workspace [:spaces :a :members] members)]
      (is (= state (model/change state [:link :work])))))
  (let [linked (model/change workspace [:link :work])
        removed (model/change linked [:leave :bot])]
    (is (= :a (get-in linked [:threads :work :space])))
    (is (nil? (get-in removed [:threads :work :space])))
    (is (= :b (get-in removed [:threads :other :space])))
    (is (some #{:work} (:personal (model/project removed))))))

(deftest spectator-cannot-control-work-or-keep-access-after-leaving
  (let [open [:visit [:thread :shared]]
        watching (model/change workspace open)
        left (model/change workspace [:leave :me])]
    (is (= [:thread :shared] (:page watching)))
    (doseq [intent [[:status :stopped] [:send "stop"] [:unlink] [:visit [:bot :peer]]]]
      (is (= watching (model/change watching intent))))
    (is (nil? (get-in (model/project left) [:threads :shared])))
    (is (= left (model/change left open)))))

(deftest a-relinked-thread-does-not-revive-an-old-browser-location
  (let [data {:user-id "u" :spaces [{:id "s" :members ["u" "v"] :bots [{:id "b" :owner "v"}]
                                    :threads [{:id "t" :bot "b" :owner "v" :generation "first"}]}]}
        directory (live/directory data)
        location (route/route-state (live/location directory [:thread "t"]))
        watching {:directory directory :page (live/page directory (:query location))}]
    (is (= [:rf.scope/global :spaces/work {:space "s" :thread "t" :generation "first"}]
           (live/detail-key directory (:page watching))))
    (doseq [intent [[:send "stop"] [:unlink] [:status :stopped]]]
      (is (nil? (live/mutation watching intent))))
    (is (nil? (live/page directory {:bot "b"})))
    (is (nil? (live/page (live/directory (assoc-in data [:spaces 0 :threads 0 :generation] "second"))
                         (:query location))))))

(deftest private-chat-selects-only-the-current-bot-and-forgets-archived-history
  (let [data {:user-id "u" :bots [{:id "b" :definition "agent" :settings {:model-id "m"}}]
              :threads [{:id "latest" :bot "b" :kind "private"} {:id "old" :bot "b" :kind "private"}
                        {:id "native"}]}
        state {:directory (live/directory data) :page [:bot "b"]}
        current (assoc state :detail {:turns [{:turn 8 :rounds [{:round 3 :retryable true}]}]})]
    (is (= ["native"] (keys (get-in state [:directory :threads]))))
    (is (= "latest" (live/private-thread (:directory state) {:bot "b"})))
    (is (nil? (live/mutation current [:status :running])))
    (is (nil? (live/mutation current [:send "do not bypass the conversation"])))
    (is (= "old" (live/private-thread (live/directory (update data :threads subvec 1)) {:bot "b"})))))

(deftest bot-editor-materializes-legacy-behavior-and-saves-only-owned-fields
  (let [directory (live/directory
                   {:definitions [{:id "agent" :prompt "template" :tool_ids ["read" "memory" "private"]}]
                    :tools [{:id "read"} {:id "memory"}]
                    :bots [{:id "a" :definition "agent" :settings {:memory? true}}
                           {:id "b" :definition "agent" :name "B"
                            :settings {:memory? false :model-id "m" :skills ["debug" "css"]
                                       :soul "persona" :trigger "mentions"}}
                           {:id "c" :settings {:prompt "owned" :tool-ids ["memory"]}}]})
        bots (:bots directory)
        draft (assoc (bots "b") :prompt "job" :skills "debug， css,debug")]
    (is (= ["read" "memory"] (:tool-ids (bots "a"))))
    (is (= ["template" "debug, css"] ((juxt :prompt :skills) (bots "b"))))
    (is (= ["owned" ["memory"]] ((juxt :prompt :tool-ids) (bots "c"))))
    (is (= {:op "save-bot" :bot "b" :settings {:name "B" :prompt "job" :model-id "m" :soul "persona"
                                              :skills ["debug" "css"] :tool-ids ["read"] :trigger "mentions"}}
           (:body (live/mutation {:directory directory} [:save "b" draft]))))))
