(ns com.zihao.my-agent-web.rf2.ui.thread-list.event
  (:require
   [com.zihao.my-agent-web.rf2.ui.agents.event :as agents-event]
   [com.zihao.my-agent-web.rf2.ui.agents.model :as agents]
   [com.zihao.my-agent-web.rf2.ui.native-host.bridge :as native-host-bridge]
   [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-host-model]
   [com.zihao.my-agent-web.rf2.ui.spaces.source :as spaces]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model :as model]
   [com.zihao.my-agent-web.rf2.ui.thread-list.paths :as paths]
   [com.zihao.my-agent-web.rf2.ui.mobile.model :as mobile-model]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as selector-model]
   [re-frame.core :as rf]))

(def open-new-thread-modal-id ::open-new-thread-modal)
(def close-new-thread-modal-id ::close-new-thread-modal)
(def set-new-thread-model-id ::set-new-thread-model)
(def set-new-thread-workflow-id ::set-new-thread-workflow)
(def set-new-thread-runtime-id ::set-new-thread-runtime)
(def set-new-thread-agent-id ::set-new-thread-agent)
(def set-new-thread-bot-id ::set-new-thread-bot)
(def set-new-thread-environment-id ::set-new-thread-environment)
(def set-new-thread-execution-profile-id ::set-new-thread-execution-profile)
(def set-new-thread-reasoning-effort-id ::set-new-thread-reasoning-effort)
(def set-new-thread-workdir-id ::set-new-thread-workdir)
(def set-new-thread-runner-id ::set-new-thread-runner)
(def set-new-thread-task-enabled-id ::set-new-thread-task-enabled)
(def set-new-thread-task-schema-id ::set-new-thread-task-schema)
(def set-new-thread-task-goal-id ::set-new-thread-task-goal)
(def create-thread-requested-id ::create-thread-requested)
(def create-thread-succeeded-id ::create-thread-succeeded)
(def create-thread-failed-id ::create-thread-failed)
(def open-add-workdir-modal-id ::open-add-workdir-modal)
(def close-add-workdir-modal-id ::close-add-workdir-modal)
(def set-add-workdir-path-id ::set-add-workdir-path)
(def set-add-workdir-name-id ::set-add-workdir-name)
(def create-workdir-requested-id ::create-workdir-requested)
(def create-workdir-succeeded-id ::create-workdir-succeeded)
(def create-workdir-failed-id ::create-workdir-failed)
(def models-loaded-id ::models-loaded)
(def models-failed-id ::models-failed)
(def load-models-fx-id ::load-models)
(def load-presets-id ::load-presets)
(def set-preset-id ::set-preset)
(def set-runtime-model-id ::set-runtime-model)
(def set-runtime-thought-level-id ::set-runtime-thought-level)
(def add-local-folder-id ::add-local-folder)
(def add-local-folder-resolved-id ::add-local-folder-resolved)
(def add-local-folder-failed-id ::add-local-folder-failed)
(def sync-local-folder-from-catalogue-id ::sync-local-folder-from-catalogue)
(def sync-local-folder-timeout-id ::sync-local-folder-timeout)
(def ^:private folder-sync-timeout-ms 5000)

(rf/reg-fx
 ::pick-local-folder
 (fn [_ {:keys [runner-id before-paths]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (native-host-bridge/request! :add-directory {})
         (.then (fn [state]
                  (let [raw-state (js->clj state :keywordize-keys true)
                        normalized (native-host-model/normalize-state raw-state)
                        after-paths (model/native-directory-paths
                                     {:rf2/native-host normalized})]
                    (dispatch [:com.zihao.my-agent-web.rf2.ui.native-host.event/state-received raw-state])
                    (dispatch [add-local-folder-resolved-id
                               {:runner-id runner-id
                                :before-paths before-paths
                                :after-paths after-paths}]))))
         (.catch (fn [_]
                   (dispatch [add-local-folder-failed-id runner-id])))))))

