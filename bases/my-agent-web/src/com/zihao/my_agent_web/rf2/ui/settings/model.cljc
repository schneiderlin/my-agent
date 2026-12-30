(ns com.zihao.my-agent-web.rf2.ui.settings.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-host]))

(def ui-path [:ui :settings])
(def preferences-path [:account-preferences])
(def design-systems [:classic :graphite :minimal])
(def ^:private system-by-name (into {} (map (juxt name identity)) design-systems))
(def toggle-enter-to-send-action "settings/toggle-enter-to-send")
(def toggle-auto-thread-title-action "settings/toggle-auto-thread-title")

(def account-preference-keys
  "Boolean account preferences this workspace edits, in the order it edits them."
  [:enter-to-send? :auto-thread-title?])

(def account-preference-defaults
  "What a preference reads as before the account answers, and when the server
   omits it. The shared chat surface owns the values it renders (the composer
   behavior); `:auto-thread-title?` is a Server-owned product default, so it is
   added here rather than in the shared surface."
  (assoc chat-surface/default-account-preferences :auto-thread-title? true))

(defn- wire-key
  "The wire spelling of one predicate preference key."
  [key]
  (keyword (str/replace (name key) #"\?$" "")))

(defn preferences
  "One preferences response as the app-db holds it.

   The wire speaks `auto_thread_title` / `enter_to_send` and decodes to the `?`-less
   keywords, so this is where a stored boolean becomes the predicate key the UI
   reads, and where a missing or non-boolean value falls back to its default
   instead of rendering as `nil`."
  [response]
  (reduce (fn [preferences key]
            (let [wire-key (wire-key key)]
              (-> preferences
                  (dissoc wire-key)
                  (assoc key (if (boolean? (get response wire-key))
                               (get response wire-key)
                               (get account-preference-defaults key))))))
          (assoc response :design-system (get system-by-name (:design-system response) :classic))
          account-preference-keys))

(defn design-system [db]
  (get-in db [:account-preferences :design-system] :classic))

(defn preference
  "Reads one account preference the workspace edits, falling back to its default
   when the key is absent or not a boolean."
  [db key]
  (let [value (get-in db (conj preferences-path key))]
    (if (boolean? value)
      value
      (get account-preference-defaults key))))

(defn notification-preference
  [settings]
  (let [permission (some-> (:notification-permission settings) keyword)]
    {:enabled? (true? (:notifications-enabled? settings))
     :permission (if (contains? #{:granted :denied :not-determined :unavailable} permission)
                   permission :unavailable)
     :unavailable? (or (not (boolean? (:notifications-enabled? settings)))
                       (not (contains? #{:granted :denied :not-determined} permission)))}))

(def settings-sections
  [{:id route/general-settings-section-id
    :group :settings/group-preferences
    :label-key :settings/general
    :description-key :settings/general-description
    :targets [["language" :language/label ["语言" "language" "locale"]]
              ["command-shortcut" :command/shortcut ["快捷键" "shortcut" "command palette"]]
              ["send" :account/enter-to-send ["回车" "发送" "Enter" "send"] :account-preferences]
              ["auto-title" :account/auto-thread-title ["标题" "自动命名" "title" "name"] :account-preferences]]}
   {:id route/appearance-settings-section-id
    :group :settings/group-preferences
    :capabilities #{:account-preferences}
    :label-key :settings/appearance
    :description-key :settings/appearance-description
    :targets [[nil :settings/appearance (into ["设计系统" "design system"] (map name) design-systems)]]}
   {:id route/providers-settings-section-id
    :group :settings/group-ai
    :capabilities #{:model-providers :codex-device-auth}
    :label-key :settings/providers
    :description-key :settings/providers-description
    :targets [[nil :settings/providers ["模型" "服务商" "API Key" "提供商" "provider" "ChatGPT" "Codex"]]]}
   {:id route/agents-settings-section-id
    :group :settings/group-ai
    :capabilities #{:agent-directory}
    :label-key :settings/agents
    :description-key :settings/agents-description
    :targets [[nil :settings/agents ["助手" "提示词" "工具" "agent" "system prompt" "tools"]]]}
   {:id route/plugins-settings-section-id
    :group :settings/group-ai
    :capabilities #{:runner-plugins}
    :label-key :settings/plugins
    :description-key :settings/plugins-description
    :targets [[nil :settings/plugins ["插件" "安装" "plugin" "Runner"]]]}
   {:id route/agent-settings-section-id
    :group :settings/group-ai
    :capabilities #{:agent-skills-config}
    :label-key :settings/agent
    :description-key :settings/agent-description
    :targets [[nil :settings/agent ["技能" "工作目录" "Skill" "workdir"]]]}
   {:id route/knowledge-settings-section-id
    :group :settings/group-ai
    :capabilities #{:knowledge-extraction-settings}
    :label-key :settings/knowledge
    :description-key :settings/knowledge-description
    :targets [["extractor" :settings/extractor ["抽取模型" "提取模型" "Extractor"]]
              ["auditor" :settings/auditor ["审计模型" "审核模型" "Auditor"]]
              ["import-notes" :settings/import-notes ["导入笔记" "import notes"] :knowledge-extraction]]}
   {:id route/account-settings-section-id
    :group :settings/group-account-device
    :capabilities #{:account-preferences}
    :label-key :settings/account
    :description-key :settings/account-description
    :targets [[nil :settings/account ["会话" "退出登录" "sign out" "session"]]]}
   {:id route/current-machine-settings-section-id
    :group :settings/group-account-device
    :native-capability :runner-management
    :label-key :settings/current-machine
    :description-key :settings/current-machine-description
    :targets [["runner" :settings/current-machine ["Runner" "设备" "状态" "status"]]
              ["device-account" :machine/local-account ["设备账户" "授权" "device account"]]
              ["folders" :machine/starting-folders ["目录" "文件夹" "folders"]]
              ["server" :machine/server ["服务器" "连接" "server" "connection"]]
              ["portal" :machine/portal ["Portal" "手机" "远程访问" "remote access"]]
              ["notifications" :machine/notifications ["通知" "notification"]]
              ["diagnostics" :machine/diagnostics ["诊断" "日志" "logs" "diagnostics"]]
              ["updates" :machine/updates ["更新" "版本" "update" "version"]]]}])

(defn available-sections
  [db]
  (let [server-capabilities (:capabilities (chat-surface/host-config db))
        native? (native-host/available? db)
        {:keys [local? local-available?]} (native-host/native-state db)]
    (->> settings-sections
         (remove #(and local? (= route/account-settings-section-id (:id %))))
         (filterv (fn [{:keys [capabilities native-capability]}]
                    (or (and (nil? capabilities) (nil? native-capability))
                        (some server-capabilities capabilities)
                        (and native-capability native?))))
         (mapv (fn [section]
                 (-> section
                     (assoc :href (route/settings-section-href (:id section)))
                     (update :targets (fn [targets]
                                        (filterv (fn [[target _ _ capability]]
                                                   (and (not (and local? (#{"device-account" "server"} target)))
                                                        (or local? (not= "portal" target))
                                                        (not (and local-available? (= "updates" target)))
                                                        (or (nil? capability)
                                                            (contains? server-capabilities capability))))
                                                 targets)))))))))

(defn search-items
  "Translated destinations from the same capability-filtered catalog as the nav."
  [sections t]
  (into []
        (mapcat (fn [{:keys [id href label-key targets]}]
                  (map (fn [[target title aliases]]
                         {:value (str (name id) (when target (str "/" target)))
                          :label (t title)
                          :description (t label-key)
                          :keywords (conj aliases (t label-key))
                          :href (route/with-query href {:focus (or target "section")})})
                       targets)))
        sections))

(defn section-available?
  [db section-id]
  (boolean (some #(= section-id (:id %)) (available-sections db))))

(defn selected-section
  [sections requested-id]
  (or (some #(when (= requested-id (:id %)) (:id %)) sections)
      (some #(when (= route/general-settings-section-id (:id %)) (:id %)) sections)
      (:id (first sections))))

(defn preference-patch
  "The request body that stores one edited preference."
  [key value]
  (cond
    (= key :design-system) (when (some #{value} design-systems) {:design-system (name value)})
    (some #{key} account-preference-keys) {(wire-key key) (boolean value)}))

(defn preference-request
  [db patch]
  (if (= :missionary (chat-surface/host-kind db))
    {:method :patch :url "/api/preferences" :body patch}
    {:method :post :url "/api/command"
     :body {:op "account/preferences/update" :input patch}}))

(defn begin-update
  [db preference]
  (-> db
      (update :account-preferences merge preference)
      (assoc-in (conj ui-path :pending?) true)
      (assoc-in (conj ui-path :error) nil)))

(defn complete-update
  [db]
  (assoc-in db (conj ui-path :pending?) false))

(defn fail-update
  [db previous-preferences error]
  (-> db
      (assoc :account-preferences previous-preferences)
      (assoc-in (conj ui-path :pending?) false)
      (assoc-in (conj ui-path :error) error)))

(defn render-model
  [db]
  (let [ui-state (get-in db ui-path)]
    {:enter-to-send? (preference db :enter-to-send?)
     :auto-thread-title? (preference db :auto-thread-title?)
     :design-system (design-system db)
     :loading? (:loading? ui-state)
     :pending? (boolean (or (:pending? ui-state) (:loading? ui-state)))
     :error (:error ui-state)
     :conversation-settings? (chat-surface/capability? db :account-preferences)
     :knowledge-import? (chat-surface/capability? db :knowledge-extraction)
     :sections (available-sections db)
     :native-host (native-host/native-state db)}))
