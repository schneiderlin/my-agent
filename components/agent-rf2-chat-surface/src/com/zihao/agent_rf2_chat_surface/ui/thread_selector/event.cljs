(ns com.zihao.agent-rf2-chat-surface.ui.thread-selector.event
  (:require [com.zihao.agent-rf2-chat-surface.command :as command]
            [com.zihao.agent-rf2-chat-surface.host.model :as host]
            [re-frame.core :as rf]
            [com.zihao.agent-rf2-chat-surface.scope :as scope]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as model]))
(def select-id ::select)
(def create-id ::create)
(def open-create-id ::open-create)
(def close-create-id ::close-create)
(def set-create-field-id ::set-create-field)
(def submit-create-id ::submit-create)
(def create-succeeded-id ::create-succeeded)
(def create-failed-id ::create-failed)
(def delete-id ::delete)
(def delete-requested-id ::delete-requested)
(def delete-confirmed-id ::delete-confirmed)
(def delete-cancelled-id ::delete-cancelled)
(def archive-id ::archive)
(def archive-succeeded-id ::archive-succeeded)
(def archive-failed-id ::archive-failed)
(def set-title-filter-id ::set-title-filter)
(def set-workdir-filter-id ::set-workdir-filter)
(def toggle-group-id ::toggle-group)
(def set-branch-expanded-id ::set-branch-expanded)
(def copy-id ::copy)
(def copy-reference-id ::copy-reference)
(def set-tag-filter-id ::set-tag-filter)
(def toggle-tag-filter-id ::toggle-tag-filter)
(def open-tag-editor-id ::open-tag-editor)
(def close-tag-editor-id ::close-tag-editor)
(def set-tag-draft-id ::set-tag-draft)
(def set-tag-color-id ::set-tag-color)
(def create-tag-id ::create-tag)
(def tag-created-id ::tag-created)
(def toggle-thread-tag-id ::toggle-thread-tag)
(def tag-updated-id ::tag-updated)
(def begin-tag-rename-id ::begin-tag-rename)
(def cancel-tag-rename-id ::cancel-tag-rename)
(def set-tag-rename-draft-id ::set-tag-rename-draft)
(def rename-tag-id ::rename-tag)
(def tag-renamed-id ::tag-renamed)
(def request-tag-delete-id ::request-tag-delete)
(def cancel-tag-delete-id ::cancel-tag-delete)
(def delete-tag-id ::delete-tag)
(def tag-deleted-id ::tag-deleted)
(def tag-command-failed-id ::tag-command-failed)
(def clear-copied-id ::clear-copied)
(def clipboard-write-fx-id ::clipboard-write)

(rf/reg-fx
 clipboard-write-fx-id
 (fn [_ {:keys [text]}]
   (when-let [clipboard (some-> js/navigator .-clipboard)]
     (.writeText clipboard (or text "")))))

(rf/reg-event
 set-title-filter-id
 (fn [{:keys [db]} event]
   {:db (let [[context [value]] (scope/event-context event)]
     (scope/update-state db (scope/root-path context) model/set-title-filter value))}))

(rf/reg-event
 set-workdir-filter-id
 (fn [{:keys [db]} event]
   {:db (let [[context [value]] (scope/event-context event)]
     (scope/update-state db (scope/root-path context) model/set-workdir-filter value))}))

(rf/reg-event
 set-tag-filter-id
 (fn [{:keys [db]} event]
   {:db (let [[context [value]] (scope/event-context event)]
           (scope/update-state db (scope/root-path context) model/set-tag-filter value))}))

(rf/reg-event
 toggle-tag-filter-id
 (fn [{:keys [db]} event]
   {:db (let [[context [tag-id]] (scope/event-context event)]
           (scope/update-state db (scope/root-path context) model/toggle-tag-filter tag-id))}))

(rf/reg-event
 open-tag-editor-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/open-tag-editor thread-id)})))

(rf/reg-event
 close-tag-editor-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/close-tag-editor)})))

(rf/reg-event
 set-tag-draft-id
 (fn [{:keys [db]} event]
   (let [[context [value]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/set-tag-draft value)})))

(rf/reg-event
 set-tag-color-id
 (fn [{:keys [db]} event]
   (let [[context [value]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/set-tag-color value)})))

