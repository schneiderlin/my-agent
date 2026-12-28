(ns com.zihao.my-agent-web.rf2.ui.chatgpt-account.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.command-event :as command-event]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.chatgpt-account.model :as model]
   [re-frame.http.managed]
   [re-frame.resources]))

(def activate-id ::activate)
(def deactivate-id ::deactivate)
(def status-settled-id ::status-settled)
(def retry-status-id ::retry-status)
(def start-device-login-id ::start-device-login)
(def cancel-device-login-id ::cancel-device-login)
(def logout-id ::logout)
(def command-succeeded-id ::command-succeeded)
(def command-failed-id ::command-failed)
(def copy-user-code-id ::copy-user-code)

(def ^:private schedule-poll-fx-id ::schedule-poll)
(def ^:private cancel-poll-fx-id ::cancel-poll)
(def ^:private copy-text-fx-id ::copy-text)
(def ^:private poll-interval-ms 3000)
(defonce ^:private poll-timer* (atom nil))
(def resource-owner [::account-status])

(rf/reg-resource
 model/status-resource
 {:doc "The current ChatGPT/Codex account authorization status."
  :params-schema [:map]
  :scope :rf.scope/global
  :stale-after-ms 60000
  :gc-after-ms 300000}
 (fn [_params _context]
   {:request {:method :post
              :url "/api/query"
              :body {:op "codex-auth/status" :input {}}
              :request-content-type :json}
    :decode (fn [body _headers]
              (chat-surface/read-json body))}))

(defn- ensure-effect
  []
  [:dispatch [:rf.resource/ensure
              (assoc (model/resource-query)
                     :owner resource-owner
                     :cause [:event activate-id]
                     :reply-to [status-settled-id])]])

(defn- refetch-effect
  [cause]
  [:dispatch [:rf.resource/refetch
              (assoc (model/resource-query)
                     :cause cause
                     :reply-to [status-settled-id])]])

(rf/reg-fx
 cancel-poll-fx-id
 (fn [_ _]
   (when-let [timer @poll-timer*]
     (js/clearTimeout timer)
     (reset! poll-timer* nil))))

(rf/reg-fx
 schedule-poll-fx-id
 (fn [_ _]
   (when-let [timer @poll-timer*]
     (js/clearTimeout timer))
   ;; The timer callback runs after this fx returned, so it dispatches through
   ;; the frame captured here.
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (reset! poll-timer*
             (js/setTimeout
              (fn []
                (reset! poll-timer* nil)
                ;; Account status is also shown in the thread-list navigation,
                ;; so keep a pending device login fresh outside the account page.
                (dispatch [retry-status-id]))
              poll-interval-ms)))))

(rf/reg-fx
 copy-text-fx-id
 (fn [_ text]
   (when-let [clipboard (some-> js/navigator .-clipboard)]
     (.writeText clipboard text))))

(rf/reg-event
 activate-id
 (fn [_cofx _event]
   {:fx [(ensure-effect)]}))

(rf/reg-event
 deactivate-id
 (fn [_cofx _event]
   {:fx [[cancel-poll-fx-id nil]
         [:dispatch [:rf.resource/release-owner
                     {:owner resource-owner}]]]}))

(rf/reg-event
 retry-status-id
 (fn [_cofx _event]
   {:fx [(refetch-effect [:event retry-status-id])]}))

(rf/reg-event
 status-settled-id
 (fn [_cofx [_ {:keys [status value]}]]
   (if (= :ok status)
     (let [state (:state (model/render-model {:status :loaded :data value} nil))]
       (if (= :device_authorization_pending state)
         {:fx [[schedule-poll-fx-id nil]]}
         {:fx [[cancel-poll-fx-id nil]]}))
     {})))

(defn- command-effects
  [db op]
  {:db (-> db
           (assoc-in (conj model/ui-path :command-pending) op)
           (assoc-in (conj model/ui-path :command-error) nil))
   :fx [[:dispatch
         [command-event/execute-id
          {:op op
           :input {}
           :on-success [command-succeeded-id]
           :on-failure [command-failed-id]}]]]})

(rf/reg-event
 start-device-login-id
 (fn [{:keys [db]} _event]
   (command-effects db "codex-auth/start-device-login")))

(rf/reg-event
 cancel-device-login-id
 (fn [{:keys [db]} _event]
   (command-effects db "codex-auth/cancel-device-login")))

(rf/reg-event
 logout-id
 (fn [{:keys [db]} _event]
   (command-effects db "codex-auth/logout")))

(rf/reg-event
 command-succeeded-id
 (fn [{:keys [db]} _event]
   {:db (assoc-in db (conj model/ui-path :command-pending) nil)
    :fx [(refetch-effect [:event command-succeeded-id])]}))

(rf/reg-event
 command-failed-id
 (fn [{:keys [db]} [_ error]]
   {:db (-> db
            (assoc-in (conj model/ui-path :command-pending) nil)
            (assoc-in (conj model/ui-path :command-error) error))}))

(rf/reg-event
 copy-user-code-id
 (fn [{:keys [db]} [_ user-code]]
   {:db (assoc-in db (conj model/ui-path :code-copied?) true)
    :fx [[copy-text-fx-id user-code]]}))
