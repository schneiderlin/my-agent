(ns my-agent-runner.desktop
  "Shared window/tray host for the native My Agent Runner."
  (:refer-clojure :exclude [run!])
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [jolt.ffi :as ffi]
            [jolt.http-client :as http]
            [jolt.process :as process]
            [my-agent-runner.code-worker :as code-worker]
            [my-agent-runner.definitions :as definitions]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.desktop-links :as desktop-links]
            [com.zihao.my-agent-runner-state.interface :as state]
            [com.zihao.my-agent-runner-state.model :as model]
            [my-agent-runner.desktop-settings :as desktop-settings]
            [my-agent-runner.desktop-update :as desktop-update]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.local-server :as local]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.login-flow :as login-flow]
            [my-agent-runner.logging :as log]
            [my-agent-runner.mcp-bridge :as mcp-bridge]
            [my-agent-runner.memory :as memory]
            [my-agent-runner.music :as music]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.plugin-install :as plugin-install]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.startup-diagnostics :as startup-diagnostics]
            [my-agent-runner.thread-workdir :as thread-workdir]
            [my-agent-runner.tools :as tools]
            [my-agent-runner.transport :as transport]
            [my-agent-runner.update-check :as update-check]
            [my-agent-runner.update-download :as update-download]
            [my-agent-runner.update-install :as update-install]
            [my-agent-runner.version :as version]
            [my-agent-runner.windows :as windows]
            [my-agent-runner.workspace-changes :as workspace-changes]))

(def webview-native-handle-browser-controller 2)

(ffi/defcfn webview-create "webview_create" [:int :pointer] :pointer)
(ffi/defcfn webview-destroy "webview_destroy" [:pointer] :int)
(ffi/defcfn webview-run "webview_run" [:pointer] :int :blocking)
(ffi/defcfn webview-terminate "webview_terminate" [:pointer] :int)
(ffi/defcfn webview-get-window "webview_get_window" [:pointer] :pointer)
(ffi/defcfn webview-get-native-handle "webview_get_native_handle" [:pointer :int] :pointer)
(ffi/defcfn webview-set-title "webview_set_title" [:pointer :string] :int)
(ffi/defcfn webview-set-size "webview_set_size" [:pointer :int :int :int] :int)
(ffi/defcfn webview-set-html "webview_set_html" [:pointer :string] :int)
(ffi/defcfn webview-navigate "webview_navigate" [:pointer :string] :int)
(ffi/defcfn webview-eval "webview_eval" [:pointer :string] :int)
(ffi/defcfn webview-bind "webview_bind" [:pointer :string :pointer :pointer] :int)
(ffi/defcfn webview-return "webview_return" [:pointer :string :int :string] :int)
(ffi/defcfn webview-dispatch "webview_dispatch" [:pointer :pointer :pointer] :int)

(ffi/defcfn desktop-tray-init "desktop_tray_init" [:pointer :pointer] :int)
(ffi/defcfn desktop-set-main-window "desktop_set_main_window" [:pointer] :void)
(ffi/defcfn desktop-show-main-window "desktop_show_main_window" [] :void)
(ffi/defcfn desktop-choose-directory "desktop_choose_directory" [] :string)
(ffi/defcfn desktop-confirm-remove "desktop_confirm_remove" [:string] :int)
(ffi/defcfn desktop-confirm-source "desktop_confirm_source" [:string] :int)
(ffi/defcfn desktop-confirm-import "desktop_confirm_import" [:string] :int)
(ffi/defcfn desktop-take-backup "desktop_take_backup" [] :string)
(ffi/defcfn desktop-copy-text "desktop_copy_text" [:string] :int)
(ffi/defcfn desktop-open-url "desktop_open_url" [:string] :int)
(ffi/defcfn desktop-open-path "desktop_open_path" [:string] :int)
(ffi/defcfn desktop-reveal-path "desktop_reveal_path" [:string] :int)
(ffi/defcfn desktop-open-log-directory "desktop_open_log_directory" [] :void)
(ffi/defcfn desktop-show-message "desktop_show_message" [:string :string] :void)
(ffi/defcfn desktop-resources-path "desktop_resources_path" [] :string)
(ffi/defcfn desktop-computer-name "desktop_computer_name" [] :string)
(ffi/defcfn desktop-render-html-snapshot
  "desktop_render_html_snapshot" [:pointer :pointer :int :int :double :int] :string :blocking)
(ffi/defcfn desktop-tray-dispose "desktop_tray_dispose" [] :void)
(ffi/defcfn desktop-set-extensions "desktop_set_extensions" [:pointer] :void)
(ffi/defcfn desktop-extension-menu "desktop_extension_menu" [:string] :int)
(ffi/defcfn desktop-confirm-extension "desktop_confirm_extension" [:string] :int)

(when platform/windows?
  (ffi/defcfn desktop-forward-backup "desktop_forward_backup" [:string] :int)
  (ffi/defcfn desktop-choose-plugin "desktop_choose_plugin" [] :string)
  (ffi/defcfn desktop-initialize "desktop_initialize" [:int] :void)
  (ffi/defcfn desktop-activate-existing "desktop_activate_existing" [] :int))

(ffi/defcfn desktop-notifications-init
  "desktop_notifications_init" [:pointer :pointer] :void)
(ffi/defcfn desktop-request-notification-permission
  "desktop_request_notification_permission" [] :void)
(ffi/defcfn desktop-open-notification-settings
  "desktop_open_notification_settings" [] :int)
(ffi/defcfn desktop-show-notification
  "desktop_show_notification" [:string :string :string :string] :int)

(when-not platform/windows?
  ;; Only the macOS host has to replace WebView's own dialog delegate.
  (ffi/defcfn desktop-install-webview-dialogs
    "desktop_install_webview_dialogs" [:pointer] :void)
  ;; Only WebKit keeps Backspace-as-back, so only this host installs the guard.
  (ffi/defcfn desktop-install-backspace-guard
    "desktop_install_backspace_guard" [:pointer] :void)
  (ffi/defcfn desktop-music-play-queue "desktop_music_play_queue" [:string] :int)
  (ffi/defcfn desktop-music-control "desktop_music_control" [:int :double] :int)
  (ffi/defcfn desktop-music-state "desktop_music_state" [] :string)
  (ffi/defcfn desktop-music-set-state-callback "desktop_music_set_state_callback" [:pointer] :void))

(defn render-html-snapshot
  "Render a local HTML file to a PNG screenshot in a hidden desktop WebView.
   width/height are viewport points; scale is the output pixel multiplier.
   Returns nil on success; throws with the native error message."
  [{:keys [html-path png-path width height scale delay-ms]}]
  (let [error (ffi/with-arena [arena]
                (desktop-render-html-snapshot (ffi/string->ptr arena html-path)
                                              (ffi/string->ptr arena png-path)
                                              (int width) (int height)
                                              (double scale) (int delay-ms)))]
    (when-not (str/blank? error)
      (throw (ex-info (str "HTML snapshot failed: " error)
                      {:html-path html-path :png-path png-path})))
    nil))

(reset! tools/html-snapshot-renderer* render-html-snapshot)

(defonce state* (atom nil))
(defonce opts* (atom nil))
(defonce view* (atom ffi/null))
(defonce alive?* (atom false))
(defonce ready?* (atom false))
(defonce lock* (atom nil))
(defonce runtime* (atom nil))
(defonce local-server* (atom nil))
(defonce ^:private settings-key (str (random-uuid)))
(defonce connection* (atom nil))
(defonce login* (login-flow/create))
(defonce startup-worker* (atom nil))
(defonce startup-diagnostic* (atom nil))
(defonce server-switch-worker* (atom nil))
(defonce update-worker* (atom nil))
(defonce update-timer* (atom nil))
(defonce update-decision* (atom nil))
(defonce update-transfer* (atom nil))
(defonce component-busy? (atom false))
(defonce ^:private definition-job (atom nil))
(defonce identity-generation* (atom 0))
(def identity-gate (Object.))
(defonce pending-js* (atom nil))
(defonce pending-url* (atom nil))
(defonce pending-notification-thread* (atom nil))
(defonce notification-permission* (atom :unavailable))
(defonce notification-enable-requested?* (atom false))
(defonce retained-callbacks* (atom []))
(defonce shutdown-hook* (atom nil))
(defonce shutting-down?* (atom false))

(declare cancel-worker! document options-for-server shutdown!)

(defn- data-dir [] (:data-dir @opts*))
(defn- app-data-dir [] (:app-data-dir @opts*))
(defn- profile-root [] (if (:local? @opts*) (data-dir) (app-data-dir)))
(defn- directories-path [] (str (fs/path (profile-root) "directories.edn")))

(defn- assets-directory []
  (or (System/getenv "MY_AGENT_RUNNER_ASSETS")
      (desktop-resources-path)))

(defn- packaged-resources []
  (if platform/windows? (desktop-resources-path) (System/getenv "MY_AGENT_RUNNER_ASSETS")))

(defn bundled-process-plan
  [env bin]
  {:tool-env-options
   {:env (into {} (map (fn [[key value]] [(str/upper-case key) value])) env)
    :path-prefix bin}})

(defn- bundled-process-config []
  (if-not platform/windows?
    {}
    (let [bin (str (fs/path (fs/parent (assets-directory)) "bin"))]
      (bundled-process-plan (System/getenv) bin))))

(defn- directory-config []
  (directories/open-config (directories-path)))

(defn- current-directories []
  (model/directory-models
   (directories/directories (directory-config))
   fs/directory?))

