(ns com.zihao.agent-rf2-chat-surface.ui.thread-title.event
  (:require
   [com.zihao.agent-rf2-chat-surface.command :as command]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as model]
   [re-frame.core :as rf]))

(def start-edit-id ::start-edit)
(def set-draft-id ::set-draft)
(def cancel-edit-id ::cancel-edit)
(def submit-edit-id ::submit-edit)
(def submit-succeeded-id ::submit-succeeded)
(def submit-failed-id ::submit-failed)
(def generate-title-requested-id ::generate-title-requested)
(def generate-title-succeeded-id ::generate-title-succeeded)
(def generate-title-failed-id ::generate-title-failed)
(def unarchive-id ::unarchive)

(defn- command-effect
  [db context intent opts]
  (cond-> {:db db}
    intent
    (assoc :fx [[:dispatch [command/execute-id context
                             (assoc opts :intent intent)]]])))

(defn- scoped-event [db event]
  (let [[context args] (scope/event-context event)]
    [context args (scope/state db context)]))

(rf/reg-event
 unarchive-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id] state] (scoped-event db event)]
     (when-not (model/unarchiving? state thread-id)
       (when-let [intent (model/unarchive-intent (session/presentation-state state) thread-id)]
         {:fx [[:dispatch [command/execute-id context {:intent intent}]]]})))))

(rf/reg-event
 start-edit-id
 (fn [{:keys [db]} event]
   {:db (let [[context [thread-id current-title] state] (scoped-event db event)]
     (scope/assoc-state db context (model/start-edit state thread-id current-title)))}))

(rf/reg-event
 set-draft-id
 (fn [{:keys [db]} event]
   {:db (let [[context [value] state] (scoped-event db event)]
     (scope/assoc-state db context (model/set-draft state value)))}))

(rf/reg-event
 cancel-edit-id
 (fn [{:keys [db]} event]
   {:db (let [[context [thread-id] state] (scoped-event db event)]
     (scope/assoc-state db context (model/cancel-edit state thread-id)))}))

(rf/reg-event
 submit-edit-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id key] state] (scoped-event db event)]
     (command-effect (scope/assoc-state db context (model/submit-requested state thread-id key)) context
                     (model/rename-command-intent state thread-id key)
                     {:on-success [submit-succeeded-id context]
                      :on-failure [submit-failed-id context]}))))

(rf/reg-event
 submit-succeeded-id
 (fn [{:keys [db]} event]
   {:db (let [[context [payload] state] (scoped-event db event)]
     (scope/assoc-state db context (model/submit-succeeded state payload)))}))

(rf/reg-event
 submit-failed-id
 (fn [{:keys [db]} event]
   {:db (let [[context [payload] state] (scoped-event db event)]
     (scope/assoc-state db context (model/submit-failed state payload)))}))

(rf/reg-event
 generate-title-requested-id
 (fn [{:keys [db]} event]
   (let [[context [thread-id] state] (scoped-event db event)]
     (command-effect (scope/assoc-state db context (model/generate-title-requested state thread-id)) context
                     (model/generate-title-intent state thread-id)
                     {:on-success [generate-title-succeeded-id context]
                      :on-failure [generate-title-failed-id context]}))))

(rf/reg-event
 generate-title-succeeded-id
 (fn [{:keys [db]} event]
   (let [[context [payload] state] (scoped-event db event)]
     {:db (scope/assoc-state db context (model/generate-title-succeeded state payload))})))

(rf/reg-event
 generate-title-failed-id
 (fn [{:keys [db]} event]
   (let [[context [payload] state] (scoped-event db event)]
     {:db (scope/assoc-state db context (model/generate-title-failed state payload))})))
