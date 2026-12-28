(ns com.zihao.my-agent-web.rf2.ui.server-account.event
  "Requests the sign-in gate performs: discovered auth methods, email magic
   links and native host sign-in commands."
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native-host]
   [com.zihao.my-agent-web.rf2.ui.server-account.model :as model]
   [re-frame.core :as rf]))

(def initialize-id ::initialize)
(def auth-methods-received-id ::auth-methods-received)
(def auth-methods-failed-id ::auth-methods-failed)
(def request-email-link-id ::request-email-link)
(def email-link-sent-id ::email-link-sent)
(def email-link-failed-id ::email-link-failed)
(def native-sign-in-id ::native-sign-in)
(def native-switch-account-id ::native-switch-account)
(def native-command-failed-id ::native-command-failed)

(def fetch-auth-methods-fx-id ::fetch-auth-methods)
(def request-email-link-fx-id ::request-email-link)
(def native-command-fx-id ::native-command)

(rf/reg-fx
 fetch-auth-methods-fx-id
 {:doc "Internal: discover which sign-in methods this server supports."}
 (fn [_ _]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/auth/methods")
         (.then (fn [value] (dispatch [auth-methods-received-id value])))
         (.catch (fn [_] (dispatch [auth-methods-failed-id])))))))

(rf/reg-fx
 request-email-link-fx-id
 {:doc "Internal: ask the server to email a sign-in link."}
 (fn [_ {:keys [email return-to]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/post-json! "/auth/email/request"
                                  {:email email :return-to return-to})
         (.then (fn [_] (dispatch [email-link-sent-id])))
         (.catch (fn [_] (dispatch [email-link-failed-id])))))))

(rf/reg-fx
 native-command-fx-id
 {:doc "Internal: run a native host sign-in command and record a copy key on failure."}
 (fn [_ {:keys [action failure-key]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (native-host/command! action)
         (.catch (fn [_] (dispatch [native-command-failed-id failure-key])))))))

(rf/reg-event
 initialize-id
 {:doc "Gate mount: seed the URL-derived email status and load auth methods once."}
 (fn [{:keys [db]} [_ location]]
   (let [db (model/initialize db location)]
     (cond-> {:db db}
       (nil? (get-in db model/auth-methods-path))
       (assoc :fx [[fetch-auth-methods-fx-id nil]])))))

(rf/reg-event
 auth-methods-received-id
 {:doc "Internal: auth methods answered by the server."}
 (fn [{:keys [db]} [_ value]]
   {:db (model/auth-methods-received db value)}))

(rf/reg-event
 auth-methods-failed-id
 {:doc "Internal: fall back to the method every server supports."}
 (fn [{:keys [db]} _event]
   {:db (model/auth-methods-failed db)}))

(rf/reg-event
 request-email-link-id
 {:doc "Email draft submitted: request a magic link for the gate's return path."}
 (fn [{:keys [db]} [_ email return-to]]
   {:db (model/email-link-requested db)
    :fx [[request-email-link-fx-id {:email email :return-to return-to}]]}))

(rf/reg-event
 email-link-sent-id
 {:doc "Internal: the magic link request was accepted."}
 (fn [{:keys [db]} _event]
   {:db (model/email-link-sent db)}))

(rf/reg-event
 email-link-failed-id
 {:doc "Internal: the magic link request failed."}
 (fn [{:keys [db]} _event]
   {:db (model/email-link-failed db)}))

(rf/reg-event
 native-sign-in-id
 {:doc "Native host: start or reopen the browser sign-in handoff."}
 (fn [{:keys [db]} _event]
   {:db (model/native-command-cleared db)
    :fx [[native-command-fx-id
          {:action "sign-in"
           :failure-key :login/native-sign-in-failed}]]}))

(rf/reg-event
 native-switch-account-id
 {:doc "Native host: switch the local Runner account."}
 (fn [{:keys [db]} _event]
   {:db (model/native-command-cleared db)
    :fx [[native-command-fx-id
          {:action "switch-account"
           :failure-key :login/native-switch-failed}]]}))

(rf/reg-event
 native-command-failed-id
 {:doc "Internal: record which native sign-in action failed."}
 (fn [{:keys [db]} [_ failure-key]]
   {:db (model/native-command-failed db failure-key)}))
