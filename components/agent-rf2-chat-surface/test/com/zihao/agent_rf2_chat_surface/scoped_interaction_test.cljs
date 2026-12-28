(ns com.zihao.agent-rf2-chat-surface.scoped-interaction-test
  (:require
   [cljs.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.command :as command]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.composer.event :as composer-event]
   [com.zihao.agent-rf2-chat-surface.ui.composer.model :as composer-model]
   [com.zihao.agent-rf2-chat-surface.ui.composer.sub :as composer-sub]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.event :as conversation-event]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.paths :as conversation-paths]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.sub :as conversation-sub]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.event :as title-event]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as title-model]
   [re-frame.core :as rf]
   [re-frame.registrar :as registrar]))

(def nested-context {:root-path [:hosts :nested]})

(defn- event-fx [id db event]
  ((registrar/handler :event id) {:db db} event))

(deftest bound-title-edits-survive-editing-the-other-panel
  (let [edit (fn [db id]
               (:db (event-fx title-event/start-edit-id db
                              [title-event/start-edit-id {:root-path [] :thread-id id} id (str id " title")])))
        db (-> {:active-thread-id "b"} (edit "a") (edit "b"))]
    (doseq [id ["a" "b"]]
      (is (= (str id " title")
             (get-in (title-model/module-state (scope/state db {:thread-id id})) [:edit :draft]))))))

(deftest bound-inputs-exclude-other-threads
  (doseq [key-fn [session/chat-key session/session-key]]
    (let [b {:root-path [] :thread-id "b"}
          db {:active-thread-id "a" :rf2/host {:kind :missionary}
              :resources {(key-fn "a") {:status :success :data {}}
                          (key-fn "b") {:status :success :data {:execution-held? true}}}}
          changed (-> db
                      (assoc-in [:resources (key-fn "a") :data :turns 1] {:status :running})
                      (composer-model/set-draft "new"))]
      (is (= (key-fn "b") (:session-key (rf/compute-sub [conversation-sub/render-model-id b] db))))
      (is (false? (:can-send? (rf/compute-sub [composer-sub/render-model-id b] db))))
      (doseq [query [[::composer-sub/inputs b] [::conversation-sub/inputs b]
                     [::conversation-sub/peek-inputs []]]]
        (is (= (rf/compute-sub query db) (rf/compute-sub query changed)))))))

(deftest bound-commands-and-deferred-results-ignore-selection
  (let [a {:root-path [] :thread-id "a"}
        b {:root-path [] :thread-id "b"}
        run (fn [db [id :as event]] (event-fx id db event))
        db {:active-thread-id "b" :rf2/host {:kind :missionary :select-session-event ::select}
            :resources {(session/session-key "a") {:status :success :data {}}
                        (session/chat-key "b") {:status :success :data {:current-turn [3 {:status :running}]}}}}
        db (composer-model/set-draft db "keep")
        send (run db [composer-event/submit-requested-id a {:text "hello" :draft ["hello"]}])
        start (run (:db send) (get-in send [:fx 0 1]))
        {:keys [context intent on-success]} (get-in start [:fx 0 1])
        cancel (run (assoc (:db start) :active-thread-id "a") [composer-event/cancel-requested-id b])
        before (assoc (:db cancel) :active-thread-id "b")
        done (run before [command/succeeded-id context {:intent intent :on-success on-success
                                                        :result {:session-id "a"}}])
        after (:db (run (:db done) (get-in done [:fx 0 1])))]
    (is (= "/api/sessions/a/messages" (get-in intent [:request :url])))
    (is (= {:turn-id 3} (get-in cancel [:fx 0 1 2 :intent :request :body])))
    (is (= "b" (:active-thread-id after)))
    (is (false? (:submit-pending? (composer-model/module-state-for-thread after "a"))))
    (is (:cancel-pending? (composer-model/module-state after)))
    (is (= ["keep"] (:draft (composer-model/module-state after))))
    (is (identical? (:resources db) (:resources after)))))

(deftest copied-reference-timeout-only-clears-its-own-conversation
  (let [a {:root-path [] :thread-id "a"}
        b {:root-path [] :thread-id "b"}
        copy conversation-event/copy-step-reference-requested-id
        first-copy (event-fx copy {:active-thread-id "b"} [copy a "step"])
        timeout (get-in first-copy [:fx 1 1 0 :dispatch])
        both (:db (event-fx copy (:db first-copy) [copy b "step"]))
        cleared (:db (event-fx (first timeout) both timeout))
        reference (fn [db ctx] (:copied-step-reference (rf/compute-sub [conversation-sub/render-model-id ctx] db)))]
    (is (= "a:step" (reference both a)))
    (is (nil? (reference cleared a)))
    (is (= "b:step" (reference cleared b)))))

