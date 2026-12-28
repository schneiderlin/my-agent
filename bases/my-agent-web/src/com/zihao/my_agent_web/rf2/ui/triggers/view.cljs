(ns com.zihao.my-agent-web.rf2.ui.triggers.view
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.route-event :as routes]
            [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
            [com.zihao.my-agent-web.rf2.ui.items.model :as items]
            [com.zihao.re-frame-runtime.interface.flow :as flow]
            [re-frame.core :as rf]))

(defmethod flow/ingest :triggers/list [_ _ v] v)
(def resource-key (items/page-key {} :triggers))
(def root (conj items/root :triggers))

(defn- stamp [ms]
  (when ms (.toLocaleString (js/Date. ms) "zh-CN" #js {:month "numeric" :day "numeric" :hour "2-digit" :minute "2-digit"})))

(defn- period [seconds]
  (some (fn [[factor label]] (when (zero? (mod seconds factor)) (str "每 " (/ seconds factor) " " label)))
        [[86400 "天"] [3600 "小时"] [60 "分钟"] [1 "秒"]]))

(defn- present [items questions {:keys [creator kind seconds target at] :as row}]
  (-> row (update :created stamp) (update :next-at stamp) (update :last-at stamp)
      (assoc :creator (case (:type creator) :user "我" :system "系统" (or (:bot creator) (:agent creator) "Agent"))
             :condition (case kind
                          "interval" (period seconds)
                          "at" (str "指定时间 · " (stamp at))
                          "question_answered" (str "问题回答：" (get questions target "问题已撤销"))
                          "item_closed" (str "工单关闭：" (get items target target))
                          "item_commented" (str "新评论：" (get items target target))
                          (str kind " · 系统预设")))))

(defn project [{:keys [rows archived] :as data} local scope]
  (let [filter-by (or (:filter-by local) "all")]
    (merge data local
           {:scope scope :filter-by filter-by :archived? (contains? archived scope)
            :zone (.-timeZone (.resolvedOptions (js/Intl.DateTimeFormat.)))
            :rows (for [{:keys [thread status preset] :as row} rows
                        :when (or (nil? scope) (= scope thread))
                        :let [paused? (and (not preset) (contains? archived thread))
                              state (if (and paused? (= :running status)) :archived status)]
                        :when (or (= filter-by "all") (= filter-by (name state))
                                  (and (= filter-by "paused") (= state :archived)))]
                    (assoc row :status state :archived? paused?))})))

(defn- choices [{:keys [threads items questions]}]
  {:threads (into {} (map (fn [{:keys [id title handle]}] [id (or (not-empty title) handle id)])) threads)
   :archived (into #{} (keep #(when (:archived? %) (:id %))) threads)
   :items (into {} (map (juxt :id :title)) items)
   :questions (into {} (map (fn [{:keys [id body state]}] [id (str body (when (= state "answered") "（已回答）"))])) questions)})

(rf/reg-sub ::enabled (fn [db _] (chat/capability? db :triggers)))
(rf/reg-sub ::state
  (fn [db [_ scope]]
    (let [{:keys [status data]} (flow/resource db resource-key)
          {:keys [items questions] :as options} (choices data)]
      (project (assoc options :load status :rows (map (partial present items questions) (:rows data)))
               (get-in db (conj root scope)) scope))))

(rf/reg-fx ::post
  (fn [_ [scope command]]
    (let [{:keys [dispatch]} (rf/capture-frame)]
      (-> (chat/request! {:method :post :url "/api/triggers/commands" :body command})
          (.then #(dispatch [::result scope command % nil]))
          (.catch #(dispatch [::result scope command nil (chat/error->data %)]))))))

(rf/reg-event ::result
  (fn [{:keys [db]} [_ scope command result error]]
    (let [path (conj root scope)]
      (when (= command (:pending (get-in db path)))
        (if error
          {:db (update-in db path assoc :pending nil :failed command :error "保存失败，请检查条件和 Thread 权限后重试。")
           :fx (when (= 401 (:http-status error)) [[:dispatch [connection/check-auth-id]]])}
          {:db (update-in db path #(cond-> (dissoc % :pending :draft :deleting :error :failed)
                                     (= "create" (:op command)) (assoc :expanded (:id result) :filter-by "all")))})))))

(defn- create-command [{:keys [kind unit target] :as draft} fields]
  (merge {:op "create"} (select-keys draft [:thread :kind :instruction])
         (case kind
           "at" {:at (.toISOString (js/Date. (get fields "time")))}
           "interval" {:seconds (* (js/Number (get fields "period")) ({"minutes" 60 "hours" 3600 "days" 86400} unit))}
           {:target target})))

(rf/reg-event ::action
  (fn [{:keys [db]} [_ scope [op k v] request]]
    (let [path (conj root scope) {:keys [draft pending failed]} (get-in db path)
          edit (fn [& args] {:db (apply update-in db path assoc :error nil args)})]
      (when-not pending
        (case op
          :back {:fx [[:dispatch [routes/navigate-id "/"]]]}
          :expand (edit :expanded k :deleting nil)
          :confirm (edit :deleting k)
          :filter (edit :filter-by k :expanded nil :deleting nil)
          :settings (edit :settings (when k {:name "系统预设" :description "由宿主服务管理。"}))
          :cancel (edit :draft nil)
          :new (let [{:keys [threads archived]} (choices (:data (flow/resource db resource-key)))]
                 (edit :draft {:kind "interval" :unit "minutes" :instruction "" :thread (or scope (first (remove archived (keys threads))))}))
          :field (edit :draft (cond-> (assoc draft k v)
                                (= :kind k) (assoc :target (first (keys (get (choices (:data (flow/resource db resource-key)))
                                                                             (if (= v "question_answered") :questions :items)))))))
          (:create :pause :resume :delete)
          (let [data (if (= op :create) (create-command draft k) {:op (name op) :id k})
                command (if (= data (dissoc failed :request)) failed (assoc data :request request))]
            (assoc (edit :pending command) :fx [[::post [scope command]]])))))))

(rf/reg-view panel [{:keys [scope mobile?]}]
  (when @(subscribe [::enabled])
    [minimal/triggers-workspace (assoc @(subscribe [::state scope]) :mobile? mobile?
                                       :emit #(dispatch [::action scope % (str (random-uuid))]))]))
