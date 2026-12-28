(ns com.zihao.my-agent-web.rf2.ui.agent-config.event
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.command-event :as command-event]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.agent-config.model :as model]
   [re-frame.http.managed]
   [re-frame.resources]))

(def activate-id ::activate)
(def release-id ::release)
(def refresh-id ::refresh)
(def select-agent-id ::select-agent)
(def select-runner-id ::select-runner)
(def select-workdir-id ::select-workdir)
(def toggle-id ::toggle)
(def command-succeeded-id ::command-succeeded)
(def command-failed-id ::command-failed)
(def resource-owner [::skills-page])

(rf/reg-resource
 model/skills-resource
 {:doc "The configurable skill catalog for one agent, runner, and workdir."
  :params-schema [:map
                  [:agent-id :string]
                  [:runner-id {:optional true} :string]
                  [:workdir-id :string]]
  :scope :rf.scope/global
  :stale-after-ms 60000
  :gc-after-ms 300000}
 (fn [{:keys [agent-id runner-id workdir-id]} _context]
   {:request {:method :post
              :url "/api/query"
              :body {:op "skills/list"
                     :input (cond-> {:agent-type agent-id
                                     :workdir-id workdir-id}
                              runner-id (assoc :runner-id runner-id))}
              :request-content-type :json}
    :decode (fn [body _headers]
              (chat-surface/read-json body))}))

(defn- ensure-effects
  [query cause]
  (cond-> [[:dispatch [:rf.resource/release-owner {:owner resource-owner}]]]
    query
    (conj [:dispatch [:rf.resource/ensure
                      (assoc query :owner resource-owner :cause cause)]])))

(defn- refetch-effect
  [query cause]
  [:dispatch [:rf.resource/refetch (assoc query :cause cause)]])

(defn- clear-selection-feedback
  [db]
  (-> db
      (assoc-in (conj model/ui-path :pending-paths) #{})
      (assoc-in (conj model/ui-path :command-error) nil)))

(rf/reg-event
 activate-id
 (fn [{:keys [db]} _event]
   (let [runner-id (model/selected-runner-id db)
         workdir-id (model/selected-workdir-id db runner-id)
         agent-id (or (get-in db (conj model/ui-path :agent-id))
                      model/default-agent-id)]
     {:db (-> db
              (assoc-in (conj model/ui-path :runner-id) runner-id)
              (assoc-in (conj model/ui-path :workdir-id) workdir-id))
      :fx (ensure-effects (when workdir-id
                            (model/resource-query agent-id runner-id workdir-id))
                          [:event activate-id])})))

(rf/reg-event
 release-id
 (fn [_cofx _event]
   {:fx [[:dispatch [:rf.resource/release-owner {:owner resource-owner}]]]}))

(rf/reg-event
 refresh-id
 (fn [{:keys [db]} _event]
   (if-let [query (model/current-resource-query db)]
     {:fx [(refetch-effect query [:event refresh-id])]}
     {})))

(rf/reg-event
 select-agent-id
 (fn [{:keys [db]} [_ agent-id]]
   (let [agent-id (model/normalize-id agent-id)
         runner-id (model/selected-runner-id db)
         workdir-id (model/selected-workdir-id db runner-id)]
     {:db (-> (clear-selection-feedback db)
              (assoc-in (conj model/ui-path :agent-id) agent-id))
      :fx (ensure-effects (when workdir-id
                            (model/resource-query agent-id runner-id workdir-id))
                          [:event select-agent-id])})))

(rf/reg-event
 select-runner-id
 (fn [{:keys [db]} [_ runner-id]]
   (let [runner-id (model/normalize-id runner-id)
         runner (some #(when (= runner-id (model/normalize-id (:id %))) %)
                      (:runners db))]
     (if-not (true? (:online? runner))
       {:db db}
       (let [workdir-id (some-> (model/workdir-options db runner-id) first :id)
             agent-id (get-in db (conj model/ui-path :agent-id))]
         {:db (-> (clear-selection-feedback db)
                  (assoc-in (conj model/ui-path :runner-id) runner-id)
                  (assoc-in (conj model/ui-path :workdir-id) workdir-id))
          :fx (ensure-effects (when workdir-id
                                (model/resource-query agent-id runner-id workdir-id))
                              [:event select-runner-id])})))))

(rf/reg-event
 select-workdir-id
 (fn [{:keys [db]} [_ workdir-id]]
   (let [agent-id (get-in db (conj model/ui-path :agent-id))
         runner-id (model/selected-runner-id db)
         workdir-id (model/normalize-id workdir-id)]
     {:db (-> (clear-selection-feedback db)
              (assoc-in (conj model/ui-path :workdir-id) workdir-id))
      :fx (ensure-effects (when workdir-id
                            (model/resource-query agent-id runner-id workdir-id))
                          [:event select-workdir-id])})))

(rf/reg-event
 toggle-id
 (fn [{:keys [db]} [_ path included?]]
   (let [{:keys [agent-id runner-id workdir-id]} (model/command-target db)
         query (model/current-resource-query db)]
     {:db (-> db
              (update-in (conj model/ui-path :pending-paths) (fnil conj #{}) path)
              (assoc-in (conj model/ui-path :command-error) nil))
      :fx [[:dispatch
            [command-event/execute-id
             {:op "skills/set-included"
              :input {:agent-type agent-id
                      "runner_id" runner-id
                      "workdir_id" workdir-id
                      "path" path
                      "included" (boolean included?)}
              :on-success [command-succeeded-id path query]
              :on-failure [command-failed-id path]}]]]})))

(rf/reg-event
 command-succeeded-id
 (fn [{:keys [db]} [_ path query _result]]
   (cond->
    {:db (update-in db
                    (conj model/ui-path :pending-paths)
                    disj
                    path)}
     query
     (assoc :fx [(refetch-effect query [:event command-succeeded-id])]))))

(rf/reg-event
 command-failed-id
 (fn [{:keys [db]} [_ path error]]
   {:db (-> db
            (update-in (conj model/ui-path :pending-paths) disj path)
            (assoc-in (conj model/ui-path :command-error) error))}))
