(ns com.zihao.my-agent-web.rf2.sub
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.interface.thread :as chat-model]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.session.sub :as session-sub]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as learning-model]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.sub :as learning-sub]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as settings]
   [re-frame.core :as rf]))

(def app-db-id ::app-db)
(def shell-id ::shell)

(defn- shell-state
  [db]
  (cond
    (get-in db [:ui :error]) :error
    (get-in db [:ui :loading?]) :loading
    :else :ready))

(rf/reg-sub
 app-db-id
 (fn [db _query]
   db))

(rf/reg-sub
 shell-id
 (fn [[_ id]] [(session-sub/presentation-query {:thread-id id}) [learning-sub/state-id id]])
 (fn [[db learning-state] _query]
   (let [{:keys [active-thread] :as thread} (chat-model/shell-thread db)
         learning (learning-model/state-flags learning-state)]
     (merge thread
            {:state (shell-state db)
             :ws-status (session/connection-status db)
             :runner-offline? (let [runner-id (:runner-id active-thread)
                                    runner (some #(when (= (:id %) runner-id) %) (:runners db))]
                                (boolean (and runner (not (:online? runner)))))
             :layout-mode (or (get-in db [:ui :layout-mode]) :desktop)
             :active-thread-title (or (:active-thread-title thread) "Untitled thread")
             :learning? (:workflow? learning)
             :knowledge-extraction? (and (:workflow? learning)
                                         (= :minimal (settings/design-system db))
                                         (chat-surface/capability? db :knowledge-thread-extraction))
             :learning-waiting? (:waiting? learning)
             :learning-plan? (:plan? learning)
             :learning-question-collapsed? (:question-collapsed? learning)
             :command-error (chat-surface/latest-error-status db)
             :workdirs (vec (or (:workdirs db) []))
             :thread-count (count (:threads db))}))))
