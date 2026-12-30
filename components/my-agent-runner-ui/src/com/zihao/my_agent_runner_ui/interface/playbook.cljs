(ns com.zihao.my-agent-runner-ui.interface.playbook
  (:require [com.zihao.my-agent-runner-ui.view :as view]
            [com.zihao.re-frame-playbook.interface :as pb]
            [re-frame.core :as rf]
            [reagent.core :as r]
            [shadow.resource :as resource]))

(rf/reg-view* ::updates
  (fn [{:keys [update]}]
    (r/with-let [enabled? (r/atom true)]
      [:div
       [:style (resource/inline "/public/my-agent-runner-ui/styles.css")]
       [view/settings-view {:version "0.2.3" :locale :zh :local? true :local-available? true
                            :settings {:status :ready :server-url "local" :diagnostic-logging :standard}
                            :desktop-updates? true :auto-updates? @enabled? :update update
                            :on-action (fn [action payload]
                                         (when (= :set-auto-updates action)
                                           (reset! enabled? (:enabled payload))))}]])))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :desktop-update :title "Desktop updates" :component ::updates
    :states [[:idle {:update {:status :idle}}]
             [:downloading {:update {:status :downloading :version "0.2.4" :size 400000000 :received 100000000}}]
             [:busy {:update {:status :downloaded :version "0.2.4" :code :busy}}]
             [:withdrawn {:update {:status :error :code :unverified}}]]}))