(rf/reg-event
 create-tag-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)
         intent (model/create-tag-intent (scope/state db context))]
     (if intent
       {:db (scope/update-state db context model/mark-tag-pending true)
        :fx [[:dispatch [command/execute-id context
                         {:intent intent
                          :on-success [tag-created-id context]
                          :on-failure [tag-command-failed-id context]}]]]}
       {}))))

(rf/reg-event
 tag-created-id
 (fn [{:keys [db]} event]
   (let [[context [payload]] (scope/event-context event)
         tag (:tag (:result payload))]
     {:db (scope/update-state db context
             (fn [state]
               (-> state
                   (model/add-catalogue-tag tag)
                   model/mark-tag-done)))})))

(rf/reg-event
 toggle-thread-tag-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id tag-id]] (scope/event-context event)
         ;; The intent needs the Thread row, which lives in the session
         ;; projection rather than in the raw database the event receives.
         intent (model/thread-tag-intent (scope/state db context) thread-id tag-id)]
     (if intent
       {:db (scope/update-state db context model/mark-tag-pending true)
        :fx [[:dispatch [command/execute-id context
                         {:intent intent
                          :on-success [tag-updated-id context]
                          :on-failure [tag-command-failed-id context]}]]]}
       {}))))

(rf/reg-event
 begin-tag-rename-id
 (fn [{:keys [db]} event]
   (let [[context [tag-id]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/begin-tag-rename tag-id)})))

(rf/reg-event
 cancel-tag-rename-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/cancel-tag-rename)})))

(rf/reg-event
 set-tag-rename-draft-id
 (fn [{:keys [db]} event]
   (let [[context [value]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/set-tag-rename-draft value)})))

(rf/reg-event
 rename-tag-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)
         intent (model/rename-tag-intent (scope/state db context))]
     (if intent
       {:db (scope/update-state db context model/mark-tag-pending true)
        :fx [[:dispatch [command/execute-id context
                         {:intent intent
                          :on-success [tag-renamed-id context]
                          :on-failure [tag-command-failed-id context]}]]]}
       {}))))

(rf/reg-event
 tag-renamed-id
 (fn [{:keys [db]} event]
   (let [[context [payload]] (scope/event-context event)
         tag (:tag (:result payload))]
     {:db (scope/update-state db context
             (fn [state]
               (-> state
                   (model/replace-catalogue-tag tag)
                   model/mark-tag-done)))})))

(rf/reg-event
 tag-updated-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db context model/clear-tag-pending)})))

(rf/reg-event
 request-tag-delete-id
 (fn [{:keys [db]} event]
   (let [[context [tag-id]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/request-tag-delete tag-id)})))

(rf/reg-event
 cancel-tag-delete-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/cancel-tag-delete)})))

(rf/reg-event
 delete-tag-id
 (fn [{:keys [db]} event]
   (let [[context [tag-id]] (scope/event-context event)
         intent (model/delete-tag-intent (scope/state db context) tag-id)]
     (if intent
       {:db (scope/update-state db context model/mark-tag-pending true)
        :fx [[:dispatch [command/execute-id context
                         {:intent intent
                          :on-success [tag-deleted-id context]
                          :on-failure [tag-command-failed-id context]}]]]}
       {}))))

(rf/reg-event
 tag-deleted-id
 (fn [{:keys [db]} event]
   (let [[context [payload]] (scope/event-context event)
         tag-id (get-in payload [:intent :tag-id])]
     {:db (scope/update-state db context
             (fn [state]
               (-> state
                   (model/remove-catalogue-tag tag-id)
                   model/mark-tag-done)))})))

(rf/reg-event
 tag-command-failed-id
 (fn [{:keys [db]} event]
   (let [[context [payload]] (scope/event-context event)]
     {:db (scope/update-state db context model/mark-tag-failed (:error payload))})))

(rf/reg-event
 toggle-group-id
 (fn [{:keys [db]} event]
   {:db (let [[context [group-key]] (scope/event-context event)]
          (scope/update-state db (scope/root-path context)
                              model/toggle-group-expanded group-key))}))

(rf/reg-event
 set-branch-expanded-id
 (fn [{:keys [db]} event]
   {:db (let [[context [group-key expanded-ids]] (scope/event-context event)]
          (scope/update-state db (scope/root-path context)
                              model/set-branch-expanded group-key expanded-ids))}))

