(ns com.zihao.agent-rf2-chat-surface.ui.conversation.event
  (:require
   [com.zihao.agent-rf2-chat-surface.command :as command]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as model]
   [re-frame.core :as rf]))

(def retry-requested-id model/retry-requested-id)
(def regenerate-requested-id model/regenerate-requested-id)
(def truncate-requested-id model/truncate-requested-id)
(def truncate-cancelled-id model/truncate-cancelled-id)
(def truncate-confirmed-id model/truncate-confirmed-id)
(def truncate-finished-id ::truncate-finished)
(def fork-requested-id model/fork-requested-id)
(def copy-step-reference-requested-id model/copy-step-reference-requested-id)
(def clear-copied-step-reference-id ::clear-copied-step-reference)
(def toggle-tool-section-requested-id model/toggle-tool-section-requested-id)
(def expand-diff-gap-requested-id model/expand-diff-gap-requested-id)
(def toggle-all-diff-context-requested-id model/toggle-all-diff-context-requested-id)
(def diff-enhancement-succeeded-id ::diff-enhancement-succeeded)
(def diff-enhancement-failed-id ::diff-enhancement-failed)
(def clipboard-write-fx-id ::clipboard-write)

(defn- command-effect
  ([db context intent]
   (command-effect db context intent nil))
  ([db context intent opts]
   (cond-> {:db db}
     intent
     (assoc :fx [[:dispatch [command/execute-id context
                              (assoc opts :intent intent)]]]))))

(defn- scoped-event [db event]
  (let [[context args] (scope/event-context event)]
    [context args (scope/state db context)]))

(rf/reg-fx
 clipboard-write-fx-id
 (fn [_ {:keys [text]}]
   (when-let [clipboard (some-> js/navigator .-clipboard)]
     (.writeText clipboard (or text "")))))

(rf/reg-event
 retry-requested-id
 (fn [{:keys [db]} event]
   (let [[context [step-id] state] (scoped-event db event)
         intent (model/retry-command-intent state step-id)]
     (command-effect (scope/assoc-state db context (model/record-command-intent state intent)) context intent))))

(rf/reg-event
 regenerate-requested-id
 (fn [{:keys [db]} event]
   (let [[context [step-id] state] (scoped-event db event)
         intent (model/regenerate-command-intent state step-id)]
     (command-effect (scope/assoc-state db context (model/record-command-intent state intent)) context intent))))

(rf/reg-event
 truncate-requested-id
 (fn [{:keys [db]} event]
   {:db (let [[context [step-id] state] (scoped-event db event)]
          (scope/assoc-state db context (model/request-truncate state step-id)))}))

(rf/reg-event
 truncate-cancelled-id
 (fn [{:keys [db]} event]
   {:db (let [[context _ state] (scoped-event db event)]
          (scope/assoc-state db context (model/cancel-truncate state)))}))

(rf/reg-event
 truncate-confirmed-id
 (fn [{:keys [db]} event]
   (let [[context _ state] (scoped-event db event)
         intent (model/confirmed-truncate-intent state)]
     (command-effect
      (scope/assoc-state db context (model/record-command-intent state intent))
      context
      intent
      {:on-success [truncate-finished-id context]
       :on-failure [truncate-finished-id context]}))))

(rf/reg-event
 truncate-finished-id
 (fn [{:keys [db]} event]
   {:db (let [[context _ state] (scoped-event db event)]
          (scope/assoc-state db context (model/cancel-truncate state)))}))

(rf/reg-event
 fork-requested-id
 (fn [{:keys [db]} event]
   (let [[context [step-id] state] (scoped-event db event)
         intent (model/fork-command-intent state step-id)]
     (command-effect (scope/assoc-state db context (model/record-command-intent state intent)) context intent))))

(rf/reg-event
 copy-step-reference-requested-id
 (fn [{:keys [db]} event]
   (let [[context [step-id] state] (scoped-event db event)
         {:keys [step-reference]} (model/copy-step-reference-intent state step-id)]
     (cond-> {:db (scope/assoc-state db context (model/copy-step-reference-requested state step-id))}
       step-reference
       (assoc :fx [[clipboard-write-fx-id {:text step-reference}]
                   [:dispatch-later [{:ms 1200
                                      :dispatch [clear-copied-step-reference-id context
                                                 step-reference]}]]])))))

(rf/reg-event
 clear-copied-step-reference-id
 (fn [{:keys [db]} event]
   {:db (let [[context [step-reference] state] (scoped-event db event)]
     (scope/assoc-state db context (model/clear-copied-step-reference state step-reference)))}))

(rf/reg-event
 expand-diff-gap-requested-id
 (fn [{:keys [db]} event]
   {:db (let [[context [request-key gap-id direction] state] (scoped-event db event)]
          (scope/assoc-state db context
                             (model/expand-diff-gap-requested
                              state request-key gap-id direction)))}))

(rf/reg-event
 toggle-all-diff-context-requested-id
 (fn [{:keys [db]} event]
   {:db (let [[context [request-key] state] (scoped-event db event)]
          (scope/assoc-state db context
                             (model/toggle-all-diff-context-requested
                              state request-key)))}))

(rf/reg-event
 toggle-tool-section-requested-id
 (fn [{:keys [db]} event]
   (let [[context [section-key item expanded?] state] (scoped-event db event)
         {:keys [state intent]} (model/toggle-tool-section-plan state section-key item expanded?)]
     (command-effect
      (scope/assoc-state db context state)
      context
      intent
      {:on-success [diff-enhancement-succeeded-id context]
       :on-failure [diff-enhancement-failed-id context]}))))

(rf/reg-event
 diff-enhancement-succeeded-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [intent result]}] state] (scoped-event db event)]
          (scope/assoc-state db context
                             (model/diff-enhancement-succeeded
                              state (:request-key intent) result)))}))

(rf/reg-event
 diff-enhancement-failed-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [intent]}] state] (scoped-event db event)]
          (scope/assoc-state db context
                             (model/diff-enhancement-failed
                              state (:request-key intent))))}))
