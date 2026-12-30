(ns com.zihao.my-agent-web.rf2.playbook
  (:require
   [clojure.string :as str]
   [com.zihao.agent-model.interface.provider-presets :as provider-presets]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-runner-state.interface :as runner-state]
   [com.zihao.my-agent-runner-ui.interface.playbook :as desktop-playbook]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.runtime.web-update :as web-update]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.model :as admin-thread-index-model]
   [com.zihao.my-agent-web.rf2.ui.appearance.view :as appearance-view]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.view :as admin-thread-index]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as admin-threads-model]
   [com.zihao.my-agent-web.rf2.ui.admin-threads.view :as admin-threads]
   [com.zihao.my-agent-web.rf2.ui.admin.view :as admin]
   [com.zihao.my-agent-web.rf2.ui.agent-config.view :as agent-config]
   [com.zihao.my-agent-web.rf2.ui.agents.model :as agents-model]
   [com.zihao.my-agent-web.rf2.ui.agents.scenes :as agents-scenes]
   [com.zihao.my-agent-web.rf2.ui.plugins.scenes :as plugins-scenes]
   [com.zihao.my-agent-web.rf2.ui.command-panel :as command-panel]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.details.view :as details]
   [com.zihao.my-agent-web.rf2.ui.items.scenes :as items-scenes]
   [com.zihao.my-agent-web.rf2.ui.triggers.scenes :as triggers-scenes]
   [com.zihao.my-agent-web.rf2.ui.kernel.view :as kernel]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.view :as error-dialog]
   [com.zihao.my-agent-classic-ui.interface :as classic]
   [com.zihao.my-agent-graphite-ui.interface :as graphite]
   [com.zihao.my-agent-minimal-ui.interface :as minimal]
   [com.zihao.my-agent-classic-ui.interface.playbook :as agent-playbook]
   [com.zihao.my-agent-graphite-ui.interface.playbook :as graphite-playbook]
   [com.zihao.my-agent-minimal-ui.interface.playbook :as minimal-playbook]
   [com.zihao.my-agent-web.rf2.view :as shell-view]
   [com.zihao.my-agent-web.rf2.ui.knowledge.view :as knowledge]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.scenes :as knowledge-graph-scenes]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.scenes :as learning-machine-scenes]
   [com.zihao.my-agent-web.rf2.ui.math-scenes :as math-scenes]
   [com.zihao.my-agent-web.rf2.ui.server-account.model :as account-model]
   [com.zihao.my-agent-web.rf2.ui.server-account.view :as account]
   [com.zihao.my-agent-web.rf2.ui.providers.custom-model :as custom-model]
   [com.zihao.my-agent-web.rf2.ui.providers.view :as providers]
   [com.zihao.my-agent-web.rf2.ui.settings.model :as settings-model]
   [com.zihao.my-agent-web.rf2.ui.settings.view :as settings]
   [com.zihao.my-agent-web.rf2.ui.spaces.scenes :as spaces-scenes]
   [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
   [com.zihao.my-agent-web.rf2.ui.thread-collaboration.scenes :as collaboration-scenes]
   [com.zihao.my-agent-web.rf2.ui.token-input-scene :as token-input-scene]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model :as model]
   [com.zihao.my-agent-web.rf2.ui.thread-list.view :as threads]
   [com.zihao.my-agent-web.rf2.ui.workspace.scenes :as workspace-scenes]
   [com.zihao.re-frame-playbook.interface :as pb]
   [com.zihao.my-agent-web.rf2.ui.controls :as controls]
   [com.zihao.design-system.interface.controls :as primitives]
   [reagent.core :as r]
   [re-frame.core :as rf]))

(def runner-scene-id ::runner)
(def auth-scene-id ::auth)
(def admin-scene-id ::admin)
(def admin-thread-index-scene-id ::admin-thread-index)
(def admin-threads-scene-id ::admin-threads)
(def admin-threads-scene-init-id ::init-admin-threads-scene)
(def agent-config-scene-id ::agent-config)
(def providers-scene-id ::providers)
(def settings-scene-id ::settings)
(def settings-workspace-scene-id ::settings-workspace)
(def notifications-scene-id ::notifications)
(def appearance-settings-workspace-scene-id ::appearance-settings-workspace)
(def knowledge-settings-scene-id ::knowledge-settings)
(def knowledge-extract-control-scene-id ::knowledge-extract-control)
(def conversation-scene-id ::conversation)
(def conversation-diff-scene-id ::conversation-diff)
(def thread-selector-scene-id ::thread-selector)
(def thread-selector-scene-init-id ::init-thread-selector-scene)
(def thread-title-scene-id ::thread-title)
(def details-scene-id ::details)
(def error-dialog-scene-id ::error-dialog)
(def error-dialog-scene-init-id ::init-error-dialog-scene)
(def design-system-tool-id ::design-system)

(def kernel-profile-scene-id ::kernel-profile)