(defn- public-state []
  (let [{:keys [diagnostic-logging notifications-enabled?] :as profiles}
        (desktop-settings/public-profiles (app-data-dir) (:server @opts*))
        rt @runtime*
        local? (:local? @opts*)]
    (-> (merge @state* (dissoc profiles :diagnostic-logging :notifications-enabled?)
               {:local? local? :local-available? (boolean (:launch @opts*))
                :chatgpt-available? (boolean (and local? (get-in @local-server* [:identity :chatgpt])))
                :directories (current-directories)
                :worktree-bindings (when-let [store (:thread-workdirs rt)]
                                     {:runner-id (:runner-id rt)
                                      :entries (thread-workdir/snapshot store)})
                :router-memory-preview? true
                ;; The Server-hosted Current machine panel renders the update
                ;; section only when the local Runner can perform the check.
                :runner-update-check? (not (:launch @opts*))
                :desktop-updates? (boolean (:channel @opts*))
                :auto-updates? (:auto-updates? @opts*)
                :workspace-changes? true
                :workspace-unpushed? true
                :workspace-git? true
                :workspace-markdown-preview? true
                :workspace-music? (= :macos platform/desktop-platform)
                :workspace-music-audius? (= :macos platform/desktop-platform)
                :workspace-radio-stations (when (= :macos platform/desktop-platform) (music/radio-stations))
                :workspace-epub-preview? (= :macos platform/desktop-platform)})
        (cond-> local? (assoc :runner-id (:runner-id rt) :identities [])
                local? (assoc-in [:settings :server-url] "local"))
        (update :device-name #(or % "Current machine"))
        (assoc-in [:settings :diagnostic-logging] diagnostic-logging)
        (assoc-in [:settings :notifications-enabled?]
                  (and notifications-enabled? (= :granted @notification-permission*)))
        (assoc-in [:settings :notification-permission] @notification-permission*)
        (update :identities
                (fn [identities]
                  (mapv #(assoc % :selected?
                                (and (= (:server @opts*) (:server %))
                                     (= (data-dir) (desktop-settings/identity-data-dir
                                                    (app-data-dir) (:server %) (:user-id %)))))
                        identities))))))

(def dispatch-callback
  (ffi/foreign-callable
   (fn [w _]
     (when-let [javascript (first (swap-vals! pending-js* (constantly nil)))]
       (webview-eval w javascript)))
   [:pointer :pointer] :void :collect-safe))

(def notification-click-dispatch-callback
  (ffi/foreign-callable
   (fn [w _]
     (when-let [thread-id (first (swap-vals! pending-notification-thread*
                                              (constantly nil)))]
       (webview-eval
        w
        (str "window.__handleNativeNotificationClick&&"
             "window.__handleNativeNotificationClick("
             (json/write-str thread-id)
             ");"))))
   [:pointer :pointer] :void :collect-safe))

(def navigate-callback
  (ffi/foreign-callable
   (fn [w _]
     (when-let [url (first (swap-vals! pending-url* (constantly nil)))]
       (if (= url ::bootstrap)
         (webview-set-html w (document))
         (webview-navigate w url))))
   [:pointer :pointer] :void :collect-safe))

(def terminate-callback
  (ffi/foreign-callable
   (fn [w _] (webview-terminate w))
   [:pointer :pointer] :void :collect-safe))

(defn- schedule-navigation! [url]
  (when (and (string? url) @alive?* (not (ffi/null? @view*)))
    (reset! pending-url* url)
    (webview-dispatch @view* navigate-callback ffi/null)))

(defn- show-local-settings! []
  (swap! state* model/show-page :settings)
  (when (and @alive?* (not (ffi/null? @view*)))
    (reset! pending-url* ::bootstrap)
    (webview-dispatch @view* navigate-callback ffi/null)))

(defn- schedule-state! []
  (when (and @ready?* @alive?* (not (ffi/null? @view*)))
    (reset! pending-js*
            (str "window.__applyNativeState("
                 (json/write-str (public-state))
                 ");"))
    (webview-dispatch @view* dispatch-callback ffi/null)))

(defn- transition! [f & args]
  (apply swap! state* f args)
  (schedule-state!)
  (public-state))

(defn- notification-permission [value]
  (case value
    1 :not-determined
    2 :denied
    3 :granted
    :unavailable))

(defn- apply-notification-permission! [value]
  (let [permission (notification-permission value)
        requested? (first (swap-vals! notification-enable-requested?*
                                      (constantly false)))
        saved? (desktop-settings/load-notifications-enabled
                (app-data-dir) (:server @opts*))
        enabled? (if requested?
                   (= :granted permission)
                   (and (= :granted permission) saved?))]
    (reset! notification-permission* permission)
    (when (or requested? (and saved? (not= :granted permission)))
      (desktop-settings/save-notifications-enabled!
       (app-data-dir) (:server @opts*) enabled?))
    (when @state*
      (transition! model/notification-settings enabled? permission))))

(def notification-permission-callback
  (ffi/foreign-callable apply-notification-permission! [:int] :void :collect-safe))

(def notification-activation-callback
  (ffi/foreign-callable
   (fn [thread-id]
     (when (and (string? thread-id) @alive?* (not (ffi/null? @view*)))
       (reset! pending-notification-thread* thread-id)
       (webview-dispatch @view* notification-click-dispatch-callback ffi/null)))
   [:string] :void :collect-safe))

(defn- set-connection! [connection]
  (transition! model/connection-state connection))

(defn- start-runtime! [identity]
  (let [process-lock @lock*
        local? (:local? @opts*)
        connected (promise)
        generation @identity-generation*]
    (try
      (let [root (if local? (data-dir) (desktop-settings/profile-data-dir (app-data-dir) (:server identity)))
            rt (runtime/start! {:data-dir (str (fs/path root "runtime"))
                                :directories-path (directories-path)
                                :plugin-dir (fs/path (fs/real-path (profile-root)) "plugins")
                                :server (:server identity)
                                :runner-id (:runner_id identity)
                                :device-name (:device-name @state*)
                                :on-worktree-changed #(when (= generation @identity-generation*)
                                                        (try (schedule-state!) (catch Exception _ nil)))
                                :process-lock process-lock
                                :process-config (bundled-process-config)})]
        (reset! lock* nil)
        (reset! runtime* rt)
        (reset! connection*
                (transport/start! rt identity
                                  {:on-state #(when (= generation @identity-generation*)
                                                (set-connection! %)
                                                (when (= :connected %) (deliver connected true)))}))
        (when (and local? (not (deref connected 15000 false)))
          (throw (ex-info "Local Runner connection timed out" {:code :local-connect}))))
      (catch Throwable error
        (when-let [connection @connection*] (transport/stop! connection) (reset! connection* nil))
        (when-let [rt @runtime*] (runtime/stop! rt) (reset! runtime* nil))
        ;; runtime/start! releases a transferred lock on every failure.
        (reset! lock* nil)
        (throw error)))))

(defn- refresh-account-in-background! [identity]
  (if-let [account (:account identity)]
    (transition! model/account-loaded account)
    (future
      (try
        (let [account (credentials/account! identity)
              current (credentials/load! (data-dir))]
          ;; A slow startup lookup must never overwrite a newer account switch.
          (when (= (:runner_id identity) (:runner_id current))
            (credentials/save! (data-dir) (assoc current :account account))
            (transition! model/account-loaded account)))
        (catch Throwable _ nil)))))

(defn- startup-stage!
  [stage f]
  (try
    (f)
    (catch Throwable error
      (throw (ex-info "Runner startup step failed"
                      (assoc (or (ex-data error) {})
                             :startup-stage (or (:startup-stage (ex-data error)) stage))
                      error)))))

(defn- devctl-ready-file []
  (when (get-in @opts* [:launch :devctl?])
    (fs/path (app-data-dir) "ready.pid")))

(defn- stop-local! []
  (when-let [server @local-server*]
    (reset! local-server* nil)
    (local/stop! server)))

(declare startup! stop-runtime-for-account-change! start-update-timer!)

(defn- watch-local! [server]
  (future
    @(:child server)
    (locking identity-gate
      (when (and (not @shutting-down?*) (compare-and-set! local-server* server nil))
        (when-let [file (devctl-ready-file)] (fs/delete-if-exists file))
        (swap! identity-generation* inc)
        (show-local-settings!)
        ;; Never reconnect a stale bearer token to a reused loopback port.
        (when-let [connection @connection*]
          (transport/stop! connection)
          (reset! connection* nil))
        (if (and (stop-runtime-for-account-change! false) (not (:restarted? @opts*)))
          (do (swap! opts* assoc :restarted? true) (startup!))
          (let [diagnostic (startup-diagnostics/failure :local-server (ex-info "Server stopped" {}) version/version)]
            (reset! startup-diagnostic* diagnostic)
            (transition! model/startup-failed diagnostic)))))))

(defn- start-local-with! [import-file]
  (credentials/secure-dir! (data-dir))
  (when (get-in @opts* [:launch :chatgpt?])
    (credentials/secure-dir! (fs/path (data-dir) "chatgpt")))
  (let [server (local/start! (assoc (:launch @opts*) :import-file import-file) (fs/path (data-dir) "server"))
        identity (:identity server)]
    (reset! local-server* server)
    (try
      (desktop-settings/select-local! (app-data-dir) (:server @opts*))
      (transition! model/authorized)
      (start-runtime! (dissoc identity :desktop_completion_uri :handoff_ticket))
      (when import-file
        (when-not (:accepted (local/request! server "accept-import"))
          (throw (ex-info "Desktop import was not accepted" {}))))
      (transition! model/account-loaded (:account identity))
      (schedule-navigation! (:desktop_completion_uri identity))
      (watch-local! server)
      (catch Throwable error
        (stop-runtime-for-account-change! false)
        (stop-local!)
        (throw error)))))

