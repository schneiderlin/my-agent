(ns com.zihao.my-agent-web.rf2.ui.triggers.scenes
  (:require [clojure.string :as str]
            [com.zihao.my-agent-minimal-ui.interface :as minimal]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.triggers.view :as triggers]
            [com.zihao.re-frame-component.interface.controls :as c]
            [com.zihao.re-frame-playbook.interface :as pb]
            [com.zihao.re-frame-workspace.interface :as workspace]
            [com.zihao.re-frame-workspace.interface.view :as ws]
            [re-frame.core :as rf]))

(def threads {"cost" "模型成本调研" "router" "Router 私聊" "login" "登录回跳排查" "sync" "草稿同步"})
(def questions {"rollout" "是否先灰度 10%？" "review" "代码审查也切换吗？（已回答）"})
(def items {"budget" "降低模型调用成本" "auth" "登录后回到原工单" "done" "整理用量（已关闭）"})

(def records
  [{:id :watch :thread "cost" :creator "Normal" :created "12/22 09:00" :last-at "今天 10:00" :deliveries 18
    :instruction "检查灰度错误率，只把异常写到工单" :condition "每 30 分钟" :minutes 30 :next-at "10:30" :status :running}
   {:id :answer :thread "router" :creator "Router" :created "今天 10:08" :deliveries 0
    :instruction "按回答调整灰度范围" :condition "等待回答：是否先灰度 10%？" :status :running}
   {:id :comments :thread "login" :creator "我" :created "12/21 15:20" :deliveries 3 :last-at "昨天 17:30"
    :instruction "将新线索补充到复现步骤" :condition "新评论：登录后回到原工单" :status :failed
    :error "无法读取关联工单。请检查访问权限后恢复。"}
   {:id :manual :thread "cost" :creator "我" :created "12/21 09:00" :deliveries 6 :last-at "昨天 11:00"
    :instruction "汇总各模型的调用费用" :condition "每 6 小时" :minutes 360 :status :paused}
   {:id :archive :thread "sync" :creator "Normal" :created "12/20 16:30" :deliveries 0
    :instruction "清理本地调试记录" :condition "工单关闭：断线重连时保留草稿" :status :running}
   {:id :once :thread "router" :creator "我" :created "昨天 15:00" :deliveries 1 :last-at "今天 09:00"
    :instruction "提醒我确认发布窗口" :condition "指定时间 · 今天 09:00" :status :completed}
   {:id :preset :thread "router" :creator "系统" :created "12/15 10:30" :deliveries 12 :last-at "今天 09:18"
    :instruction "处理私聊消息" :condition "收到新消息 · 系统预设" :status :running :preset true}])

(def split-layout
  (workspace/initial-state
    {:root {:kind :split :id :split :axis :x :weights [2 1]
            :children [{:kind :panel :id :global :tabs [:triggers] :selected :triggers}
                       {:kind :panel :id :current :tabs [:detail] :selected :detail}]}
     :views {:triggers {:type :triggers :title "Triggers"} :detail {:type :detail :title "Thread Detail"}}} []))