(rf/reg-view* kernel-profile-scene-id
 (fn [{:keys [value]}]
   (r/with-let [value* (r/atom (or value "tools"))]
     [ds/theme
      [kernel/profile-selector {:value @value* :on-change #(reset! value* %)}]])))

(def kernel-scene-id ::kernel)

(def compaction-scene-id ::compaction)
(rf/reg-view* compaction-scene-id
 (fn [props]
   [ds/theme
    [:div {:style {:width "100%" :max-width (if (:narrow? props) "360px" "100%")}}
     [controls/context-compaction props]]]))

(rf/reg-view* kernel-scene-id
 (fn [props]
   (r/with-let [state* (r/atom props)]
     [ds/theme
      [controls/kernel-status
       (assoc @state*
              :on-restart #(swap! state* assoc
                                 :status-label "Restart requested"
                                 :tone :warning
                                 :notice-text "Kernel memory was discarded. The next evaluation starts a fresh kernel."
                                 :kernel-id nil))]])))


(defn- preview-theme [system child]
  (r/with-let [choices (r/atom {})]
    [ds/theme {:design-system system
               :selections (get @choices system)
               :on-variant #(swap! choices assoc-in [system %1] %2)} child]))

(defn- design-system-workspace []
  (r/with-let [selected (r/atom :classic)]
    [preview-theme @selected
     [:div {:data-tool "design-system"}
      [appearance-view/settings-panel {:design-system @selected}
       #(reset! selected %) (i18n/translator :zh)]
      [controls/design-system-preview]]]))

(rf/reg-view* design-system-tool-id
 (fn [_]
   [design-system-workspace]))

(rf/reg-event
 thread-selector-scene-init-id
 (fn [_ [_ state]] {:db state}))

(rf/reg-event
 error-dialog-scene-init-id
 (fn [_ [_ intent error]]
   {:db (chat-surface/mark-failed {} intent error 1)}))

(rf/reg-event
 admin-threads-scene-init-id
 (fn [_ [_ state]] {:db (assoc-in {} admin-threads-model/state-path state)}))

(def diff-demo-old
  (str/join "\n" (map #(str "line " %) (range 1 81))))

(def diff-demo-new
  (str/join "\n" (map #(if (= % 40) "line forty changed" (str "line " %))
                       (range 1 81))))

(defn- demo-diff-item
  [step-id]
  {:type :tool
   :tool "edit"
   :step-id step-id
   :arg {:filePath "src/greeting.clj"}
   :status :completed
   :ui-diff {:available? true
             :old diff-demo-old
             :new diff-demo-new}})

(def plain-diff-item (demo-diff-item "plain-diff"))
(def difftastic-diff-item (demo-diff-item "difftastic-diff"))

(defn- demo-review-line
  [line-number changed? difftastic?]
  (let [old-text (str "line " line-number)
        new-text (if changed? "line forty changed" old-text)]
    {:kind :line
     :changed? changed?
     :left-line-number line-number
     :right-line-number line-number
     :left (cond-> [{:text (str line-number " ") :role :line-number}]
             (and changed? difftastic?) (conj {:text "line "}
                                              {:text (str line-number) :role :remove})
             (not (and changed? difftastic?)) (conj {:text old-text
                                                     :role (when changed? :remove)}))
     :right (cond-> [{:text (str line-number " ") :role :line-number}]
              (and changed? difftastic?) (conj {:text "line "}
                                               {:text "forty changed" :role :add})
              (not (and changed? difftastic?)) (conj {:text new-text
                                                      :role (when changed? :add)}))}))

(defn- demo-review-model
  [renderer]
  (let [difftastic? (= :difftastic renderer)]
    (cond-> {:version 2
             :renderer renderer
             :rows (vec (concat
                         [{:kind :gap :id "gap-1-36" :leading? true
                           :left-start 1 :right-start 1 :left-count 36 :right-count 36}]
                         (map #(demo-review-line % false difftastic?) (range 37 40))
                         [(demo-review-line 40 true difftastic?)]
                         (map #(demo-review-line % false difftastic?) (range 41 44))
                         [{:kind :gap :id "gap-44-37" :trailing? true
                           :left-start 44 :right-start 44 :left-count 37 :right-count 37}]))}
      difftastic? (assoc :header [{:text "src/greeting.clj" :role :meta}]))))

(def plain-render-model (demo-review-model :plain))
(def difftastic-render-model (demo-review-model :difftastic))

(def difftastic-request-key
  (chat-surface/conversation-diff-request-key "thread-difftastic-diff"
                                              difftastic-diff-item))

(defn- runner-scene-state
  [props]
  (let [modal (merge (get-in props [:ui :new-thread-modal])
                     (:new-thread-modal props))
        runtimes (:runtimes props)]
    (cond-> (-> (select-keys props [:split-server? :runners :model-options :workdirs :space-directory :rf2/native-host])
                (assoc-in [:ui :new-thread-modal] modal))
      (:directory props) (-> (assoc :server-session {:status :authenticated}
                                    :rf2/host (cond-> {:kind :missionary :capabilities #{:agent-directory}}
                                                runtimes (assoc :runtimes runtimes)))
                             (assoc-in agents-model/directory-path (:directory props)))
      (:agent-presets props) (assoc-in [:ui :agent-presets] (:agent-presets props)))))

(defn- runner-scene-event
  [state [event-id value machine]]
  (case event-id
    :com.zihao.my-agent-web.rf2.ui.agents.event/load
    (assoc-in state agents-model/directory-path agents-scenes/directory-fixture)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-runtime
    (model/set-new-thread-runtime state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-preset
    (assoc-in state [:ui :new-thread-modal :preset-id] value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-runtime-model
    (model/set-new-thread-runtime-model state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-runtime-thought-level
    (model/set-new-thread-runtime-thought-level state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-bot
    (model/set-new-thread-bot state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-environment
    (model/set-new-thread-environment state value machine)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-agent
    (model/set-new-thread-agent state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-workflow
    (model/set-new-thread-workflow state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-execution-profile
    (model/set-new-thread-execution-profile state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-model
    (model/set-new-thread-model state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-reasoning-effort
    (model/set-new-thread-reasoning-effort state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-runner
    (model/set-new-thread-runner state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/set-new-thread-workdir
    (model/set-new-thread-workdir state value)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/add-local-folder
    (model/begin-add-local-folder state)
    :com.zihao.my-agent-web.rf2.ui.thread-list.event/close-new-thread-modal
    (model/close-new-thread-modal state)
    state))

(defn- reopen-new-thread-dialog
  "Scene-local reopen control, so the Playbook keeps a reachable dismissal run."
  [state]
  (assoc-in state [:ui :new-thread-modal :open?] true))

(rf/reg-view* runner-scene-id
 (fn [props]
   (r/with-let [state* (r/atom (runner-scene-state props))]
     (let [state @state*
           render-model (assoc (model/build-render-model state)
                               :runner-picker-open? (:runner-picker-open? props)
                               :dispatch #(swap! state* runner-scene-event %))]
       [ds/theme (:preview-theme props)
        (if (:open? (:new-thread-modal render-model))
          [threads/render-new-thread-modal (i18n/translator (or (:locale props) :zh)) render-model]
          [:div (sx/merge-attrs
                 {:data-region "new-thread-dismissed"}
                 :previewRow)
           [primitives/button
            {:label ((i18n/translator (or (:locale props) :zh)) :thread/new-title)
             :on-click #(swap! state* reopen-new-thread-dialog)}]])]))))
(rf/reg-view* auth-scene-id
 (fn [{:keys [session native-state ui-state] :as props}]
   [ds/theme
    [account/gate-view
     (merge (account-model/gate-model {:session session
                                       :native-state native-state
                                       :ui-state ui-state})
            {:return-to "/"}
            props)
     (i18n/translator :zh)
     (fn [_email])]]))
(rf/reg-view* admin-scene-id
 (fn [{:keys [preview-theme] :as props}]
   [ds/theme preview-theme
    [:div {:inert true}
     [admin/render (merge {:locale :zh
                           :account-created! (fn [_])
                           :account-changed! (fn [_])
                           :provider-changed! (fn [_ _])
                           :reload! (fn [])}
                          props)]]]))
(rf/reg-view* admin-thread-index-scene-id
 (fn [props]
   [ds/theme (:preview-theme props)
    [:div {:inert true}
     [admin-thread-index/render (assoc props :locale :zh :navigate! (fn [_]))]]]))
(rf/reg-view* admin-threads-scene-id
 (fn [props]
   [ds/theme (:preview-theme props) [admin-threads/render props]]))
(rf/reg-view* agent-config-scene-id
 (fn [props]
   [ds/theme
    [:div {:inert true}
     [agent-config/settings-content (assoc props :locale :zh)]]]))
(rf/reg-view* providers-scene-id
 (fn [props]
   [ds/theme [providers/interactive-settings (assoc props :preview? true)]]))
(rf/reg-view* settings-scene-id
 (fn [props]
   [ds/theme (:preview-theme props) [settings/settings-panel props
              {:on-enter-to-send (fn [_])}
              (i18n/translator :zh)]]))
(rf/reg-view* settings-workspace-scene-id
 (fn [{:keys [section-id preview-theme] :as props}]
   [ds/theme preview-theme [settings/settings-shell
              (assoc props :dispatch (:dispatch (rf/capture-frame))) section-id :zh]]))

(def settings-search-scene-id ::settings-search)

(rf/reg-view* settings-search-scene-id
 (fn [{:keys [preview-theme]}]
   (r/with-let [location* (r/atom (route/route-state "/settings"))
                locale* (r/atom :zh)]
     (let [{:keys [settings-section-id query]} @location*
           model (settings-model/render-model
                  {:rf2/host {:capabilities #{:account-preferences}}})]
       [ds/theme preview-theme
        [settings/settings-shell
         (assoc model :focus-target (:focus query)
                :dispatch (fn [[event locale]]
                            (when (= event (first (i18n/set-locale-event locale)))
                              (reset! locale* (keyword locale))))
                :on-search-destination #(reset! location* (route/route-state %)))
         settings-section-id @locale*]]))))

(rf/reg-view* notifications-scene-id
 (fn [{:keys [enabled? permission fail? preview-theme]}]
   (r/with-let [settings* (r/atom {:notifications-enabled? enabled?
                                 :notification-permission permission})]
     [ds/theme preview-theme
      [ds/settings-preview
       {:content [settings/notification-section
        (i18n/translator :zh) @settings*
        (fn [enabled]
          (if fail?
            (js/Promise.reject (js/Error. "Preview save failure"))
            (js/Promise.
             (fn [resolve _reject]
               (js/setTimeout
                (fn []
                  (swap! settings* assoc :notifications-enabled? enabled)
                  (resolve nil)) 300)))))]}]])))
(rf/reg-view* knowledge-settings-scene-id
 (fn [props]
   (r/with-let [draft* (r/atom (select-keys props [:extractor :auditor]))]
     [ds/theme
      [knowledge/settings-content (merge props @draft*
                                         {:import? true
                                          :on-extractor #(swap! draft* assoc :extractor %)
                                          :on-auditor #(swap! draft* assoc :auditor %)
                                          :on-save (fn [])
                                          :on-file (fn [_])
                                          :on-import (fn [])})]])))
(rf/reg-view* knowledge-extract-control-scene-id
 (fn [props]
   [ds/theme
    [:div {:inert true}
     [knowledge/extract-control-content (merge {:thread-id "thread-learning"
                                                :on-extract (fn [])}
                                               props)]]]))

(defn- appearance-preview [{:keys [design-system] :as props}]
  (r/with-let [selected (r/atom design-system)]
    [preview-theme @selected
     [settings/settings-shell
      (assoc props :design-system @selected
             :dispatch (fn [[_ field value]]
                         (when (= field :design-system) (reset! selected value))))
      :settings/appearance :en]]))

(rf/reg-view* appearance-settings-workspace-scene-id
 (fn [props]
   ^{:key (select-keys props [:design-system :pending? :error])} [appearance-preview props]))

(rf/reg-view* conversation-scene-id
 (fn [props]
   (r/with-let [sections* (r/atom (or (:collapsed-tool-sections props) #{}))
                seed* (r/atom (:collapsed-tool-sections props))]
     ;; A Scene may state which sections start open. The stage reuses this view
     ;; across a module's states, so the seed has to follow the props: otherwise
     ;; a second state inherits the first one's toggles and a deterministic Scene
     ;; silently shows the wrong disclosure state. The guard makes it converge in
     ;; one re-render, and a person's own toggles survive until the props change.
     (when (not= (:collapsed-tool-sections props) @seed*)
       (reset! seed* (:collapsed-tool-sections props))
       (reset! sections* (or (:collapsed-tool-sections props) #{})))
     [ds/theme (:preview-theme props)
      [:div {:style {:height "680px" :min-height 0 :width "100%"}}
       [ds/conversation-render
        (cond-> (assoc props
                       :collapsed-tool-sections @sections*
                       ;; Failed Rounds render the host's localized copy, so a
                       ;; Scene shows what the product shows.
                       :t (i18n/translator :en)
                       :known-message? i18n/known-message?
                       :dispatch (fn [[event-id section-key]]
                                   (when (= event-id :com.zihao.agent-rf2-chat-surface.ui.conversation.event/toggle-tool-section-requested)
                                     (swap! sections* #(if (contains? % section-key)
                                                         (disj % section-key)
                                                         (conj % section-key))))))
          (:error props) (assoc :on-retry (fn [] nil)))]]])))

(def thread-collaboration-scene-id ::thread-collaboration)

(def ^:private thread-peeks
  "The peek snapshots a real panel reads from its subscription, written out so the
   Playbook shows the same card the product shows."
  {"parser-scan" {:thread-id "child-1"
                  :title "Parser Scan"
                  :state "waiting"
                  :metadata {:created-at 1730000000000 :updated-at 1730000400000
                             :model "Kimi K2" :agent "Normal" :runner "runner-mac" :folder "synapse"}
                  :tags [{:id "t1" :name "parser" :color :green}]}})

(defn- thread-peeks-with-attention
  "The same snapshots, each carrying the dot the Thread list would paint for it.
   A chip reads its Thread's state from here, so a Scene states it once."
  [attention]
  (into {} (map (fn [[handle snapshot]] [handle (assoc snapshot :attention attention)]))
        thread-peeks))

(rf/reg-view* thread-collaboration-scene-id
 (fn [props]
   (r/with-let [opened* (r/atom nil)
                peek-host (case (get-in props [:preview-theme :design-system])
                            :minimal (minimal/thread-peek-host)
                            :graphite (graphite/thread-peek-host)
                            (classic/thread-peek-host))]
     [ds/theme (:preview-theme props)
      [:div {:style {:display "flex" :flex-direction "column" :gap "12px" :width "100%"}}
       [:div {:style {:height "560px" :min-height 0 :width "100%"}}
        [ds/conversation-render
         (assoc props
                ;; A Scene may state which sections start open, so a state can
                ;; show what a row folds away; otherwise every detail is closed.
                :collapsed-tool-sections (or (:collapsed-tool-sections props) #{})
                :t (i18n/translator (or (:locale props) :en))
                :copy {:tool-event-sent (i18n/tr (or (:locale props) :en) :conversation/tool-event-sent)}
                :known-message? i18n/known-message?
                :thread-peeks (merge thread-peeks (:thread-peeks props))
                ;; The chip is a reference, so opening is the host's intent; this
                ;; preview only has to show that the click landed somewhere, and
                ;; with which landing target.
                :on-open-thread (fn [reference] (reset! opened* reference))
                :on-thread-peek (:on-enter peek-host)
                :on-thread-peek-leave (:on-leave peek-host)
                :thread-peek-layer ((:layer peek-host)
                                    {:on-dismiss (:on-dismiss peek-host)}))]]
       [:div {:style {:font-size "12px" :opacity 0.7}
              :data-preview-state "opened-thread"
              :data-opened-thread (:thread @opened*)}
        (str "chip clicked: "
             (if-let [reference @opened*]
               (str (:thread reference)
                    " · anchor " (or (:anchor-row-id reference) "none"))
               "-"))]]])))

(def ^:private streaming-session-key (chat-surface/session-key "playbook-stream"))

(defn- streaming-session-value [value]
  [:com.zihao.re-frame-runtime.flow.runtime/received
   streaming-session-key ::streaming-lease 1 value])

(def ^:private long-review-quote
  (str "A good frontend architecture makes ownership visible. The page owns resource loading and route state; the editor owns transient input. "
       "Shared views render what they receive and emit intents without knowing how the host persists them. "
       "This keeps a local change from turning into several competing sources of truth. "
       "It also makes it easier to check the feature in isolation before testing it inside the full product."))

(rf/reg-event
 ::init-streaming-session
 (fn [_ [_ review? long-review? long-reply?]]
   {:db {:active-thread-id "playbook-stream"
         :session-resource? true
         :resources {streaming-session-key {:owners #{::streaming-scene}
                                            :lease ::streaming-lease
                                            :generation 1 :awaiting-snapshot? true}}}
    :fx [[:dispatch
          (streaming-session-value
           {:kind :snapshot
            :annotation-drafts (when review?
                                 [(if long-review?
                                    {:id "playbook-review" :turn-id 1 :round-id 1
                                     :start 0 :end (count long-review-quote) :quote long-review-quote
                                     :comment (apply str (repeat 8 "Show the moment where two parts of the UI begin to disagree about the same fact. Then explain who should own that fact, and what the other part reads instead.\n\n"))}
                                    {:id "playbook-review" :turn-id 1 :round-id 1
                                     :start 4 :end 16 :quote "previous run"
                                     :comment "Briefly say what the previous run checked."})])
            :turns {1 {:status :completed
                       :user-messages [{:text "What did the previous run find?"}]
                       :rounds {1 {:status :completed :text (if long-review? long-review-quote "The **previous run** is complete.")}}}
                    2 {:status :running
                       :user-messages [{:text "Check both sources before summarizing."}]
                       :rounds {1 {:status :completed
                                   :tool-calls {"read" {:id "read" :name "read" :args {:path "src/core.clj"}}}
                                   :tools {"read" {:status :completed :output "Source loaded."}}}
                                2 {:status :completed
                                   :tool-calls {"test" {:id "test" :name "bash" :args {:command "run-checks"}}}
                                   :tools {"test" {:status :failed :output "One check failed."}}}
                                3 {:status :running
                                   :text (str "The checks found **one issue**."
                                              (when long-reply?
                                                (apply str (repeat 12 (str "\n\n" long-review-quote)))))}}}}})]]}))

(defn- fixture-range [rows {:keys [start limit]}]
  (let [total (count rows)
        start (min (or start total) (max 0 (- total limit)))
        rows (subvec rows start (min total (+ start limit)))]
    {:start start :total total :keys (mapv :id rows) :rows rows}))

(defn- fixture-prompt [n]
  (case n
    65 "先看一下昨天的运行记录"
    67 "对比一下两次运行的差异"
    69 "把失败的那几项单独列出来，附上对应的日志和复现步骤"
    71 "上次的检查结果已经整理好了"
    73 "看看测试环境里还有没有这个问题"
    75 "只看最近一次的输出"
    77 "把这两项再跑一次"
    79 "现在结果怎么样？"
    (str "Check item " n ".")))

(defn- chat-window-fixture [request]
  (let [group "fixture-tool-group"
        rows (conj (mapv (fn [n]
                          (cond-> {:id (str "message-" n) :type (if (odd? n) :user :assistant)
                                   :content (if (odd? n) (fixture-prompt n)
                                                (str "Check " n " passed.\n\n" (when (zero? (mod n 4))
                                                       "The recorded output agrees with the previous run.\n\nNo further action is required.")))}
                            (= n 71) (assoc :source {:kind :agent :handle "parser-scan" :thread-id "child-1"
                                                     :origin {:turn 2 :round 3 :tool-call-id "send"}})))
                        (range 80))
                   {:id group :type :tool-group
                    :summary {:item-count 100 :tool-count 100 :running-count 0 :pending-count 0 :error-count 1}})
        anchor (:anchor request)
        top (fixture-range rows (cond-> request (string? anchor)
                                  (assoc :start (max 0 (- (js/parseInt (subs anchor 8)) (quot (:limit request) 2))))))
        children (when-let [child (and (some #{group} (:keys top)) (get-in request [:children group]))]
                   (fixture-range (mapv (fn [n] {:id (str "tool-" n) :type :tool :tool-use-id (str "tool-" n)
                                                 :tool "read" :arg {:path (str "fixture/" n)}
                                                 :result "Read complete" :status :completed}) (range 100)) child))]
    {:row-cache (into {} (map (juxt :id #(hash-map :rev 1 :data %))) (into (:rows top) (:rows children)))
     :window (assoc (dissoc top :rows) :top (:keys top) :tail? (= :tail (:anchor request))
                    :request request :children (if children {group (dissoc children :rows)} {}))}))

(rf/reg-event
 ::init-chat-window
 (fn [_ [_ mode]]
   (let [id "playbook-window"
         now (js/Date.now)
         page (fn [lo hi]
                {:status :success
                 :data {:before? (> lo 1)
                        :entries (mapv (fn [n]
                                         (cond-> {:row-id (str "message-" n) :preview (fixture-prompt n)
                                                  :position n :time (- now (* 60000 (- 80 n)))}
                                           (= n 71) (assoc :source {:thread "parser-scan" :anchor-row-id "child-1/2/3/assistant/tool/send"})))
                                       (range lo hi 2))}})
         request (if (= mode :tail) {:anchor :tail :limit 3}
                     {:start (if (= mode :near-latest) 75 37) :limit 8})]
     {:db {:active-thread-id id :session-resource? true
           :resources {(chat-surface/chat-key id) {:status :success :data (chat-window-fixture request)}
                       (chat-surface/message-index-key id nil) (page 31 80)
                       (chat-surface/message-index-key id "message-31") (page 1 31)}}})))

(rf/reg-sub ::fixture-anchor (fn [db _] (::fixture-anchor db)))
(rf/reg-event ::fixture-anchor
 (fn [{:keys [db]} [_ id]]
   {:db (assoc db ::fixture-anchor id)
    :fx (when id [[:dispatch [::chat-window-requested (chat-surface/chat-window id)]]])}))

(rf/reg-event
 ::chat-window-requested
 (fn [{:keys [db]} [_ request]]
   {:db (assoc-in db [:resources (chat-surface/chat-key "playbook-window") :data] (chat-window-fixture request))}))

(rf/reg-view* ::composer
 (fn [options]
   (r/with-let [opened (r/atom nil)]
     [ds/theme options [:div {:style {:padding-top "4rem"}}
                        [ds/composer {:t (i18n/translator :zh) :on-open-thread #(reset! opened %)}]
                        (when @opened [:output {:data-preview-state true} (:thread @opened)])]])))

(rf/reg-view* ::streaming-conversation
 (fn [{:keys [review? history? long-reply? preview-theme]}]
   (r/with-let [dispatch (:dispatch (rf/capture-frame))
                opened (r/atom nil)]
     [ds/theme preview-theme
      [:div {:style {:height "min(680px, 75dvh)" :display "flex" :flex-direction "column"}}
       [:div {:data-region "conversation-scroll-region"
              :style {:flex "1" :min-height 0 :display "flex" :flex-direction "column"}}
        [ds/conversation (cond-> {:read-only? review?}
                           long-reply? (assoc :t (i18n/translator :zh) :on-jump-to-message identity)
                           history? (assoc :on-window-request #(dispatch [::chat-window-requested %])
                                           :t (i18n/translator :zh) :locale :zh
                                           :thread-peeks thread-peeks
                                           :on-open-thread #(reset! opened %)
                                           :on-jump-to-message #(dispatch [::fixture-anchor %])
                                           :anchor-row-id @(rf/subscribe [::fixture-anchor])
                                           :on-anchor-consumed #(dispatch [::fixture-anchor nil])))]]
       (cond
         history? (when @opened [:output (pr-str @opened)])
         review?
         [ds/composer {:t (i18n/translator :zh)}]
         :else
         [:button {:type "button"
                   :on-click #(dispatch (streaming-session-value
                                         {:kind :delta
                                          :turns {2 {:rounds {3 {:text "\n\nThe second source confirmed it."}}}}}))}
          "Append streamed text"])]])))

(rf/reg-view* conversation-diff-scene-id
 (fn [props]
   (r/with-let [state* (r/atom {})]
     [ds/theme (:preview-theme props)
      [ds/conversation-render
       (assoc props
              :diff-context (chat-surface/conversation-diff-context @state*)
              :dispatch (fn [[event-id & args]]
                          (case event-id
                            :com.zihao.agent-rf2-chat-surface.ui.conversation.event/expand-diff-gap-requested
                            (swap! state* #(apply chat-surface/conversation-expand-diff-gap-requested % args))

                            :com.zihao.agent-rf2-chat-surface.ui.conversation.event/toggle-all-diff-context-requested
                            (swap! state* #(apply chat-surface/conversation-toggle-all-diff-context-requested % args))
                            nil)))]])))

(defn- preview-rail
  "The app's own Thread rail, mounted where the app mounts it.

   A preview that renders the bare selector cannot show what a floating card does
   inside the real shell: `.ledger` is the clipping grid, and the conversation
   column that follows it is a positioned sibling that paints over an anchored
   `position: fixed` card. One peek card was invisible in the product for exactly
   that reason while this scene looked fine."
  [mobile?]
  (let [ignore-select (fn [& _])]
    (if mobile?
      [:div (sx/merge-attrs {:data-region "thread-rail-preview"} :mobileAppRoot :mobileAppRootEmbedded)
       [threads/panel {:mobile? true :on-thread-select ignore-select}]]
      [:section (sx/merge-attrs {:data-region "thread-rail-preview"} :ledger)
       [threads/panel {:on-thread-select ignore-select}]
       ;; The neighbour is the point: the rail's floating layers have to paint
       ;; over the conversation column, and they do it from inside `.ledger`.
       [:section (sx/merge-attrs {} :workspace)
        [:main (sx/merge-attrs {:data-region "thread-rail-preview-neighbour"}
                               :chatSheet)
         [:div (sx/attrs :chatBody)
          [ds/conversation
           {}]]]]])))

(rf/reg-view* thread-selector-scene-id
  (fn [{:keys [mobile? preview-theme]}]
    [ds/theme preview-theme
     [:div (sx/merge-attrs
            {:style {"--my-agent-rail-width" (if mobile? "390px" "296px")
                     :height (if mobile? "760px" "680px")
                     :width "100%"}}
            :frame)
      [preview-rail mobile?]]]))

(rf/reg-view* thread-title-scene-id
 (fn [{:keys [preview-theme]}]
   [ds/theme preview-theme
    [:main (sx/attrs :chatSheet)
     [:header (sx/attrs :sheetMasthead)
      [ds/thread-title {:t (i18n/translator :zh)}]]]]))

(rf/reg-view* details-scene-id
 (fn [{:keys [locale] :or {locale :zh} :as props}]
   [ds/theme (:preview-theme props)
    [:div {:style {:background "var(--web-ui-color-surface-muted)"
                   :box-sizing "border-box"
                   :height "760px"
                   :max-width "420px"
                   :padding "16px"
                   :width "100%"}}
     [details/render (assoc props :locale locale :t (i18n/translator locale))]]]))

(rf/reg-view* error-dialog-scene-id
 (fn [_props]
   [ds/theme
    [:div {:style {:background "var(--web-ui-color-canvas)"
                   :height "640px"}}
     [error-dialog/panel]]]))

(defn- runner-model
  ([online? directories]
   (runner-model [{:id "runner-cccccccc"
                   :display-name "Demo Mac mini"
                   :online? online?
                   :directories directories}]))
  ([runners]
   (-> {:split-server? true
        :runners runners
        ;; The modal's workdir options come from the runners' directories in the
        ;; live app too (`session/presentation-state` derives them the same way).
        :workdirs (vec (for [runner runners
                             path (:directories runner)]
                         {:id (pr-str [(:id runner) path])
                          :runner-id (:id runner)
                          :path path
                          :name path}))
        :model-options
        [{:value "kimi"
          :label "Kimi K3.1 Pro"
          :default? true
          :reasoning-efforts ["low" "high" "max"]
          :default-reasoning-effort "max"}
         {:value "claude-opus" :label "Claude Opus"}
         {:value "claude-sonnet" :label "Claude Sonnet"}
         {:value "codex" :label "Codex"}
         {:value "gemini-pro" :label "Gemini Pro"}
         {:value "gemini-flash" :label "Gemini Flash"}
         {:value "deepseek" :label "DeepSeek"}
         {:value "minimax" :label "MiniMax"}
         {:value "qwen" :label "Qwen"}
         {:value "grok" :label "Grok"}
         {:value "muse" :label "Muse"}
         {:value "custom-long"
          :label "Custom research agent with a deliberately long display name"}
         {:value "custom-model-kimi"
          :label "OpenRouter / Kimi K2 Thinking"
          :reasoning-replay true}]}
        model/open-new-thread-modal)))

(def mixed-runners
  [{:id "runner-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa12345678"
    :display-name "Demo Windows workstation with a deliberately long computer name"
    :online? false
    :directories ["C:\\Users\\demo\\Desktop\\workspace"]}
   {:id "runner-bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb87654321"
    :display-name "Demo Mac mini"
    :online? true
    :directories ["/Users/demo/workspace"]}])

(def custom-provider-fixture
  {:id "custom-openrouter"
   :name "OpenRouter"
   :base-url "https://openrouter.ai/api/v1"
   :protocol "openai-chat-completions"
   :configured true
   :key-suffix "a9F2"
   :models [{:id "model-kimi" :label "Kimi K2 Thinking" :model "moonshotai/kimi-k2-thinking"
             :context-window 262144 :max-output-tokens 20000
             :reasoning-replay true}
            {:id "model-qwen" :label "Qwen3 Coder" :model "qwen/qwen3-coder"
             :context-window 128000 :max-output-tokens 16000
             :reasoning-replay false}]})

(def provider-model-status
  {:providers [{:provider "kimi" :configured true :key-suffix "a9F2"}
               {:provider "minimax" :configured false}
               {:provider "deepseek" :configured true :key-suffix "73Cd"}
               {:provider "opencode-go" :configured true :key-suffix "4F1a"}]})

(defn- go-provider-model-status [configured? models]
  {:missionary? true
   :providers [{:provider "kimi" :configured false}
               (cond-> {:provider "opencode-go" :configured configured?}
                 configured? (assoc :catalog-id "provider-go" :models models))
               {:provider "minimax" :configured false}]})

(def ^:private go-models
  [{:id "go-deepseek" :label "Demo Model" :model "deepseek-v4.1-flash"
    :reasoning-replay true}
   {:id "go-glm" :label "GLM-5.3 Flash" :model "glm-5.3-flash"}])

(defn- with-provider-status
  [provider-id status]
  (update provider-model-status :providers
          (fn [providers]
            (mapv #(if (= provider-id (:provider %)) (merge % status) %)
                  providers))))

(def custom-provider-model-status
  (assoc provider-model-status :custom-providers
         [custom-provider-fixture
          {:id "custom-anthropic" :name "Anthropic Gateway"
           :base-url "https://gateway.example.com/anthropic"
           :protocol "anthropic-messages" :configured true :key-suffix "73Cd"
           :models [{:id "model-claude" :label "Claude Sonnet"
                     :context-window 200000 :max-output-tokens 20000
                     :model "claude-sonnet-4-6" :reasoning-replay false}]}]))

(def admin-accounts
  [{:user-id "account-owner"
    :identity-type "email"
    :identity-value "demo@example.com"
    :active true
    :admin true
    :providers [{:provider "provider-kimi" :name "Kimi" :configured true}
                {:provider "provider-minimax" :name "MiniMax" :configured false}
                {:provider "provider-deepseek" :name "DeepSeek" :configured true}
                {:provider "provider-opencode-go" :name "OpenCode Go" :configured true}]}
   {:user-id "account-github"
    :identity-type "github"
    :identity-value "17421608"
    :active true
    :admin true
    :providers [{:provider "provider-kimi" :name "Kimi" :configured false}
                {:provider "provider-minimax" :name "MiniMax" :configured true}
                {:provider "provider-deepseek" :name "DeepSeek" :configured false}
                {:provider "provider-opencode-go" :name "OpenCode Go" :configured false}]}
   {:user-id "account-reader"
    :identity-type "email"
    :identity-value "reader@example.com"
    :active false
    :admin false
    :providers (mapv (fn [{:keys [id name]}]
                       {:preset-id id :provider nil :name name :configured false})
                     provider-presets/presets)}])

(def admin-thread-index-ready
  {:status :ready
   :filters admin-thread-index-model/default-filters
   :accounts (mapv #(select-keys % [:user-id :identity-type :identity-value :admin-label :active])
                   admin-accounts)
   :threads [{:thread-id "thread-new-customer"
              :user-id "account-reader"
              :title "Investigate customer sync issue"
              :identity-type "email"
              :identity-value "reader@example.com"
              :admin-label "Customer support"
              :account-active false
              :created-at "2026-10-23T08:10:00Z"
              :updated-at "2026-10-23T08:40:00Z"}
             {:thread-id "thread-release-review"
              :user-id "account-owner"
              :title "Review the server release"
              :identity-type "email"
              :identity-value "demo@example.com"
              :admin-label ""
              :account-active true
              :created-at "2026-10-22T11:20:00Z"
              :updated-at "2026-10-23T07:15:00Z"}]
   :next-cursor {:updated-at "2026-10-23T07:15:00Z"
                 :thread-id "thread-release-review"}})

(def ^:private admin-thread-items
  [{:type :user :step-id "user-1"
    :content "Please trace why the nightly account sync skipped two records."}
   {:type :assistant :step-id "assistant-1"
    :thinking "I should inspect the sync cursor and compare it with the audit log."
    :content "I found a cursor boundary mismatch and am checking the affected records."}
   {:type :tool :step-id "tool-1" :tool "read"
    :arg {:path "src/account_sync.clj"} :status "completed"
    :result "Cursor advances after each committed batch."}
   {:type :assistant :step-id "assistant-2"
    :content "The two records shared the exact boundary timestamp. The next query used `>` instead of `>=`."}])

(def admin-thread-workspace
  ;; The scene previews the console layout with fixture items. The live app
  ;; reads the inspected account's `:agent/session` resource instead, which is
  ;; what `:session-resource?` switches on; a scene has no Server to subscribe
  ;; to, so it leaves that flag off and the conversation panel paints the items
  ;; below. Everything else is the workspace's own state shape.
  {:status :ready
   :session-user-id "account-reader"
   :session-media-base "/api/admin/assets/account-reader/"
   :account {:user-id "account-reader" :identity-type "email"
             :identity-value "reader@example.com" :active true}
   :active-thread-id "thread-support"
   :threads [{:id "thread-support" :title "Investigate customer sync issue"
              :updated-at "2026-10-23T08:40:00Z" :message-count 8}
             {:id "thread-research" :title "Compare retrieval strategies"
              :updated-at "2026-10-22T18:20:00Z" :message-count 14}]
   :conversation-items-by-thread-id {"thread-support" admin-thread-items}})

(def current-machine-native
  {:available? true
   :device-name "Demo Mac mini"
   :version "0.1.0"
   :connection :connected
   :last-connected "Just now"
   :authorization {:status :ready}
   :account {:status :ready
             :user-id "account-personal"
             :identity-type "github"
             :identity-value "17421608"}
   :servers ["https://agent.example.com" "https://staging.example.com"]
   :identities [{:server "https://agent.example.com" :user-id "account-personal"
                 :identity-type "github" :identity-value "17421608" :selected? true}
                {:server "https://agent.example.com" :user-id "account-work"
                 :identity-type "email" :identity-value "work@example.com" :selected? false}
                {:server "https://staging.example.com" :user-id "account-personal"
                 :identity-type "github" :identity-value "17421608" :selected? false}]
   :settings {:server-url "https://agent.example.com"
              :diagnostic-logging :standard
              :notifications-enabled? true
              :notification-permission :granted
              :status :ready}
   :directories [{:id "/Users/demo/workspace/synapse"
                  :name "synapse"
                  :path "/Users/demo/workspace/synapse"
                  :available? true}
                 {:id "/Volumes/Archive/client"
                  :name "client"
                  :path "/Volumes/Archive/client"
                  :available? false}]
   :runner-update-check? true
   :update {:status :idle}})

(defn- ms-at
  "Playbook fixtures carry Thread times as epoch milliseconds, like every host."
  [iso] (.getTime (js/Date. iso)))

(def thread-selector-state
  (let [state {:active-thread-id "thread-grouping"
   :threads [{:id "thread-grouping"
              :title "Group thread list by folder"
              :status "active"
              :workdir-id "synapse"
              :model-id "kimi"
              :model-label "Kimi"
              :runner-id "runner-bbbbbbbb"
              :created-at (ms-at "2026-10-21T15:20:00Z")
              :updated-at (ms-at "2026-10-22T08:40:00Z")
              :tags ["tag-planning" "tag-review"]
              :message-count 12}
             {:id "thread-follow-up"
              :title "Review grouping edge cases"
              :status "waiting_user"
              :parent-thread-id "thread-grouping"
              :workdir-id "synapse"
              :created-at (ms-at "2026-10-22T08:30:00Z")
              :updated-at (ms-at "2026-10-22T08:32:00Z")
              :message-count 4}
             {:id "thread-vault"
              :title "Plan note ingestion"
              :status "failed"
              :workdir-id "obsidian"
              :created-at (ms-at "2026-10-21T14:00:00Z")
              :updated-at (ms-at "2026-10-21T14:15:00Z")
              :tags ["tag-research"]
              :message-count 8}
             {:id "thread-vault-search"
              :title "Plan semantic search"
              :workdir-id "obsidian"
              :created-at (ms-at "2026-10-20T09:00:00Z")
              :updated-at (ms-at "2026-10-20T09:05:00Z")
              :message-count 6}
             {:id "thread-missing-workdir"
              :title "Retained thread from removed folder"
              :workdir-id "archived-project"
              :created-at (ms-at "2026-10-19T11:00:00Z")
              :updated-at (ms-at "2026-10-19T11:20:00Z")
              :message-count 3}]
   :workdirs [{:id "synapse" :name "synapse" :path "/Users/demo/workspace/synapse"}
              {:id "obsidian" :name "obsidian" :path "/Users/demo/workspace/obsidian"}]
   :runners [{:id "runner-bbbbbbbb" :display-name "Demo Mac mini" :online? true}]
   :model-options [{:value "kimi" :label "Kimi" :default? true}]
   :rf2/host {:kind :missionary :capabilities #{:rename-thread :archive-thread
                                               :generate-thread-title :thread-tags}}
   :ui {:thread-filter-title ""
        :thread-filter-workdir-id ""
        :tag-catalogue [{:id "tag-planning" :name "planning" :color "blue"}
                        {:id "tag-research" :name "research" :color "green"}
                        {:id "tag-review" :name "review" :color "orange"}]
        :tag-colors ["gray" "red" "orange" "green" "blue" "purple"]}}]
    (assoc state :models [{:id "kimi" :name "Kimi"}]
           :resources
           {[:rf.scope/global :session/index {}]
            {:data {:sessions
                    (into {} (map (fn [row]
                                    [(:id row) (assoc row
                                                     :runner-id "runner-bbbbbbbb"
                                                     :workdir (:workdir-id row)
                                                     :parent-session-id (:parent-thread-id row)
                                                     :activity-at (:updated-at row))]))
                          (:threads state))}}
            [:rf.scope/global :runner/catalogue {}]
            {:data {:runners {"runner-bbbbbbbb"
                              (assoc (first (:runners state))
                                     :directories ["synapse" "obsidian"])}}}})))

(def ^:private desktop-chat-state
  (-> thread-selector-state
      (assoc-in [:ui :i18n :locale] :zh)
      (assoc-in [:account :super-admin?] true)
      (update-in [:rf2/host :capabilities] conj :knowledge-graph :account-preferences)
      (assoc-in [:resources (chat-surface/session-key "thread-grouping")]
                {:status :success
                 :data {:turns
                        {1 {:status :completed
                            :user-messages [{:text "现在的线程是怎么分组的？"}]
                            :rounds {1 {:status :completed
                                        :thinking "先确认分组键。\n检查同名目录在不同 Runner 上会不会被合并。"
                                        :tool-calls {"read" {:id "read" :name "read" :args {:path "thread_selector/model.cljc"}}}
                                        :tools {"read" {:status :completed :output "Found group-by-workdir."}}}
                                     2 {:status :completed
                                        :thinking "再检查子线程的排列。"
                                        :tool-calls {"old" {:id "old" :name "read" :args {:path "legacy.cljc"}}
                                                     "list" {:id "list" :name "read" :args {:path "thread_list/model.cljc"}}}
                                        :tools {"list" {:status :completed :output "Found parent-thread-id."}
                                                "old" {:status :failed :output "File not found"}}}
                                     3 {:status :completed :thinking "确认了目录和父子关系。"
                                        :text "左侧先按**工作目录**分组，再把子线程放到父线程下面。展开 `synapse` 就能看到同一个项目的讨论。"}}}
                         2 {:status :completed
                            :user-messages [{:text "如果我在两个不同的 Runner 上都打开了同名目录，能不能让它们各自保留展开状态？我希望切换线程回来以后，左边还是刚才的样子。"}]
                            :rounds {1 {:status :completed
                                        :text "可以。用 **Runner 和目录路径**一起标识分组，目录名只用来显示。\n\n1. 收起本机的 `synapse`，远端分组保持展开。\n2. 切换线程时保留两边的展开状态。"}}}
                         3 {:status :completed
                            :user-messages [{:text "刷新以后呢？"}]
                            :rounds {1 {:status :completed :thinking "只需要保存分组标识。\n不必保存整个线程列表，刷新后可以用标识恢复折叠状态。"
                                        :text "刷新后也可以恢复，只需要在本机保存收起的分组。"}}}}}})))

(rf/reg-view* ::desktop-chat
  (fn [{:keys [preview-theme]}]
    [ds/theme preview-theme [shell-view/panel {:layout-mode :desktop :overlays? false
                                             :graph-panel knowledge-graph-scenes/preview-panel}]]))

(def ^:private thread-selector-windows-paths
  (assoc-in thread-selector-state
            [:resources [:rf.scope/global :runner/catalogue {}] :data :runners "runner-bbbbbbbb" :directories]
            ["C:\\Users\\demo\\Desktop\\workspace\\synapse"
             "C:\\Users\\demo\\Desktop\\workspace\\infinite-connection"
             "C:\\Users\\demo\\Desktop\\workspace\\san11pk\\recreation"]))

(defn- selector-state-with-threads
  "The base selector state plus Threads, wired the way the app wires a Thread row
   into the session index. Threads in `removed-thread-ids` are dropped, so a
   scene can leave out a folder whose Thread no longer has one."
  [extra-threads removed-thread-ids]
  (let [state (-> thread-selector-state
                  (update :threads
                          (fn [rows]
                            (into (filterv #(not (contains? removed-thread-ids (:id %))) rows)
                                  extra-threads))))]
    (assoc-in state
              [:resources [:rf.scope/global :session/index {}] :data :sessions]
              (into {}
                    (map (fn [row]
                           [(:id row) (assoc row
                                             :runner-id "runner-bbbbbbbb"
                                             :workdir (:workdir-id row)
                                             :parent-session-id (:parent-thread-id row)
                                             :activity-at (:updated-at row))]))
                    (:threads state)))))

(def ^:private branch-activity
  (-> (selector-state-with-threads
       [{:id "thread-checks" :title "Run migration checks" :status :running
         :workdir-id "synapse" :parent-thread-id "thread-grouping"}]
       #{"thread-missing-workdir"})
      (assoc-in [:resources [:rf.scope/global :session/index {}] :data :sessions "thread-grouping" :status] :idle)
      (assoc-in [:ui :thread-attention :seen-at] {"thread-follow-up" 0})))

(def ^:private folded-branch-activity
  (assoc-in branch-activity
            (conj chat-surface/thread-selector-branch-expanded-path
                  (str "thread-group:workdir:" (pr-str ["runner-bbbbbbbb" "synapse"])))
            #{}))

(def ^:private thread-selector-deep-nest
  "Three depths under one folder, with a leaf beside every branch, and the open
   Thread two levels down.

   This is the shape where a row's indent, the branch rail and the row's own
   chevron have to agree: a deeper leaf that starts left of a shallower title, or
   a rail that misses the arrow it hangs from, is only visible here."
  (-> (selector-state-with-threads
       [{:id "thread-nest-leaf"
         :title "Check the grouping helpers"
         :status "idle"
         :parent-thread-id "thread-grouping"
         :workdir-id "synapse"
         :created-at (ms-at "2026-10-22T08:20:00Z")
         :updated-at (ms-at "2026-10-22T08:24:00Z")
         :message-count 2}
        {:id "thread-nest-deep"
         :title "Replay the folded branch"
         :status "waiting_user"
         :parent-thread-id "thread-follow-up"
         :workdir-id "synapse"
         :created-at (ms-at "2026-10-22T08:34:00Z")
         :updated-at (ms-at "2026-10-22T08:38:00Z")
         :message-count 3}
        {:id "thread-nest-deep-leaf"
         :title "Confirm the rail alignment"
         :status "idle"
         :parent-thread-id "thread-follow-up"
         :workdir-id "synapse"
         :created-at (ms-at "2026-10-22T08:35:00Z")
         :updated-at (ms-at "2026-10-22T08:36:00Z")
         :message-count 1}
        {:id "thread-nest-deep-child"
         :title "Diff the two screenshots"
         :status "idle"
         :parent-thread-id "thread-nest-deep"
         :workdir-id "synapse"
         :created-at (ms-at "2026-10-22T08:39:00Z")
         :updated-at (ms-at "2026-10-22T08:41:00Z")
         :message-count 1}]
       ;; The removed-folder Thread is a different story (its folder group has no
       ;; name to paint), and its label is the one thing in this fixture wide
       ;; enough to make the rail scroll sideways.
       #{"thread-missing-workdir"})
      (assoc :active-thread-id "thread-nest-deep")
      ;; The tree bridge writes `expanded` once, when only the first level is
      ;; registered, so a Thread two levels down does not open its own chain yet.
      ;; The scene pins the state it exists to show instead of depending on that.
      (assoc-in (conj chat-surface/thread-selector-branch-expanded-path
                      "thread-group:workdir:synapse")
                ["thread-grouping" "thread-follow-up" "thread-nest-deep"])))

(def details-ready
  {:active-thread-id "thread-design-system"
   :detail-loaded? true
   :resource {:status :success
              :has-data? true
              :loading? false
              :reconnecting? false
              :display-state :ready}
   :expanded-sections #{:toolset :skills}
   :visible-section-ids #{:toolset :skills :system-prompt :agents-md :shell-instructions}
   :session {:id "thread-design-system"
             :title "Design system thread"
             :status :idle}
   :agent {:id "agent-design-system"}
   :binding {:runner-id "runner-bbbbbbbb"
             :workdir "/Users/demo/workspace/synapse"}
   :model {:id "kimi-k3.1-pro"
           :label "Kimi K3.1 Pro"
           :effort :max
           :max-output-tokens 32768}
   :context {:used 118400
             :limit 200000
             :percent 59.2
             :fill-percent 59.2
             :used-label "118.4k"
             :limit-label "200.0k"}
   :statistics {:turns 16 :rounds 343 :total-tokens 60567747 :cache-hit 0.594}
   :tools [{:name "read" :description "Read files from the active workspace."}
           {:name "edit" :description "Apply a focused source edit."}]
   :skills [{:name "impeccable"
             :description "Shape and review product interfaces."
             :path ".agents/skills/impeccable/SKILL.md"
             :scope "repo"
             :source "workspace"}
            {:name "re-frame2-visual-loop"
             :description "Capture and inspect re-frame2 UI states."
             :path ".agents/skills/re-frame2-visual-loop/SKILL.md"
             :scope "repo"
             :source "workspace"}]
   :prompt {:system {:content "Build coherent product interfaces."}
            :agents-md {:path "AGENTS.md"
                        :content "Keep changes scoped and verify the touched surface."}
            :shell-instructions nil}})

(defn- system-previews [{:keys [id component title] :as scene}]
  ;; Keep existing Classic links and replay the same initial events in a separate frame.
  (if (contains? #{::desktop-chat conversation-scene-id conversation-diff-scene-id ::streaming-conversation
                   runner-scene-id details-scene-id learning-machine-scenes/shell-panel-id
                   thread-collaboration-scene-id ::collaboration-scenes/replay
                   thread-title-scene-id thread-selector-scene-id math-scenes/scene-id math-scenes/learning-scene-id
                   token-input-scene/scene-id admin-scene-id admin-thread-index-scene-id admin-threads-scene-id
                   settings-workspace-scene-id settings-scene-id settings-search-scene-id notifications-scene-id
                   knowledge-graph-scenes/scene-id
                   ::command-panel/preview ::agents-scenes/preview ::plugins-scenes/preview}
                 component)
    (for [system ds/design-systems]
      (-> scene
          (assoc :id (if (= system :classic) id (keyword (namespace id) (str (name system) "-" (name id))))
                 :title (str (str/capitalize (name system)) " · " title))
          (assoc-in [:args :preview-theme] {:design-system system})))
    [scene]))

(def scenes*
  (atom
   (into [] (mapcat system-previews)
    (concat
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :web-update :component ::web-update/notice
       :title "Web update" :scope :page
       :states [[:available {:preview :web/update}] [:downloading {:preview :web/updating}] [:retry {:preview :web/retry}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :design-system
       :component design-system-tool-id
       :title "Design System"
       :scope :page
       :states [[:workspace {}]]})
     (agent-playbook/composer-scenes ::composer)
     (graphite-playbook/composer-scenes ::composer)
     (minimal-playbook/composer-scenes ::composer)
     desktop-playbook/scenes
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :desktop-chat
       :component ::desktop-chat :title "Desktop chat" :scope :page
       :states [[:active {} {:initial-events [[thread-selector-scene-init-id desktop-chat-state]]}]
                [:workspace {} {:initial-events [[thread-selector-scene-init-id
                                                  (assoc desktop-chat-state :rf2/native-host
                                                         {:workspace-markdown-preview? true})]]}]]})
     learning-machine-scenes/scenes
     knowledge-graph-scenes/scenes
     token-input-scene/scenes
     math-scenes/scenes
     workspace-scenes/scenes
     items-scenes/scenes
     triggers-scenes/scenes
     spaces-scenes/scenes
     agents-scenes/scenes
     plugins-scenes/scenes
     collaboration-scenes/scenes
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :command-panel :component ::command-panel/preview
       :title "Command Panel" :scope :page
       :states [[:open {}] [:bilingual {:locale :zh}] [:search {:search? true}]
                [:quick-results {:quick? true}]
                [:router {:router-memory? true}] [:shortcut {:record? true}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :system-notifications
       :component notifications-scene-id
       :title "System notifications"
       :states [[:on {:enabled? true :permission :granted}]
                [:off {:enabled? false :permission :granted}]
                [:denied {:enabled? true :permission :denied}]
                [:not-determined {:enabled? false :permission :not-determined}]
                [:unavailable {:enabled? false :permission :unavailable}]
                [:save-failed {:enabled? false :permission :granted :fail? true}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :runner-selection :component runner-scene-id
       :title "Runner selection"
       :states [[:online (runner-model true ["/home/me/project"])]
                [:jolt (assoc-in (runner-model true ["/home/me/project"])
                                [:new-thread-modal :execution-profile] "clojure_eval")]
                [:learning (assoc-in (runner-model true ["/home/me/project"])
                                    [:new-thread-modal :workflow] "learn-teach")]
                [:unsupported-agent
                 (-> (runner-model true ["/home/me/project"])
                     (assoc-in [:new-thread-modal :model-id] "claude-opus")
                     (assoc-in [:new-thread-modal :reasoning-effort] nil))]
                [:offline (runner-model false ["/home/me/project"])]
                [:mixed (runner-model mixed-runners)]
                [:mixed-open (assoc (runner-model mixed-runners) :runner-picker-open? true)]
                [:no-directories (runner-model true [])]]})
     (pb/module-scenes
      (let [base (assoc (runner-model true ["/home/me/project"]) :locale :en)
            directory (assoc base :directory agents-scenes/directory-fixture)]
        {:app-ns "my-agent-web" :module-id :new-thread-agent :component runner-scene-id
         :title "New Thread · Agent"
         :states [[:directory directory]
                  [:chatgpt-effort
                   (-> directory
                       (update :model-options conj {:value "astra" :label "GPT-6.3 Astra · ChatGPT · Personal"
                                                    :reasoning-efforts ["low" "medium" "high" "xhigh" "max" "ultra" "persistent"]
                                                    :default-reasoning-effort "medium"})
                       (model/set-new-thread-model "astra"))]
                  [:bot-sandbox (-> directory
                                   (assoc :runners [] :space-directory
                                          {:bots {"tutor" {:id "tutor" :name "Tutor" :owner :me}}
                                           :sandboxes [{:machine "sandbox-1" :name "Studio"}]})
                                   (update :new-thread-modal assoc :bot-id "tutor" :environment "sandbox" :machine "sandbox-1"))]
                  [:custom (assoc-in directory [:new-thread-modal :agent-id] "agent-review")]
                  [:runtime-builtin (assoc directory :runtimes ["builtin" "dsh" "agy"])]
                  [:runtime-dsh (-> directory
                                    (assoc :runtimes ["builtin" "dsh" "agy"]
                                           :space-directory {:bots {"tutor" {:id "tutor" :name "Tutor" :owner :me}}
                                                             :sandboxes [{:machine "sandbox-1" :name "Studio"}]}
                                           :agent-presets {:binding {:runtime "dsh"
                                                                     :runner-id "runner-cccccccc"
                                                                     :workdir "/home/me/project"}
                                                           :presets [{:id "standard" :name "Standard"}
                                                                     {:id "fast" :name "Fast"}]})
                                    (update :new-thread-modal assoc
                                            :runtime "dsh"
                                            :agent-id "normal"
                                            :preset-id "standard"))]
                  [:runtime-agy (-> directory
                                    (assoc :runtimes ["builtin" "dsh" "agy"]
                                           :space-directory {:bots {"tutor" {:id "tutor" :name "Tutor" :owner :me}}
                                                             :sandboxes [{:machine "sandbox-1" :name "Studio"}]}
                                           :agent-presets {:binding {:runtime "agy"
                                                                     :runner-id "runner-cccccccc"
                                                                     :workdir "/home/me/project"}
                                                           :models [{:id "gemini-4-neon"
                                                                     :name "Gemini Neon"
                                                                     :is-default true
                                                                     :thought-levels ["low" "medium" "high" "xhigh"]
                                                                     :default-thought-level "high"}
                                                                    {:id "claude-opus-5-5"
                                                                     :name "Claude Opus 5.5"
                                                                     :thought-levels ["low" "medium" "high"]
                                                                     :default-thought-level "medium"}]})
                                    (update :new-thread-modal assoc
                                            :runtime "agy"
                                            :agent-id "normal"
                                            :runtime-model "gemini-4-neon"
                                            :runtime-thought-level "high"))]
                  [:stale (assoc-in directory [:new-thread-modal :agent-id] "agent-deleted")]
                  [:loading (assoc base :directory {:status :loading})]
                  [:load-error (assoc base :directory {:status :error})]
                  [:legacy (-> base
                               (assoc :split-server? false
                                      :workdirs [{:id "/home/me/project" :path "/home/me/project"}])
                               (assoc-in [:new-thread-modal :workflow] "learn-teach"))]]}))
     (pb/module-scenes
      (let [local-host {:available? true :runner-id "runner-cccccccc"}
            ready (-> (runner-model true ["/Users/demo/workspace/synapse" "/Users/demo/notes"])
                      (assoc :rf2/native-host local-host
                             :directory agents-scenes/directory-fixture))
            empty-local (-> (runner-model true [])
                            (assoc :rf2/native-host local-host
                                   :directory agents-scenes/directory-fixture))
            syncing (assoc-in empty-local [:ui :new-thread-modal :folder-add]
                              {:status :syncing :runner-id "runner-cccccccc" :path "/Users/demo/new-project"})
            syncing-ready (assoc-in ready [:ui :new-thread-modal :folder-add]
                                    {:status :syncing :runner-id "runner-cccccccc" :path "/Users/demo/new-project"})
            timeout-local (assoc-in empty-local [:ui :new-thread-modal :folder-add]
                                    {:status :timeout :runner-id "runner-cccccccc" :path "/Users/demo/new-project"})
            offline-local (-> (runner-model false [])
                              (assoc :rf2/native-host local-host
                                     :directory agents-scenes/directory-fixture))
            remote-empty (-> (runner-model true [])
                             (assoc :directory agents-scenes/directory-fixture))
            no-online (-> (runner-model false [])
                          (assoc :directory agents-scenes/directory-fixture))]
        {:app-ns "my-agent-web" :module-id :new-thread-folder :component runner-scene-id
         :title "New Thread · Folder"
         :states [[:local-ready ready]
                  [:local-empty empty-local]
                  [:local-syncing syncing]
                  [:local-syncing-with-folders syncing-ready]
                  [:local-timeout timeout-local]
                  [:local-offline offline-local]
                  [:remote-empty remote-empty]
                  [:no-online-runner no-online]]}))
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :server-account :component auth-scene-id
       :title "Server sign-in"
       :states [[:signed-out {:session {:status :signed-out}
                              :ui-state {:auth-methods {:github true :email true}}}]
                [:email-sent {:session {:status :signed-out}
                              :ui-state {:auth-methods {:github true :email true}
                                         :email-status :sent}}]
                [:email-error {:session {:status :signed-out}
                               :ui-state {:auth-methods {:github true :email true}
                                          :email-status :error}}]
                [:github-only {:session {:status :signed-out}
                               :ui-state {:auth-methods {:github true :email false}}}]
                [:native {:session {:status :signed-out}
                          :native-state {:available? true
                                         :sign-in {:status :waiting
                                                   :user-code "2FA937B1"}}}]
                [:native-error {:session {:status :signed-out}
                                :native-state {:available? true}
                                :ui-state {:sign-in-error :login/native-sign-in-failed}}]
                [:unavailable {:session {:status :unavailable}}]
                [:loading {:session {:status :loading}}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :admin :component admin-scene-id
       :title "Administration"
       :states [[:ready {:state :ready
                         :accounts admin-accounts
                         :expanded-account-id "account-owner"}]
                [:opencode-go-configured
                 {:state :ready
                  :accounts admin-accounts
                  :expanded-account-id "account-owner"}]
                [:opencode-go-unconfigured
                 {:state :ready
                  :accounts admin-accounts
                  :expanded-account-id "account-github"}]
                [:first-provider-key
                 {:state :ready
                  :accounts admin-accounts
                  :expanded-account-id "account-reader"}]
                [:search-empty {:state :ready
                                :accounts admin-accounts
                                :initial-search "nobody@example.com"}]
                [:empty {:state :ready :accounts []}]
                [:forbidden {:state :forbidden :accounts []}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :admin-thread-index
       :component admin-thread-index-scene-id
       :title "Admin Thread index"
       :states [[:ready admin-thread-index-ready]
                [:empty (assoc admin-thread-index-ready :status :empty :threads [])]
                [:loading (assoc admin-thread-index-ready :status :loading :threads [])]]})
     (let [empty-workspace
           (-> admin-thread-workspace
               (assoc :status :empty :threads [] :active-thread-id nil
                      :conversation-items-by-thread-id {}))]
       (pb/module-scenes
        {:app-ns "my-agent-web" :module-id :admin-thread-inspection
         :component admin-threads-scene-id
         :title "Admin Thread inspection"
         :states [[:desktop admin-thread-workspace
                   {:initial-events [[admin-threads-scene-init-id admin-thread-workspace]]}]
                  [:empty empty-workspace
                   {:initial-events [[admin-threads-scene-init-id empty-workspace]]}]]}))
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :account-settings
       :component settings-scene-id
       :title "Account settings"
       :states [[:enter-to-send {:enter-to-send? true}]
                [:modifier-enter {:enter-to-send? false}]
                [:saving {:enter-to-send? true
                          :pending? true}]
                [:save-failed {:enter-to-send? true
                               :error {:message "The preference could not be saved."}}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :settings-search
       :component settings-search-scene-id
       :title "Search settings"
       :states [[:general {}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :knowledge-extraction-settings
       :component knowledge-settings-scene-id
       :title "Knowledge extraction settings"
       :states
       [[:configured
         {:model-status custom-provider-model-status
          :extractor "deepseek"
          :auditor "model-kimi"
          :status {:kind :success :message "知识提取模型已保存。"}}]
        [:unconfigured
         {:model-status custom-provider-model-status
          :extractor nil
          :auditor nil}]
        [:long-list
         {:model-status {:models (mapv (fn [n] {:id (str "model-" n)
                                                :name (str "Model " n)})
                                       (range 1 81))}
          :extractor "model-17"
          :auditor "model-42"}]
        [:saving
         {:model-status custom-provider-model-status
          :extractor "deepseek"
          :auditor "model-kimi"
          :pending? true
          :status {:kind :pending :operation :saving :message "正在保存…"}}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :knowledge-extract-control
       :component knowledge-extract-control-scene-id
       :title "Knowledge extraction control"
       :states
       [[:configured
         {:slots-status :ready
          :slots {:extractor "deepseek" :auditor "kimi"}}]
        [:unconfigured
         {:slots-status :ready
          :slots {:extractor nil :auditor nil}}]
        [:loading {:slots-status :loading}]
        [:load-failed {:slots-status :error}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :settings-workspace
       :component settings-workspace-scene-id
       :title "Settings workspace"
       :states
       [[:missionary
         {:section-id :settings/account
          :enter-to-send? true
          :knowledge-settings? false
          :sections [{:id :settings/providers :href "/settings/providers"
                      :label-key :settings/providers :description-key :settings/providers-description}
                     {:id :settings/appearance :href "/settings/appearance"
                      :label-key :settings/appearance :description-key :settings/appearance-description}
                     {:id :settings/account :href "/settings/account"
                      :label-key :settings/account :description-key :settings/account-description}]}]
        [:standalone
         {:section-id :settings/account
          :enter-to-send? false
          :sections [{:id :settings/agent :href "/settings/agent"
                      :label-key :settings/agent :description-key :settings/agent-description}
                     {:id :settings/providers :href "/settings/providers"
                      :label-key :settings/providers :description-key :settings/providers-description}
                     {:id :settings/account :href "/settings/account"
                      :label-key :settings/account :description-key :settings/account-description}]}]
        [:current-machine
         {:section-id :settings/current-machine
          :sections [{:id :settings/agent :href "/settings/agent"
                      :label-key :settings/agent :description-key :settings/agent-description}
                     {:id :settings/providers :href "/settings/providers"
                      :label-key :settings/providers :description-key :settings/providers-description}
                     {:id :settings/account :href "/settings/account"
                      :label-key :settings/account :description-key :settings/account-description}
                     {:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host current-machine-native}]
        [:current-machine-local
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native :local? true :local-available? true
                              :portal-preview? true :runner-update-check? false :identities [])}]
        [:current-machine-detailed-logging
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc-in current-machine-native
                                 [:settings :diagnostic-logging]
                                 :detailed)}]
        [:current-machine-legacy
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (runner-state/normalize-state
                        (-> current-machine-native
                            (dissoc :servers :identities)
                            (assoc :account {:status "ready"
                                             :identity_type "github"
                                             :identity_value "17421608"})))}]
        [:current-machine-confirm-sign-out
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native :account {:status :confirming-sign-out
                                                                :identity-type "email"
                                                                :identity-value "demo@example.com"})}]
        [:current-machine-switching
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native :account {:status :switching
                                                                :identity-type "github"
                                                                :identity-value "17421608"})}]
        [:current-machine-update-available
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native
                              :update {:status :available
                                       :current "0.1.0"
                                       :version "0.2.0"
                                       :size 81139619
                                       :download-url "https://agent.example.com/runner-releases/runner-0.2.0-macos-arm64.zip"
                                       :notes-url "https://agent.example.com/runner-releases/0.2.0.md"})}]
        [:current-machine-update-latest
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native
                              :update {:status :up-to-date :current "0.2.0"})}]
        [:current-machine-update-checking
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native :update {:status :checking})}]
        [:current-machine-update-downloading
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native
                              :update {:status :downloading
                                       :version "0.2.0"
                                       :size 81139619
                                       :received 34000000})}]
        [:current-machine-update-downloaded
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native
                              :update {:status :downloaded
                                       :version "0.2.0"
                                       :size 81139619
                                       :received 81139619
                                       :notes-url "https://agent.example.com/runner-releases/0.2.0.md"})}]
        [:current-machine-update-installing
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native
                              :update {:status :installing :version "0.2.0"})}]
        [:current-machine-update-unpublished
         {:section-id :settings/current-machine
          :sections [{:id :settings/current-machine :href "/settings/current-machine"
                      :label-key :settings/current-machine
                      :description-key :settings/current-machine-description}]
          :native-host (assoc current-machine-native
                              :update {:status :error :code :not-published})}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :appearance-settings
       :component appearance-settings-workspace-scene-id
       :title "Appearance settings"
       :states (mapv (fn [[id props]]
                       [id (assoc props :sections [{:id :settings/appearance :href "/settings/appearance"
                                                   :label-key :settings/appearance
                                                   :description-key :settings/appearance-description}])])
                     [[:classic {:design-system :classic}]
                      [:graphite {:design-system :graphite}]
                      [:minimal {:design-system :minimal}]
                      [:saving {:design-system :graphite :pending? true}]
                      [:save-failed {:design-system :classic :error {:message "Could not save."}}]])})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-history
       :component conversation-scene-id
       :title "Conversation history"
       :states
       [[:markdown-copy
         {:active-thread-id "thread-history"
          :items [(chat-surface/project-markdown
                   {:type :assistant :step-id "export-example" :streaming? false
                   :content (str "| Project | Status | Notes |\n| :--- | :---: | ---: |\n"
                                 "| **Atlas** | Ready | One, two |\n| `Orbit` | Draft | Say \"hi\" |\n\n"
                                 "```clojure\n(defn greet [name]\n  (str \"Hello, \" name))\n```")})]}]
        [:mermaid
         {:active-thread-id "thread-history"
          :items [(chat-surface/project-markdown
                   {:type :assistant :step-id "dependencies" :streaming? false
                    :content "```mermaid
graph TD
    DB[App DB] --> Chat[Chat DB]
    DB --> Spaces[Spaces Directory]
    Chat --> P[Presentation]
    P --> TL[Thread List Model]
    TL --> UI[Thread List View]
    Spaces -.->|可能缺失的依赖| TL

    style Chat fill:#dbeafe,color:#1e3a8a
    style P fill:#dbeafe,color:#1e3a8a
    style TL fill:#fef3c7,color:#92400e
    style Spaces fill:#fee2e2,color:#991b1b
```"})]}]
        [:mermaid-propagation
         {:active-thread-id "thread-history"
          :items [(chat-surface/project-markdown
                   {:type :assistant :step-id "propagation" :streaming? false
                    :content "```mermaid
graph TD
    DB[App DB] --> Chat[Chat DB]
    DB --> Transcript[Transcript]
    Chat -->|Cutoff| P[Presentation]
    P --> TL[Thread List]
    Transcript --> Message[Message View]

    style DB fill:#fca5a5,color:#111
    style Chat fill:#fde68a,color:#111
    style Transcript fill:#fca5a5,color:#111
    style Message fill:#fca5a5,color:#111
    style P fill:#dcfce7,color:#111
    style TL fill:#dcfce7,color:#111
```"})]}]
        [:mermaid-fallback
         {:active-thread-id "thread-history"
          :items [(chat-surface/project-markdown
                   {:type :assistant :step-id "partial" :streaming? false
                    :content (str "```mermaid\ngraph TD\n  A[\n```\n\n"
                                  "```text\ngraph TD\n  A --> B\n```\n\n"
                                  "```\ngraph TD\n  A --> B\n```\n\n"
                                  "```mermaid\ngraph TD\n  A --> B")})
                  {:type :assistant :step-id "streaming" :streaming? true
                   :content "```mermaid\ngraph TD\n  A -->"}]}]
        [:loading
         {:active-thread-id "thread-history"
          :loading? true
          :items []}]
        [:ready
         {:active-thread-id "thread-history"
          :items [{:type :user :step-id "history-user"
                   :content "Can you summarize what changed?"
                   :status :completed}
                  {:type :assistant :step-id "history-assistant"
                   :content "The selected Thread is validated and ready."
                   :streaming? false}]}]
        [:load-error
         {:active-thread-id "thread-history"
          :error "The conversation could not be loaded."
          :items []}]
        [:empty
         {:active-thread-id "thread-history"
          :items []}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-round-failure
       :component conversation-scene-id
       :title "Conversation failed round"
       :states
       [[:credential
         {:active-thread-id "thread-auth"
          :items [{:type :user :step-id "auth-user" :content "Summarize the diff."
                   :status :completed}
                  {:type :assistant :step-id "auth-failure"
                   :content "Model round failed"
                   :error {:code :model_call_failed :category :Authentication :status-code 401}
                   :error-code "auth"
                   :error-facts {:category :Authentication :status-code 401 :provider "openai"}
                   :retryable false}]}]
        [:compaction
         {:active-thread-id "thread-compaction"
          :items [{:type :assistant :step-id "compaction-failure"
                   :content "Model round failed"
                   :error {:code :model_call_failed :category :InvalidRequest
                           :stage :compaction}
                   :error-code "request"
                   :error-facts {:category :InvalidRequest :status-code 400
                                 :compaction? true}
                   :retryable false}]}]
        [:context-overflow
         {:active-thread-id "thread-overflow"
          :items [{:type :assistant :step-id "overflow-failure"
                   :content "Model round failed"
                   :error {:code :model_call_failed :model/error :context-overflow}
                   :error-code "context-overflow"
                   :error-facts {:category :ContextOverflow}
                   :retryable false}]}]
        [:image-budget
         ;; A crowded request: 15 images drop the per-side ceiling to 4096, so one
         ;; wide image would have to be scaled and the Round is refused instead.
         {:active-thread-id "thread-image-budget"
          :items [{:type :user :step-id "image-user" :content "照这 15 张参考图做一版海报。"
                   :status :completed}
                  {:type :assistant :step-id "image-budget-failure"
                   :content "Model round failed"
                   :error {:code :image_budget_exceeded
                           :image/budget
                           {:limits {:max-side 8192 :crowded-from 15 :crowded-max-side 4096
                                     :max-parts 600}
                            :images (into [{:name "封面 6000×3000.png" :width 6000 :height 3000
                                            :parts 1}]
                                          (mapv (fn [i] {:name (str "参考 " (inc i) ".png")
                                                         :width 1200 :height 1600 :parts 1})
                                                (range 14)))
                            :totals {:images 15 :parts 15}
                            :conflicts [{:name "封面 6000×3000.png" :width 6000 :height 3000
                                         :parts 1 :allowed-side 4096}]
                            :effective {:max-side 4096 :because :crowded}
                            :over? true}}
                   :error-code "image-budget"
                   :error-facts {}
                   :retryable false}]}]
        [:learning-rule
         {:active-thread-id "thread-learning-rule"
          :items [{:type :assistant :step-id "learning-failure"
                   :content "learner_question_must_be_unique"
                   :error {:code :learner_question_must_be_unique}
                   :error-code "validation"
                   :error-facts {}
                   :retryable false}]}]
        [:unknown
         {:active-thread-id "thread-unknown"
          :items [{:type :assistant :step-id "unknown-failure"
                   :content "Model round failed"
                   :error {:code :model_call_failed}
                   :error-code "unknown"
                   :error-facts {}
                   :retryable false}]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-thread-collaboration
       :component thread-collaboration-scene-id
       :title "Conversation: other Threads"
       :states
       [[:exchange
         {:active-thread-id "thread-exchange" :locale :zh
          :thread-peeks (thread-peeks-with-attention :unread-completed)
          :items [{:type :user :id "question" :content "请让 [Thread: parser-scan] 复查这次改动。"}
                  {:type :tool :id "unknown-target" :tool "send_message" :status :failed :success false
                   :arg {:to "missing" :text "复查这次改动。"} :result "Unknown Thread 'missing'."}
                  {:type :tool :id "lookup" :tool "list_threads" :status :completed :result "parser-scan"}
                  {:type :tool :id "sent" :tool-use-id "call-1" :tool "send_message" :status :completed :success true
                   :arg {:to "parser-scan" :text "请复查解析器对空输入的处理。\n\n重点检查 **空字符串** 和只有换行符的输入。"}
                   :ref {:thread "parser-scan"}}
                  {:type :user :id "reply" :content "复查完成，三个边界用例都通过了。\n\n空字符串、空行和连续换行都返回了预期结果。"
                   :source {:kind :agent :thread-id "child-1" :handle "parser-scan"
                            :origin {:turn 2 :round 3 :tool-call-id "reply"}}}
                  {:type :assistant :id "summary" :content "解析器测试通过，可以继续合并。"}]}]
        [:incoming-message
         ;; The receiver's view: an input that came from another Thread instead of
         ;; the account's user.
         {:active-thread-id "thread-collab-incoming"
          ;; Committed history carries no status: only a pending input does. A
          ;; status here would read as a delivery state this message does not have.
          :items [{:type :user :step-id "collab-child-message"
                   :content "read the parser: three failing cases in parser_test.clj"
                   ;; The origin is where in the sending Thread this arrived from:
                   ;; clicking the chip lands on that row, so the scene carries one.
                   :source {:kind :agent :thread-id "child-1" :handle "parser-scan"
                            :origin {:turn 0 :round 0 :tool-call-id "call-1"}}}
                  {:type :assistant :step-id "collab-parent-reply"
                   :content "Three failing cases is what I expected. Fix the fixture first."
                   :streaming? false}]}]
        [:incoming-without-preview
         ;; An address still opens its origin before the Thread index arrives.
         {:active-thread-id "thread-collab-incoming"
          :items [{:type :user :step-id "collab-unindexed-message"
                   :content "The fixture is fixed."
                   :source {:kind :agent :thread-id "child-2" :handle "fixture-fix"
                            :origin {:turn 1 :round 0 :tool-call-id "call-2"}}}]}]
        [:media-reply
         {:active-thread-id "demo-assets" :preview-theme {:design-system :minimal}
          :items [{:type :assistant :step-id "demo-icon" :author-label "Design"
                   :content "Here is the app icon."
                   :message-media [{:id "icon" :mime "image/png" :label "App icon"
                                    :url "/icons/my-agent-192.png" :download-label "Download icon"}]}]}]
        [:spawn-row
         ;; The sender's view: a tool row that names the Thread it created. It
         ;; stands on its own instead of folding into a tool group, because that
         ;; reference is the thing the row exists to say — and the task it handed
         ;; over is payload, so it reads in Details.
         {:active-thread-id "thread-collab-spawn"
          :items [{:type :user :step-id "collab-human"
                   :content "Check why parser_test.clj fails."
                   :source {:kind :human}}
                  {:type :tool :step-id "collab-spawn-row"
                   :tool "spawn_thread"
                   :arg {:name "Parser Scan" :task "read the parser and report"}
                   :result "{\"ref\":{\"thread\":\"parser-scan\",\"title\":\"Parser Scan\"}}"
                   :ref {:thread "parser-scan" :title "Parser Scan"}
                   :status :completed
                   :success true}
                  {:type :assistant :step-id "collab-spawn-note"
                   :content "Spawned parser-scan. It reports back in its own Turn."
                   :streaming? false}]}]
        [:spawn-row-details
         ;; The same row with Details open: what the new Thread was told to do.
         {:active-thread-id "thread-collab-spawn"
          :collapsed-tool-sections #{"collab-spawn-row::details"}
          :items [{:type :user :step-id "collab-human"
                   :content "Check why parser_test.clj fails."
                   :source {:kind :human}}
                  {:type :tool :step-id "collab-spawn-row"
                   :tool "spawn_thread"
                   :arg {:name "Parser Scan"
                         :task "Read parser_test.clj, find why the three failing cases disagree, and report the cause. Do not fix them yet."}
                   :result "{\"ref\":{\"thread\":\"parser-scan\",\"title\":\"Parser Scan\"}}"
                   :ref {:thread "parser-scan" :title "Parser Scan"}
                   :status :completed
                   :success true}]}]
        [:send-row
         ;; A send names where it wrote. What the message says is payload, so it
         ;; reads in Details; the row itself is the reference.
         {:active-thread-id "thread-collab-send"
          :items [{:type :user :step-id "collab-send-human"
                   :content "Tell parser-scan to fix the fixture first."
                   :source {:kind :human}}
                  {:type :tool :step-id "collab-send-row"
                   :tool "send_message"
                   :arg {:to "parser-scan" :text "fix the fixture before the parser"}
                   :result "{\"ref\":{\"thread\":\"parser-scan\",\"title\":\"Parser Scan\"}}"
                   :ref {:thread "parser-scan" :title "Parser Scan"}
                   :status :completed
                   :success true}
                  {:type :assistant :step-id "collab-send-note"
                   :content "Sent. parser-scan picks it up when its own Turn ends."
                   :streaming? false}]}]
        [:spawn-row-running
         ;; The same spawn while the child is still working: the chip carries the
         ;; child's own dot, so "did what I spawned finish" is answered without
         ;; opening the list.
         {:active-thread-id "thread-collab-spawn"
          :thread-peeks (thread-peeks-with-attention :running)
          :items [{:type :user :step-id "collab-human"
                   :content "Check why parser_test.clj fails."
                   :source {:kind :human}}
                  {:type :tool :step-id "collab-spawn-row"
                   :tool "spawn_thread"
                   :arg {:name "Parser Scan" :task "read the parser and report"}
                   :result "{\"ref\":{\"thread\":\"parser-scan\",\"title\":\"Parser Scan\"}}"
                   :ref {:thread "parser-scan" :title "Parser Scan"}
                   :status :completed
                   :success true}]}]
        [:send-row-unread
         ;; A send whose target finished a Turn this browser has not read: the
         ;; chip wears the Thread list's unread dot, and opening it clears that
         ;; dot everywhere.
         {:active-thread-id "thread-collab-send"
          :thread-peeks (thread-peeks-with-attention :unread-completed)
          :items [{:type :user :step-id "collab-send-human"
                   :content "Tell parser-scan to fix the fixture first."
                   :source {:kind :human}}
                  {:type :tool :step-id "collab-send-row"
                   :tool "send_message"
                   :arg {:to "parser-scan" :text "fix the fixture before the parser"}
                   :result "{\"ref\":{\"thread\":\"parser-scan\",\"title\":\"Parser Scan\"}}"
                   :ref {:thread "parser-scan" :title "Parser Scan"}
                   :status :completed
                   :success true}]}]
        [:send-row-details
         ;; The same row with Details open: the message reads as prose, and what
         ;; the call carried besides it stays visible as meta.
         {:active-thread-id "thread-collab-send"
          :collapsed-tool-sections #{"collab-send-row::details"}
          :items [{:type :user :step-id "collab-send-human"
                   :content "Tell parser-scan to fix the fixture first."
                   :source {:kind :human}}
                  {:type :tool :step-id "collab-send-row"
                   :tool "send_message"
                   :arg {:to "parser-scan"
                         :text "fix the fixture before the parser: three cases fail on the same input"}
                   :result "{\"ref\":{\"thread\":\"parser-scan\",\"title\":\"Parser Scan\"}}"
                   :ref {:thread "parser-scan" :title "Parser Scan"}
                   :status :completed
                   :success true}]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-tool-groups
       :component conversation-scene-id
       :title "Conversation tool groups"
       :states
       [[:user-actions
         {:active-thread-id "thread-1"
          :truncate-supported? true
          :copy {:message-actions "Message actions"
                 :fork "Fork from here"
                 :truncate "Truncate from here"}
          :items [{:type :user :step-id "user-1"
                   :content "Then implement the lazy hydrate approach without letting the message actions cover this text."
                   :status :completed}]}]
        [:truncate-confirmation
         {:active-thread-id "thread-1"
          :truncate-supported? true
          :truncate-pending {:step-id "user-1"}
          :copy {:truncate-title "Truncate conversation?"
                 :truncate-message "Delete this user message and everything after it. Content already extracted to the knowledge graph will not be deleted."
                 :cancel "Cancel"
                 :confirm-truncate "Truncate"}
          :items [{:type :user :step-id "user-1"
                   :content "This turn and everything after it will be removed."
                   :status :completed}]}]
        [:minimal-compact-tool-rows
         {:preview-theme {:design-system :minimal}
          :active-thread-id "thread-1" :tool-groups-expanded? true
          :items [{:type :tool :step-id "command" :tool "bash"
                   :arg {:command "git log --format=oneline --since=yesterday -- components/my-agent-minimal-ui"}
                   :result "Review the recent changes to the conversation tool rows." :status "completed"}
                  {:type :tool :step-id "poll" :tool "bash_status"
                   :arg {:process_id "proc_00000000-0000-4000-8000-000000000001"}
                   :result "[Shell process still running. Call bash_status with the process ID to check it again.]" :status "completed"}
                  {:type :tool :step-id "done" :tool "bash_status"
                   :arg {:process_id "proc_00000000-0000-4000-8000-000000000001"}
                   :result "Process finished with exit code 0." :status "completed"}]}]
        [:thread-call-splits-the-run
         ;; A call that names another Thread stands outside its neighbours, so it
         ;; ends one run and starts the next: two closed groups with the row that
         ;; matters between them, visible without opening either.
         {:active-thread-id "thread-1"
          :items [{:type :tool :step-id "split-tool-1" :tool "bash"
                   :arg {:command "git log --oneline -5"} :status "completed"}
                  {:type :tool :step-id "split-tool-2" :tool "grep"
                   :arg {:pattern "parser"} :status "completed"}
                  {:type :tool :step-id "split-spawn" :tool "spawn_thread"
                   :arg {:name "parser_scan" :task "read the parser and report"}
                   :ref {:thread "parser_scan" :title "parser_scan"}
                   :result "{\"ref\":{\"thread\":\"parser_scan\",\"title\":\"parser_scan\"}}"
                   :status "completed"}
                  {:type :tool :step-id "split-tool-3" :tool "read"
                   :arg {:path "src/parser.clj"} :status "pending"}]}]
        [:image-inspection
         (let [image (fn [id width]
                       (let [path (str "screenshots/" id ".png")]
                         {:type :tool :tool "view_media" :step-id id :status "completed"
                          :arg {:path path}
                          :images [{:alt path
                                    :src (str "data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='" width "' height='160'>"
                                              "<rect width='100%' height='100%' fill='%23e7edf1'/><rect x='8' y='8' width='40' height='8' fill='%23546c78'/>"
                                              "<text x='8' y='142' font-size='14'>" id "</text></svg>")}]}))]
           {:active-thread-id "thread-1" :tool-groups-expanded? true
            :items [{:type :tool :tool "bash" :step-id "before" :arg {:command "npm run preview"} :status "completed"}
                    (image "desktop" 260) (image "mobile" 90) (image "tablet" 200) (image "narrow" 84)
                    {:type :tool :tool "bash" :step-id "after" :arg {:command "npm run build"} :status "completed"}
                    (image "result" 300)]})]
        [:artifact-rows
         {:active-thread-id "thread-1"
          :items [{:type :tool :step-id "artifact-view" :tool "view_media"
                   :arg {:path "outputs/map.png" :objective "check the axis labels"}
                   :status "completed"}
                  {:type :tool :step-id "artifact-render" :tool "render_media"
                   :arg {:path "tmp/report.html" :width 1080 :height 720}
                   :images [{:src "data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='480' height='300'><rect width='100%' height='100%' fill='%23eef2f7'/><rect x='24' y='24' width='200' height='12' fill='%23c3cddb'/><rect x='24' y='56' width='360' height='10' fill='%23d5dde8'/><rect x='24' y='80' width='320' height='10' fill='%23d5dde8'/><rect x='24' y='140' width='120' height='120' fill='%23b7c8de'/><rect x='168' y='180' width='120' height='80' fill='%23cfdae8'/></svg>"
                             :alt "report.png"}]
                   :status "completed"}]}]
        [:learner-answer
         {:active-thread-id "thread-learning"
          :items [{:type :tool
                   :step-id "answer-1"
                   :tool "learner_answer"
                   :tool-kind "learner-answer"
                   :status :completed
                   :display-detail "completed learner answer"
                   :content-hiccup
                   [:div
                    [:p [:strong "问题"]
                     " 你的 webapp 抓取用户给出的 URL 并交给 LLM 总结。这里有什么漏洞？"]
                    [:ul {:data-task-list "true"}
                     [:li {:data-task-list-item "true" :data-task-state "selected-incorrect"}
                      [:span {:data-math "inline"} "-0.2\\ln(0.2)+0.5\\ln(0.5)+0.3\\ln(0.3)"]]
                     [:li {:data-task-list-item "true" :data-task-state "correct"}
                      [:span {:data-math "inline"} "-\\ln(0.5)"]]
                     [:li {:data-task-list-item "true" :data-task-state "neutral"}
                      "目标响应可能过大，只限制响应大小即可"]
                     [:li {:data-task-list-item "true" :data-task-state "neutral"}
                      "抓取公开网页没有实质风险"]]
                    [:p [:strong "把握程度"] " 75%"]
                    [:p [:strong "思路"] " URL 抓取把网络访问权限交给了不可信输入。"]
                    [:p [:strong "Why"] " 应校验最终目标 IP，并防止 DNS rebinding 与跳转绕过。"]]}]}]
        [:streaming
         {:active-thread-id "thread-1"
          :items [{:type :assistant :step-id "assistant-1"
                   :content "I found the relevant area and am checking the implementation."
                   :streaming? false}
                  {:type :tool :step-id "tool-1" :tool "read"
                   :arg {:path "src/core.clj"} :status "completed"}
                  {:type :tool :step-id "tool-2" :tool "grep"
                   :arg {:pattern "dispatch"} :status "completed"}
                  {:type :tool :step-id "tool-3" :tool "bash"
                   :arg {:command "clojure -X:test"} :status "running"}
                  {:type :assistant :step-id "assistant-2"
                   :content "The first path is clean; I am checking one more case."
                   :streaming? true}
                  {:type :tool :step-id "tool-4" :tool "read"
                   :arg {:path "test/core_test.clj"} :status "pending"}
                  {:type :tool :step-id "tool-5" :tool "grep"
                   :arg {:pattern "edge case"} :status "pending"}]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-live
       :component ::streaming-conversation
       :title "Conversation live session"
       :states [[:streaming {} {:initial-events [[::init-streaming-session]]}]
                [:long-reply {:long-reply? true} {:initial-events [[::init-streaming-session false false true]]}]
                [:annotation {:review? true} {:initial-events [[::init-streaming-session true]]}]
                [:annotation-long {:review? true} {:initial-events [[::init-streaming-session true true]]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-window
       :component ::streaming-conversation :title "Conversation history window"
       :states [[:tail {:history? true} {:initial-events [[::init-chat-window :tail]]}]
                [:middle {:history? true} {:initial-events [[::init-chat-window :middle]]}]
                [:near-latest {:history? true} {:initial-events [[::init-chat-window :near-latest]]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :conversation-diff
       :component conversation-diff-scene-id
       :title "Conversation diff"
       :states
       [[:plain
         {:active-thread-id "thread-plain-diff"
          :collapsed-tool-sections #{"plain-diff::details"}
          :diff-enhancements
          {(chat-surface/conversation-diff-request-key "thread-plain-diff" plain-diff-item)
           {:status :ready :review-diff plain-render-model}}
          :tool-groups-expanded? true
          :items [plain-diff-item]}]
        [:difftastic
         {:active-thread-id "thread-difftastic-diff"
          :collapsed-tool-sections #{"difftastic-diff::details"}
          :diff-enhancements
          {difftastic-request-key {:status :ready
                                   :review-diff difftastic-render-model}}
          :tool-groups-expanded? true
          :items [difftastic-diff-item]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :kernel-cell
       :component conversation-scene-id :title "Kernel cell attachments"
       :states
       [[:agent-message
         {:active-thread-id "kernel-thread" :truncate-supported? true
          :items [{:type :user :source "agent_rlm" :step-id "agent-message-1"
                   :sender-agent-id "agent-safety-review" :message-id "message-review-1"
                   :content "Safety review reports a blocked task. This message is from another agent, not a new human authorization."}]}]
        [:process-notification
         {:active-thread-id "kernel-thread"
          :truncate-supported? true
          :items [{:type :user :source "kernel_process" :step-id "process-completed-1"
                   :content "process_id: process-1; exit_code: 0; duration_ms: 4250"
                   :status "completed"}]}]
        [:collected
         {:active-thread-id "kernel-thread"
          :tool-groups-expanded? true
          :collapsed-tool-sections #{"kernel-cell::details"}
          :items [{:type :tool :tool "clojure_eval" :step-id "kernel-cell"
                   :arg {:code "(def summary {:count 3})\nsummary"}
                   :result "{:count 3}" :status "completed"
                   :kernel-records
                   [{:event-id "diff-1" :ordinal 0
                     :attachment {:kind "diff" :resolved-path "src/core.clj"
                                  :old "(def n 1)" :new "(def n 2)"}}
                    {:event-id "process-1" :ordinal 1
                     :attachment {:kind "process" :process-id "process-1"
                                  :operation "start" :status "running"}}]}]}]
        [:failed-cell
         {:active-thread-id "kernel-thread" :tool-groups-expanded? true
          :items [{:type :tool :tool "clojure_eval" :step-id "failed-cell"
                   :arg {:code "(agent.process/start! {:command \"build\"})\n(throw (ex-info \"failed\" {}))"}
                   :status "failed" :result "Cell failed; side effects may have occurred."
                   :kernel-records [{:event-id "process-2" :ordinal 0
                                     :attachment {:kind "process" :process-id "process-2"
                                                  :operation "start" :status "running"}}]}]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :thread-title
       :component thread-title-scene-id
       :title "Thread title"
       :states
       [[:active {} {:initial-events [[thread-selector-scene-init-id thread-selector-state]]}]
        [:archived {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state
                                      [:resources [:rf.scope/global :session/index {}]
                                       :data :sessions "thread-grouping" :archived?] true)]]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :thread-selector
       :component thread-selector-scene-id
       :title "Thread selector"
       :states
       [[:grouped {}
         {:initial-events [[thread-selector-scene-init-id thread-selector-state]]}]
        [:local-worktree {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc thread-selector-state :rf2/native-host
                                   {:worktree-bindings
                                    {:runner-id "runner-bbbbbbbb"
                                     :entries [{:thread-id "thread-grouping"
                                                :directory "/Users/demo/workspace/synapse-thread-grouping"}]}})]]}]
        [:local-worktree-zh {}
         {:initial-events [[thread-selector-scene-init-id
                            (-> thread-selector-state
                                (assoc-in [:ui :i18n :locale] :zh)
                                (assoc-in [:rf2/native-host :worktree-bindings]
                                          {:runner-id "runner-bbbbbbbb"
                                           :entries [{:thread-id "thread-grouping"
                                                      :directory "/Users/demo/workspace/synapse-thread-grouping"}]}))]]}]
        ;; One state per indicator: the open Thread shows a spinner while a Turn
        ;; runs, a settled Thread this client has not read shows a green dot, and
        ;; a Thread that stopped with a failed Round shows the warning dot.
        [:attention {}
         {:initial-events [[thread-selector-scene-init-id
                            (-> thread-selector-state
                                (assoc-in [:ui :thread-attention]
                                          {:seen-at {"thread-vault" 0
                                                     "thread-vault-search" 0}})
                                (assoc-in [:ui :page-hidden?] false))]]}]
        ;; The rail reads its copy from the locale runtime, exactly as in the app,
        ;; so this state pins the locale in the store instead of passing a prop
        ;; only this scene understood.
        [:grouped-zh {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state [:ui :i18n :locale] :zh)]]}]
        [:windows-paths {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-windows-paths [:ui :i18n :locale] :zh)]]}]
        [:windows-paths-mobile {:mobile? true}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-windows-paths [:ui :i18n :locale] :zh)]]}]
        [:branch-open {}
         {:initial-events [[thread-selector-scene-init-id branch-activity]]}]
        [:branch-folded {}
         {:initial-events [[thread-selector-scene-init-id folded-branch-activity]]}]
        [:branch-folded-mobile {:mobile? true}
         {:initial-events [[thread-selector-scene-init-id folded-branch-activity]]}]
        [:search {:mobile? false}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state
                                      [:ui :thread-filter-title] "plan")]]}]
        ;; Three depths in one folder with a leaf beside every branch, and the
        ;; open Thread two levels down: the state where a row's indent, the
        ;; branch rail and each row's own chevron have to agree.
        [:deep-nest {}
         {:initial-events [[thread-selector-scene-init-id thread-selector-deep-nest]]}]
        [:deep-nest-mobile {:mobile? true}
         {:initial-events [[thread-selector-scene-init-id thread-selector-deep-nest]]}]
        [:mobile {:mobile? true}
         {:initial-events [[thread-selector-scene-init-id thread-selector-state]]}]
        [:generating-title {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state [:ui :thread-title :generate]
                                      {:thread-id "thread-grouping" :status :pending})]]}]
        [:title-generation-failed {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state [:ui :thread-title :generate]
                                      {:thread-id "thread-grouping" :status :error
                                       :error :thread/title-generation-failed})]]}]
        [:tag-filter {}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state
                                      [:ui :thread-filter-tag-ids]
                                      ["tag-planning" "tag-review"])]]}]
        [:tag-editor {:mobile? true}
         {:initial-events [[thread-selector-scene-init-id
                            (assoc-in thread-selector-state
                                      [:ui :thread-tag-editor]
                                      {:open? true :thread-id "thread-grouping"
                                       :draft "" :color nil :renaming nil
                                       :confirming-delete nil :pending? nil :error nil})]]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :kernel-profile
       :component kernel-profile-scene-id :title "Execution profile"
       :states [[:tools {:value "tools"}]
                [:clojure {:value "clojure_eval"}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :context-compaction
       :component compaction-scene-id :title "Context compaction"
       :states [[:collapsed {:status "committed" :timestamp "2026-11-02T08:00:00Z" :reason "context_pressure" :input-tokens 240000
                             :summary "Goal: implement context compaction\nProgress: typed records committed\nNext: verify queued input"}]
                [:expanded {:status "committed" :expanded? true :reason "agent_request"
                            :summary "Goal: implement context compaction\nConstraints: preserve original conversation\nNext: verify queued input"}]
                [:in-progress {:status "compacting"}]
                [:failed {:status "failed" :error "Original history was preserved."}]
                [:cancelled {:status "cancelled"}]
                [:narrow {:status "committed" :expanded? true :narrow? true :input-tokens 240000
                          :summary "Goal: continue the task with a bounded summary."}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :kernel
       :component kernel-scene-id
       :title "Jolt Kernel"
       :states [[:not-started {:status-label "Not started" :disabled? false}]
                [:ready {:status-label "Ready" :tone :success
                         :kernel-id "kernel-thread-1" :generation 2}]
                [:busy {:status-label "Running" :tone :info
                        :kernel-id "kernel-thread-1" :generation 2}]
                [:lost {:status-label "Lost" :tone :danger :generation 2
                        :notice-text "Kernel exited unexpectedly. Variables and kernel tasks were lost; side effects may have occurred."}]
                [:offline {:status-label "Runner offline · last seen ready"
                           :tone :warning :disabled? true
                           :kernel-id "kernel-thread-1" :generation 2}]
                [:pending {:status-label "Restart requested" :tone :warning
                           :pending? true :generation 2}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :thread-details
       :component details-scene-id
       :title "Thread details"
       :states
       [[:loading
         (assoc details-ready
                :detail-loaded? false
                :resource {:status :loading
                           :has-data? false
                           :loading? true
                           :display-state :loading})]
        [:ready details-ready]
        [:change-model (assoc details-ready :preview? true
                              :model-editor {:open? true :model-id "replacement" :save? true
                                             :options [{:value "replacement" :label "Replacement"}]
                                             :efforts ["low" "high"] :effort "high"})]
        [:compact (assoc details-ready :compact? true)]
        [:statistics-en (assoc details-ready :locale :en)]
        [:dsh-usage (assoc details-ready
                           :runtime {:kind :dsh :preset-id "standard"}
                           :agent {:id "normal" :name "Normal"}
                           :model {}
                           :context nil
                           :statistics {:turns 12 :rounds 78
                                        :last-request-input-tokens 80127
                                        :input-tokens 3755503 :cached-input-tokens 378112
                                        :output-tokens 20254 :total-tokens 3775757
                                        :cache-hit (/ 378112 3755503)})]
        [:dsh-headless (assoc details-ready
                              :runtime {:kind :dsh}
                              :agent {:id "normal" :name "Normal"}
                              :model {}
                              :context nil)]
        [:agy-runtime (assoc details-ready
                             :runtime {:kind :agy :model "gemini-4-neon" :thought-level "high"}
                             :agent {:id "normal" :name "Normal"}
                             :model {}
                             :context nil)]
        [:statistics-no-cache (update details-ready :statistics dissoc :cache-hit)]
        [:statistics-new-session (assoc details-ready :context nil :statistics {:turns 0 :rounds 0})]
        [:reconnecting
         (assoc details-ready
                :resource {:status :error
                           :has-data? true
                           :loading? false
                           :reconnecting? true
                           :error {:message "The session connection was interrupted."}
                           :display-state :ready})]
        [:load-error
         (assoc details-ready
                :detail-loaded? false
                :resource {:status :error
                           :has-data? false
                           :loading? false
                           :reconnecting? false
                           :error {:message "The thread service is unavailable."}
                           :display-state :error})]
        [:empty
         (assoc details-ready
                :active-thread-id nil
                :detail-loaded? false
                :resource {:status :loading
                           :has-data? false
                           :display-state :loading})]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :command-error-dialog
       :component error-dialog-scene-id
       :title "Command error dialog"
       :states
       [[:long-message {}
         {:initial-events
          [[error-dialog-scene-init-id
            {:source :runner :action :thread/create :op :start-thread}
            {:message "The command could not be completed because the selected runner disconnected while the request was being prepared. Reconnect the runner and try again."
             :http-status 503}]]}]
        [:delete-busy {}
         {:initial-events
          [[error-dialog-scene-init-id
            {:source :thread-selector :action "thread-selector/delete" :op "threads/delete"}
            {:message "HTTP 409" :http-status 409
             :response-body {:error {:code "session_busy"}}}]]}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :agent-config :component agent-config-scene-id
       :title "Agent configuration"
       :states
       [[:ready
         {:state :ready
          :capability? true
          :agent-id "kimi"
          :workdir-id "synapse"
          :included-count 1
          :total-count 2
          :agent-options [{:value "kimi" :label "Kimi"}]
          :workdirs [{:id "synapse" :name "synapse"}]
          :pending-paths #{}
          :skills [{:name "test-quality"
                    :display-name "Test quality"
                    :description "Choose the smallest deterministic test layer."
                    :path "/workspace/.agents/skills/test-quality/SKILL.md"
                    :scope "workspace"
                    :included? true}
                   {:name "impeccable"
                    :display-name "Impeccable"
                    :description "Refine interface hierarchy, layout, and interaction."
                    :path "/workspace/.agents/skills/impeccable/SKILL.md"
                    :scope "workspace"
                    :included? false}]}]
        [:unavailable
         {:state :unavailable
          :capability? false
          :included-count 0
          :total-count 0}]]})
     (pb/module-scenes
      {:app-ns "my-agent-web" :module-id :providers :component providers-scene-id
       :title "AI Providers"
       :states
       [[:missionary-key
         {:model-status {:missionary? true
                         :providers [{:provider "kimi" :configured false}
                                     {:provider "opencode-go" :configured false}
                                     {:provider "minimax" :configured false}]
                         :custom-providers []}
          :selected-provider "kimi"}]
        [:chatgpt-signed-out
         {:chatgpt {:state :signed_out}
          :model-status provider-model-status
          :selected-provider "chatgpt"}]
        [:chatgpt-connected
         {:chatgpt {:state :signed_in
                    :account-fields [{:id :display-name
                                      :label "Account"
                                      :value "operator@example.com"}]}
          :model-status provider-model-status
          :selected-provider "chatgpt"}]
        [:chatgpt-authorization-pending
         {:chatgpt {:state :device_authorization_pending
                    :verification-uri "https://chatgpt.com/device"
                    :user-code "ABCD-EFGH"
                    :expires-in-seconds 600}
          :model-status provider-model-status
          :selected-provider "chatgpt"}]
        [:configured-key
         {:chatgpt {:state :signed_in}
          :model-status provider-model-status
          :selected-provider "kimi"}]
        [:replace-key
         {:chatgpt {:state :signed_in}
          :model-status (with-provider-status "kimi" {:editing true})
          :selected-provider "kimi"}]
        [:unconfigured-key
         {:chatgpt {:state :signed_in}
          :model-status provider-model-status
          :selected-provider "minimax"}]
        [:opencode-go-configured
         {:model-status (go-provider-model-status true go-models)
          :selected-provider "opencode-go"}]
        [:opencode-go-picker
         {:model-status (go-provider-model-status true go-models)
          :start-model-editor? true
          :selected-provider "opencode-go"}]
        [:opencode-go-empty
         {:model-status (go-provider-model-status true [])
          :selected-provider "opencode-go"}]
        [:opencode-go-replace-key
         {:chatgpt {:state :signed_in}
          :model-status (with-provider-status "opencode-go" {:editing true})
          :selected-provider "opencode-go"}]
        [:opencode-go-unconfigured
         {:model-status (go-provider-model-status false [])
          :selected-provider "opencode-go"}]
        [:custom-provider
         {:chatgpt {:state :signed_in}
          :model-status custom-provider-model-status
          :selected-provider "custom-openrouter"}]
        [:custom-provider-empty
         {:chatgpt {:state :signed_in}
          :model-status (assoc custom-provider-model-status :custom-providers [])
          :selected-provider "chatgpt"}]
        [:custom-provider-anthropic
         {:chatgpt {:state :signed_in}
          :model-status custom-provider-model-status
          :selected-provider "custom-anthropic"}]
        [:custom-provider-edit
         {:chatgpt {:state :signed_in}
          :model-status custom-provider-model-status
          :selected-provider "custom-openrouter"
          :start-editing? true}]
        [:custom-model-edit
         {:chatgpt {:state :signed_in}
          :model-status custom-provider-model-status
          :selected-provider "custom-openrouter"
          :start-model-editor? true}]
        [:custom-model-preset
         {:chatgpt {:state :signed_in}
          :model-status (assoc custom-provider-model-status :missionary? true)
          :selected-provider "custom-openrouter"
          :start-model-editor? true
          :model-draft (custom-model/update-draft
                        (custom-model/model-draft "custom-openrouter" nil)
                        :model "gpt-5.6-sol")}]
        [:custom-model-free-form
         {:chatgpt {:state :signed_in}
          :model-status (assoc custom-provider-model-status :missionary? true)
          :selected-provider "custom-openrouter"
          :start-model-editor? true
          :model-draft (-> (custom-model/model-draft "custom-openrouter" nil)
                           (custom-model/update-draft :model "vendor/private-llm")
                           (custom-model/update-draft :context-window "131072")
                           (custom-model/update-draft :max-output-tokens "8192")
                           (custom-model/update-draft :compaction-template-id "handoff-v1"))}]
        [:loading
         {:chatgpt {:state :loading}
          :model-status nil
          :selected-provider "chatgpt"}]]})))))

(defn audit-scenes
  "Opt-in color audit cells backed by the same views and fixtures as the Catalog."
  [scenes]
  (let [by-id (into {} (map (juxt :id identity)) scenes)
        row "[role='treeitem'][data-thread-id] > ui-tree-item-label"
        hover {:target (str row ":not([data-selected])")
               :selected (str row "[data-selected]")}
        layouts [[:my-agent-web.ui.admin/ready "desktop"]
                 [:my-agent-web.ui.admin/ready "mobile"]
                 [:my-agent-web.ui.thread-selector/grouped "desktop" hover]
                 [:my-agent-web.ui.spaces/bot-work "desktop" hover
                  ["[data-region=thread-list-surface]"
                   "[data-section=Spaces] > ui-collapsible-panel"
                   "[data-section=Bots] [data-bot-directory]"
                   "[data-section=Threads] [data-region=thread-list-items]"]]
                 [:my-agent-web.ui.thread-selector/mobile "mobile"]
                 [:my-agent-web.ui.settings-workspace/missionary "desktop"]
                 [:my-agent-web.ui.settings-workspace/missionary "mobile"]]]
    (for [[id viewport hover same-background] layouts
          system ds/design-systems
          :let [scene (or (by-id id) (throw (ex-info "Missing audit fixture" {:scene id})))
                suffix (str viewport "." (name system) ".light")]]
      (-> scene
          (assoc :id (keyword (str (namespace id) ".audit." (name id)) suffix)
                 :title (str (name id) " · " suffix)
                 :audit (cond-> {:scene id :viewport viewport :theme (name system) :mode "light"}
                          same-background (assoc :same-background same-background)
                          hover (assoc :hover hover)))
          (assoc-in [:args :preview-theme] {:design-system system})))))