(defn- copy-thread [{:keys [db]} event]
  (let [[context [thread-id reference-text]] (scope/event-context event)
        reference? (= copy-reference-id (first event))]
    {:db (scope/update-state db (scope/root-path context) model/mark-copied thread-id reference?)
     :fx [[clipboard-write-fx-id {:text (if reference? reference-text thread-id)}]
          [:dispatch-later [{:ms 1200
                             :dispatch [clear-copied-id context thread-id reference?]}]]]}))

(rf/reg-event copy-id copy-thread)
(rf/reg-event copy-reference-id copy-thread)

(rf/reg-event
 clear-copied-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id reference?]] (scope/event-context event)]
     {:db (scope/update-state db (scope/root-path context) model/clear-copied thread-id reference?)})))

(rf/reg-event
 select-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id]] (scope/event-context event)
         select-event (:select-session-event (host/host-config db (:root-path context)))]
     (when select-event
       {:fx [[:dispatch [select-event thread-id]]]}))))

(rf/reg-event
 create-id
 (fn [_ event]
   (let [[context [input]] (scope/event-context event)]
     {:fx [[:dispatch [command/execute-id context
                       {:intent (model/create-intent input)}]]]})))

(rf/reg-event
 open-create-id
 (fn [{:keys [db]} event]
   (let [[context [input]] (scope/event-context event)]
     {:db (scope/update-state db context model/open-create input)})))

(rf/reg-event
 close-create-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db context model/close-create)})))

(rf/reg-event
 set-create-field-id
 (fn [{:keys [db]} event]
   (let [[context [field value]] (scope/event-context event)]
     {:db (scope/update-state db context model/set-create-field field value)})))

(rf/reg-event
 submit-create-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)
         intent (model/create-form-intent (scope/state db context))]
     (if intent
       {:db (scope/update-state db context
                                #(update-in % model/create-form-path assoc :pending? true :error nil))
        :fx [[:dispatch [command/execute-id context
                         {:intent intent
                          :on-success [create-succeeded-id context]
                          :on-failure [create-failed-id context]}]]]}
       {}))))

(rf/reg-event
 create-succeeded-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db context model/finish-create nil)})))

(rf/reg-event
 create-failed-id
 (fn [{:keys [db]} event]
   (let [[context [payload]] (scope/event-context event)]
     {:db (scope/update-state db context model/finish-create (:error payload))})))

(rf/reg-event
 archive-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id total]] (scope/event-context event)
         state (scope/state db context)
         intent (model/archive-intent state thread-id total)]
     (if intent
       {:db (scope/update-state db context model/mark-archive-requested thread-id)
        :fx [[:dispatch [command/execute-id context
                         {:intent intent
                          :on-success [archive-succeeded-id context]
                          :on-failure [archive-failed-id context thread-id]}]]]}
       {}))))

(rf/reg-event
 archive-succeeded-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db context model/clear-archive-state)})))

(rf/reg-event
 archive-failed-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id payload]] (scope/event-context event)]
     {:db (scope/update-state db context model/mark-archive-failed thread-id
                              (:error payload))})))

(rf/reg-event
 delete-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id opts]] (scope/event-context event)
         intent (cond-> (model/delete-intent thread-id)
                  (session/enabled? (scope/state db context))
                  (assoc :request {:url (session/session-url thread-id nil) :method :delete}))]
     {:fx [[:dispatch [command/execute-id context
                       (merge {:intent intent}
                              (select-keys opts [:on-success :on-failure]))]]]})))

(rf/reg-event
 delete-requested-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id]] (scope/event-context event)]
     {:db (scope/update-state db context model/request-delete thread-id)})))

(rf/reg-event
 delete-cancelled-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)]
     {:db (scope/update-state db context model/clear-delete-pending)})))

(rf/reg-event
 delete-confirmed-id
 (fn [{:keys [db]} event]
   (let [[context] (scope/event-context event)
         state (scope/state db context)
         thread-id (:thread-id (model/delete-pending state))]
     (if thread-id
       {:db (scope/update-state db context model/clear-delete-pending)
        :fx [[:dispatch [delete-id context thread-id]]]}
       {}))))
