(ns com.zihao.my-agent-web.rf2.ui.thread-list.view
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as surface]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.agents.event :as agents-event]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.kernel.view :as kernel]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-model]
   [com.zihao.my-agent-web.rf2.ui.native-host.sub :as native-sub]
   [com.zihao.my-agent-web.rf2.ui.runner-picker.view :as runner-picker]
   [com.zihao.my-agent-web.rf2.ui.spaces.view :as spaces]
   [com.zihao.my-agent-web.rf2.ui.thread-list.event :as event]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model :as model]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model-options :as options]
   [com.zihao.my-agent-web.rf2.ui.thread-list.sub :as sub]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [re-frame.core :as rf]
   [re-frame.views]))

(defn- workdir-options [t workdirs]
  (into [{:value "" :label (t :folder/none-selected)}]
        (map (fn [{:keys [id name path]}]
               {:value id :label (or name path id (t :folder/untitled))
                :keywords (filterv some? [id path])}))
        workdirs))

(defn- runtime-label [t runtime-id]
  (case runtime-id
    "dsh" (t :thread/runtime-dsh)
    "agy" (t :thread/runtime-agy)
    (t :thread/runtime-builtin)))

(defn- runtime-agent-hint [t runtime-id]
  (case runtime-id
    "agy" (t :thread/runtime-agy-agent-hint)
    (t :thread/runtime-dsh-agent-hint)))