(defn- start-local! [] (start-local-with! nil))

(defonce pending-backup* (atom nil))
(defonce importing?* (atom false))
(defonce ^:private source-grants (atom #{}))

(defn- replace-local! [path]
  (locking identity-gate
    (let [server @local-server* rt @runtime*]
      (when (or @shutting-down?* @startup-worker* @server-switch-worker* @component-busy? @definition-job
                (= :installing (get-in @state* [:update :status]))
                (not (and (:local? @opts*) server rt))
                (not (false? (:busy (local/request! server "prepare-update")))))
        (throw (ex-info "Desktop is working" {:code :busy})))
      (try (runtime/begin-update! rt (constantly nil))
           (catch Throwable error (local/request! server "resume") (throw error)))
      (swap! identity-generation* inc)
      (reset! source-grants #{})
      (stop-runtime-for-account-change! false)
      (stop-local!)
      (try
        (reset! lock* (locks/acquire! (locks/runner-lock-path) false))
        (start-local-with! path)
        (catch Throwable error
          (when-let [held @lock*] (locks/release! held) (reset! lock* nil))
          ;; The next child restores an unaccepted snapshot before opening SQLite.
          (startup!)
          (throw error))))))

(defn- open-backup! [path]
  (cond
    (or (not @ready?*) @startup-worker*) (reset! pending-backup* path)
    (not (:local? @opts*)) (desktop-show-message "My Agent" "请先切换到本地模式，再打开迁移包。")
    (not (str/ends-with? (str/lower-case path) ".mabackup")) nil
    (not (compare-and-set! importing?* false true)) nil
    :else
    (if (= 1 (desktop-confirm-import path))
      (future
        (try
          (let [message (try (replace-local! path) "已导入本地。迁移包内含明文 API Key，请妥善保管或删除。"
                             (catch Throwable e
                               (if (= :busy (:code (ex-data e)))
                                 "请等任务或更新结束后再导入。"
                                 "导入失败，请检查迁移包及磁盘空间。未确认的更改将在启动时回滚。")))]
            (when-not @shutting-down?* (desktop-show-message "My Agent" message)))
          (finally (reset! importing?* false))))
      (reset! importing?* false))))

(def backup-callback
  (ffi/foreign-callable
   (fn [_ _]
     (when-let [path (first (swap-vals! pending-backup* (constantly nil)))]
       (open-backup! path)))
   [:pointer :pointer] :void :collect-safe))

(defn- start-selected-server! []
  (when-not (:preview? @opts*)
    (when-let [file (devctl-ready-file)] (fs/delete-if-exists file))
    (reset! lock* (startup-stage! :acquire-instance-lock
                                  #(locks/acquire! (locks/runner-lock-path) false)))
    (if (:local? @opts*)
      (startup-stage! :local-server start-local!)
      (if-let [identity (when (:server @opts*)
                          (startup-stage! :read-credentials #(credentials/load! (data-dir))))]
        (do
          (startup-stage! :start-runtime #(start-runtime! identity))
          ;; A saved Runner token does not prove the WebView has a session.
          (refresh-account-in-background! identity))
        (set-connection! :authorization-required)))
    ;; devctl owns the parent PID. A live process alone may still be on the
    ;; startup error screen or waiting for the embedded Server to open.
    (when-let [file (devctl-ready-file)]
      (spit (str file) (str (.pid (java.lang.ProcessHandle/current)) "\n")))))

(defn- startup! []
  (when (compare-and-set! startup-worker* nil ::starting)
    (let [start-gate (promise)
          worker
          (future
            @start-gate
            (try
              (transition! model/startup-retrying)
              (reset! startup-diagnostic* nil)
              (locking identity-gate
                (when-not @shutting-down?*
                  (start-selected-server!)
                  (when platform/windows? (windows/update-started!))))
              (reset! startup-worker* nil)
              (when (and @pending-backup* @alive?*)
                (webview-dispatch @view* backup-callback ffi/null))
              (when (:channel @opts*) (start-update-timer!))
              (catch InterruptedException _
                (reset! startup-worker* nil))
              (catch Throwable error
                (when-let [process-lock @lock*]
                  (locks/release! process-lock)
                  (reset! lock* nil))
                (let [stage (or (:startup-stage (ex-data error)) :unknown)
                      diagnostic (startup-diagnostics/failure stage error version/version)
                      activated? (and platform/windows?
                                      (= "RUN-101" (:code diagnostic))
                                      (= 1 (desktop-activate-existing)))]
                  (reset! startup-diagnostic* diagnostic)
                  (startup-diagnostics/log! diagnostic error)
                  ;; Release the retry slot before presenting the recoverable state.
                  (reset! startup-worker* nil)
                  (if activated?
                    (when (and @alive?* (not (ffi/null? @view*)))
                      (webview-dispatch @view* terminate-callback ffi/null))
                    (transition! model/startup-failed diagnostic))))))]
      (reset! startup-worker* worker)
      (deliver start-gate true))))

(defn- open-browser! [url]
  (when-not (= 1 (desktop-open-url (desktop-links/external-url url)))
    (throw (ex-info "System browser could not be opened" {:code :browser}))))

(declare download-update!)

(defn- current-update? [generation]
  (and (not @shutting-down?*) (or (:channel @opts*) (= generation @identity-generation*))))

(defn- check-for-updates! [mode]
  (locking update-worker*
    (if (or (not (or (:channel @opts*) (:server @opts*)))
            @update-worker* @update-transfer* @shutting-down?*
            (= :installing (get-in @state* [:update :status])))
      false
      (let [generation @identity-generation* channel (:channel @opts*)
            gate (promise)
            worker (future
                     @gate
                     (try
                       (let [decision (if channel (desktop-update/check! channel)
                                          (update-check/check!
                                           {:server (:server @opts*)
                                            :current-version version/version
                                            :platform platform/desktop-platform
                                            :arch platform/arch}))]
                         (log/log! :update-check
                                   {:status (:status decision)
                                    :code (:code decision)})
                         (when (current-update? generation)
                           (reset! update-decision*
                                   (when (#{:available :downloaded} (:status decision)) decision))
                           (transition! model/update-result decision)
                           (when (and (= mode :automatic) channel (:auto-updates? @opts*)
                                      (= :available (:status decision)))
                             (download-update!))
                           (when (and (= mode :browser) (not channel)
                                      (= :available (:status decision)))
                             (try (open-browser! (:download-url decision))
                                  (catch Exception _ nil)))))
                       (catch InterruptedException _ nil)
                       (catch Throwable _
                         (when (current-update? generation)
                           (transition! model/update-result
                                        {:status :error :code :unreachable})))
                     (finally (reset! update-worker* nil))))]
        (reset! update-worker* worker)
        (transition! model/update-checking)
        (deliver gate true)
        true))))

(defn- start-update-timer! []
  (locking update-timer*
    (when-not (or @update-timer* @shutting-down?*)
      (reset! update-timer*
              (future
                (while (not @shutting-down?*)
                  (when (and (:auto-updates? @opts*)
                             (#{:idle :up-to-date :error} (get-in @state* [:update :status])))
                    (check-for-updates! :automatic))
                  (Thread/sleep (* 6 60 60 1000))))))))

(defn- update-data-dir []
  ;; An update belongs to the application, not to a Server profile: one payload
  ;; serves every account on this machine.
  (or (get-in @opts* [:channel :cache]) (app-data-dir)))

(defn- progress-reporter
  "Push transfer progress into UI state a few times a second, never per chunk."
  [generation]
  (let [last-report* (atom 0)]
    (fn [{:keys [received total] :as progress}]
      (let [now (System/currentTimeMillis)
            finished? (and (integer? total) (= received total))]
        (when (and (current-update? generation)
                   (or finished? (<= 500 (- now @last-report*))))
          (reset! last-report* now)
          (transition! model/update-progress progress))))))

(defn- download-update!
  "Start one transfer for the build the last check offered. False when there is
   nothing to fetch or a transfer is already running."
  []
  (locking update-transfer*
   (let [decision @update-decision*]
    (cond
      (not= :available (:status decision)) false
      (or @update-transfer* @shutting-down?* (not= :available (get-in @state* [:update :status]))) false
      :else
      (let [generation @identity-generation*
            gate (promise)
            cancelled? (atom false)
            worker (future
                     @gate
                     (try
                       (let [outcome (update-download/download!
                                      {:data-dir (update-data-dir)
                                       :version (:version decision)
                                       :url (:download-url decision)
                                       :size (:size decision)
                                       :sha256 (:sha256 decision)
                                       :cancelled? cancelled?
                                       :on-progress (progress-reporter generation)})]
                         (when (current-update? generation)
                           (case (:status outcome)
                             :downloaded (transition! model/update-downloaded outcome)
                             ;; Cancelling keeps the bytes on disk and the offer
                             ;; on screen, so the next click resumes.
                             :cancelled (transition! model/update-result
                                                     (assoc decision :status :available
                                                            :received (:received outcome)))
                             (transition! model/update-result
                                          (assoc outcome :status :error)))))
                       (catch InterruptedException _ nil)
                       (catch Throwable _
                         (when (current-update? generation)
                           (transition! model/update-result
                                        {:status :error :code :network})))
                     (finally
                       (reset! update-transfer* nil))))]
        (reset! update-transfer* {:cancelled? cancelled? :worker worker})
        (transition! model/update-downloading decision)
        (deliver gate true)
        true)))))

(defn- cancel-download! []
  (when-let [{:keys [cancelled?]} @update-transfer*]
    (reset! cancelled? true)
    true))

(defn- discard-update!
  "Delete whatever is on disk for the offered build and offer it again."
  []
  (cancel-download!)
  (when-let [version (or (:version @update-decision*)
                         (get-in @state* [:update :version]))]
    (update-download/discard! (update-data-dir) version))
  (reset! update-transfer* nil)
  (transition! model/update-result (or (swap! update-decision* #(when % (assoc (dissoc % :received) :status :available)))
                                      {:status :idle})))

(defn- handoff-update! [payload]
  (locking identity-gate
    (let [server @local-server* rt @runtime*
          launch! #(try (update-install/start-desktop-helper! payload (locks/runner-lock-path))
                        (catch Exception e
                          (throw (ex-info "Desktop update handoff failed"
                                          {:code (or (:code (ex-data e)) :handoff-failed)} e))))]
      (when (or @shutting-down?* @startup-worker* @server-switch-worker* @component-busy? @definition-job
                (and (:local? @opts*) (not (and server rt)))
                (and server (not (false? (:busy (local/request! server "prepare-update"))))))
        (throw (ex-info "Desktop is working" {:code :busy})))
      (try
        (if rt (runtime/begin-update! rt launch!) (launch!))
        (catch Throwable error
          (when server (local/request! server "resume"))
          (throw error))))))

(defn- install-desktop! [channel]
  (locking update-worker*
    (when (and (not @update-worker*) (not @update-transfer*)
               (= :downloaded (get-in @state* [:update :status])))
      (let [offer @update-decision* gate (promise)]
        (transition! model/update-checking)
        (reset! update-worker*
                (future
                  @gate
                  (try
                    (handoff-update! (desktop-update/approved-payload! channel offer))
                    (transition! model/update-installing offer)
                    (when (and @alive?* (not (ffi/null? @view*)))
                      (webview-dispatch @view* terminate-callback ffi/null))
                    (catch InterruptedException _ nil)
                    (catch Throwable error
                      (let [code (or (:code (ex-data error)) :unreachable)]
                        (transition! model/update-result
                                     (if (#{:busy :handoff-timeout :handoff-failed} code)
                                       (assoc offer :status :downloaded :code code)
                                       {:status :error :code code}))))
                    (finally (reset! update-worker* nil)))))
        (deliver gate true)))))

(defn- bundle-path
  "The .app this process runs from, or nil for a development run."
  []
  (when-let [assets (assets-directory)]
    (let [bundle (some-> (fs/parent assets) fs/parent str)]
      (when (and bundle (str/ends-with? bundle ".app")) bundle))))

(defn- install-update!
  "Start the swap and quit. The helper waits for this process to disappear, so
   the only thing left to do here is terminate the window and let the shutdown
   hook release the lock."
  []
  (let [version (get-in @state* [:update :version])
        outcome (update-install/install! {:data-dir (update-data-dir)
                                          :version version
                                          :app-path (bundle-path)})]
    (if (= :installing (:status outcome))
      (do
        (transition! model/update-installing outcome)
        (future
          (Thread/sleep 800)
          (when (and @alive?* (not (ffi/null? @view*)))
            (webview-dispatch @view* terminate-callback ffi/null))))
      (transition! model/update-result (assoc outcome :status :error)))
    outcome))

(defn- login-stage! [stage]
  ;; Only fixed stage names are logged, never URLs, codes, tokens or paths.
  (log/log! :desktop-login-stage {:stage stage}))

(defn- begin-sign-in! [reauthorize?]
  (let [opts @opts*
        generation @identity-generation*
        update-state! (fn [f & args]
                        (when-not (= generation @identity-generation*)
                          (throw (InterruptedException. "Identity changed")))
                        (apply transition! f args))]
   (cond
    (:preview? @opts*) (public-state)
    (:local? opts)
    (do
      (when-let [server @local-server*]
        (future
          (try
            (let [ticket (local/request! server "handoff")]
              (locking identity-gate
                (when (= generation @identity-generation*)
                  (schedule-navigation! (:desktop_completion_uri ticket)))))
            (catch Throwable _
              (when (= generation @identity-generation*) (show-local-settings!))))))
      (public-state))
    (nil? (:server opts)) (transition! model/settings-error "Choose a server first.")
    @server-switch-worker*
    (transition! assoc :sign-in {:status :error :message "Server is changing. Try signing in again in a moment."})
    :else
    (login-flow/start-or-reopen!
      login*
      (fn [on-url]
        (let [stage* (atom :credentials)
              device?* (atom false)]
          (try
            (update-state! model/sign-in-starting "Opening secure sign-in…")
            (login-stage! :credentials)
            (let [{:keys [device? existing-runtime]}
                  (locking identity-gate
                    (when-not (= generation @identity-generation*)
                      (throw (InterruptedException. "Identity changed")))
                    (let [device? (or reauthorize?
                                      (= :authorization-required (:connection @state*))
                                      (nil? (credentials/load! (:data-dir opts))))]
                      (when device?
                        (when-let [connection @connection*]
                          (transport/stop! connection)
                          (reset! connection* nil)))
                      {:device? device? :existing-runtime @runtime*}))
                  _ (reset! device?* device?)
                  on-authorization
                  (fn [{:keys [verification_uri_complete] :as authorization}]
                    (reset! stage* :open-browser)
                    (update-state! model/sign-in-waiting authorization
                                 "Finish sign-in and approval in your browser. Confirm that the one-time code matches.")
                    (when device?
                      (update-state! model/authorization-waiting authorization))
                    (on-url verification_uri_complete)
                    (reset! stage* :approval)
                    (login-stage! :approval))
                  _ (reset! stage* (if device? :device-start :session-start))
                  _ (login-stage! @stage*)
                  identity ((if device? credentials/login! credentials/desktop-session!)
                            (assoc opts :persist? false
                                   :known-runner-ids (mapv :runner-id (:accounts (desktop-settings/server-profile
                                                                                (:app-data-dir opts) (:server opts))))
                                   :on-poll-error
                                   (fn []
                                     (update-state! model/sign-in-message :waiting
                                                  "Connection interrupted. Runner is still waiting for approval and retrying. You can open the same authorization page again."
                                                  true)))
                            on-authorization)]
              (reset! stage* :connect)
              (login-stage! :connect)
              (locking identity-gate
                (when-not (= generation @identity-generation*)
                  (throw (InterruptedException. "Identity changed")))
                (when device?
                  (let [dir (desktop-settings/save-identity! (:app-data-dir opts) identity)]
                    (swap! opts* assoc :data-dir dir))
                  (transition! model/account-loaded (:account identity))
                  (transition! model/authorized)
                  (if existing-runtime
                    (reset! connection*
                            (transport/start! existing-runtime identity
                                              {:on-state #(when (= generation @identity-generation*)
                                                            (set-connection! %))}))
                    (start-runtime! identity)))
                (transition! model/sign-in-finished :complete)
                (schedule-navigation! (:desktop_completion_uri identity))))
            (catch InterruptedException _)
            (catch Throwable error
              (let [code (case (:code (ex-data error))
                           :tls :tls :network :network :expired :expired
                           :server-upgrade :server-upgrade :failed)
                    message (case code
                              :tls "A secure connection could not be verified. Check the Runner update and this computer's certificates, then try again."
                              :server-upgrade "This Server needs an update before it can save multiple Runner accounts. Update the Server, then sign in again."
                              :expired "Authorization expired. Sign in again to start a new authorization."
                              "Sign-in could not finish. Check your connection and try signing in again.")]
                (log/log! :desktop-login-error {:stage @stage* :code code})
                (when (= generation @identity-generation*)
                  (when @device?* (transition! model/authorization-denied))
                  (transition! model/sign-in-finished :error message)))))))
      (fn [url]
        (try
          (login-stage! :open-browser)
          (open-browser! url)
          (update-state! model/sign-in-message :waiting
                       "Finish sign-in and approval in your browser. Confirm that the one-time code matches. You can reopen the same page if you close it.")
          (catch Throwable _
            (log/log! :desktop-login-error {:stage :open-browser :code :browser})
            ;; Keep polling this grant. A shell failure does not revoke it.
            (update-state! model/sign-in-message :waiting
                         "The system browser could not be opened. Check your default browser, then choose Open browser again."
                         true))))))
   (public-state)))

(defn- authorize! [] (begin-sign-in! true))
(defn- sign-in! [] (begin-sign-in! false))

(defn- stop-runtime-for-account-change! [revoke?]
  (if-let [rt @runtime*]
    (when ((if revoke? runtime/quiesce-for-account-change! runtime/quiesce-if-idle!) rt)
      (when-let [connection @connection*]
        (transport/stop! connection)
        (reset! connection* nil))
      (runtime/stop! rt)
      (reset! runtime* nil)
      true)
    true))

(defn- restore-account-runtime! [identity]
  (when (and identity (nil? @runtime*))
    (start-runtime! identity)
    (transition! model/account-loaded (:account identity))))

(defn- switch-account! []
  (show-local-settings!)
  (public-state))

(defn- request-account-sign-out! []
  (transition! model/account-sign-out-confirmation true))

(defn- cancel-account-sign-out! []
  (transition! model/account-sign-out-confirmation false))

(defn- confirm-account-sign-out! []
  (when (and (= :confirming-sign-out (get-in @state* [:account :status]))
             (compare-and-set! server-switch-worker* nil ::signing-out))
    (transition! model/account-signing-out)
    (future
      (locking identity-gate
        (let [identity (credentials/load! (data-dir))
              revoked? (atom false)]
          (try
            (when-not identity
              (throw (ex-info "Runner login is required" {:code :missing})))
            ;; Revocation is destructive: deliver retained output first. A plain
            ;; selection has no such requirement because its token is retained.
            (when-not (stop-runtime-for-account-change! true)
              (throw (ex-info "Runner is busy" {:code :busy})))
            (swap! identity-generation* inc)
            (login-flow/cancel! login*)
            (credentials/logout! identity)
            (reset! revoked? true)
            (desktop-settings/remove-identity! (app-data-dir) (:server identity) (get-in identity [:account :user_id]))
            (swap! opts* options-for-server (:server identity))
            (transition! model/account-signed-out)
            (show-local-settings!)
            (catch Throwable error
              (if @revoked?
                (do (transition! model/account-signed-out)
                    (show-local-settings!))
                (restore-account-runtime! identity))
              (transition!
               model/account-error
               (cond
                 @revoked? "Authorization was revoked, but local cleanup failed. Restart Runner and check connection settings."
                 (= :busy (:code (ex-data error)))
                 "Finish current work and wait for pending results to sync before signing out."
                 :else "Runner could not sign out. Your local account is unchanged.")))
            (finally (reset! server-switch-worker* nil)))))))
  (public-state))

(defn- add-directory! []
  (when-let [path (desktop-choose-directory)]
    (directories/add! (directory-config) path)
    (schedule-state!))
  (public-state))

(defn- remove-directory! [directory-id]
  (let [configured (set (directories/directories (directory-config)))]
    (when (and (contains? configured directory-id)
               (= 1 (desktop-confirm-remove directory-id)))
      (directories/remove! (directory-config) directory-id)
      (reset! source-grants #{})
      (schedule-state!)))
  (public-state))

(defn- options-for-server [opts server]
  (if (= server "local")
    (assoc opts :local? true :restarted? false :data-dir (str (fs/path (:app-data-dir opts) "local")))
    (assoc opts :local? false :server server
           :data-dir (when server (desktop-settings/selected-data-dir (:app-data-dir opts) server)))))

(defn- select-connection! [candidate user-id add-account?]
  (try
    (let [local? (and (:launch @opts*) (= candidate "local") (not user-id) (not add-account?))
          server (if local? "local" (credentials/server-url (some-> candidate str/trim)))]
      (cond
        (let [worker @startup-worker*]
          (and worker
               (or (not (future? worker))
                   (not (future-done? worker)))))
        (transition! model/settings-error
                     "Runner is still starting. Try again in a moment.")

        (not (compare-and-set! server-switch-worker* nil ::starting))
        (public-state)

        :else
        (do
          (transition! model/settings-saving)
          (let [start-gate (promise)
                worker
                (future
                  @start-gate
                  (try
                    (locking identity-gate
                      ;; Validate a selected account before leaving the old one.
                      (when @shutting-down?* (throw (InterruptedException.)))
                      (when (and user-id
                                 (not-any? #(= user-id (:user-id %))
                                           (:accounts (desktop-settings/server-profile (app-data-dir) server))))
                        (throw (ex-info "Saved identity not found" {})))
                      (when (or (when-let [local @local-server*] (:busy (local/request! local "status")))
                                (not (stop-runtime-for-account-change! false)))
                        (throw (ex-info "Runner is working" {:code :busy})))
                      (when-let [process-lock @lock*]
                        (locks/release! process-lock)
                        (reset! lock* nil))
                      (swap! identity-generation* inc)
                      (login-flow/cancel! login*)
                      (stop-local!)
                      (reset! source-grants #{})
                      (when-not local? (desktop-settings/save-server! (app-data-dir) server))
                      (when user-id (desktop-settings/select-identity! (app-data-dir) server user-id))
                      (swap! opts* options-for-server server)
                      (when add-account?
                        (swap! opts* assoc :data-dir (desktop-settings/identity-data-dir (app-data-dir) server nil)))
                      ;; Only standalone release offers belong to a Server.
                      (transition! (fn [state]
                                     (cond-> (model/server-selected state server)
                                       (:channel @opts*) (assoc :update (:update state)))))
                      (transition! assoc :account {:status :signed-out})
                      (show-local-settings!)
                      (start-selected-server!))
                    (catch Throwable error
                      (when-let [process-lock @lock*]
                        (locks/release! process-lock)
                        (reset! lock* nil))
                      (let [busy? (= :busy (:code (ex-data error)))]
                        (transition!
                         model/settings-error
                         (if busy?
                           "A tool or shell is still running. Finish it before switching identities."
                           "Runner could not switch identities. Select the account again to retry."))))
                    (finally
                      (reset! server-switch-worker* nil)))
                  (when-not (or @shutting-down?* local? (= :error (get-in @state* [:settings :status])))
                    (sign-in!)))]
            (reset! server-switch-worker* worker)
            (deliver start-gate true))
          (public-state))))
    (catch Throwable _
      (transition!
       model/settings-error
       "Enter an HTTPS server address. HTTP is available only for local development."))))

(defn- set-server-url! [candidate]
  (if (and (not (:local? @opts*)) (= (some-> candidate str/trim) (:server @opts*)))
    (transition! model/settings-saved (:server @opts*))
    (select-connection! candidate nil false)))

(defn- set-diagnostic-logging! [mode]
  (let [mode (desktop-settings/save-diagnostic-logging!
              (app-data-dir) (:server @opts*) mode)]
    (log/set-level! mode)
    (log/log! :diagnostic-logging-changed {:mode mode})
    (transition! model/diagnostic-logging-selected mode)))

(defn- set-notifications-enabled! [enabled?]
  (let [{:keys [save ask await-answer open-settings]}
        (model/notification-toggle-plan platform/desktop-platform
                                                @notification-permission* enabled?)]
    (when (some? save)
      (desktop-settings/save-notifications-enabled!
       (app-data-dir) (:server @opts*) save))
    (reset! notification-enable-requested?* (boolean await-answer))
    (when ask (desktop-request-notification-permission))
    (when open-settings (desktop-open-notification-settings))
    (if await-answer
      ;; The host owns a real prompt; its callback decides what to persist.
      (public-state)
      (transition! model/notification-settings
                   (true? save)
                   @notification-permission*))))

(defn- show-notification! [payload]
  (when (and (= :granted @notification-permission*)
             (desktop-settings/load-notifications-enabled
              (app-data-dir) (:server @opts*)))
    (when-let [{:keys [title body thread-id identifier]}
               (model/notification-request payload)]
      (desktop-show-notification title body thread-id identifier)))
  (public-state))

(defn- music-command [{:keys [op track-id queue-ids position-ms track]}]
  (when platform/windows?
    (throw (ex-info "Music is not supported on this Runner" {})))
  (if (= "list" op)
    (music/list-tracks (app-data-dir))
    (let [ok? (case op
                "status" true
                "play" (when-let [queue (music/playback-queue (app-data-dir) track-id queue-ids)]
                         (= 1 (desktop-music-play-queue (json/write-str queue))))
                "play-audius" (when-let [resolved (music/audius-track track)]
                                (= 1 (desktop-music-play-queue (json/write-str [resolved]))))
                "play-radio" (when-let [resolved (music/radio-track track-id)]
                               (= 1 (desktop-music-play-queue (json/write-str [resolved]))))
                "pause" (= 1 (desktop-music-control 0 0.0))
                "resume" (= 1 (desktop-music-control 1 0.0))
                "seek" (and (number? position-ms)
                            (= 1 (desktop-music-control 2 (double position-ms))))
                false)]
      (when-not ok?
        (throw (ex-info "Music playback command failed" {})))
      (json/read-str (desktop-music-state) :key-fn keyword))))

(defn- dev-components []
  (when (and (not platform/windows?) (get-in @opts* [:launch :devctl?]))
    (when-let [script (System/getenv "MY_AGENT_DEV_COMPONENTS")]
      ["python3" "-I" script (str (fs/parent (app-data-dir))) version/version])))

(defn- confirm-code! []
  (= 1 (desktop-confirm-extension (if (dev-components)
                                   "从本机签名目录安装代码智能？仅在本机分析代码。"
                                   "下载并安装官方代码智能组件（约 90 MB）？\n\n仅在本机分析代码。"))))

(defn- manage-code! [action]
  (when (and (if (= action :remove)
               (= 1 (desktop-confirm-extension "卸载代码智能组件？源文件不受影响。"))
               (confirm-code!))
             (compare-and-set! component-busy? false true))
    (future
      (try
        (code-worker/manage! (name action))
        (when @alive?* (desktop-show-message "代码智能" (if (= action :remove) "已卸载。" "已安装当前版本。")))
        (catch Throwable _
          (when @alive?* (desktop-show-message "代码智能" "操作失败。请检查更新源、网络和磁盘空间后重试。")))
        (finally (reset! component-busy? false))))))

(defn- embedding-server []
  (let [server @local-server*]
    (when (and (:local? @opts*) (true? (get-in server [:identity :embedding]))) server)))

(defn- manage-embedding! [server action]
  (let [current? #(and @alive?* (not @shutting-down?*) (identical? server (embedding-server)))
        installer (when (= action :install) (dev-components))
        prompt (case action
                 :install (if installer
                            "从本机签名目录安装或更新语义搜索（约 1.32 GB）并启用？索引只在本机建立。"
                            "下载或更新语义搜索组件（约 1.32 GB）并启用？只在本机处理本地内容。")
                 :open "启用已安装的语义搜索组件？将为本地内容建立索引。"
                 :disable "停用语义搜索并保留索引？仍可按原文搜索。"
                 :remove "卸载语义搜索组件并清除向量索引？原文和记忆会保留。")]
    (when (and (current?) (= 1 (desktop-confirm-extension prompt)) (current?)
               (compare-and-set! component-busy? false true))
      (future
        (try
          (loop [command (str "embedding-confirm-" (if installer "disable" (name action)))
                 stage? (some? installer)]
            (when (current?)
              (let [state (:state (local/request! server command))]
                (cond
                  (= "busy" state) (do (Thread/sleep 500) (recur "embedding-status" stage?))
                  (and stage? (= "disabled" state) (current?))
                  (let [child (process/process (conj installer "install" "embedding")
                                               {:in "" :out :string :err :string})]
                    (if (zero? (:exit @child))
                      (recur "embedding-confirm-open" false)
                      (when (current?) (desktop-show-message "本机语义搜索" "本机安装失败。请检查签名、组件版本和磁盘空间。"))))
                  :else
                  (when (current?)
                    (desktop-show-message "本机语义搜索"
                      (case state
                        "ready" "已启用。索引会在后台更新。"
                        "disabled" "已停用。仍可按原文搜索。"
                        "absent" (if (= action :remove) "已卸载。" "请先安装语义搜索组件。")
                        "未能完成操作。请检查更新源、网络和磁盘空间。")))))))
          (catch Throwable _ (when (current?) (desktop-show-message "本机语义搜索" "无法连接本机服务，请稍后重试。")))
          (finally (reset! component-busy? false)))))))

(defn- trust-plugin! [{:keys [id version tools]}]
  (= 1 (desktop-confirm-extension
        (str "信任并启用第三方插件 " id " " version "？\n\n"
             "插件未经官方签名，运行时拥有当前 Windows 用户的完整权限，包括读写文件和联网。仅允许可信来源。\n\n工具："
             (str/join ", " tools)))))

(defn- extensions! []
  (try
    (if (or @component-busy? @definition-job @startup-worker* @server-switch-worker* @shutting-down?*
            (= :installing (get-in @state* [:update :status])))
      (desktop-show-message "组件与插件" "正在处理其他操作，请稍后重试。")
      (let [profile (fs/real-path (profile-root))
            installed? (code-worker/installed?)
            server (embedding-server)
            choices (vec (concat
                          (when (or (dev-components) (and platform/windows? (:channel @opts*)))
                            [[(if installed? "检查并更新代码智能" "安装代码智能…") :install]])
                          (when installed? [["卸载代码智能…" :remove]])
                          (when (and (not server) (get-in @opts* [:launch :devctl?]) (:local? @opts*))
                            [["语义搜索（未配置安装源）" :embedding-setup]])
                          (when server
                            [["安装或更新语义搜索…" :embedding :install]
                             ["启用语义搜索…" :embedding :open]
                             ["停用语义搜索…" :embedding :disable]
                             ["卸载语义搜索…" :embedding :remove]])
                          (when platform/windows? [["从 ZIP 安装第三方插件…" :add]])
                          (when platform/windows? (mapcat (fn [{:keys [id enabled?] :as package}]
                                    [[(str (if enabled? "停用 " "启用 ") id) :toggle package]
                                     [(str "卸载 " id) :delete package]])
                                  (plugin-install/local-packages profile)))))
            index (if (seq choices) (desktop-extension-menu (str/join "\n" (map first choices))) 0)
            [_ action package] (get choices (dec index))]
        (when (and action (= profile (fs/real-path (profile-root))))
          (case action
            :embedding-setup (desktop-show-message "本机语义搜索"
                               "请为开发版配置官方安装源 DESKTOP_SOURCE 和公钥文件 DESKTOP_PUBLIC_KEY，然后重启 Desktop。")
            :embedding (manage-embedding! server package)
            (:install :remove) (manage-code! action)
            (when (case action
                    :add (when-let [path (not-empty (desktop-choose-plugin))]
                           (plugin-install/install-local! profile path trust-plugin!))
                    :toggle (plugin-install/change-local! profile package :toggle
                                                         (if (:enabled? package) (constantly true) trust-plugin!))
                    :delete (plugin-install/change-local! profile package :remove
                                                         #(= 1 (desktop-confirm-extension (str "卸载插件 " (:id %) "？")))))
              (desktop-show-message "组件与插件" "已保存。重启 Desktop 可刷新所有会话的工具列表。"))))))
    (catch Throwable _ (desktop-show-message "组件与插件" "操作失败。请检查 ZIP 格式、插件和工具重名或文件占用。"))))

(defn- definition! [payload]
  (let [generation @identity-generation*
        dirs #(directories/directories (directory-config))
        authorize! (fn []
                     (let [rt @runtime*]
                       (when (= generation @identity-generation*)
                         (workspace-changes/authorized-directory (:runner-id rt) (dirs) (:thread-workdirs rt) payload))))
        allow! (fn [scope]
                 (let [key [generation scope]]
                   (or (contains? @source-grants key)
                       (when (= 1 (desktop-confirm-source scope)) (swap! source-grants conj key) true))))]
    (definitions/navigate! authorize! allow! payload)))

(def command-dispatch
  "One handler per command `commands/actions` declares, keyed by that declaration.

   A click arrives as a name string and becomes a keyword here, so the table and
   the declaration are the same vocabulary: `command-vocabulary-test` holds them
   to each other, and a command with no entry is a command this host does not
   implement."
  {:native-state (fn [_] (public-state))

   :sign-in (fn [_] (sign-in!))

   :ready (fn [_]
            ;; Reloading the local page sends :ready again, but startup owns
            ;; the process lock and must not run again on a document reload.
            (when (and (compare-and-set! ready?* false true)
                       (not (:preview? @opts*)))
              (startup!))
            (public-state))

   :authorize (fn [payload]
                (if-let [verification-uri (:verification-uri payload)]
                  (do
                    (open-browser! verification-uri)
                    (public-state))
                  (authorize!)))

   :copy-authorization-code (fn [payload]
                              (when-not (and (string? (:code payload))
                                             (= 1 (desktop-copy-text (:code payload))))
                                (throw (ex-info "Could not copy authorization code" {})))
                              (public-state))

   :copy-startup-diagnostics (fn [_]
                               (when-not (and @startup-diagnostic*
                                              (= 1 (desktop-copy-text
                                                    (startup-diagnostics/report
                                                     @startup-diagnostic*))))
                                 (throw (ex-info "Could not copy startup diagnosis" {})))
                               (public-state))

   :retry-startup (fn [_]
                    (when (and (:startup-error @state*)
                               (not @local-server*)
                               (stop-runtime-for-account-change! false))
                      (startup!))
                    (public-state))

   :quit-runner (fn [_]
                  (shutdown!)
                  (when (and @alive?* (not (ffi/null? @view*)))
                    (webview-terminate @view*))
                  (public-state))

   :add-directory (fn [_] (add-directory!))

   :directory-menu (fn [payload] (remove-directory! (:directory-id payload)))

   :show-overview (fn [_] (transition! model/show-page :overview))

   :show-settings (fn [_] (transition! model/show-page :settings))

   :open-runner-settings (fn [_]
                           (show-local-settings!)
                           (public-state))

   :save-server-url (fn [payload] (set-server-url! (:server-url payload)))

   :set-locale (fn [payload]
                 (desktop-settings/save-ui-locale! (app-data-dir) (:server @opts*)
                                                   (:locale payload))
                 (public-state))

   :set-diagnostic-logging (fn [payload] (set-diagnostic-logging! (:mode payload)))

   :set-notifications-enabled (fn [payload] (set-notifications-enabled! (:enabled payload)))

   :show-notification (fn [payload] (show-notification! payload))

   :switch-account (fn [_] (switch-account!))

   :select-identity (fn [payload]
                      (select-connection! (:server payload) (:user-id payload) false))

   :add-account (fn [payload]
                  (select-connection! (or (:server payload) (:server @opts*)) nil true))

   :request-account-sign-out (fn [_] (request-account-sign-out!))

   :cancel-account-sign-out (fn [_] (cancel-account-sign-out!))

   :confirm-account-sign-out (fn [_] (confirm-account-sign-out!))

   :open-external-url (fn [payload]
                        (open-browser! (:url payload))
                        (public-state))

   :open-workspace-path (fn [payload]
                          (let [{:keys [path presentation]}
                                (desktop-links/workspace-path (:workdir payload)
                                                              (:target payload))
                                opened? (if (= :reveal presentation)
                                          (= 1 (desktop-reveal-path path))
                                          (= 1 (desktop-open-path path)))]
                            (when-not opened?
                              (throw (ex-info "System could not open the linked path"
                                              {:code :open-path})))
                            (public-state)))

   :read-router-memory (fn [payload]
                         (let [{:keys [runner-id memory-store]} @runtime*]
                           (when-not (and memory-store (= runner-id (:runner-id payload)))
                             (throw (ex-info "Router memory belongs to a different Runner" {})))
                           (memory/preview memory-store (:thread-id payload))))

   :read-workspace-markdown (fn [payload]
                              (desktop-links/read-workspace-markdown
                               (directories/directories (directory-config))
                               (:workdir payload) (:target payload)))

   :read-workspace-epub (fn [payload]
                          (when-not (= :macos platform/desktop-platform)
                            (throw (ex-info "EPUB preview is not supported on this Runner" {})))
                          (desktop-links/read-workspace-epub
                           (directories/directories (directory-config))
                           (:workdir payload) (:target payload)))

   :workspace-music (fn [payload] (music-command payload))

   :chatgpt (fn [payload]
              (let [server @local-server*]
                (when-not (and (:local? @opts*) (get-in server [:identity :chatgpt]))
                  (throw (ex-info "Unavailable" {:code :unsupported-action})))
                (let [command (str "chatgpt " (json/write-str (select-keys payload [:op :id])))
                      {:keys [url] :as reply} (local/request! server command)]
                  (when-not (identical? server @local-server*)
                    (throw (ex-info "Local Server changed" {:code :unsupported-action})))
                  (when (and (= "authorize" (:op payload)) (string? url)
                             (str/starts-with? url "https://auth.openai.com/api/accounts/authorize?"))
                    (open-browser! url))
                  (select-keys reply [:accounts :active :pending :error :enabled :model-count]))))
   :workspace-definition definition!

   :workspace-changes (fn [payload]
                        (let [rt @runtime*]
                          (workspace-changes/review (:runner-id rt)
                                                    (directories/directories (directory-config))
                                                    payload (:thread-workdirs rt))))

   :web-diagnostic (fn [payload]
                     (log/log! :web-diagnostic
                               (model/web-diagnostic payload))
                     (public-state))

   :open-logs (fn [_]
                (desktop-open-log-directory)
                (public-state))

   :update-runner (fn [_]
                    (check-for-updates! :browser)
                    (public-state))

   :set-auto-updates (fn [{:keys [enabled]}]
                       (locking identity-gate
                         (desktop-settings/save-auto-updates! (app-data-dir) (:server @opts*) enabled)
                         (swap! opts* assoc :auto-updates? (true? enabled)))
                       (when (and (true? enabled) (not= :downloaded (get-in @state* [:update :status])))
                         (check-for-updates! :automatic))
                       (public-state))

   :check-for-updates (fn [_]
                        (check-for-updates! :manual)
                        (public-state))

   :download-update (fn [_]
                      (download-update!)
                      (public-state))

   :cancel-download (fn [_]
                      (cancel-download!)
                      (public-state))

   :discard-update (fn [_]
                     (when (or (not (:launch @opts*)) (= :downloaded (get-in @state* [:update :status])))
                       (discard-update!))
                     (public-state))

   :install-update (fn [_]
                     (when (= :downloaded (get-in @state* [:update :status]))
                       (if-let [channel (:channel @opts*)] (install-desktop! channel) (install-update!)))
                     (public-state))})

(defn- test-report-command
  "The native build test's own probe: it prints what it saw and answers state.

   `__test-report` is not a UI command, so `commands/actions` does not declare
   it; a release Runner refuses it."
  [payload]
  (if (:test? @opts*)
    (let [bin (get-in (bundled-process-config) [:tool-env-options :path-prefix])
          report (cond-> (assoc payload :runtime-idle (and (nil? @runtime*)
                                                          (nil? @lock*)
                                                          (nil? @connection*)))
                   bin (assoc :bundled-tools {:rg (some-> (fs/which "rg.exe" {:paths [bin]}) str)}))]
      (println (str "[desktop-test] " (json/write-str report)))
      (flush)
      (public-state))
    (throw (ex-info "Unsupported native Runner action" {}))))

(def ^:private test-report-action "__test-report")

(defn- handle-command [{:keys [action payload settingsKey]}]
  ;; Only the bundled settings document can select the built-in Server.
  (when (and (or (= action "chatgpt") (and (= action "save-server-url") (= "local" (:server-url payload))))
             (not= settings-key settingsKey))
    (throw (ex-info "Open Desktop settings first" {:code :unsupported-action})))
  (when (or (and (or (= "set-auto-updates" action)
                     (and (:launch @opts*) (contains? #{"update-runner" "check-for-updates" "download-update"
                                                       "install-update" "discard-update" "cancel-download"} action)))
                 (not (and (:channel @opts*) (= settings-key settingsKey))))
            (and (:local? @opts*) (contains? #{"request-account-sign-out" "confirm-account-sign-out"} action)))
    (throw (ex-info "Unavailable in Desktop" {:code :unsupported-action})))
  (when-not (and (= "workspace-music" action) (= "status" (:op payload)))
    (log/log! :desktop-action {:action action}))
  (if (= test-report-action action)
    (test-report-command payload)
    (if-let [handler (some-> (state/action-key action) command-dispatch)]
      (handler payload)
      ;; The name is kept: a UI that sends a name nothing declares is the one
      ;; thing this error has to say.
      (throw (ex-info (str "Unsupported native Runner action: " action)
                      {:code :unsupported-action :action action})))))

(defn- loggable-action
  "One command name fit for the log, or `unknown` for a name the log refuses.

   The action is what makes a failed command diagnosable, but it is untrusted
   input, so it passes the same bounded-text rule every logged value does."
  [action]
  (if (and (string? action)
           (<= (count action) 128)
           (re-matches #"[A-Za-z0-9._:$-]+" action))
    action
    "unknown"))

(defn- bind-command! [w]
  (let [callback
        (ffi/foreign-callable
         (fn [id request-json _]
           (let [request (try (first (json/read-str request-json :key-fn keyword))
                              (catch Throwable _ nil))]
             (try
               (cond
                 (= "chatgpt" (:action request))
                 (future
                   (let [reply (try (json/write-str (handle-command request))
                                    (catch Throwable _ "{\"error\":\"unavailable\"}"))]
                     (when @alive?* (webview-return w id 0 reply))))
                 (= "workspace-definition" (:action request))
                 (let [job (get-in request [:payload :job])]
                   (cond
                     (get-in request [:payload :cancel])
                     (do (when (and job (= @definition-job job)) (code-worker/stop!))
                         (webview-return w id 0 "{}"))
                     (and (string? job) (compare-and-set! definition-job nil job))
                     (future
                       (let [reply (try (json/write-str (handle-command request))
                                        (catch Throwable _ "{\"status\":\"unavailable\"}"))]
                         (reset! definition-job nil)
                         (when @alive?* (webview-return w id 0 reply))))
                     :else (webview-return w id 0 "{\"status\":\"unavailable\"}")))
                 :else (webview-return w id 0 (json/write-str (handle-command request))))
               (catch Throwable error
                 ;; Native errors may contain paths or transport details, so the
                 ;; browser boundary stays generic; the action and its code are
                 ;; what make the failure diagnosable from the local log.
                 (log/log! :desktop-action-failed
                           (merge {:action (loggable-action (:action request))}
                                  (log/error-fields error)))
                 (webview-return w id 1 (json/write-str "Native Runner action failed"))))))
         [:string :string :pointer] :void :collect-safe)]
    (swap! retained-callbacks* conj callback dispatch-callback navigate-callback)
    (webview-bind w "nativeCommand" callback ffi/null)))

(defn- bind-music! [w]
  (let [callback (ffi/foreign-callable
                  (fn [state-json]
                    (when @alive?*
                      (webview-eval w (str "window.__applyMusicPlayback&&window.__applyMusicPlayback("
                                           state-json ");"))))
                  [:string] :void :collect-safe)]
    (swap! retained-callbacks* conj callback)
    (desktop-music-set-state-callback callback)))

(defn- document []
  (let [assets (assets-directory)
        css (slurp (str (fs/path assets "runner-ui.css")))
        javascript (-> (slurp (str (fs/path assets "runner-ui.js")))
                       (str/replace "</script" "<\\/script"))]
    (str "<!doctype html><html><head><meta charset=\"utf-8\">"
         "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
         "<style>html,body,#app{width:100%;height:100%;margin:0}body{overflow:hidden;background:#ebe3d3}"
         ".runner-ui{width:100%;height:100%;min-height:0;border:0;box-shadow:none}</style><style>" css "</style></head>"
         "<body><div id=\"app\"></div><script>"
         (when (:launch @opts*) (str "window.desktopSettingsKey=" (json/write-str settings-key) ";"))
         javascript "</script>"
         (when (:test? @opts*)
           (str "<script>(async()=>{try{"
                "let s=await nativeCommand({action:'native-state'});"
                "if(!s.version)throw Error('missing native state');"
                "await nativeCommand({action:'copy-authorization-code',payload:{code:'Runner 中文 bridge'}});"
                "await nativeCommand({action:'sign-in'});await nativeCommand({action:'authorize'});"
                "await nativeCommand({action:'save-server-url',payload:{'server-url':'http://127.0.0.1:9'}});"
                "for(let i=0;i<100;i++){s=await nativeCommand({action:'native-state'});"
                "if(s.settings.status==='saved')break;await new Promise(r=>setTimeout(r,10));}"
                "if(s.settings.status!=='saved')throw Error('preview settings did not save');"
                "s=await nativeCommand({action:'set-diagnostic-logging',payload:{mode:'detailed'}});"
                "if(s.settings['diagnostic-logging']!=='detailed')throw Error('diagnostic logging did not save');"
                "await nativeCommand({action:'show-settings'});"
                "await new Promise(r=>setTimeout(r,0));await new Promise(r=>setTimeout(r,0));"
                "if(!document.querySelector('#app').children.length)throw Error('UI did not render');"
                "await nativeCommand({action:'__test-report',payload:{bridge:true,rendered:true}});"
                "}catch(e){await nativeCommand({action:'__test-report',payload:{error:String(e)}})}})();</script>"))
         "</body></html>")))

(defn- cancel-worker! [worker*]
  (let [[worker _] (swap-vals! worker* (constantly nil))]
    (when (future? worker) (future-cancel worker))))

(defn- shutdown! []
  (when (compare-and-set! shutting-down?* false true)
    (code-worker/stop!)
    (swap! identity-generation* inc)
    (login-flow/cancel! login*)
    (cancel-worker! startup-worker*)
    (cancel-worker! server-switch-worker*)
    (cancel-worker! update-timer*)
    (cancel-worker! update-worker*)
    (cancel-download!)
    (locking identity-gate
      (when-let [connection @connection*]
        (transport/stop! connection)
        (reset! connection* nil))
      (when-let [rt @runtime*]
        (runtime/stop! rt)
        (reset! runtime* nil))
      (stop-local!)
      (when-let [process-lock @lock*]
        (locks/release! process-lock)
        (reset! lock* nil)))))

(defn- options [args]
  (loop [args args
         opts {:app-data-dir (platform/desktop-data-dir)}]
    (if-let [arg (first args)]
      (cond
        (= "--preview" arg)
        (recur (next args) (assoc opts :preview? true))

        ({"--data-dir" :app-data-dir "--server" :server} arg)
        (let [key ({"--data-dir" :app-data-dir "--server" :server} arg)]
          (if-let [value (second args)]
            (recur (nnext args) (cond-> (assoc opts key value)
                                  (= key :server) (assoc :server-explicit? true)))
            (throw (ex-info "Option requires a value" {:option arg}))))

        :else
        (throw (ex-info "Usage: [--server URL] [--data-dir DIR] [--preview]" {})))
      (let [server (if (:server-explicit? opts)
                     (credentials/server-url (:server opts))
                     (desktop-settings/load-server (:app-data-dir opts) (:server opts)))
            launch (when-not (:preview? opts)
                     (or (some-> (packaged-resources) local/packaged-launch)
                         (local/development-launch)))
            local? (and launch (not (:server-explicit? opts))
                        (desktop-settings/local-selected? (:app-data-dir opts) server))
            settings (desktop-settings/load-settings (:app-data-dir opts) server)
            channel (when launch
                      (some-> (packaged-resources) (desktop-update/channel (:app-data-dir opts))))]
        (-> (options-for-server (assoc opts :launch launch :server server) (if local? "local" server))
            (assoc :diagnostic-logging (:diagnostic-logging settings) :channel channel
                   :auto-updates? (not (false? (:auto-updates? settings)))))))))

(defn run! [opts]
  (log/set-level! (or (:diagnostic-logging opts) :standard))
  (let [pending (when-not (or (:launch opts) (:preview? opts)) (update-download/pending (:app-data-dir opts)))
        w (webview-create 0 ffi/null)]
    (when (ffi/null? w)
      (throw (ex-info "WebView initialization failed" {})))
    (reset! opts* opts)
    (reset! state*
            (cond-> (model/initial-state
                     {:device-name (not-empty (desktop-computer-name))
                      :platform platform/desktop-platform
                      :version version/version
                      :server (:server opts)
                      :diagnostic-logging (or (:diagnostic-logging opts) :standard)
                      :directories (current-directories)})
              (not (:preview? opts)) (model/show-page :settings)
              (:preview? opts) (model/connection-state :connected)
              ;; The relaunched build may start before the helper deletes its ZIP.
              (= 1 (update-check/compare-versions (:version pending) version/version))
              (model/update-downloaded pending)))
    (reset! view* w)
    (reset! alive?* true)
    (reset! ready?* false)
    (reset! shutting-down?* false)
    (reset! notification-permission* :unavailable)
    (reset! notification-enable-requested?* false)
    (bind-command! w)
    (webview-set-title w "My Agent Runner")
    (webview-set-size w 1040 760 0)
    (desktop-set-main-window (webview-get-window w))
    (desktop-notifications-init notification-permission-callback
                                notification-activation-callback)
    (when-not platform/windows?
      (bind-music! w)
      ;; The browser-controller handle resolves to WKWebView on macOS. Keep
      ;; webview's delegate behind our dialog fallback.
      (desktop-install-webview-dialogs
       (webview-get-native-handle w webview-native-handle-browser-controller))
      ;; WebKit answers Backspace with a history step of its own, so the web
      ;; surface would otherwise jump to whatever document is behind it. Installed
      ;; before the first document loads so the guard covers every page.
      (desktop-install-backspace-guard
       (webview-get-native-handle w webview-native-handle-browser-controller)))
    (webview-set-html w (document))
    (let [open-callback (ffi/foreign-callable
                         (fn []
                           (desktop-show-main-window)
                           (when-let [path (not-empty (desktop-take-backup))]
                             (open-backup! path))) [] :void :collect-safe)
          quit-callback (ffi/foreign-callable
                         (fn []
                           (shutdown!)
                           (webview-terminate w))
                         [] :void :collect-safe)
          hook (Thread. shutdown!)]
      (swap! retained-callbacks* into [open-callback quit-callback])
      (when-not (zero? (desktop-tray-init open-callback quit-callback))
        (throw (ex-info "Desktop tray initialization failed" {})))
      (when (:launch @opts*)
        (when-let [script (or (dev-components) (and platform/windows? (get-in @opts* [:channel :script])))]
          (code-worker/configure! script (app-data-dir) confirm-code!))
        (let [callback (ffi/foreign-callable extensions! [] :void :collect-safe)]
          (swap! retained-callbacks* conj callback)
          (if (or platform/windows? (dev-components))
            (desktop-set-extensions callback)
            (add-watch local-server* ::extensions
                       (fn [_ _ _ server]
                         (desktop-set-extensions
                           (if (or (embedding-server)
                                   (and server (:local? @opts*) (get-in @opts* [:launch :devctl?])))
                             callback ffi/null)))))))
      (.addShutdownHook (Runtime/getRuntime) hook)
      (reset! shutdown-hook* hook)
      (try
        (webview-run w)
        (finally
          (reset! alive?* false)
          (when-not platform/windows?
            (remove-watch local-server* ::extensions)
            (desktop-music-set-state-callback ffi/null))
          (shutdown!)
          (when-let [registered @shutdown-hook*]
            (try (.removeShutdownHook (Runtime/getRuntime) registered)
                 (catch Throwable _))
            (reset! shutdown-hook* nil))
          (desktop-tray-dispose)
          (webview-destroy w)
          (reset! view* ffi/null)
          (reset! pending-notification-thread* nil)
          (reset! notification-enable-requested?* false)
          (reset! retained-callbacks* []))))))

(defn- probe-update! [resources dir]
  ;; Only the helper creates this disposable profile. Never select a saved
  ;; account, dispatch tools, register notifications or open a WebView here.
  (when-not (and (fs/regular-file? (fs/path dir "desktop-update-probe.marker"))
                 (not (fs/exists? (fs/path dir "settings.json"))))
    (throw (ex-info "Expected an isolated update probe directory" {})))
  (let [root (fs/path dir "local")
        server (local/start! (assoc (local/packaged-launch resources) :probe? true) (fs/path root "server"))
        identity (:identity server)]
    (try
      (doseq [path ["/health" "/" "/js/my-agent-web-rf2/main.js" "/styles/my-agent-stylex.js"]]
        (let [res (http/get (str (:server identity) path)
                            {:follow-redirects false :conn-timeout 3000 :socket-timeout 5000 :as :stream})]
          (with-open [body (:body res)]
            (when-not (and (= 200 (:status res)) (not= -1 (.read body)))
              (throw (ex-info "Desktop resource unavailable" {:path path}))))))
      (let [rt (runtime/start! {:data-dir (str (fs/path root "probe-runtime"))
                                :process-lock (locks/acquire! (fs/path dir "probe.lock") false)
                                :device-name "Desktop update probe" :server (:server identity)
                                :runner-id (:runner_id identity)})]
        (try
          (runtime/quiesce-if-idle! rt)
          (let [connected (promise)
                conn (transport/start! rt identity {:on-state #(when (= :connected %) (deliver connected true))})]
            (try
              (when-not (deref connected 15000 false)
                (throw (ex-info "Update probe could not connect" {})))
              (finally (transport/stop! conn))))
          (finally (runtime/stop! rt))))
      (finally (local/stop! server)))))

(defn -main [& args]
  (if (= ["--mcp-shim"] args)
    (mcp-bridge/run-stdio!)
    (try
    (let [resources (packaged-resources)]
      (when (and platform/windows? resources (fs/exists? (fs/path (str (fs/parent resources) ".desktop-update") "pending.json")))
        (throw (ex-info "Desktop update interrupted; recover before opening user data" {})))
      (if (and resources (= 3 (count args)) (= "--data-dir" (first args))
               (= "--desktop-update-probe" (last args)))
        (probe-update! resources (second args))
        (let [import? (and (= "--import" (first args)) (= 2 (count args)))
              path (when import? (second args))
              opts (options (when-not import? args))
              test? (and (:preview? opts) (= "1" (System/getenv "MY_AGENT_RUNNER_TEST")))]
          (when-not (and platform/windows? path (= 1 (desktop-forward-backup path)))
            (reset! pending-backup* path)
            (when platform/windows? (desktop-initialize (if test? 1 0)))
            (run! (assoc opts :test? test?))))))
    (catch Throwable error
      (binding [*out* *err*]
        (println (ex-message error))
        (flush))
      (System/exit 1))
    (finally
      (shutdown-agents)))))
