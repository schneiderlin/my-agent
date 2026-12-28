(ns com.zihao.my-agent-web.rf2.ui.chat-link
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface.thread :as chat-model]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native-host]))

(defn active-workdir-path
  [active-thread workdirs]
  (let [workdir-id (chat-model/thread-workdir-id active-thread)]
    (or (:workdir-path active-thread)
        (some (fn [workdir]
                (when (= workdir-id (:id workdir))
                  (:path workdir)))
              workdirs))))

(defn- native-action
  [action payload failure-message]
  (fn [_dom-event]
    (-> (native-host/command! action payload)
        (.catch (fn [_error]
                  (js/window.alert failure-message))))))

(defn- workspace-target [destination]
  (let [path (first (str/split destination #"[?#]" 2))]
    (if (str/starts-with? (str/lower-case path) "file:")
      path
      (js/decodeURIComponent path))))

(defn- workspace-action [workdir target {:keys [open-markdown open-epub]} from-preview?]
  (when (native-host/available?)
    (let [parsed (try (workspace-target target) (catch :default _ nil))
          target (if from-preview? parsed target)
          payload {:workdir workdir :target target}]
      (when target
        (cond
          (and open-markdown (re-find #"(?i)\.(md|markdown)$" target))
          (fn [_] (open-markdown payload))
          (and open-epub parsed (re-find #"(?i)\.epub$" parsed))
          (fn [_] (open-epub (assoc payload :target parsed)))
          :else (native-action :open-workspace-path payload
                               "The linked file is unavailable on this computer."))))))

(defn preview-link-options [path preview-actions]
  (let [directory (re-find #"^.*[/\\]" path)]
    {:workspace-only? true
     :resolve-action (fn [{:keys [kind target]}]
                       (when (= :workspace-file kind)
                         (workspace-action directory target preview-actions true)))}))

(defn resolver
  "Builds the host action resolver for one conversation. Missing native
   capabilities intentionally leave machine-local links inert."
  ([active-thread workdirs] (resolver active-thread workdirs nil))
  ([active-thread workdirs preview-actions]
  (let [native? (native-host/available?)
        workdir (active-workdir-path active-thread workdirs)]
    (fn [{:keys [kind target]}]
      (case kind
        :app-route
        (when (route/internal-path? target)
          #(route-event/navigate! % target))

        :external
        (when native?
          (native-action :open-external-url
                         {:url target}
                         "The external link could not be opened."))

        :workspace-file
        (workspace-action workdir target preview-actions false)

        :local-service
        (when native?
          (native-action :open-external-url
                         {:url target}
                         "The local service could not be opened on this computer."))

        nil)))))