(defn- agent-props [t picker runtime workflow bot-id dispatch]
  (if picker
    {:status (:status picker)
     :stale? (:stale? picker)
     :locked? (boolean (:locked? picker))
     :hint (when (:locked? picker) (runtime-agent-hint t runtime))
     :disabled? (or (not= :success (:status picker)) (boolean (:locked? picker)))
     :value (or (:id picker) "")
     :items (into (if (and bot-id (not (:locked? picker))) [{:value "" :label (t :thread/bot-default)}] [])
                  (map (fn [{:keys [id name builtin]}]
                         {:value id :label name :keywords [id]
                          :description (t (if builtin :agents/built-in :agents/custom))}))
                  (:agents picker))
     :action model/set-new-thread-agent-action
     :on-select #(dispatch [event/set-new-thread-agent-id %])}
    {:value workflow
     :items [{:value "agent" :label (t :thread/workflow-agent)}
             {:value "learn-teach" :label (t :thread/workflow-learning)}]
     :action model/set-new-thread-workflow-action
     :on-select #(dispatch [event/set-new-thread-workflow-id %])}))

(defn- new-thread-props
  [t {:keys [new-thread-modal workdirs model-options split-server? fixed-agent?
             runners create-disabled? create-error runner-picker-open? agent-picker
             runtime-picker runtime-owns-model? external-runtime? bot-disabled? non-native-disabled?
             bots stale-bot? sandboxes preset-resource local-folder-picker]} dispatch]
  (let [{:keys [runtime workflow model-id reasoning-effort runtime-model runtime-thought-level
                runner-id workdir-id bot-id environment machine]} new-thread-modal
        native? (not (#{"server" "sandbox"} environment))
        stale-machine? (and (= "sandbox" environment) (not (some #(= machine (:machine %)) sandboxes)))
        runtime-models (:models preset-resource)]
    {:t t :icon icons/icon
     :runner-picker runner-picker/picker :profile-selector kernel/profile-selector
     :new-thread-modal new-thread-modal
     :runtime-picker
     (when runtime-picker
       {:id "rf2-new-thread-runtime" :label (t :thread/runtime-label) :show-label? true :show-trigger? true
        :value (:value runtime-picker) :attrs {:data-action model/set-new-thread-runtime-action}
        :items (mapv (fn [rt] {:value rt :label (runtime-label t rt) :keywords [rt]})
                     (:runtimes runtime-picker))
        :on-select #(dispatch [event/set-new-thread-runtime-id %])})
     :identity-picker
     (when bots
       {:id "rf2-new-thread-identity" :label (t :thread/identity) :show-label? true :show-trigger? true
        :disabled? (boolean bot-disabled?)
        :value (or bot-id "") :attrs {:data-action "thread-list/set-new-thread-bot"}
        :items (into [{:value "" :label (t :thread/myself)}]
                     (map (fn [{:keys [id name]}]
                            {:value id :label name :keywords [id] :disabled (boolean bot-disabled?)}))
                     bots)
        :on-select #(dispatch [event/set-new-thread-bot-id %])})
     :agent (agent-props t agent-picker runtime workflow bot-id dispatch)
     :on-retry-agents #(dispatch [agents-event/load-id])
     :environment-picker
     (when (and fixed-agent? split-server? (or machine (seq sandboxes)))
       {:id "rf2-new-thread-environment" :label (t :thread/environment) :show-label? true :show-trigger? true
        :value (if (= environment "sandbox") (str "sandbox:" machine) environment)
        :attrs {:data-action "thread-list/set-new-thread-environment"}
        :items (into [{:value "native" :label (t :thread/runner-environment)}]
                     (map (fn [{:keys [machine name]}]
                            {:value (str "sandbox:" machine) :disabled (boolean non-native-disabled?)
                             :label (str (t :thread/sandbox-environment) " · " (or name machine))}))
                     sandboxes)
        :on-select (fn [value]
                     (if (= "native" value)
                       (dispatch [event/set-new-thread-environment-id value nil])
                       (dispatch [event/set-new-thread-environment-id "sandbox" (subs value (count "sandbox:"))])))})
     :show-runner? (and split-server? native?)
     :show-workdir? native?
     :runners runners
     :runner-picker-open? runner-picker-open?
     :on-runner #(dispatch [event/set-new-thread-runner-id %])
     :show-model? (not runtime-owns-model?)
     :model-items (when-not runtime-owns-model?
                    (options/items t (model/new-thread-model-options model-options (t :thread/default-model))))
     :model-action model/set-new-thread-model-action
     :on-model #(dispatch [event/set-new-thread-model-id %])
     :efforts (when-not runtime-owns-model?
                (mapv (fn [effort] {:effort effort :label (options/effort-label t effort)})
                      (model/reasoning-effort-options model-options model-id)))
     :selected-effort reasoning-effort
     :effort-action model/set-new-thread-reasoning-effort-action
     :on-effort #(dispatch [event/set-new-thread-reasoning-effort-id %])
     :show-presets? (and native? (not bot-id) (model/runtime-preset-selection? runtime) runner-id workdir-id)
     :show-runtime-models? (and native? (not bot-id) (model/runtime-models? runtime) runner-id workdir-id)
     :preset-resource preset-resource
     :on-retry-presets #(dispatch [event/load-presets-id])
     :on-preset #(dispatch [event/set-preset-id %])
     :runtime-model-action model/set-new-thread-runtime-model-action
     :on-runtime-model #(dispatch [event/set-runtime-model-id %])
     :runtime-efforts (when (seq runtime-models)
                        (mapv (fn [effort] {:effort effort :label (options/effort-label t effort)})
                              (model/runtime-thought-levels runtime-models runtime-model)))
     :selected-runtime-effort runtime-thought-level
     :runtime-effort-action model/set-new-thread-runtime-thought-level-action
     :on-runtime-effort #(dispatch [event/set-runtime-thought-level-id %])
     :show-profile? (and split-server? (not fixed-agent?) (not= "learn-teach" workflow))
     :on-profile #(dispatch [event/set-new-thread-execution-profile-id %])
     :workdir-items (workdir-options t workdirs)
     :has-workdirs? (boolean (seq workdirs))
     :workdir-action model/set-new-thread-workdir-action
     :on-workdir #(dispatch [event/set-new-thread-workdir-id %])
     :no-workdirs? (and split-server? native? (empty? workdirs))
     :local-folder-picker local-folder-picker
     :add-local-folder-action model/add-local-folder-action
     :on-add-local-folder (when (:available? local-folder-picker)
                            #(dispatch [event/add-local-folder-id]))
     :add-action model/open-add-workdir-modal-action
     :on-add (when-not split-server? #(dispatch [event/open-add-workdir-modal-id]))
     :close-action model/close-new-thread-modal-action
     :on-close #(dispatch [event/close-new-thread-modal-id])
     :create-disabled? create-disabled?
     :create-error (cond stale-bot? (t :thread/bot-unavailable)
                         stale-machine? (t :thread/sandbox-unavailable)
                         (and external-runtime? (or bot-id (not native?))) (t :thread/runner-required)
                         :else create-error)
     :create-action model/create-thread-action
     :on-create #(dispatch [event/create-thread-requested-id])}))

(defn render-new-thread-modal [t render-model]
  [ds/new-thread (new-thread-props t render-model (or (:dispatch render-model)
                                                     (:dispatch (rf/capture-frame))))])

(rf/reg-sub ::spaces? (fn [db _] (surface/capability? db :spaces)))

(rf/reg-view panel-adapter
  [{:keys [mobile? on-thread-select on-thread-open on-open-graph]}]
  (let [{:keys [settings-available? admin-available? knowledge-graph-available?
                new-thread-modal add-workdir-modal] :as render-model} @(subscribe [sub/render-model-id])
        native-state @(subscribe [native-sub/state-id])
        page @(subscribe [route-event/page-id])
        directory? (and @(subscribe [::spaces?]) (#{:pages/chat :pages/spaces :pages/items :pages/knowledge-graph} page))
        bot-names (when directory? @(subscribe [spaces/bot-names]))
        t (i18n/translator @(subscribe (i18n/locale-query)))]
    [ds/thread-list
     {:t t :icon icons/icon :mobile? mobile? :on-thread-open on-thread-open
      :selector {:t t :mobile? mobile? :directory-bot-names bot-names
                 :thread-worktree #(native-model/thread-worktree native-state %)
                 :on-thread-select on-thread-select
                 :on-create-requested [event/open-new-thread-modal-id]}
      :navigation (when directory?
                    (fn [selector] [spaces/navigation {:selector selector :bot-names bot-names
                                                       :row-options {:mobile? mobile? :on-thread-open on-thread-open
                                                                     :thread-worktree #(native-model/thread-worktree native-state %)}
                                                       :on-thread-select on-thread-select}]))
      :knowledge-graph-link (when knowledge-graph-available? (route-event/link-attrs "/knowledge-graph" on-open-graph))
      :admin-link (when admin-available? (route-event/link-attrs "/admin"))
      :settings-link (when settings-available? (route-event/link-attrs "/settings"))
      :new-thread-props (when (:open? new-thread-modal) (new-thread-props t render-model dispatch))
      :add-workdir-props
      (when (:open? add-workdir-modal)
        {:t t :icon icons/icon
         :add-workdir-modal add-workdir-modal
         :close-action model/close-add-workdir-modal-action
         :on-close #(dispatch [event/close-add-workdir-modal-id])
         :path-action model/set-add-workdir-path-action
         :on-path #(dispatch [event/set-add-workdir-path-id %])
         :name-action model/set-add-workdir-name-action
         :on-name #(dispatch [event/set-add-workdir-name-id %])
         :create-action model/create-workdir-action
         :on-create #(dispatch [event/create-workdir-requested-id])})}]))

(defn panel
  ([] (panel nil))
  ([options]
   [panel-adapter options]))
