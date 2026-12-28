(ns com.zihao.agent-rf2-chat-surface.ui.thread-selector.model-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as model]))

(defn- host-state [capabilities]
  (assoc {:active-thread-id "active"
          :threads [{:id "active"} {:id "other"}]}
         :rf2/host {:kind :missionary :capabilities capabilities}))

(deftest bot-and-open-lesson-follow-question-deltas-within-one-running-turn
  (let [db (assoc (host-state #{}) :directory-bot-names {"tutor" "Tutor"})
        initial {:kind :snapshot :sessions {"active" {:id "active" :bot-id "tutor"
                                                     :status :running :waiting-for-answer? false}}}
        question (fn [waiting?] {:kind :delta :sessions {"active" {:waiting-for-answer? waiting?}}})
        indexes (rest (reductions (partial session/ingest session/index-key) nil
                                  [initial (question true) (question false) (question true)]))]
    (doseq [[index expected] (map vector indexes [:running :waiting-user :running :waiting-user])]
      (let [work (-> db
                     (assoc-in [:resources session/index-key :data] index)
                     session/presentation-state
                     model/render-model
                     (get-in [:bot-work "tutor"]))]
        (is (= {expected 1} (:counts work)))
        (is (= #{expected} (get-in work [:rows 0 :subtree-attention])))))))

(deftest bot-work-keeps-its-own-attention-but-remains-searchable
  (let [state (assoc (host-state #{}) :directory-bot-names {"tutor" "Tutor"}
                     :threads [{:id "ordinary"}
                               {:id "lesson" :title "Vectors" :bot-id "tutor" :status :running
                                :agent-id "bot:tutor" :waiting-for-answer? true}
                               {:id "active" :bot-id "tutor" :status "waiting_user"
                                :parent-thread-id "lesson" :agent-id "normal"}
                               {:id "busy" :bot-id "tutor" :status :running}
                               {:id "orphan" :bot-id "missing"}])
        model (model/render-model state)
        group (first (:thread-groups model))]
    (is (= ["ordinary" "orphan"] (mapv :id (:threads model))))
    (is (= #{} (:attention group)))
    (is (nil? (:workdir-id group)))
    (is (= {:waiting-user 2 :running 1} (get-in model [:bot-work "tutor" :counts])))
    (let [[lesson busy] (get-in model [:bot-work "tutor" :rows])
          child (first (:children lesson))]
      (is (= "busy" (get-in busy [:thread :id])))
      (is (= "Tutor" (get-in lesson [:thread-preview :agent])))
      (is (= "active" (get-in child [:thread :id])))
      (is (= {:agent "Normal" :bot "Tutor"} (select-keys (:thread-preview child) [:agent :bot]))))
    (is (= :waiting-user (get-in model [:attention-by-id "lesson"])))
    (is (= ["lesson"] (mapv :id (:threads (model/render-model (assoc-in state model/title-filter-path "vectors"))))))
    (is (= 5 (:shown-count (model/render-model (dissoc state :directory-bot-names)))))))

(deftest copy-reference-needs-a-handle-and-has-independent-feedback
  (let [state (assoc-in (host-state #{}) [:threads 0 :handle] "amber-fox")
        copied (-> state (model/mark-copied "active")
                   (model/mark-copied "active" true)
                   (model/clear-copied "active"))
        [active legacy] (:thread-rows (model/render-model copied))]
    (is (= "[Thread: amber-fox]" (:reference-text active)))
    (is (nil? (:reference-text legacy)))
    (is (:reference-copied? active))
    (is (not (:copied? active)))))

(deftest archiving-targets-the-row-and-follows-the-host-capability
  (let [state (host-state #{:archive-thread})
        intent (model/archive-intent state "other")
        pending (model/mark-archive-requested state "other")
        failed (model/mark-archive-failed pending "other" {:message "thread busy"})]
    (is (= "session/archive" (:op intent)))
    (is (= "other" (:thread-id intent)))
    (is (= {:url "/api/sessions/other/archive" :method :post :body {:archived true}}
           (:request intent)))
    (is (= "session/unarchive" (:op (model/unarchive-intent state "other"))))
    (is (= {:url "/api/sessions/other/archive" :method :post :body {:archived false}}
           (:request (model/unarchive-intent state "other"))))
    (is (true? (:archive-supported? (model/render-model state))))
    (is (false? (:archiving? (model/render-model state))))
    (is (true? (:archiving? (model/render-model pending))))
    (is (= [nil nil] (mapv :archive-error (:thread-rows (model/render-model pending)))))
    (is (= [nil "thread busy"]
           (mapv :archive-error (:thread-rows (model/render-model failed)))))
    (is (= [nil nil]
           (mapv :archive-error
                 (:thread-rows (model/render-model (model/clear-archive-state failed))))))))

(deftest archive-choice-counts-unfiltered-descendants-across-folders
  (let [state (assoc (host-state #{:archive-thread})
                     :threads [{:id "a" :title "Root" :workdir-id "one"}
                               {:id "b" :parent-thread-id "a" :workdir-id "two"}
                               {:id "c" :parent-thread-id "b"} {:id "d"}]
                     :ui {:thread-filter-title "Root"})
        rows (:thread-rows (model/render-model state))]
    (is (= [3] (mapv :archive-total rows)))
    (is (= {:url "/api/sessions/a/archive-tree" :method :post :body {:total 3}}
           (:request (model/archive-intent state "a" 3))))))

(deftest archiving-is-unavailable-without-the-host-capability
  (let [state (host-state #{:rename-thread})]
    (is (nil? (model/archive-intent state "other")))
    (is (nil? (model/unarchive-intent state "other")))
    (is (false? (:archive-supported? (model/render-model state))))
    (is (nil? (model/archive-intent (assoc state :rf2/host {:kind :missionary}) "other")))))

(deftest default-create-selects-available-model-and-workdir
  (let [state {:model-options [{:value "first"} {:value "default" :default? true}]
               :workdirs [{:id "w-first"} {:id "w-filter"} {:id "w-active"}]
               :active-thread-id "active"
               :threads [{:id "active" :model-id "first" :workdir-id "w-active"}]
               :ui {:thread-filter-workdir-id "w-filter"}}
        selection #(select-keys (model/create-form %) [:model-id :workdir-id])]
    (is (= {:model-id "first" :workdir-id "w-active"}
           (selection (model/open-create state {}))))
    (is (= {:model-id "default" :workdir-id "w-filter"}
           (selection (model/open-create (dissoc state :active-thread-id) {}))))
    (is (= {:model-id "default" :workdir-id "w-first"}
           (selection (model/open-create (dissoc state :active-thread-id :ui) {}))))
    (is (= {:model-id "default" :workdir-id "w-filter"}
           (selection (model/open-create state {"model_id" "default"
                                                "workdir_id" "w-filter"}))))))

(deftest create-submits-user-selection-and-preserves-host-context
  (let [state {:model-options [{:value "a" :default? true} {:value "b"}]
               :workdirs [{:id "w-a"} {:id "w-b"}]}
        open (model/open-create state {:origin "knowledge-base"
                                       :entry_context {:page "notes/example"}
                                       "model_id" "a" "workdir_id" "w-a"})
        selected (-> open
                     (model/set-create-field :model-id "b")
                     (model/set-create-field :workdir-id "w-b"))]
    (is (= {:origin "knowledge-base" :entry_context {:page "notes/example"}
            "model_id" "b" "workdir_id" "w-b"}
           (:input (model/create-form-intent selected))))
    (let [pending (assoc-in selected (conj model/create-form-path :pending?) true)
          failed (model/finish-create pending {:message "Unavailable"})]
      (is (nil? (model/create-form-intent pending)))
      (is (= pending (model/close-create pending)))
      (is (= pending (model/set-create-field pending :model-id "a")))
      (is (= (:input (model/create-form-intent selected))
             (:input (model/create-form-intent failed))))
      (is (= {:message "Unavailable"} (:error (model/create-form failed))))
      (is (not (:open? (model/create-form (model/finish-create pending nil))))))
    (is (nil? (model/create-form-intent (model/close-create selected))))
    (is (nil? (model/create-form-intent (assoc selected :model-options []))))
    (is (nil? (model/create-form-intent (assoc selected :workdirs []))))))

(deftest delete-confirmation-flow
  (let [state {:threads [{:id "t-1" :title "One"} {:id "t-2"}]}
        requested (model/request-delete state "t-2")
        busy (assoc-in requested [:ui :command-status ["t-2" model/delete-action] :state] :pending)]
    (is (nil? (:delete-pending (model/render-model state))))
    (is (= {:thread-id "t-2" :title nil :busy? false}
           (:delete-pending (model/render-model requested))))
    (is (true? (:busy? (:delete-pending (model/render-model busy)))))
    (is (nil? (:delete-pending (model/render-model (model/clear-delete-pending requested)))))
    ;; Requesting a thread whose title exists keeps the title for the dialog copy.
    (is (= "One" (:title (:delete-pending (model/render-model (model/request-delete state "t-1"))))))))

(deftest selector-model-and-actions
  (let [render-model (model/render-model
                      {:active-thread-id "t-2"
                       :threads [{:id "t-1" :title "One"}
                                 {:id "t-2" :title "Two"}]})]
    (is (= "t-2" (:active-thread-id render-model)))
    (is (= ["t-1" "t-2"] (mapv (comp :id :thread) (:thread-rows render-model)))))
  (is (= {:id "t-1"} (:path-params (model/select-intent "t-1"))))
  (is (= "threads/new" (:op (model/create-intent))))
  (is (= {:origin "knowledge-base"}
         (:input (model/create-intent {:origin "knowledge-base"}))))
  (is (= {:id "t-1"} (:path-params (model/delete-intent "t-1")))))

(deftest selector-filters-and-projects-hierarchical-thread-metadata
  (let [state {:active-thread-id "child"
               :running-thread-ids #{"parent"}
               :ui {:agents {:directory {:agents [{:id "a1" :name "Reviewer"}]}}}
               :threads [{:id "parent" :title "Project" :workdir-id "w-1"
                          :agent-id "a1"
                          :model-id "model-1" :model-label "Kimi" :runner-id "runner-1"
                          :created-at 1760950800000
                          :updated-at 1761040800000 :message-count 3}
                         {:id "child" :title "Project follow-up" :parent-thread-id "parent"
                          :agent-id "retired"
                          :workdir-id "w-1" :message-count 1}]
               :workdirs [{:id "w-1" :name "Synapse"}]
               :runners [{:id "runner-1" :display-name "Mac mini"}]}
        model (model/render-model state)]
    (is (= [0 1] (mapv :depth (:thread-rows model))))
    (is (= [true false] (mapv :running? (:thread-rows model))))
    (is (= [false true] (mapv :active? (:thread-rows model))))
    (is (= ["Synapse"] (mapv :label (:thread-groups model))))
    (testing "a group's rows are the branch forest, with depths in order"
      (is (= [0 1] (mapv :depth (model/rows-in-order
                                 (get-in model [:thread-groups 0 :rows]))))))
    (is (= {:created-at 1760950800000
            :updated-at 1761040800000
            :model "Kimi"
            :agent "Reviewer"
            :runner "Mac mini"
            :folder "Synapse"}
           (:thread-preview (first (:thread-rows model)))))
    (is (= "retired" (get-in model [:thread-rows 1 :thread-preview :agent])))
    (testing "the hover model is the frozen selection, never a catalogue lookup"
      (let [preview-model (fn [thread]
                            (:model (:thread-preview
                                     (first (:thread-rows (model/render-model
                                                           {:threads [thread]}))))))]
        (is (= "Kimi" (preview-model {:id "t" :model-id "model-1" :model-label "Kimi"})))
        (is (= "model-1" (preview-model {:id "t" :model-id "model-1"})))
        (is (nil? (preview-model {:id "t"})))))
    (is (= [{:id "child" :depth 0}]
           (->> (model/set-title-filter state "follow")
                model/render-model
                :thread-rows
                (mapv (fn [{:keys [thread depth]}] {:id (:id thread) :depth depth})))))))

(deftest selector-projects-server-thread-statuses
  (let [rows (:thread-rows
              (model/render-model
               {:threads [{:id "active" :status "active"}
                          {:id "waiting" :status "waiting_user"}
                          {:id "failed" :status "failed"}
                          {:id "idle" :status "idle"}
                          {:id "legacy"}]
                :running-thread-ids #{"legacy"}}))]
    (is (= [:active :waiting-user :failed :idle :active]
           (mapv :status rows)))))

(deftest row-attention-comes-from-activity-the-client-has-not-read
  (let [attention (fn [state] (-> state model/render-model :thread-rows first :attention))
        direct (fn [thread & args] (apply model/thread-attention thread args))
        thread {:id "t-1" :status "waiting" :updated-at 2000}]
    (testing "a Turn in flight outranks everything else"
      (is (= :running (direct thread true nil nil)))
      (is (= :running (direct (assoc thread :status "running") false {:seen-at {"t-1" 0}} nil)))
      (is (= :running (attention {:threads [(assoc thread :status "active")]
                                  :ui {:thread-attention {:seen-at {"t-1" 0}}}}))))
    (testing "settled activity newer than the read marker is unread"
      (is (= :unread-completed (direct thread false {:seen-at {"t-1" 1000}} nil)))
      (is (nil? (direct thread false {:seen-at {"t-1" 2000}} nil)))
      (is (nil? (direct thread false {:seen-at {"t-1" 3000}} nil))))
    (testing "a stopped Thread needs the warning tone, not the completion tone"
      (is (= :unread-failed
             (direct (assoc thread :status "paused") false {:seen-at {"t-1" 1000}} nil)))
      (is (= :unread-failed
             (direct (assoc thread :status "failed") false {:seen-at {"t-1" 1000}} nil))))
    (testing "the Thread being read never carries an indicator"
      (is (nil? (direct thread false {:seen-at {"t-1" 1000}} "t-1")))
      (is (= :unread-completed (attention {:threads [thread]
                                           :active-thread-id "t-1"
                                           :ui {:page-hidden? true
                                                :thread-attention {:seen-at {"t-1" 1000}}}})))
      (is (nil? (attention {:threads [thread]
                            :active-thread-id "t-1"
                            :ui {:page-hidden? false
                                 :thread-attention {:seen-at {"t-1" 1000}}}}))))
    (testing "a Thread this client never marked is not unread, and neither is one without activity"
      (is (nil? (direct thread false {:seen-at {}} nil)))
      (is (nil? (direct (dissoc thread :updated-at) false {:seen-at {"t-1" 1000}} nil)))
      (is (nil? (direct thread false nil nil))))))

(deftest a-thread-reference-carries-the-indicator-the-list-would-paint
  ;; A chip that names a Thread reads the same snapshot the list's hover card
  ;; reads, so its dot is the row's dot instead of a second status rule.
  (let [thread {:id "t-child" :status "waiting" :updated-at 2000 :title "Child"}
        attention-of (fn [state] (:attention (model/peek-snapshot state thread)))]
    (testing "unread and running come from the same facts as a row"
      (is (= :unread-completed
             (attention-of {:ui {:thread-attention {:seen-at {"t-child" 1000}}}})))
      (is (= :running (attention-of {:running-thread-ids #{"t-child"}})))
      (is (nil? (attention-of {:ui {:thread-attention {:seen-at {"t-child" 2000}}}}))))
    (testing "the Thread being read carries nothing, and neither does an unmarked one"
      (is (nil? (attention-of {:active-thread-id "t-child"
                               :ui {:thread-attention {:seen-at {"t-child" 1000}}}})))
      (is (nil? (attention-of {}))))))

(deftest paused-rounds-read-as-failed-in-the-row-and-hover-card
  (let [row (first (:thread-rows (model/render-model
                                  {:threads [{:id "t-1" :status "paused"}]})))]
    (is (= :failed (:status row)))
    (is (= :idle (:status (first (:thread-rows (model/render-model
                                                {:threads [{:id "t-2" :status "waiting"}]}))))))))

(deftest selector-workdir-filter-and-copy-feedback-are-shared-state
  (let [state {:threads [{:id "t-1" :title "One" :workdir-id "w-1"}
                         {:id "t-2" :title "Two" :workdir-id "w-2"}]}
        filtered (-> state
                     (model/set-workdir-filter "w-2")
                     model/render-model)
        copied (-> state
                   (model/mark-copied "t-1")
                   model/render-model)]
    (is (= ["t-2"] (mapv (comp :id :thread) (:thread-rows filtered))))
    (is (= [true false] (mapv :copied? (:thread-rows copied))))
    (is (nil? (get-in (model/clear-copied (model/mark-copied state "t-1") "t-1")
                      model/copied-thread-id-path)))))

(deftest selector-groups-threads-by-workdir-in-thread-order
  (let [state {:active-thread-id "w2-child"
               :threads [{:id "w2-parent" :title "Two" :workdir-id "w-2"}
                         {:id "w1-parent" :title "One" :workdir-id "w-1"}
                         {:id "w2-child" :title "Two child" :parent-thread-id "w2-parent"
                          :workdir-id "w-2"}
                         {:id "cross-child" :title "Cross" :parent-thread-id "w2-parent"
                          :workdir-id "w-1"}]
               :workdirs [{:id "w-1" :name "Alpha"}
                          {:id "w-2" :name "Beta"}]}
        groups (:thread-groups (model/render-model state))]
    (is (= ["w-2" "w-1"] (mapv :workdir-id groups)))
    (is (= ["Beta" "Alpha"] (mapv :label groups)))
    (is (= [["w2-parent" 0] ["w2-child" 1]]
           (mapv (juxt (comp :id :thread) :depth)
                 (model/rows-in-order (:rows (first groups))))))
    (is (= [["w1-parent" 0] ["cross-child" 0]]
           (mapv (juxt (comp :id :thread) :depth)
                 (model/rows-in-order (:rows (second groups))))))
    (is (= [true false] (mapv :expanded? groups)))))

(def ^:private branch-state
  {:active-thread-id "child"
   :threads [{:id "parent" :title "Parent" :workdir-id "w-1" :updated-at 1000}
             {:id "child" :title "Child" :parent-thread-id "parent"
              :workdir-id "w-1" :updated-at 1000}
             {:id "other" :title "Other" :workdir-id "w-1" :updated-at 1000}]
   :workdirs [{:id "w-1" :name "Synapse"}]})

(defn- group-rows
  [state]
  (model/rows-in-order (:rows (first (:thread-groups (model/render-model state))))))

(deftest a-branch-opens-around-the-thread-being-read
  (testing "the default is the branch holding the open Thread, so it cannot hide itself"
    (is (= [["parent" true] ["child" false] ["other" false]]
           (mapv (juxt (comp :id :thread) :expanded?) (group-rows branch-state)))))
  (testing "a list with nothing open starts folded"
    (is (= [false false false]
           (mapv :expanded? (group-rows (dissoc branch-state :active-thread-id)))))))

(deftest a-persons-folded-branch-outlasts-the-default
  (let [group-key "thread-group:workdir:w-1"
        folded (model/set-branch-expanded branch-state group-key [])
        reopened (model/set-branch-expanded branch-state group-key ["parent"])]
    (testing "the person closed the branch holding the open Thread, and it stays closed"
      (is (= [["parent" false] ["child" false] ["other" false]]
             (mapv (juxt (comp :id :thread) :expanded?) (group-rows folded)))))
    (testing "opening it again is reported as the whole open list"
      (is (= [["parent" true] ["child" false] ["other" false]]
             (mapv (juxt (comp :id :thread) :expanded?) (group-rows reopened)))))
    (testing "state stores a set of ids, ignoring blanks"
      (is (= #{"parent"}
             (get-in (model/set-branch-expanded branch-state group-key ["parent" "" nil])
                     (conj model/branch-expanded-path group-key)))))))

(deftest a-branch-summarizes-each-kind-of-activity-whether-open-or-folded
  (let [state (-> branch-state
                  (assoc :active-thread-id "parent" :running-thread-ids #{"child" "nested"})
                  (update :threads conj {:id "nested" :parent-thread-id "child" :workdir-id "w-1"}
                          {:id "reply" :parent-thread-id "parent" :workdir-id "w-1" :updated-at 2})
                  (assoc-in [:ui :thread-attention :seen-at] {"reply" 1 "other" 0 "parent" 1000})
                  (assoc-in [:threads 2 :status] :failed))]
    (doseq [expanded [[] ["parent" "child"]]]
      (let [rows (group-rows (model/set-branch-expanded state "thread-group:workdir:w-1" expanded))]
        (is (= #{:running :unread-completed} (:subtree-attention (first rows))))
        (is (nil? (:attention (first rows))) "the parent's own Thread remains idle")
        (is (= #{:running} (:subtree-attention (second rows))))))
    (testing "reading a child clears its dot but not the running grandchild"
      (let [reading (assoc state :active-thread-id "reply" :running-thread-ids #{"nested"})
            failed (update-in reading [:threads 0] assoc :status :failed :updated-at 1001)]
        (is (= #{:running} (:subtree-attention (first (group-rows reading)))))
        (is (= #{:unread-failed :running} (:subtree-attention (first (group-rows failed)))))))))

(deftest a-search-opens-the-branches-it-matched
  (let [state (-> branch-state
                  (assoc-in [:threads 0 :title] "Plan")
                  (assoc-in [:threads 1 :title] "Plan follow-up")
                  (model/set-branch-expanded "thread-group:workdir:w-1" [])
                  (model/set-title-filter "plan"))
        rows (group-rows state)]
    (testing "parent and child both match, so the branch shows its child even though folded"
      (is (= ["parent" "child"] (mapv (comp :id :thread) rows)))
      (is (every? #(or (not (:has-children? %)) (:expanded? %)) rows)))))

(deftest folder-attention-summarizes-the-whole-group
  (let [thread {:workdir-id "w-1" :updated-at 2000}
        state {:threads [(assoc thread :id "done-1" :title "Visible thread")
                         (assoc thread :id "done-2")
                         (assoc thread :id "failed-1" :status "failed")
                         (assoc thread :id "failed-2" :status "paused")
                         (assoc thread :id "running" :status "active" :workdir-id "w-2")]
               :ui {:thread-attention {:seen-at {"done-1" 1000 "done-2" 1000
                                                "failed-1" 1000 "failed-2" 1000
                                                "running" 1000}}}}
        groups (:thread-groups (model/render-model state))
        filtered (-> state (model/set-title-filter "Visible") model/render-model :thread-groups first)
        read-errors (-> state
                        (update-in (conj model/attention-path :seen-at)
                                   assoc "failed-1" 2000 "failed-2" 2000)
                        model/render-model :thread-groups first)]
    (is (false? (:expanded? (first groups))))
    (testing "a collapsed group speaks for a running child too, not only unread ones"
      (is (= [#{:unread-completed :unread-failed} #{:running}]
             (mapv :attention groups))))
    (is (= ["done-1"] (mapv (comp :id :thread)
                            (model/rows-in-order (:rows filtered)))))
    (is (= #{:unread-completed :unread-failed} (:attention filtered)))
    (is (= #{:unread-completed} (:attention read-errors)))))

(deftest selector-group-expansion-honors-user-state-active-thread-and-search
  (let [state {:active-thread-id "active"
               :threads [{:id "active" :title "Active plan" :workdir-id "w-active"}
                         {:id "other" :title "Other plan" :workdir-id "w-other"}]
               :workdirs [{:id "w-active" :name "Active"}
                          {:id "w-other" :name "Other"}]}
        initial (:thread-groups (model/render-model state))
        active-key (:key (first initial))
        other-key (:key (second initial))
        collapsed (:thread-groups
                   (model/render-model (model/toggle-group-expanded state active-key)))
        expanded (:thread-groups
                  (model/render-model (model/toggle-group-expanded state other-key)))
        searched (:thread-groups
                  (model/render-model (model/set-title-filter state "plan")))]
    (is (= [true false] (mapv :expanded? initial)))
    (is (= [false false] (mapv :expanded? collapsed)))
    (is (= [true true] (mapv :expanded? expanded)))
    (is (= [true true] (mapv :expanded? searched)))
    (is (every? :forced-expanded? searched))))

(deftest selector-group-labels-use-the-path-leaf-and-retain-the-full-path
  (let [groups (:thread-groups
                (model/render-model
                 {:threads [{:id "windows" :workdir-id "w-windows"}
                            {:id "unix" :workdir-id "w-unix"}]
                  :workdirs [{:id "w-windows"
                              :name "Custom Windows name"
                              :path "C:\\Users\\zihao\\Desktop\\workspace"}
                             {:id "w-unix"
                              :path "/Users/demo/workspace/synapse/"}]}))]
    (is (= ["workspace" "synapse"] (mapv :label groups)))
    (is (= ["C:\\Users\\zihao\\Desktop\\workspace"
            "/Users/demo/workspace/synapse/"]
           (mapv :full-label groups)))))

(deftest selector-keeps-missing-and-absent-workdir-groups-visible
  (let [groups (:thread-groups
                (model/render-model
                 {:threads [{:id "missing" :workdir-id "deleted-workdir"}
                            {:id "unassigned"}]
                  :workdirs []}))]
    (is (= ["deleted-workdir" nil] (mapv :workdir-id groups)))
    (is (= ["deleted-workdir" nil] (mapv :label groups)))
    (is (= [false false] (mapv :expanded? groups)))))

(def ^:private tag-state
  {:threads [{:id "t-1" :title "One" :tags ["tag-a" "tag-b"]}
             {:id "t-2" :title "Two" :tags ["tag-a"]}
             {:id "t-3" :title "Three"}]
   :rf2/host {:kind :missionary :capabilities #{:thread-tags}}
   :ui {:tag-catalogue [{:id "tag-b" :name "beta" :color "blue"}
                        {:id "tag-a" :name "alpha" :color "red"}]
        :tag-colors ["gray" "red"]}})

(deftest tag-filter-narrows-with-and-semantics
  (let [titles (fn [state] (mapv (comp :id :thread) (:thread-rows (model/render-model state))))]
    (is (= ["t-1" "t-2" "t-3"] (titles tag-state)))
    (is (= ["t-1" "t-2"] (titles (model/set-tag-filter tag-state ["tag-a"]))))
    (is (= ["t-1"] (titles (model/set-tag-filter tag-state ["tag-a" "tag-b"])))
        "a Thread must carry every selected tag")
    (is (= [] (titles (model/set-tag-filter tag-state ["tag-b" "missing"]))))
    (testing "the filter combines with the title and folder filters instead of replacing them"
      (is (= ["t-1"]
             (titles (-> tag-state
                         (model/set-title-filter "one")
                         (model/set-tag-filter ["tag-a"]))))))
    (testing "toggling a chip adds and removes one id from the selection"
      (let [selected (-> tag-state
                         (model/toggle-tag-filter "tag-a")
                         (model/toggle-tag-filter "tag-b"))]
        (is (= ["tag-a" "tag-b"] (get-in selected model/tag-filter-path)))
        (is (= ["tag-a"] (get-in (model/toggle-tag-filter selected "tag-b")
                                 model/tag-filter-path)))))))

(deftest tag-membership-commands-replace-the-whole-set
  (let [thread {:id "t-1" :tags ["tag-a" "tag-b"]}
        add (model/toggle-thread-tag-intent tag-state {:id "t-1" :tags ["tag-a"]} "tag-b")
        remove (model/toggle-thread-tag-intent tag-state thread "tag-a")]
    (is (= "threads/tags" (:op add)))
    (is (= "t-1" (:thread-id add)))
    (is (= {:url "/api/sessions/t-1/tags" :method :put :body {:tag-ids ["tag-a" "tag-b"]}}
           (:request add)))
    (is (= {:tag-ids ["tag-b"]} (get-in remove [:request :body]))
        "removing sends the remaining set")
    (is (nil? (model/toggle-thread-tag-intent (assoc tag-state :rf2/host {:kind :missionary})
                                             thread "tag-a"))
        "no host capability, no command")))

(deftest thread-tag-intent-projects-the-raw-database
  (testing "an event holds the raw db, whose Thread list is the empty seed"
    (let [row {:id "t-9" :title "Nine" :tags ["tag-a"] :created-at "2026-11-17T00:00:00Z"}
          db {:resources {[:rf.scope/global :session/index {}] {:data {:sessions {"t-9" row}}}}
              :threads []
              :active-thread-id "t-9"
              :rf2/host {:kind :missionary :capabilities #{:thread-tags}}}
          intent (model/thread-tag-intent db "t-9" "tag-b")]
      (is (empty? (:threads db)) "the raw database carries no rendered Thread list")
      (is (= "threads/tags" (:op intent)) "the stored row is found through the projection")
      (is (= "t-9" (:thread-id intent)))
      (is (= {:tag-ids ["tag-a" "tag-b"]} (get-in intent [:request :body])))
      (is (nil? (model/thread-tag-intent db "missing" "tag-b"))
          "an unknown Thread is still no command")
      (is (nil? (model/thread-tag-intent {:threads [] :rf2/host {:kind :missionary}} "t-9" "tag-b"))
          "a database with no session index stays a no-op"))))

(deftest tag-vocabulary-commands-follow-the-host-capability
  (let [open (model/open-tag-editor tag-state "t-1")
        typed (model/set-tag-draft open "gamma")
        colored (model/set-tag-color typed "blue")
        create (model/create-tag-intent colored)]
    (is (= {:url "/api/tags" :method :post :body {:name "gamma" :color "blue"}}
           (:request create)))
    (is (= "tags/new" (:op create)))
    (is (nil? (model/create-tag-intent (model/set-tag-draft open "   ")))
        "a blank name is not a command")
    (is (= {:url "/api/tags/tag-a" :method :patch :body {:name "alpha"}}
           (:request (model/rename-tag-intent (model/set-tag-rename-draft
                                               (model/begin-tag-rename open "tag-a")
                                               "alpha")))))
    (is (= {:url "/api/tags/tag-a" :method :delete}
           (:request (model/delete-tag-intent tag-state "tag-a"))))))

(deftest tag-editor-state-tracks-one-thread-and-one-pending-write
  (let [open (model/open-tag-editor tag-state "t-1")
        editor (:tag-editor (model/render-model (model/set-tag-draft open "  gamma  ")))]
    (is (= "t-1" (:thread-id editor)))
    (is (= "  gamma  " (:draft editor)) "the draft keeps what the user typed")
    (is (= ["alpha" "beta"] (mapv :name (:current-tags editor)))
        "the catalogue resolves membership in the Thread's own order")
    (is (empty? (:available-tags editor)))
    (is (= ["alpha"] (mapv :name (:available-tags (:tag-editor (model/render-model
                                                                (model/open-tag-editor
                                                                  (assoc tag-state :threads
                                                                         [{:id "t-1" :tags ["tag-b"]}])
                                                                  "t-1"))))))
        "a tag the Thread does not carry stays in the add list")
    (testing "reopening the same Thread keeps the draft, another Thread drops it"
      (is (= "  gamma  " (:draft (:tag-editor (model/render-model
                                                (model/open-tag-editor
                                                  (model/set-tag-draft open "  gamma  ") "t-1"))))))
      (is (= "" (:draft (:tag-editor (model/render-model
                                      (model/open-tag-editor
                                        (model/set-tag-draft open "  gamma  ") "t-2")))))))
    (testing "a failure keeps the draft, a completed write clears it"
      (let [failed (model/mark-tag-failed (model/mark-tag-pending open true) {:message "Tag limit"})]
        (is (= "Tag limit" (:error (:tag-editor (model/render-model failed)))))
        (is (= "" (:draft (:tag-editor (model/render-model (model/mark-tag-done failed)))))))
      (is (nil? (:pending? (:tag-editor (model/render-model
                                         (model/clear-tag-pending (model/mark-tag-pending open true))))))))
    (testing "closing drops every editing affordance"
      (is (= model/default-tag-editor (get-in (model/close-tag-editor open) model/tag-editor-path))))))

(deftest tag-editor-reports-the-per-thread-limit-only-near-it
  (let [nine (vec (map #(str "tag-" %) (range 9)))
        fifteen (vec (take 15 (map #(str "tag-" %) (range 20))))
        twenty (vec (take 20 (map #(str "tag-" %) (range 20))))
        editor (fn [tags] (:tag-editor (model/render-model
                                        (assoc (model/open-tag-editor tag-state "t-1") :threads
                                               [{:id "t-1" :tags tags}]))))]
    (is (false? (:near-limit? (editor nine))) "a short Thread carries no limit noise")
    (is (true? (:near-limit? (editor fifteen))))
    (is (false? (:at-limit? (editor fifteen))))
    (is (true? (:at-limit? (editor twenty))))))

(deftest tag-catalogue-keeps-the-servers-alphabetical-order
  (let [state (-> tag-state
                  (model/set-catalogue [{:id "b" :name "beta" :color "gray"}
                                        {:id "a" :name "Alpha" :color "gray"}])
                  (model/add-catalogue-tag {:id "c" :name "gamma" :color "gray"})
                  (model/add-catalogue-tag {:id "a" :name "Alpha renamed" :color "red"}))]
    (is (= ["a" "b" "c"] (mapv :id (model/catalogue state))))
    (is (= "Alpha renamed" (:name (first (model/catalogue state))))
        "a replacement updates in place instead of duplicating")
    (is (= ["b" "c"] (mapv :id (model/catalogue (model/remove-catalogue-tag state "a")))))
    (is (= ["magenta" "red"]
           (mapv :color (model/resolve-tags [{:id "x" :name "x" :color "magenta"}
                                             {:id "y" :name "y" :color "red"}]
                                            ["x" "missing" "y"])))
        "unknown ids render as nothing")))
