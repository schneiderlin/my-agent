(ns com.zihao.my-agent-runner-ui.event
  (:require
   [com.zihao.my-agent-runner-state.interface :as state]
   [com.zihao.my-agent-runner-ui.i18n :as i18n]
   [com.zihao.my-agent-runner-ui.model :as model]
   [re-frame.core :as rf]))

(defn native-command! [action payload]
  ;; The call site names a declared command; this is the one place it becomes the
  ;; wire name, so both Runner UIs send the same vocabulary.
  (.then (js/nativeCommand #js {:action (state/action-name action)
                                :settingsKey (aget js/window "desktopSettingsKey")
                                :payload (clj->js (or payload {}))})
         #(js->clj % :keywordize-keys true)))

(defn report-native-error! [error]
  (js/console.error "Native Runner action failed" error))

;; Embedded settings may have an opaque origin. Never persist account data.
(defonce ^:private welcomed? (atom false))

(defn- first-enable? []
  (when (compare-and-set! welcomed? false true)
    (try
      (let [key "my-agent-runner.chatgpt.welcomed"]
        (when-not (.getItem js/localStorage key)
          (.setItem js/localStorage key "1")
          true))
      (catch :default _ true))))

(defn chatgpt-session [state*]
  ;; One owner per mounted settings section. Serialize commands, and discard
  ;; replies after unmount, including an in-flight authorization poll.
  (let [mounted? (atom false)
        timer (atom nil)]
    (letfn [(request! [payload]
              (when (and @mounted? (not (:busy? @state*)))
                (js/clearTimeout @timer)
                (swap! state* assoc :busy? true)
                (-> (js/Promise.resolve nil)
                    (.then #(when @mounted? (native-command! :chatgpt payload)))
                    (.then (fn [{:keys [pending enabled error] :as result}]
                             (when @mounted?
                               (reset! state* (cond-> result
                                                (and enabled (not pending) (not error) (first-enable?))
                                                (assoc :welcome? true)))
                               (when pending
                                 (reset! timer (js/setTimeout #(request! {:op "status"}) 1500))))))
                    (.catch (fn [_]
                              (when @mounted?
                                (reset! state* {:error "unavailable"})))))))]
      {:request! request!
       :attach! (fn [node]
                  (reset! mounted? (some? node))
                  (if node (request! {:op "status"}) (js/clearTimeout @timer)))})))

(rf/reg-event ::snapshot
  (fn [{:keys [db]} [_ snapshot]]
    {:db (assoc-in db [:runner :snapshot] snapshot)}))

(rf/reg-event ::initialize-locale
  (fn [{:keys [db]} [_ locale]] (i18n/initialize-plan db locale)))

(rf/reg-fx ::snapshot-listener
  (fn [_ install?]
    (if install?
      (let [{:keys [dispatch]} (rf/capture-frame)]
        (set! (.-__applyNativeState js/window)
              #(dispatch [::snapshot (js->clj % :keywordize-keys true)]))
        ;; Catch startup transitions that landed between :ready and mounting.
        (-> (native-command! :native-state nil)
            (.then #(dispatch [::snapshot %]))
            (.catch report-native-error!)))
      (set! (.-__applyNativeState js/window) nil))))

(rf/reg-event ::install
  (fn [_ _] {:fx [[::snapshot-listener true]]}))

(rf/reg-event ::uninstall
  (fn [_ _] {:fx [[::snapshot-listener false]]}))

(def ^:private copy-actions
  {:copy-authorization-code {:field :authorization-copy-status :delay 1800}
   :copy-startup-diagnostics {:field :startup-diagnostic-copy-status :delay 2400}})

(rf/reg-event ::action
  (fn [{:keys [db]} [_ action payload]]
    (if (= action :set-locale)
      (update (i18n/initialize-plan db (:locale payload)) :fx conj [::command [action payload nil]])
      (if-let [{:keys [field]} (get copy-actions action)]
        (let [revision (inc (get-in db [:runner :feedback field :revision] 0))]
          {:db (assoc-in db [:runner :feedback field] {:revision revision :status :idle})
           :fx [[::command [action payload revision]]]})
        {:fx [[::command [action payload nil]]]}))))

(rf/reg-fx ::command
  (fn [_ [action payload revision]]
    (let [{:keys [dispatch]} (rf/capture-frame)
          {:keys [field delay]} (get copy-actions action)
          feedback! (fn [status]
                      (when field
                        (dispatch [::feedback field revision status])
                        (js/setTimeout #(dispatch [::feedback field revision :idle]) delay)))]
      (-> (native-command! action payload)
          (.then (fn [snapshot]
                   (dispatch [::snapshot snapshot])
                   (feedback! :copied)))
          (.catch (fn [error]
                    (feedback! :error)
                    (report-native-error! error)))))))

(rf/reg-event ::feedback
  (fn [{:keys [db]} [_ field revision status]]
    (when (= revision (get-in db [:runner :feedback field :revision]))
      {:db (assoc-in db [:runner :feedback field :status] status)})))

(rf/reg-sub ::runner
  (fn [db _]
    (when-let [snapshot (get-in db [:runner :snapshot])]
      (reduce-kv (fn [runner field {:keys [status]}] (assoc runner field status))
                 (model/render-model snapshot)
                 (get-in db [:runner :feedback] {})))))
