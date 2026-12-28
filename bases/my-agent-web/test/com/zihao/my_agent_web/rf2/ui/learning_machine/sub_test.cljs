(ns com.zihao.my-agent-web.rf2.ui.learning-machine.sub-test
  "The state the question dock reads, computed against a db value.

   This is the wiring the dock depends on: the session slice, the Server's
   question, and the local draft compose into one render input. A wrong input in
   that chain would leave a typed answer invisible, which no view test can see."
  (:require
   [cljs.test :refer [deftest is testing use-fixtures]]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as event]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.fixtures :as fixtures]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.interaction :as interaction]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as model]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.sub :as sub]
   [re-frame.adapter.reagent :as reagent-adapter]
   [re-frame.core :as rf]
   [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent-adapter/adapter}))

(deftest the-question-dock-reads-the-merged-state
  (let [db (fixtures/roadmap-shell-state :desktop false)
        projection (rf/compute-sub [sub/active-learning-id] db)
        identity (model/question-identity projection)
        typed (assoc model/empty-answer-draft :free-text "词法环境")
        with-draft (assoc-in db (model/local-path db nil)
                             {:interactions {identity {:answer-draft typed
                                                       :status :answering}}})]
    (testing "without a draft the Server's question is the state"
      (is (= (model/merge-draft projection nil)
             (rf/compute-sub [sub/state-id] db))))
    (testing "a draft is merged into the question it was typed into"
      (is (= "词法环境"
             (get-in (rf/compute-sub [sub/state-id] with-draft)
                     [:answer-draft :free-text])))
      (is (= :answering
             (:interaction-status (rf/compute-sub [sub/state-id] with-draft)))))
    (testing "the render model carries the account's send gesture"
      (is (= "enter"
             (get-in (rf/compute-sub [sub/render-model-id] db)
                     [:question :submit-shortcut]))))))

(deftest concurrent-questions-keep-independent-drafts-and-roadmaps
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [db (fixtures/roadmap-shell-state :desktop false)
          other (fixtures/roadmap-shell-state :desktop true)
          send-other! (interaction/thread-dispatch rf/dispatch-sync "other")
          read-sub #(rf/compute-sub % (rf/app-db-value frame))]
      (rf/dispatch-sync [:rf/set-db (assoc-in db [:resources (session/session-key "other")]
                                              (session/resource other (session/session-key fixtures/shell-thread-id)))])
      (send-other! [event/update-free-text-id "second"])
      (send-other! [event/collapse-question-id])
      (rf/dispatch-sync [event/update-free-text-id "first"])
      (is (= "first" (get-in (read-sub [sub/render-model-id]) [:question :free-text])))
      (is (= "second" (get-in (read-sub [sub/render-model-id "other"]) [:question :free-text])))
      (is (false? (:question-collapsed? (read-sub [sub/state-id]))))
      (is (:question-collapsed? (read-sub [sub/state-id "other"])))
      (is (nil? (read-sub [sub/roadmap-id])))
      (is (= "other" (:thread-id (read-sub [sub/roadmap-id "other"])))))))
