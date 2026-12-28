(ns com.zihao.my-agent-web.rf2.ui.desktop.workspace-model
  (:require [com.zihao.my-agent-web.rf2.ui.workspace.git-model :as git]
            [com.zihao.my-agent-web.rf2.ui.workspace.model :as tools]
            [com.zihao.re-frame-workspace.interface :as workspace]
            [com.zihao.re-frame-workspace.interface.geometry :as geometry]))

(def workspace-path [:ui :desktop :workspace])
(def preset-path [:ui :desktop :workspace-preset])

(def initial
  (workspace/initial-state
   {:root {:kind :panel :id :conversation-panel :tabs [:conversation] :selected :conversation}
    :hidden {:detail {:panel {:kind :panel :id :detail-panel :tabs [:detail] :selected :detail}}}
    :views {:conversation tools/conversation-tab
            :detail {:type :detail :title "Thread Detail"}}} []))

(defn active-conversation [{:keys [layout active-conversation-id recent-panel-ids] :as state}]
  (let [conversation? #(= :conversation (get-in layout [:views % :type]))
        visible (into {} (keep (fn [{:keys [id selected]}]
                                 (when (conversation? selected) [id selected])))
                      (workspace/visible-panels state))]
    (or (some #{active-conversation-id} (vals visible))
        (some visible recent-panel-ids)
        (some #(get visible (:id %)) (workspace/visible-panels state))
        (when (conversation? active-conversation-id) active-conversation-id)
        (some #(when (conversation? %) %) (mapcat :tabs (tree-seq :children :children (:root layout)))))))

(defn active-thread-id [state]
  (get-in state [:layout :views (active-conversation state) :thread-id]))

(defn active-view [state]
  (get-in state [:layout :views (:selected (workspace/active-panel state))]))

(defn visible-queries [state]
  (into #{} (keep #(get-in state [:layout :views (:selected %) :space-query]))
        (workspace/visible-panels state)))

(defn visible-items [state]
  (into #{} (keep #(if (= :detail (:selected %)) :triggers
                       (get-in state [:layout :views (:selected %) :item-page])))
        (workspace/visible-panels state)))

(defn open-item [state page]
  (let [views (get-in state [:layout :views])
        slot (when (string? page)
               (some (fn [[id v]] (when (and (= :ticket (:type v)) (nil? (:item-page v))) id)) views))
        id (or (some (fn [[id v]] (when (= page (:item-page v)) id)) views)
               slot (if (string? page) (str "ticket:" page) page))]
    (workspace/open-view state id {:type (if (string? page) :ticket page) :item-page page :closable? true}
                         nil {:new-tab? true})))

(defn open-space [state query]
  (let [views (get-in state [:layout :views])
        existing (some (fn [[id view]] (when (= query (:space-query view)) id)) views)
        slot (some (fn [[id view]] (when (and (= :spaces (:type view)) (nil? (:space-query view))) id)) views)
        id (or existing slot (str "spaces:" (get-in state [:layout :generation])))]
    (cond-> (workspace/open-view state id {:type :spaces :space-query query :closable? true}
                                 nil {:new-tab? true})
      (not (or existing slot)) (update-in [:layout :generation] inc))))

(defn visible-thread-ids [state]
  (let [views (get-in state [:layout :views])]
    (into #{} (keep (fn [{:keys [selected]}]
                      (let [{:keys [type thread-id]} (get views selected)]
                        (case type
                          :conversation thread-id
                          :detail (active-thread-id state)
                          nil))))
          (workspace/visible-panels state))))

(defn- destination [state]
  (or (workspace/panel-of (get-in state [:layout :root]) (active-conversation state))
      (workspace/active-panel state)))

(defn open-thread [state thread-id {:keys [target edge new-tab?] :as options}]
  (let [{:keys [views generation]} (:layout state)
        existing (when thread-id
                   (some (fn [[id view]] (when (and (= :conversation (:type view))
                                                    (= thread-id (:thread-id view))) id)) views))
        anchor (active-conversation state)
        slot (or existing (when-not (or target edge new-tab?) anchor))
        id (or slot (str "conversation:" generation))
        record (assoc (get views id tools/conversation-tab) :thread-id thread-id)
        opened (workspace/open-view state id record anchor options)]
    (if (get-in opened [:layout :views id])
      (cond-> (assoc opened :active-conversation-id id)
        (not slot) (update-in [:layout :generation] inc))
      state)))

(defn open-private [state query thread-id]
  (let [views (get-in state [:layout :views])
        setup (some (fn [[id view]] (when (= query (:space-query view)) id)) views)
        bound? (some #(= thread-id (:thread-id %)) (vals views))
        state (cond
                (not setup) state
                bound? (workspace/transition state {:op :close-tab :view-id setup})
                :else (assoc-in state [:layout :views setup] (assoc tools/conversation-tab :thread-id thread-id)))]
    (open-thread state thread-id {:new-tab? true})))

(defn restore-layout [db]
  (let [{:keys [workspace-epub-preview? workspace-music?]} (:rf2/native-host db)]
    (tools/restore-preset initial (get-in db preset-path)
                          {:epub? workspace-epub-preview? :music? workspace-music?
                           :knowledge-graph? (contains? (get-in db [:rf2/host :capabilities]) :knowledge-graph)})))

(defn initialize [db]
  (if (and (get-in db [:rf2/host :flow-url])
           (not= :mobile (get-in db [:ui :layout-mode])))
    (let [state (or (get-in db workspace-path) (restore-layout db)
                    (if-let [id (:active-thread-id db)] (open-thread initial id nil) initial))]
      (-> db (assoc-in workspace-path state) (assoc :active-thread-id (active-thread-id state))))
    db))

(defn- opening-target [state {:keys [workspace-width opening-size]}]
  (if-let [fraction (when opening-size (geometry/opening-fraction (or workspace-width 0) opening-size))]
    {:kind :edge :node-id (get-in state [:layout :root :id]) :edge :right :fraction fraction}
    {:kind :tab :node-id (:id (destination state))}))

(defn- workspace-command [state {:keys [op opening-size record] :as command}]
  (let [{:keys [root views]} (:layout state)]
    (cond
      (and (= :open-tab op) (= :search-source (:type record))
           (= "proposition" (get-in record [:locate :type])))
      (let [props (for [id (concat (:tabs (workspace/active-panel state))
                                   (mapcat :tabs (tree-seq :children :children root)))
                        :let [view (views id)]
                        :when (and (= :search-source (:type view)) (= (:account record) (:account view))
                                   (= "proposition" (get-in view [:locate :type])))] id)
            existing (some #(when (= (get-in record [:locate :id]) (get-in views [% :locate :id])) %) props)]
        (cond
          existing (assoc command :view-id existing)
          (seq props) (assoc command :target {:kind :tab :node-id (:id (workspace/panel-of root (first props)))})
          :else command))

      (= :open-graph op)
      (assoc command :op :open-tab :view-id :knowledge-graph :record tools/graph-tab
             :target (opening-target state command))

      (= :open-git op)
      (let [target (get-in command [:record :git-target])
            existing (some (fn [[id view]]
                             (when (and (= :git-graph (:type view))
                                        (= target (:git-target view))) id)) views)]
        (assoc command :op :open-tab :view-id (or existing (:view-id command))
               :target (opening-target state command)))

      (and opening-size (#{:show-view :open-tab :open-epub} op))
      (assoc command :target (opening-target state command))

      (= :open-markdown op)
      (let [conversation (destination state)
            markdown? #(= :markdown (get-in views [% :type]))
            ids (keep (fn [{:keys [id tabs]}]
                        (when (and (not= id (:id conversation)) (some markdown? tabs)) id))
                      (tree-seq :children :children root))
            panel-id (or (some (set ids) (:recent-panel-ids state)) (first ids)
                         (when (some markdown? (:tabs conversation)) (:id conversation)))]
        (assoc command :op :open-tab :target (if panel-id
                                               {:kind :tab :node-id panel-id}
                                               (opening-target state command))))

      :else command)))

(defn command-result [previous command]
  (let [resolved (workspace-command previous command)
        {:keys [state] :as result}
        (case (:op resolved)
          :open-diff {:state (git/open-diff previous resolved)}
          :open-source {:state (git/open-source previous resolved)}
          :source-travel {:state (git/travel previous resolved)}
          :git-context {:state (update-in previous [:layout :views (:view-id resolved)]
                                          merge (select-keys resolved [:git-target :title]))}
          :open-epub {:state (tools/open-epub (dissoc previous :resize) resolved)}
          :clear-epub-slot {:state (tools/clear-epub-slot (dissoc previous :resize) (:view-id resolved))}
          (workspace/command-result previous resolved))
        state (if (and (or (= :open-git (:op command))
                           (and (= :search-source (get-in command [:record :type]))
                                (not= (:view-id command) (:view-id resolved))))
                       (get-in state [:layout :views (:view-id resolved)]))
                (assoc-in state [:layout :views (:view-id resolved)] (:record command))
                state)
        selected (:selected (workspace/active-panel state))
        active (if (and (#{:activate :select :open-tab :move :split-active :focus} (:op command))
                        (= :conversation (get-in state [:layout :views selected :type])))
                 selected
                 (active-conversation state))]
    (assoc result :state (assoc state :active-conversation-id active))))
