(ns com.zihao.my-agent-web.rf2.ui.spaces.live
  (:require [clojure.string :as str]
            [com.zihao.my-agent-web.rf2.ui.spaces.model :as model]
            [com.zihao.re-frame-runtime.interface :as paths]))

(def root (paths/module-root :spaces))
(def directory-key [:rf.scope/global :spaces/directory {}])

(defn- index-by-id [rows] (into {} (map (juxt :id identity)) rows))

(defn- with-avatar [{:keys [avatar] :as row}]
  (cond-> row avatar (assoc :avatar (str "/api/spaces/avatars/" avatar))))

(defn- bot-form [templates {:keys [settings definition] :as bot}]
  (let [legacy? (not (contains? settings :tool-ids))
        behavior (if legacy? (templates definition) settings)
        excluded (when (and legacy? (not (:memory? settings))) #{"memory"})]
    (assoc bot :owner :me :model (:model-id settings) :soul (:soul settings)
           :prompt (:prompt behavior) :tool-ids (into [] (remove (or excluded #{})) (:tool-ids behavior))
           :skills (str/join ", " (:skills settings)) :trigger (some-> settings :trigger name))))

(defn- thread-row [thread]
  (assoc thread :name (or (not-empty (:title thread)) (:handle thread) (:id thread))
         :status (keyword (:status thread)) :sandbox? (= "sandbox" (:kind thread))))

(defn directory [{:keys [user-id bots spaces threads definitions tools] :as data}]
  (let [available (set (map :id tools))
        templates (mapv #(assoc % :tool-ids (filterv available (or (:tool_ids %) (:tool-ids %)))) definitions)
        owned (map (partial bot-form (index-by-id templates)) bots)
        person #(if (= user-id %) :me %)
        people (into {:me {:name "我"}}
                     (for [id (mapcat :members spaces) :when (not= user-id id)]
                       [id {:name id}]))
        groups (for [{:keys [id name members bots creator avatar]} spaces]
                 {:id id :name name :avatar avatar :admin? (= creator user-id)
                  :members (into (mapv person members) (map :id bots))})
        shared (for [space spaces thread (:threads space)]
                 (assoc (thread-row thread) :owner (person (:owner thread)) :sandbox? true :space (:id space)))
        private (filter #(= "private" (:kind %)) threads)]
    (assoc data :live? true :spaces (index-by-id (map with-avatar groups)) :people people
           :definitions templates
           :bots (index-by-id (map with-avatar (concat (mapcat :bots spaces) owned)))
           :private (into {} (map (juxt :bot :id)) (reverse private))
           :threads (index-by-id (concat (for [t threads :when (not= "private" (:kind t))]
                                           (assoc (thread-row t) :owner :me)) shared)))))

(defn page [{:keys [spaces bots threads]} {:keys [space thread generation bot panel]}]
  (cond
    (and panel (not (or (and (= panel "members") space (not thread) (not bot))
                        (and (= panel "settings") bot (not space) (not thread))))) nil
    thread (when (and space generation (= space (get-in threads [thread :space]))
                      (= generation (get-in threads [thread :generation]))) [:thread thread])
    space (when (spaces space) [:space space])
    bot (when (model/mine? (bots bot)) [:bot bot])
    :else [:home]))

(defn ingest-posts [old {:keys [kind posts]}]
  (if (= :snapshot kind) posts (into old posts)))

(defn location [directory [kind id]]
  (case kind
    :space (str "/spaces?space=" id)
    :bot (str "/spaces?bot=" id)
    :thread (let [{:keys [space generation]} (get-in directory [:threads id])]
              (str "/spaces?space=" space "&thread=" id "&generation=" generation))
    :home "/spaces"))

(defn detail-key [directory [kind id]]
  (case kind
    :space [:rf.scope/global :spaces/posts {:space id}]
    :thread [:rf.scope/global :spaces/work
             (assoc (select-keys (get-in directory [:threads id]) [:space :generation]) :thread id)]
    nil))

(defn private-thread [directory {:keys [bot panel] :as query}]
  (when (and (nil? panel) (= :bot (first (page directory query))))
    (get-in directory [:private bot])))

(defn panel-for [query]
  (case (:panel query) "members" :members "settings" :settings nil))

(defn title [directory query]
  (let [[kind id] (when directory (page directory query))
        label (case kind
                :bot (get-in directory [:bots id :name])
                :space (get-in directory [:spaces id :name])
                :thread (get-in directory [:threads id :name])
                nil)]
    (str (or label "Spaces") (case (panel-for query) :members " · 成员" :settings " · Bot 设置" nil))))

(defn- settings [{:keys [name model prompt tool-ids soul skills trigger]}]
  {:name name :model-id model :prompt prompt :tool-ids tool-ids :soul soul :trigger trigger
   :skills (into [] (comp (map str/trim) (remove str/blank?) (distinct)) (str/split skills #"[,，]"))})

(defn mutation [{:keys [directory page detail]} [op arg value draft-avatar]]
  (let [[kind id] page
        {:keys [bots threads user-id]} directory
        owner? (and (= kind :thread) (model/mine? (threads id)))
        avatar (if (= op :avatar) value draft-avatar)
        command (fn [action fields]
                  {:url (if avatar "/api/spaces/avatars" "/api/spaces/commands")
                   :body (cond-> (assoc fields :op action)
                           avatar (assoc :avatar (subs avatar (count "data:image/png;base64,"))))})
        session (fn [action fields]
                  (when owner?
                    {:url (str "/api/sessions/" id "/" action) :body fields}))]
    (case op
      :avatar (when (= page arg)
                (command "set-avatar" (cond-> {:kind (name kind) :target id} (nil? value) (assoc :remove true))))
      :space (command "create-space" {:title value})
      :save (command "save-bot" (cond-> {:settings (settings value)} (bots arg) (assoc :bot arg)))
      :add (command "invite-bot" {:space id :bot arg})
      :invite (command "add-member" {:space id :member arg})
      :leave (if (bots arg) (command "remove-bot" {:space id :bot arg})
                 (command "remove-member" {:space id :member (if (= arg :me) user-id arg)}))
      :link (command "attach" {:space id :thread arg :share-history true})
      :unlink (when owner? (command "detach" {:space (:space (threads id)) :thread id}))
      :start-private (when (= kind :bot) {:url "/api/spaces/private" :body {:bot id}})
      :send (when-not (str/blank? arg)
              (if (= kind :space) (command "post" {:space id :body arg}) (session "messages" {:text arg})))
      :status (let [turn (peek (:turns detail)) round (peek (:rounds turn))]
                (when (:turn turn)
                  (if (= arg :stopped) (session "cancel" {:turn-id (:turn turn)})
                      (when (:retryable round) (session "retry" {:turn-id (:turn turn) :round-id (:round round)})))))
      nil)))

(defn after-mutation [space [op arg] result]
  (case op
    :save [:bot (:bot result)]
    :space [:space (:space result)]
    :leave (when (= :me arg) [:home])
    :unlink [:space space]
    nil))

(defn history-items [turns]
  (vec (for [{:keys [turn messages rounds]} turns
             item (concat
                    (map-indexed (fn [i text] {:type :user :content text :step-id (str turn "-u-" i)}) messages)
                    (mapcat (fn [{:keys [round text tools]}]
                              (let [key (str turn "-" round)]
                                (concat (when (seq text) [{:type :assistant :content text :step-id key}])
                                        (map-indexed (fn [i {:keys [tool status result diff]}]
                                                       {:type :tool :step-id (str key "-tool-" i) :tool tool
                                                        :status (keyword status) :result (str/join "\n" (remove nil? [result diff]))})
                                                     tools)))) rounds))]
         item)))