(deftest composer-nested-draft-and-submit-callbacks-stay-scoped
  (let [root-state {:active-thread-id "root-thread"}
        nested-state {:active-thread-id "nested-thread"}
        db (assoc-in root-state [:hosts :nested] nested-state)
        changed (:db (event-fx composer-event/set-draft-id db
                               [composer-event/set-draft-id nested-context "nested draft"]))
        submitted (event-fx composer-event/submit-requested-id changed
                            [composer-event/submit-requested-id nested-context
                             {:text "nested draft" :draft ["nested draft"]}])
        execute-event (get-in submitted [:fx 0 1])
        request (nth execute-event 2)]
    (is (= ["nested draft"] (:draft (composer-model/module-state (scope/state changed nested-context)))))
    (is (= [] (:draft (composer-model/module-state changed))))
    (is (= command/execute-id (first execute-event)))
    (is (= nested-context (second execute-event)))
    (is (= [composer-event/submit-succeeded-id nested-context] (:on-success request)))
    (is (= [composer-event/submit-failed-id nested-context] (:on-failure request)))))

(deftest composer-submit-sends-the-text-the-input-handed-over
  (testing "the command carries the element's text and the box empties in the same event"
    (let [db {:active-thread-id "thread-1"}
          submitted (event-fx composer-event/submit-requested-id db
                              [composer-event/submit-requested-id
                               {:text "现在说完了" :draft ["现在说完了"]}])
          intent (get-in submitted [:fx 0 1 2 :intent])
          recorded (composer-model/module-state (:db submitted))]
      (is (= "现在说完了" (get-in intent [:request :body :text])))
      (is (= [] (:draft recorded)))
      (is (= ["现在说完了"] (:sent-draft recorded))
          "the copy exists only to put the message back if the send fails"))))

(deftest composer-checkpoint-lands-only-on-the-thread-it-names
  (testing "a boundary snapshot from the Thread being left is keyed by that Thread"
    (let [db {:active-thread-id "thread-2"}
          {:keys [db]} (event-fx composer-event/checkpoint-draft-id db
                                  [composer-event/checkpoint-draft-id
                                   "thread-1" ["left behind"]])]
      (is (= ["left behind"] (:draft (composer-model/module-state-for-thread db "thread-1"))))
      (is (= [] (:draft (composer-model/module-state-for-thread db "thread-2")))))))

(deftest composer-submit-callback-stays-with-its-origin-thread
  (let [state (-> {:active-thread-id "thread-1"}
                  (composer-model/set-draft "draft one")
                  (assoc :active-thread-id "thread-2")
                  (composer-model/set-draft "draft two"))
        result (event-fx composer-event/submit-succeeded-id state
                         [composer-event/submit-succeeded-id
                          {:intent {:thread-id "thread-1"}}])
        changed (:db result)]
    (is (= ["draft one"] (:draft (composer-model/module-state-for-thread changed "thread-1"))))
    (is (= ["draft two"] (:draft (composer-model/module-state changed))))
    (is (nil? (:fx result)))))

(deftest conversation-and-title-actions-update-only-nested-state
  (let [db {:hosts {:nested {:active-thread-id "nested-thread"}}}
        toggled (:db (event-fx conversation-event/toggle-tool-section-requested-id db
                               [conversation-event/toggle-tool-section-requested-id
                                nested-context "step:args" nil true]))
        titled (:db (event-fx title-event/start-edit-id toggled
                             [title-event/start-edit-id nested-context
                              "nested-thread" "Nested title"]))]
    (is (contains? (:collapsed-tool-sections
                    (conversation-paths/root (scope/state toggled nested-context)))
                   "step:args"))
    (is (empty? (:collapsed-tool-sections (conversation-paths/root toggled))))
    (is (= "Nested title" (get-in (title-model/module-state (scope/state titled nested-context))
                                   [:edit :draft])))
    (is (nil? (:edit (title-model/module-state titled))))))

(deftest legacy-root-events-remain-backward-compatible
  (testing "an event without explicit context still addresses the root instance"
    (let [db {:active-thread-id "root-thread"
              :hosts {:nested {:sentinel true}}}
          changed (:db (event-fx composer-event/set-draft-id db
                                 [composer-event/set-draft-id "root draft"]))]
      (is (= ["root draft"] (:draft (composer-model/module-state changed))))
      (is (= {:sentinel true} (get-in changed [:hosts :nested]))))))
