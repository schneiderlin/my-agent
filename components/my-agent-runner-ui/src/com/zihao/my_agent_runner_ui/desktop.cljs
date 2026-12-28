(ns com.zihao.my-agent-runner-ui.desktop
  (:require
   [com.zihao.my-agent-runner-ui.event :as event]
   [com.zihao.my-agent-runner-ui.i18n :as i18n]
   [com.zihao.my-agent-runner-ui.view :as view]
   [re-frame.adapter.reagent :as adapter]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [reagent.dom.client :as rdom]))

(defonce root* (atom nil))

(rf/reg-view app
  "Frame-owned desktop shell; the shared shell also renders in Playbook."
  []
  (when-let [runner @(subscribe [::event/runner])]
    [view/shell-view
     (assoc runner
            :locale @(subscribe (i18n/locale-query))
            :chatgpt-session (when (and (:local? runner) (true? (:chatgpt-available? runner))
                                        (seq (aget js/window "desktopSettingsKey")))
                               event/chatgpt-session)
            :on-action (fn [action payload] (dispatch [::event/action action payload])))]))

(defn main []
  (rf/init! adapter/adapter)
  (i18n/register!)
  ;; Seed the first render even when the native window starts hidden. After
  ;; boot, commands and unsolicited snapshots go through the frame's effects.
  (-> (event/native-command! :ready nil)
      (.then (fn [snapshot]
               (let [root (or @root* (reset! root* (rdom/create-root (.getElementById js/document "app"))))]
                 (.render root (r/as-element
                                [rf/frame-root {:id :rf/default
                                                :initial-events [[::event/snapshot snapshot]
                                                                 [::event/initialize-locale (:ui-locale snapshot)]
                                                                 [::event/install]]
                                                :on-destroy [::event/uninstall]}
                                 [app]])))))
      (.catch event/report-native-error!)))
