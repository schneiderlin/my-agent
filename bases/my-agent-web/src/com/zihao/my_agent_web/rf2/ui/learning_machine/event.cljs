(ns com.zihao.my-agent-web.rf2.ui.learning-machine.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as model]))

(def initialize-id ::initialize)
(def select-option-id ::select-option)
(def select-confidence-id ::select-confidence)
(def update-free-text-id ::update-free-text)
(def update-other-text-id ::update-other-text)
(def update-thinking-id ::update-thinking)
(def choose-unknown-id ::choose-unknown)
(def conversation-scrolled-id ::conversation-scrolled)
(def collapse-question-id ::collapse-question)
(def expand-question-id ::expand-question)
(def open-plan-id ::open-plan)
(def close-plan-id ::close-plan)
(def submit-id ::submit)
(def submit-failed-id ::submit-failed)

(rf/reg-event
 initialize-id
 (fn [{:keys [db]} [_ state]]
   {:db (assoc-in db model/state-path {:fixture state})}))

(defn- update-state
  [db thread-id transition & args]
  (let [path (model/local-path db thread-id)
        local (get-in db path)
        changed (apply transition (model/derived-state db thread-id) args)]
    (assoc-in db path
              (if (some? (:fixture local))
                {:fixture changed}
                (model/local-after local changed)))))

(rf/reg-event
 select-option-id
 (fn [{:keys [db]} [_ option-id thread-id]]
   {:db (update-state db thread-id model/select-option option-id)}))

(rf/reg-event
 select-confidence-id
 (fn [{:keys [db]} [_ confidence thread-id]]
   {:db (update-state db thread-id model/select-confidence confidence)}))

(rf/reg-event
 update-free-text-id
 (fn [{:keys [db]} [_ value thread-id]]
   {:db (update-state db thread-id model/update-free-text value)}))

(rf/reg-event
 update-other-text-id
 (fn [{:keys [db]} [_ value thread-id]]
   {:db (update-state db thread-id model/update-other-text value)}))

(rf/reg-event
 update-thinking-id
 (fn [{:keys [db]} [_ value thread-id]]
   {:db (update-state db thread-id model/update-thinking value)}))

(rf/reg-event
 choose-unknown-id
 (fn [{:keys [db]} [_ thread-id]]
   {:db (update-state db thread-id model/choose-unknown)}))

(rf/reg-event
 conversation-scrolled-id
 (fn [{:keys [db]} [_ scroll thread-id]]
   {:db (update-state db thread-id model/question-collapse-after-scroll scroll)}))

(rf/reg-event
 collapse-question-id
 (fn [{:keys [db]} [_ thread-id]]
   {:db (update-state db thread-id model/set-question-collapsed true)}))

(rf/reg-event
 expand-question-id
 (fn [{:keys [db]} [_ thread-id]]
   {:db (update-state db thread-id model/set-question-collapsed false)}))

(rf/reg-event
 open-plan-id
 (fn [{:keys [db]} [_ thread-id]]
   {:db (update-state db thread-id model/set-plan-overlay-open true)}))

(rf/reg-event
 close-plan-id
 (fn [{:keys [db]} [_ thread-id]]
   {:db (update-state db thread-id model/set-plan-overlay-open false)}))

(rf/reg-event
 submit-id
 (fn [{:keys [db]} [_ id]]
   (let [thread-id (or id (:active-thread-id db))
         path (model/local-path db thread-id)
         local (get-in db path)
         fixture? (some? (:fixture local))
         state (model/derived-state db thread-id)]
     (cond
       fixture?
       {:db (update-state db thread-id model/submit-answer)}

       (or (nil? (model/question-identity state))
           (model/question-read-only? state)
           (= :submitting (:interaction-status state)))
       {:db db}

       :else
       (if-let [error (model/validation-error state)]
         {:db (assoc-in db path
                        (model/local-after local
                                           (assoc state
                                                  :validation error
                                                  :interaction-status :error)))}
         (let [submission-id (random-uuid)
               intent (merge {:source :learning
                              :action model/submit-action
                              :submission-id submission-id
                              :question-identity (model/question-identity state)}
                             (model/answer-command-descriptor state thread-id))]
           {:db (assoc-in db path
                          (model/local-after
                           local
                           (assoc state :validation nil
                                        :submission-id submission-id
                                        :interaction-status :submitting)))
            :fx [[:dispatch [chat-surface/execute-id {:root-path [] :thread-id thread-id}
                             {:intent intent
                              :on-failure [submit-failed-id]}]]]}))))))

(rf/reg-event
 submit-failed-id
 (fn [{:keys [db]} [_ {:keys [intent error]}]]
   (let [thread-id (:thread-id intent)
         path (model/local-path db thread-id)
         local (get-in db path)
         state (model/derived-state db thread-id)]
     {:db (if (and (= :submitting (:interaction-status state))
                   (= (:submission-id intent) (:submission-id state))
                   (= (:question-identity intent) (model/question-identity state)))
            (assoc-in db path
                      (model/local-after
                       local
                       (assoc state :interaction-status :error :submission-id nil
                                    :validation {:code "submission_failed"
                                                 :message (or (:message error) "提交失败，请重试。")})))
            db)})))
