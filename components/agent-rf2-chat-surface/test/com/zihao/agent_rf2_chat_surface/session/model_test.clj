(ns com.zihao.agent-rf2-chat-surface.session.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.command-model :as command]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as title]
   [com.zihao.agent-session-state.interface :as state]))

(deftest commands-encode-opaque-session-ids-as-one-path-segment
  (is (= {:url "/api/sessions/server-search%3A%5B%22parent%22%2C%22tool%22%5D/messages"
          :method :post :body {:text "continue"}}
         (session/request "server-search:[\"parent\",\"tool\"]" "messages" {:text "continue"})))
  (is (= "/api/sessions/a%2Bb%20c%2520%3F%23%E4%B8%AD"
         (session/session-url "a+b c%20?#中" nil))))

(defn- assistant-item
  [session-data]
  (first (filter #(= :assistant (:type %)) (session/items "thread" session-data))))

(defn- session-with-round
  [round]
  {:turns {0 {:user-messages [{:text "question"}]
              :status :completed
              :rounds {0 round}}}})

(def ^:private committed-result
  "Shape committed by the loop: the assistant's reasoning is a content block, and
   there is no thinking field beside it."
  {:ok? true
   :text ""
   :content [{"summary" "Committed reasoning"} {"text" ""}]})

(deftest completed-round-keeps-its-thinking
  ;; The round completes by merging a :result patch; the streamed reasoning stays
  ;; on the round, so the projection must keep reading it there.
  (is (= "Streamed reasoning"
         (:thinking (assistant-item
                     (session-with-round {:status :completed
                                          :text ""
                                          :thinking "Streamed reasoning"
                                          :result committed-result}))))))

(defn- failed-item
  "One paused Turn whose single Round failed with `error`."
  [error]
  (assistant-item
    {:turns {0 {:user-messages [{:text "question"}]
                :status :paused
                :rounds {0 {:status :failed :text "" :error error}}}}}))
(deftest failed-round-projects-the-classification-not-the-diagnostics
  (let [trusted {:message "Incorrect API key provided: sk-…"}
        error (assoc {:code :model_call_failed
                      :category :Authentication
                      :status-code 401
                      :retryable? false}
                     state/failure-trusted-key trusted)
        item (failed-item error)]
    (is (= "auth" (:error-code item)))
    (is (= {:category :Authentication :status-code 401} (:error-facts item)))
    (testing "the trusted half never reaches a rendered item"
      (is (= {:code :model_call_failed :category :Authentication
              :status-code 401 :retryable? false}
             (:error item))))
    (testing "the retry action follows the classification, not the failure alone"
      (is (not-any? #(= :retry (:kind %)) (:actions item))))))

(deftest a-retryable-failure-still-offers-the-round-retry
  (let [item (failed-item {:code :model_call_failed
                           :category :RateLimit
                           :status-code 429})]
    (is (= "rate-limit" (:error-code item)))
    (is (some #(= :retry (:kind %)) (:actions item)))))

(deftest running-round-still-projects-streamed-preview
  (is (= "Partial reasoning"
         (:thinking (assistant-item
                     (session-with-round {:status :running
                                          :text "Partial answer"
                                          :thinking "Partial reasoning"}))))))

(deftest round-actions-declare-kinds-without-user-facing-text
  ;; The projection says which actions a round offers; the surface owns the icon
  ;; and the host owns the localized label, so no label may appear here.
  (let [actions (:actions (assistant-item
                           (session-with-round {:status :completed
                                                :text "done"
                                                :result committed-result})))]
    (is (= [:regenerate :branch] (mapv :kind actions)))
    (is (not-any? #(contains? % :label) actions))
    (is (= ["session/regenerate" "session/branch"] (mapv :id actions)))))

(defn- tool-item
  [output]
  (let [round {:status :completed
               :text ""
               :result {:tool-calls [{:id "t1" :name "load_skill" :args {"name" "poster-html"}}]}
               :tools {"t1" {:status :completed :output output}}}]
    (->> (session/items "thread" (session-with-round round))
         (filter #(= :tool (:type %)))
         first)))

(deftest tool-items-classify-from-the-result-envelope
  ;; The Server commits one envelope per tool call, so success never depends on
  ;; the payload's shape. Pre-envelope values must keep working during an upgrade.
  (testing "a Server text payload is a successful result"
    (let [item (tool-item {:kind "succeeded" :output "{\"name\":\"poster-html\"}"})]
      (is (true? (:success item)))
      (is (= "{\"name\":\"poster-html\"}" (:result item)))))
  (testing "a structured payload stays reachable as data"
    (let [item (tool-item {:kind "succeeded" :output "{\"answer\":\"yes\"}"
                           :value {:answer "yes" :correct true}})]
      (is (true? (:success item)))
      (is (= "yes" (:answer item)))
      (is (true? (:correct item)))))
  (testing "a failure reports its reason instead of its payload"
    (let [item (tool-item {:kind "failed" :message "no such file"})]
      (is (false? (:success item)))
      (is (= "no such file" (:result item)))))
  (testing "a cancelled result is not a success"
    (is (false? (:success (tool-item {:kind "cancelled" :message "cancelled"})))))
  (testing "pre-envelope rows keep their old classification"
    (is (true? (:success (tool-item "{\"name\":\"poster-html\"}"))))
    (is (true? (:success (tool-item {:answer "yes" :correct true}))))
    (is (false? (:success (tool-item "Tool failed: no such file"))))
    (is (false? (:success (tool-item "Tool outcome unknown (execution_interrupted): gone"))))
    (is (nil? (:success (tool-item nil))))))

(deftest a-user-authored-result-carries-its-review-annotations
  ;; A question's answer is a tool result, so the notes it delivered are read
  ;; from the result and handed to the surface the same way a message's are.
  (let [note {:id "n-1" :turn-id 0 :round-id 0 :start 6 :end 12
              :quote "check." :comment "This example is confusing."}
        item (tool-item {:kind "succeeded"
                         :value {:selected-option-ids ["environment"]}
                         :output "{\"selected-option-ids\":[\"environment\"]}"
                         :annotations [note]})]
    (is (= [note] (:annotations item)))
    (is (= ["environment"] (:selected-option-ids item))
        "the structured answer is still merged into the item"))
  (is (nil? (:annotations (tool-item {:kind "succeeded" :value {} :output "{}"})))
      "a result that delivered none carries no key"))

(defn- fold-index
  [old payload]
  (:sessions (session/ingest session/index-key old payload)))

(defn- fold-runners
  [old payload]
  (:runners (session/ingest session/runners-key old payload)))

(deftest cached-chat-row-survives-leaving-the-window
  (let [key (session/chat-key "t1")
        open (session/ingest key nil {:kind :snapshot :window {:keys ["a"]}
                                      :batch [[:snapshot "a" {:rev 1 :data {:content "old"}}]]})
        away (session/ingest key open {:kind :delta :window {:keys ["b"]}})
        back (session/ingest key away {:kind :delta :window {:keys ["a"]}
                                       :batch [[:patch "a" [1 5 [[:append :content " + missed"]]]]]})
        streamed (session/ingest key back {:kind :delta :batch [[:patch "a" [5 6 [[:append :content "!"]]]]]})
        reconnect (session/ingest key streamed {:kind :snapshot :window {:keys []}})]
    (is (= ["b"] (get-in away [:window :keys])))
    (is (= ["a"] (get-in streamed [:window :keys])))
    (is (= "old + missed!" (get-in streamed [:row-cache "a" :data :content])))
    (is (empty? (:row-cache reconnect)))))

(deftest ingest-routes-each-resource-to-its-own-payload-key
  ;; The fold itself belongs to the shared brick; what this namespace owns is
  ;; which payload key each resource reads and what a snapshot replaces.
  (testing "a nil index row deletes the thread instead of leaving a tombstone"
    (let [old {:sessions {"a" {:id "a" :title "Old"}
                          "gone" {:id "gone"}}}
          payload {:kind :delta
                   :sessions {"a" {:title "Kept"} "gone" nil}}]
      (is (= {"a" {:id "a" :title "Kept"}} (fold-index old payload)))))
  (testing "the runner catalogue folds under :runners"
    (is (= {"r" {:id "r" :online? true}}
           (fold-runners {:runners {"r" {:id "r"}}}
                         {:kind :delta :runners {"r" {:online? true}}}))))
  (testing "a row snapshot replaces the row map instead of merging into it"
    (is (= {"b" {:id "b"}}
           (fold-index {:sessions {"a" {:id "a"}}}
                       {:kind :snapshot :sessions {"b" {:id "b"}}}))))
  (testing "a session snapshot replaces the baseline and later deltas append"
    (let [key (session/session-key "s")
          snapshot (session/ingest key nil
                                   {:kind :snapshot
                                    :extra "kept"
                                    :turns {1 {:rounds {0 {:text "hello"}}}}})
          folded (session/ingest key snapshot
                                 {:kind :delta
                                  :turns {1 {:rounds {0 {:text " world"}}}}})]
      (is (= "kept" (:extra folded)))
      (is (= "hello world" (get-in folded [:turns 1 :rounds 0 :text]))))))

(defn- index-state
  [sessions]
  {:rf2/host {:kind :missionary}
   :resources {session/index-key {:status :success
                                  :data {:sessions sessions}}}})

(deftest server-work-does-not-invent-a-folder-binding
  (let [db (index-state {"s" {:id "s"} "n" {:id "n" :runner-id "r" :workdir "/work"}})]
    (is (= {"s" nil "n" (pr-str ["r" "/work"])}
           (into {} (map (juxt :id :workdir-id)) (:threads (session/presentation-state db)))))))

(defn- thread-ids
  [state]
  (mapv :id (:threads (session/presentation-state state))))

(deftest thread-list-orders-by-creation-not-activity
  ;; Activity advances while several threads are worked on at once, so the
  ;; selector must order by creation or the rows keep moving under the cursor.
  (is (= ["newer-created" "middle-created" "busiest"]
         (thread-ids
          (index-state
           {"busiest" {:id "busiest" :created-at 100 :activity-at 900 :status :running}
            "newer-created" {:id "newer-created" :created-at 300 :activity-at 300
                             :status :waiting}
            "middle-created" {:id "middle-created" :created-at 200 :activity-at 500
                              :status :waiting}})))))

(deftest thread-list-keeps-fork-sources-and-hides-archived-rows
  (is (= ["branch" "source" "a" "b"]
         (thread-ids
          (index-state
           {"b" {:id "b" :created-at 100 :activity-at 100 :status :waiting}
            "a" {:id "a" :created-at 100 :activity-at 400 :status :waiting}
            "source" {:id "source" :title "Router" :created-at 400 :forked? true}
            "branch" {:id "branch" :title "Router" :created-at 500 :parent-session-id "source"}
            "archived" {:id "archived" :created-at 600 :activity-at 600 :archived? true}})))))

(deftest hidden-conversation-keeps-its-contact-title-outside-the-selector
  (let [db (-> (index-state {"bot" {:id "bot" :hidden? true :title "Bob"}
                             "task" {:id "task" :parent-session-id "bot"}})
               (assoc :active-thread-id "bot")
               (assoc-in [:rf2/host :capabilities] #{:rename-thread :generate-thread-title}))
        header #(title/build-render-model (session/presentation-state %))]
    (is (= ["task"] (thread-ids db)))
    (is (= {:title "Bob" :rename-supported? false :generate-title-supported? false}
           (select-keys (header db) [:title :rename-supported? :generate-title-supported?])))
    (is (:rename-supported? (header (assoc db :active-thread-id "task"))))))

(deftest archived-thread-can-be-restored-from-its-open-detail
  (let [id "archived"
        db (-> (index-state {id {:id id :archived? true :created-at 100 :activity-at 900}
                             "recent" {:id "recent" :created-at 200 :activity-at 200}})
               (assoc :active-thread-id id)
               (assoc-in [:rf2/host :capabilities] #{:archive-thread}))
        archived (session/presentation-state db)
        intent (title/unarchive-intent archived id)
        restored (update-in db [:resources session/index-key :data] #(session/ingest
                   session/index-key % {:kind :delta :sessions {id {:archived? false}}}))]
    (is (= ["recent"] (thread-ids db)))
    (is (:can-unarchive? (title/build-render-model archived)))
    (is (= {:url "/api/sessions/archived/archive" :method :post :body {:archived false}}
           (:request intent)))
    (is (nil? (title/unarchive-intent archived "recent")))
    (is (not (:can-unarchive? (title/build-render-model (update archived :rf2/host dissoc :capabilities)))))
    (is (:unarchiving? (title/build-render-model (command/mark-pending archived intent 1))))
    (let [failed (title/build-render-model (command/mark-failed archived intent {:message "offline"} 2))]
      (is (:can-unarchive? failed))
      (is (not (:unarchiving? failed))))
    (is (= ["recent" id] (thread-ids restored)))
    (is (= {:active-thread-id id :can-unarchive? false}
           (select-keys (title/build-render-model (session/presentation-state restored))
                        [:active-thread-id :can-unarchive?])))))

(deftest thread-list-rows-carry-the-frozen-model-selection
  ;; The model label is frozen on the session row at creation, so the selector
  ;; renders it without the model catalogue ever being loaded.
  (is (= [{:id "thread-1" :model-id "model-1" :model-label "Kimi"}]
         (->> (session/presentation-state
               (index-state
                {"thread-1" {:id "thread-1" :created-at 100 :activity-at 100
                             :status :waiting :model-id "model-1" :model-label "Kimi"}}))
              :threads
              (mapv #(select-keys % [:id :model-id :model-label]))))))

;; A scoped administrator surface is not the owner's index: the selector derives
;; rows from the owner session index when `enabled?`, so a scoped state that only
;; declares a resource gets its own rows back untouched.
(deftest scoped-resource-surface-keeps-its-own-selector-rows
  (let [state {:session-resource? true
               :active-thread-id "thread-1"
               :threads [{:id "thread-1" :title "Inspect me"}]}]
    (is (false? (session/enabled? state)))
    (is (true? (session/resource-surface? state)))
    (is (= [{:id "thread-1" :title "Inspect me"}]
           (:threads (session/presentation-state state))))))

(deftest administrator-scope-key-and-media-base
  (testing "the owner key carries no account"
    (is (= [:rf.scope/global :agent/session {:session-id "s"}]
           (session/session-key "s")))
    (is (= (session/session-key "s") (session/session-key "s" "")))
    (is (= (session/session-key "s") (session/session-key "s" nil))))
  (testing "the administrator key names the inspected account"
    (is (= [:rf.scope/global :agent/session {:session-id "s" :user-id "u"}]
           (session/session-key "s" "u"))))
  (testing "one projection addresses either account's media"
    (let [data {:turns {0 {:user-messages [{:text "hi"
                                            :images [{:id "img-1" :name "a.png"}]}]
                           :rounds {}}}}]
      (is (= ["/api/images/img-1"]
             (mapv :src (:images (first (session/items "s" data))))))
      (is (= ["/api/admin/assets/u/img-1/raw"]
             (mapv :src (:images (first (session/items
                                        "s" data
                                        (fn [image]
                                          (str "/api/admin/assets/u/" (:id image) "/raw")))))))))))

(deftest a-message-from-another-thread-reaches-the-bubble-with-its-sender
  (let [items (session/items
               "thread"
               {:turns {0 {:status :completed
                           :user-messages [{:text "read the parser"
                                            :source {:kind :agent
                                                     :thread-id "child"
                                                     :handle "parser-scan"}}]
                           :rounds {}}}})]
    (is (= {:kind :agent :thread-id "child" :handle "parser-scan"}
           (:source (first items)))
        "the bubble reads who sent it; the model read the same fact as a first line"))
  (testing "the account's own input carries no sender"
    (let [items (session/items
                 "thread"
                 {:turns {0 {:status :completed
                             :user-messages [{:text "mine" :source {:kind :human}}]
                             :rounds {}}}})]
      (is (= {:kind :human} (:source (first items)))))))

(deftest a-handle-resolves-to-the-thread-it-names
  (let [db {:resources {session/index-key
                        {:data {:sessions {"t-1" {:id "t-1" :handle "parser-scan"}
                                           "t-2" {:id "t-2" :handle "reviewer"
                                                  :archived? true}}}}}}]
    (is (= "t-1" (session/thread-id-by-handle db "parser-scan")))
    (testing "a Thread the list hides still opens when something points at it"
      (is (= "t-2" (session/thread-id-by-handle db "reviewer"))))
    (testing "naming nothing resolves nothing"
      (is (nil? (session/thread-id-by-handle db nil)))
      (is (nil? (session/thread-id-by-handle db "")))
      (is (nil? (session/thread-id-by-handle db "no-such-thread")))
      (is (nil? (session/thread-id-by-handle {:resources {}} "parser-scan"))))))