(defn- time-label [date]
  (.toLocaleString date "zh-CN" #js {:month "numeric" :day "numeric" :hour "2-digit" :minute "2-digit"}))

(defn- restart [row now]
  (cond-> (assoc row :status :running :error nil)
    (:minutes row) (assoc :next-at (time-label (js/Date. (+ now (* (:minutes row) 60000)))))))

(defn- create-row [{:keys [kind unit target thread instruction]} fields now]
  (let [n (js/Number (get fields "period"))
        at (js/Date. (get fields "time"))
        due? (case kind "at" (<= (.getTime at) now) "question_answered" (= target "review")
                   "item_closed" (= target "done") false)
        stamp (time-label (js/Date. now))
        condition (case kind
                    "at" (str "指定时间 · " (time-label at))
                    "interval" (str "每 " n " " ({"minutes" "分钟" "hours" "小时" "days" "天"} unit))
                    "question_answered" (str "问题回答：" (questions target))
                    "item_commented" (str "新评论：" (items target))
                    "item_closed" (str "工单关闭：" (items target)))]
    (cond-> {:id now :thread thread :creator "我" :instruction (str/trim instruction)
             :condition condition :created stamp :deliveries 0 :status :running}
      (= kind "interval") (assoc :minutes (* n ({"minutes" 1 "hours" 60 "days" 1440} unit)))
      (= kind "interval") (restart now)
      due? (assoc :status :completed :deliveries 1 :last-at stamp))))

(rf/reg-event ::init
  (fn [{:keys [db]} [_ mode]]
    {:db (assoc db ::demo {:rows (if (= mode :empty) [] records) :archived (if (= mode :archive) #{"sync" "cost"} #{"sync"})
                           :archive-demo? (= mode :archive)
                           :layout (when (#{:workspace :archive} mode) split-layout)
                           :panels {nil {:expanded (case mode :failed :comments :archive :watch nil)}}})}))

(defn- action [{:keys [panels archived] :as demo} scope [op k v] now]
  (let [local [:panels scope] draft (:draft (panels scope))
        change (fn [f] (update demo :rows #(mapv (fn [row] (if (= k (:id row)) (f row) row)) %)))]
    (case op
      :layout (update demo :layout workspace/transition k)
      :archive (-> demo (update :archived (if (archived k) disj conj) k)
                   (assoc :panels {nil {:expanded :watch}})
                   (update :rows #(mapv (fn [row] (if (and (archived k) (= k (:thread row)) (= :running (:status row)))
                                                   (restart row now) row)) %)))
      :expand (update-in demo local assoc :expanded k :deleting nil)
      :filter (assoc-in demo local {:filter-by k})
      :confirm (assoc-in demo (conj local :deleting) k)
      :settings (assoc-in demo (conj local :settings) (when k {:name "Router · 私聊" :description "收到新消息时唤醒 Router。"}))
      :new (assoc-in demo (conj local :draft) {:kind "interval" :thread (or scope "router") :unit "minutes" :instruction ""})
      :field (update-in demo (conj local :draft) #(cond-> (assoc % k v)
                                                   (= k :kind) (assoc :target (if (= v "question_answered") "rollout" "budget"))))
      :cancel (update-in demo local dissoc :draft)
      :create (let [row (create-row draft k now)]
                (-> demo (update :rows #(into [row] %)) (assoc-in local {:expanded (:id row)})))
      :pause (change #(assoc % :status :paused))
      :resume (change #(restart % now))
      :delete (update demo :rows #(filterv (fn [row] (not= k (:id row))) %)))))

(rf/reg-event ::act (fn [{:keys [db]} [_ scope intent now]] {:db (update db ::demo action scope intent now)}))
(rf/reg-sub ::demo (fn [db _] (::demo db)))

(rf/reg-view panel [{:keys [scope]}]
  (let [{:keys [rows panels archived]} @(subscribe [::demo])]
    [minimal/triggers-workspace
     (triggers/project {:threads threads :items items :questions questions :rows rows :archived archived
                        :emit #(dispatch [::act scope % (js/Date.now)])} (panels scope) scope)]))

(rf/reg-view ^{:rf/id ::preview} preview [{:keys [preview-theme]}]
  (let [{:keys [layout archived archive-demo?]} @(subscribe [::demo])]
    [ds/theme (or preview-theme {:design-system :minimal})
     [:div {:data-region "triggers-preview" :data-app "my-agent-web-rf2"
            :style {:height "max(480px, calc(100dvh - 115px))"}}
      (if layout
        [ws/workspace {:state layout :workspace-layout minimal/workspace-layout
                       :on-command #(dispatch [::act nil [:layout %]])
                       :renderers {:triggers (fn [_] [panel {}])
                                   :detail (fn [_]
                                             [minimal/thread-details
                                              {:active-thread-id "cost" :detail-loaded? true :compact? true
                                               :t (i18n/translator :zh) :session {:title (threads "cost") :status (if (archived "cost") :archived :idle)}
                                               :agent {:name "Normal"} :model {:label "默认模型"}
                                               :triggers [:<>
                                                          (when archive-demo?
                                                            [c/button {:data-action "archive" :on-click #(dispatch [::act nil [:archive "cost"] (js/Date.now)])}
                                                             (if (archived "cost") "模拟取消归档" "模拟归档 Thread")])
                                                          [panel {:scope "cost"}]]}])}}]
        [panel {}])]]))

(def scenes
  (pb/module-scenes {:app-ns "my-agent-web" :module-id :triggers :component ::preview :scope :page :title "Triggers"
                     :states (mapv (fn [mode] [mode {} {:initial-events [[::init mode]]}])
                                   [:workspace :list :failed :empty :archive])}))