(rf/reg-fx
 ::schedule-folder-sync-timeout
 (fn [_ {:keys [token delay-ms]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (js/setTimeout #(dispatch [sync-local-folder-timeout-id token])
                    (or delay-ms folder-sync-timeout-ms)))))

(rf/reg-fx
 ::request-presets
 (fn [_ {:keys [binding token]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/request! {:url "/api/agent-presets" :method :post :body binding})
         (.then #(dispatch [::presets-loaded token %]))
         (.catch #(dispatch [::presets-failed token (chat-surface/error->data %)]))))))

(rf/reg-event
 load-presets-id
 (fn [{:keys [db]} _]
   (let [binding (model/preset-binding db)
         token (random-uuid)]
     {:db (-> db
              (assoc-in [:ui :agent-presets] {:binding binding :token token})
              (update-in paths/new-thread-modal-path dissoc :preset-id :runtime-model :runtime-thought-level))
      :fx (when binding [[::request-presets {:binding binding :token token}]])})))

(rf/reg-event
 ::presets-loaded
 (fn [{:keys [db]} [_ token response]]
   (when (= token (get-in db [:ui :agent-presets :token]))
     (let [presets (:presets response)
           models (:models response)
           default-preset (:id (or (some #(when (or (:is-default %) (:is_default %)) %) presets)
                                   (first presets)))
           default-model (or (some-> (some #(when (or (:is-default %) (:is_default %)) %) models) :id)
                             (:default-model response)
                             (:default_model response)
                             (:id (first models)))
           default-thought (model/resolved-runtime-thought-level
                            models
                            default-model
                            (or (:default-thought-level response) (:default_thought_level response)))]
       {:db (cond-> db
              (some? presets) (-> (assoc-in [:ui :agent-presets :presets] presets)
                                  (assoc-in (conj paths/new-thread-modal-path :preset-id) default-preset))
              (some? models) (-> (assoc-in [:ui :agent-presets :models] models)
                                 (assoc-in (conj paths/new-thread-modal-path :runtime-model) default-model)
                                 (assoc-in (conj paths/new-thread-modal-path :runtime-thought-level) default-thought)))}))))

(rf/reg-event
 ::presets-failed
 (fn [{:keys [db]} [_ token error]]
   (when (= token (get-in db [:ui :agent-presets :token]))
     {:db (assoc-in db [:ui :agent-presets :error] (:message error))})))

(rf/reg-event
 set-preset-id
 (fn [{:keys [db]} [_ id]]
   {:db (assoc-in db (conj paths/new-thread-modal-path :preset-id) id)}))

(rf/reg-event
 set-runtime-model-id
 (fn [{:keys [db]} [_ model-id]]
   {:db (model/set-new-thread-runtime-model db model-id)}))

(rf/reg-event
 set-runtime-thought-level-id
 (fn [{:keys [db]} [_ level]]
   {:db (model/set-new-thread-runtime-thought-level db level)}))

(defn- update-modal [db f & args]
  (assoc-in db paths/new-thread-modal-path
            (get-in (apply f (session/presentation-state db) args) paths/new-thread-modal-path)))

(rf/reg-fx
 load-models-fx-id
 (fn [_ _]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/api/models")
         (.then #(dispatch [models-loaded-id %]))
         (.catch #(dispatch [models-failed-id (chat-surface/error->data %)]))))))

(rf/reg-event
 models-loaded-id
 (fn [{:keys [db]} [_ {:keys [models providers plan-accounts]}]]
   (let [by-id (into {} (map (juxt :id identity)) providers)
         models (mapv (fn [m]
                        (if-let [p (by-id (:provider-id m))]
                          (assoc m :provider-label (:name p) :credential-present? (:credential-present? p)) m)) models)
         db (assoc db :models models :plan-accounts plan-accounts :models-loading? false :models-error nil)]
     {:db (if (get-in db (conj paths/new-thread-modal-path :open?))
            (update-modal db model/open-new-thread-modal
                          (get-in db paths/new-thread-modal-path)) db)})))

(rf/reg-event
 models-failed-id
 (fn [{:keys [db]} [_ error]]
   {:db (assoc db :models-loading? false :models-error (:message error))}))

(defn- command-effect
  ([db intent]
   (command-effect db intent nil))
  ([db intent opts]
   (cond-> {:db db}
     intent
     (assoc :fx [[:dispatch [chat-surface/execute-id
                              (assoc opts :intent intent)]]]))))

(rf/reg-event
 open-new-thread-modal-id
 (fn [{:keys [db]} [_ prefill]]
   (let [directory? (agents/available? db)
         requested-runtime (model/normalize-runtime (:runtime prefill))
         next-db (cond-> (update-modal db model/open-new-thread-modal (assoc (or prefill {}) :runtime requested-runtime))
                   directory? (-> (model/set-new-thread-agent (:agent-id prefill))
                                  (update-in paths/new-thread-modal-path dissoc
                                             :rejected-agent-id :bot-id :preset-id
                                             :runtime-model :runtime-thought-level))
                   (session/enabled? db) (model/set-new-thread-environment "native" nil)
                   (session/enabled? db) (assoc :models-loading? true :models-error nil))]
     {:db next-db
      :fx (cond-> []
            directory? (conj [:dispatch [agents-event/load-id]])
            (session/enabled? db) (conj [load-models-fx-id nil])
            (model/preset-binding next-db) (conj [:dispatch [load-presets-id]]))})))

(rf/reg-event
 close-new-thread-modal-id
 (fn [{:keys [db]} _event]
   {:db (model/close-new-thread-modal db)}))

(rf/reg-event
 set-new-thread-model-id
 (fn [{:keys [db]} [_ model-id]]
   {:db (update-modal db model/set-new-thread-model model-id)}))

(rf/reg-event
 set-new-thread-workflow-id
 (fn [{:keys [db]} [_ workflow]]
   {:db (model/set-new-thread-workflow db workflow)}))

(rf/reg-event
 set-new-thread-runtime-id
 (fn [{:keys [db]} [_ runtime-id]]
   {:db (update-modal db model/set-new-thread-runtime runtime-id)
    :fx [[:dispatch [load-presets-id]]]}))

(rf/reg-event
 set-new-thread-bot-id
 (fn [{:keys [db]} [_ id]]
   {:db (update-modal db #(model/set-new-thread-bot (assoc % :space-directory (spaces/directory db)) id))
    :fx [[:dispatch [load-presets-id]]]}))

(rf/reg-event
 set-new-thread-environment-id
 (fn [{:keys [db]} [_ environment machine]]
   {:db (model/set-new-thread-environment db environment machine)
    :fx [[:dispatch [load-presets-id]]]}))

(rf/reg-event
 set-new-thread-agent-id
 (fn [{:keys [db]} [_ agent-id]]
   (when (or (and (= "" agent-id) (get-in db (conj paths/new-thread-modal-path :bot-id)))
             (agents/find-agent (get-in db agents/directory-path) agent-id))
     {:db (model/set-new-thread-agent db agent-id)
      :fx [[:dispatch [load-presets-id]]]})))

(rf/reg-event
 set-new-thread-execution-profile-id
 (fn [{:keys [db]} [_ profile]]
   {:db (model/set-new-thread-execution-profile db profile)}))

(rf/reg-event
 set-new-thread-reasoning-effort-id
 (fn [{:keys [db]} [_ effort]]
   {:db (update-modal db model/set-new-thread-reasoning-effort effort)}))

(rf/reg-event
 set-new-thread-runner-id
 (fn [{:keys [db]} [_ runner-id]]
   {:db (update-modal db model/set-new-thread-runner runner-id)
    :fx [[:dispatch [load-presets-id]]]}))

(rf/reg-event
 set-new-thread-workdir-id
 (fn [{:keys [db]} [_ workdir-id]]
   {:db (model/set-new-thread-workdir db workdir-id)
    :fx [[:dispatch [load-presets-id]]]}))

(rf/reg-event
 add-local-folder-id
 (fn [{:keys [db]} _]
   (let [state (session/presentation-state db)
         next-db (update-modal db model/begin-add-local-folder)
         folder-add (get-in next-db (conj paths/new-thread-modal-path :folder-add))]
     (when (= :picking (:status folder-add))
       {:db next-db
        :fx [[::pick-local-folder {:runner-id (:runner-id folder-add)
                                   :before-paths (model/native-directory-paths state)}]]}))))

(rf/reg-event
 add-local-folder-resolved-id
 (fn [{:keys [db]} [_ {:keys [runner-id before-paths after-paths]}]]
   (if-let [added-path (model/detect-added-directory before-paths after-paths)]
     (let [before-workdir (get-in db (conj paths/new-thread-modal-path :workdir-id))
           token (random-uuid)
           next-db (update-modal db model/resolve-added-local-folder runner-id added-path token)
           next-modal (get-in next-db paths/new-thread-modal-path)
           folder-add (:folder-add next-modal)]
       (cond-> {:db next-db}
         (= :syncing (:status folder-add))
         (assoc :fx [[::schedule-folder-sync-timeout {:token (:token folder-add)
                                                      :delay-ms folder-sync-timeout-ms}]])
         (and (nil? folder-add) (not= before-workdir (:workdir-id next-modal)))
         (assoc :fx [[:dispatch [load-presets-id]]])))
     {:db (model/finish-add-local-folder-cancelled db runner-id)})))

(rf/reg-event
 add-local-folder-failed-id
 (fn [{:keys [db]} [_ runner-id]]
   {:db (model/fail-add-local-folder db runner-id)}))

(rf/reg-event
 sync-local-folder-from-catalogue-id
 (fn [{:keys [db]} _]
   (let [before-modal (get-in db paths/new-thread-modal-path)
         next-db (update-modal db model/sync-local-folder-from-catalogue)
         next-modal (get-in next-db paths/new-thread-modal-path)]
     (when (not= before-modal next-modal)
       (cond-> {:db next-db}
         (not= (:workdir-id before-modal) (:workdir-id next-modal))
         (assoc :fx [[:dispatch [load-presets-id]]]))))))

(rf/reg-event
 sync-local-folder-timeout-id
 (fn [{:keys [db]} [_ token]]
   {:db (model/timeout-sync-local-folder db token)}))

(rf/reg-event
 set-new-thread-task-enabled-id
 (fn [{:keys [db]} [_ task-enabled?]]
   {:db (model/set-new-thread-task-enabled db task-enabled?)}))

(rf/reg-event
 set-new-thread-task-schema-id
 (fn [{:keys [db]} [_ task-schema]]
   {:db (model/set-new-thread-task-schema db task-schema)}))

(rf/reg-event
 set-new-thread-task-goal-id
 (fn [{:keys [db]} [_ task-goal]]
   {:db (model/set-new-thread-task-goal db task-goal)}))

(rf/reg-event
 create-thread-requested-id
 (fn [{:keys [db]} _event]
   (let [state (assoc (session/presentation-state db) :space-directory (spaces/directory db))]
     (when-not (:create-disabled? (model/build-render-model state))
       (command-effect (model/create-thread-requested db)
                       (model/create-thread-command-intent db)
                       {:on-success [create-thread-succeeded-id]
                        :on-failure [create-thread-failed-id]})))))

(rf/reg-event
 create-thread-failed-id
 (fn [{:keys [db]} [_ {:keys [intent error]}]]
   (when (and (agents/available? db) (agents/rejected-agent? error))
     (let [rejected (get-in intent [:request :body :agent-id])]
       (cond-> {:fx [[:dispatch [agents-event/load-id true]]]}
         (= rejected (:id (model/agent-selection db)))
         (assoc :db (assoc-in db (conj paths/new-thread-modal-path :rejected-agent-id)
                             rejected)))))))

(rf/reg-event
 create-thread-succeeded-id
 (fn [{:keys [db]} [_ {:keys [result]}]]
   (let [id (or (:session-id result) (:thread-id result))]
     {:db (cond-> (model/close-new-thread-modal db)
            (:split-server? db) (mobile-model/open-thread-view id))})))

(rf/reg-event
 open-add-workdir-modal-id
 (fn [{:keys [db]} _event]
   {:db (model/open-add-workdir-modal db)}))

(rf/reg-event
 close-add-workdir-modal-id
 (fn [{:keys [db]} _event]
   {:db (model/close-add-workdir-modal db)}))

(rf/reg-event
 set-add-workdir-path-id
 (fn [{:keys [db]} [_ path]]
   {:db (model/set-add-workdir-path db path)}))

(rf/reg-event
 set-add-workdir-name-id
 (fn [{:keys [db]} [_ name]]
   {:db (model/set-add-workdir-name db name)}))

(rf/reg-event
 create-workdir-requested-id
 (fn [{:keys [db]} _event]
   (command-effect (model/create-workdir-requested db)
                   (model/create-workdir-command-intent db)
                   {:on-success [create-workdir-succeeded-id]
                    :on-failure [create-workdir-failed-id]})))

(rf/reg-event
 create-workdir-succeeded-id
 (fn [{:keys [db]} _event]
   {:db (model/close-add-workdir-modal db)}))

(rf/reg-event
 create-workdir-failed-id
 (fn [{:keys [db]} [_ {:keys [error]}]]
   {:db (assoc-in db (conj paths/add-workdir-modal-path :error)
             (or (:message error) :folder/add-failed))}))

;; ---------------------------------------------------------------------------
;; Thread tags. The account's vocabulary is a plain read model: this client is
;; its only writer, so it is fetched once per shell start and kept in sync by
;; the tag commands' own responses. Thread membership never needs a fetch — it
;; arrives as a session-index row patch.

(def load-tags-id ::load-tags)
(def load-tags-fx-id ::load-tags-request)
(def tags-loaded-id ::tags-loaded)
(def tags-failed-id ::tags-failed)

(rf/reg-fx
 load-tags-fx-id
 (fn [_ _]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/get-json! "/api/tags")
         (.then #(dispatch [tags-loaded-id %]))
         (.catch #(dispatch [tags-failed-id (chat-surface/error->data %)]))))))

(rf/reg-event
 load-tags-id
 {:doc "Shell start: read the account's tag vocabulary once."}
 (fn [_ _] {:fx [[load-tags-fx-id nil]]}))

(rf/reg-event
 tags-loaded-id
 (fn [{:keys [db]} [_ response]]
   {:db (-> db
            (scope/update-state nil selector-model/set-catalogue (:tags response))
            (assoc-in selector-model/tag-colors-path (:colors response)))}))

(rf/reg-event
 tags-failed-id
 {:doc "A failed vocabulary read leaves the list working: tags are an extra, not a precondition."}
 (fn [_ _] {}))
