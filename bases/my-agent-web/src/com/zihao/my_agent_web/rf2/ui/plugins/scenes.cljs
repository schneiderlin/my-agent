(ns com.zihao.my-agent-web.rf2.ui.plugins.scenes
  (:require [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.plugins.event :as event]
            [com.zihao.my-agent-web.rf2.ui.plugins.view :as view]
            [com.zihao.re-frame-playbook.interface :as pb]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def ^:private runners
  [{:id "studio" :display-name "Studio Mac mini" :online? true}
   {:id "laptop" :display-name "Travel laptop" :online? false}
   {:id "build" :display-name "Build Runner" :online? true}])

(def ^:private ready {:status :ready :os "macos" :arch "arm64"})
(def ^:private catalogue
  {:status :ready
   :plugins [{:id "countdown" :name "Countdown" :version "1.0.0"
              :description "Run a countdown and follow its progress as it runs."
              :packages [{:os "macos" :arch "arm64"}]}
             {:id "pdf" :name "PDF" :version "1.0.0"
              :description "Extract text by page and render selected PDF pages to PNG."
              :packages [{:os "macos" :arch "arm64"}]}]})

(rf/reg-view*
 ::preview
 (fn [{:keys [locale] :as props}]
   (r/with-let [state* (r/atom (merge {:catalogue catalogue :selected-id "studio"
                                       :by-runner {"studio" ready
                                                   "build" (assoc ready :os "windows")}}
                                      (dissoc props :locale)))]
     [ds/theme (:preview-theme props)
      [ds/settings-preview
       {:content [view/render (i18n/translator (or locale :en)) @state* runners
                  (fn [[intent id]]
                    (condp = intent
                      event/load-id (swap! state* assoc :catalogue catalogue)
                      event/select-id (swap! state* assoc :selected-id id)
                      event/install-id (swap! state* assoc-in [:by-runner (:selected-id @state*) :installed id] "1.0.0")
                      nil))]}]])))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :plugins :component ::preview
    :title "Settings · Plugins" :scope :page
    :states [[:available {}]
             [:choose {:selected-id nil}]
             [:installed {:by-runner {"studio" (assoc ready :installed {"countdown" "1.0.0"})}}]
             [:installing {:by-runner {"studio" (assoc ready :installing "countdown" :request-id :fixture)}}]
             [:offline {:selected-id "laptop" :locale :zh}]
             [:unsupported {:selected-id "build"}]
             [:upgrade {:by-runner {"studio" {:status :error :error :runner_upgrade_required}}}]
             [:install-error {:by-runner {"studio" (assoc ready :error :plugin_install_conflict)}}]
             [:empty {:catalogue {:status :ready :plugins []}}]
             [:loading {:catalogue {:status :loading}}]
             [:load-error {:catalogue {:status :error}}]]}))
