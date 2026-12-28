(ns com.zihao.agent-rf2-chat-surface.command
  "Executes one intent against the Missionary session API.

   An intent carries a `:request` (the query/action call this surface sends
   itself). Intents without a request describe an action that has no endpoint
   on the current backend; they fail loudly instead of being silently dropped."
  (:require
   [com.zihao.agent-rf2-chat-surface.command-model :as command-model]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.http :as http]
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]))

(def execute-id ::execute)
(def succeeded-id ::succeeded)
(def failed-id ::failed)
(def execute-command-fx-id ::execute-command)
(def current-time-ms-cofx-id ::current-time-ms)

(def status-root-path command-model/status-root-path)

(defn- append-event
  [event payload]
  (when event
    (conj (vec event) payload)))

(defn- owns-status?
  [db root-path intent]
  (= (:command-id intent)
     (get-in db (conj (command-model/status-path root-path intent) :command-id))))

(rf/reg-cofx
 current-time-ms-cofx-id
 {:recordable? true}
 (fn [] (.now js/Date)))

(rf/reg-fx
 execute-command-fx-id
 (fn [_ {:keys [context intent on-success on-failure]}]
   (let [dispatch (:dispatch (rf/capture-frame))
         context (or context (scope/context (:root-path intent)))]
     (-> (http/request! (:request intent))
         (.then
          (fn [result]
            (dispatch [succeeded-id context
                       {:intent intent
                        :result result
                        :on-success on-success}])))
         (.catch
          (fn [err]
            (dispatch [failed-id context
                       {:intent intent
                        :error (http/error->data err)
                        :on-failure on-failure}])))))))

(rf/reg-event
 execute-id
 {:rf.cofx/requires [current-time-ms-cofx-id]}
 (fn [{:keys [db] :as cofx} event]
   (let [[ctx [request]] (scope/event-context event)
         {:keys [intent on-success on-failure]} request
         root-path (:root-path ctx)
         intent (assoc intent :root-path root-path :command-id (random-uuid))
         now-ms (get cofx current-time-ms-cofx-id)
         error (cond
                 (not (command-model/valid-intent? intent))
                 {:message "Command op is required."}

                 (nil? (:request intent))
                 {:message (str "This action is not available on the current backend: "
                                (command-model/op-string (:op intent)))})
         failure-event (append-event on-failure {:intent intent :error error})]
     (if error
       (cond-> {:db (command-model/mark-failed db root-path intent error now-ms)}
         failure-event
         (assoc :fx [[:dispatch failure-event]]))
       {:db (command-model/mark-pending db root-path intent now-ms)
        :fx [[execute-command-fx-id
              {:context ctx
               :intent intent
               :on-success on-success
               :on-failure on-failure}]]}))))

(rf/reg-event
 succeeded-id
 {:rf.cofx/requires [current-time-ms-cofx-id]}
 (fn [{:keys [db] :as cofx} event]
   (let [[ctx [payload]] (scope/event-context event)
         {:keys [intent result on-success]} payload
         root-path (:root-path ctx)
         now-ms (get cofx current-time-ms-cofx-id)
         completion-event (append-event on-success {:intent intent
                                                    :result result})
         selected-session (:session-id result)
         select-event (:select-session-event (host/host-config db root-path))]
     (cond-> {}
       (owns-status? db root-path intent)
       (assoc :db (command-model/mark-succeeded db root-path intent now-ms))

       (and selected-session select-event (not= selected-session (:thread-id ctx)))
       (assoc :fx [[:dispatch [select-event selected-session]]])

       completion-event
       (update :fx (fnil conj []) [:dispatch completion-event])))))

(rf/reg-event
 failed-id
 {:rf.cofx/requires [current-time-ms-cofx-id]}
 (fn [{:keys [db] :as cofx} event]
   (let [[ctx [payload]] (scope/event-context event)
         {:keys [intent error on-failure]} payload
         root-path (:root-path ctx)
         now-ms (get cofx current-time-ms-cofx-id)
         failure-event (append-event on-failure {:intent intent
                                                 :error error})]
     (cond-> {}
       (owns-status? db root-path intent)
       (assoc :db (command-model/mark-failed db root-path intent error now-ms))

       failure-event
       (assoc :fx [[:dispatch failure-event]])))))
