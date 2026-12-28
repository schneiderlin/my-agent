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

(def ^:private update-scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :desktop-update :title "Desktop updates" :component ::updates
    :states [[:idle {:update {:status :idle}}]
             [:downloading {:update {:status :downloading :version "0.2.4" :size 400000000 :received 100000000}}]
             [:busy {:update {:status :downloaded :version "0.2.4" :code :busy}}]
             [:withdrawn {:update {:status :error :code :unverified}}]]}))

(def ^:private connected
  {:accounts [{:id "one" :label "alex@example.com" :connected true}
              {:id "two" :label "alex@work.example" :connected true}]
   :active "one" :model-count 3 :enabled false :pending false})

(defn- preview-session [initial state*]
  (let [seen? (atom (:enabled initial))]
    (reset! state* initial)
    {:request! (fn [{:keys [op id]}]
                 (swap! state* dissoc :error)
                 (case op
                   "authorize" (reset! state* (assoc connected :active (or id "one")))
                   "select" (swap! state* assoc :active id)
                   "enable" (do (swap! state* assoc :enabled true :welcome? (not @seen?))
                                (reset! seen? true))
                   "disable" (swap! state* assoc :enabled false)
                   "sign-out" (do (swap! state* update :accounts #(filterv (fn [a] (not= id (:id a))) %))
                                  (when (= id (:active @state*))
                                    (swap! state* assoc :active nil :enabled false)))
                   nil))}))

(rf/reg-view* ::chatgpt
  (fn [{:keys [locale plan]}]
    [:div
     [:style (resource/inline "/public/my-agent-runner-ui/styles.css")]
     ^{:key (pr-str plan)}
     [view/settings-view {:locale locale :local? true :local-available? true
                          :settings {:status :ready :server-url "local" :diagnostic-logging :standard}
                          :chatgpt-available? true :chatgpt-session (partial preview-session plan)}]]))

(def scenes
  (into update-scenes
        (pb/module-scenes
         {:app-ns "my-agent-web" :module-id :desktop-chatgpt :title "Desktop ChatGPT" :component ::chatgpt
          :states [[:connect {:locale :zh :plan {:accounts []}}]
                   [:pending {:locale :en :plan {:accounts [] :pending true}}]
                   [:connected {:locale :zh :plan connected}]
                   [:enabled {:locale :en :plan (assoc connected :enabled true)}]
                   [:welcome {:locale :zh :plan (assoc connected :enabled true :welcome? true)}]
                   [:limit {:locale :en :plan (assoc connected :enabled true :error "usage-limit")}]
                   [:expired {:locale :zh :plan (-> connected (assoc :error "expired")
                                                   (assoc-in [:accounts 0 :connected] false))}]
                   [:error {:locale :en :plan {:error "unavailable" :accounts []}}]]})))
