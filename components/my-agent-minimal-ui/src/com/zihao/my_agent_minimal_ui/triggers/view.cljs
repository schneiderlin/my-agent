(ns com.zihao.my-agent-minimal-ui.triggers.view
  (:require [clojure.string :as str]
            [com.zihao.design-system.interface.stylex :as sx]
            [com.zihao.my-agent-minimal-ui.icons :refer [icon]]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.re-frame-component.interface.controls :as c]))

(def ^:private kinds
  [["interval" "固定间隔"] ["at" "指定时间"] ["question_answered" "问题被回答"]
   ["item_commented" "工单有新评论"] ["item_closed" "工单关闭"]])

(def ^:private states
  {:running "运行中" :paused "手动暂停" :archived "归档暂停" :completed "已完成" :failed "失败"})

(defn- action [emit label intent & [variant]]
  [c/button {:class "tr-action" :data-action (name (first intent)) :data-variant variant
             :on-click #(emit intent)} label])

(defn- picker [emit field label value choices]
  [:label label
   [c/native-select {:value value :aria-label label :on-select #(emit [:field field %])
                     :items (mapv (fn [[id title]] {:value id :label title}) choices)}]])

(defn- editor [{:keys [emit draft threads scope questions items zone archived pending]}]
  (let [{:keys [kind thread instruction unit target]} draft
        question? (= "question_answered" kind)
        choices (if question? questions items)]
    [c/form {:class "tr-form" :on-data #(emit [:create (into {} (js->clj (js/Array.from (.entries %))))])}
     [:h3 "新建 Trigger"]
     (if scope [:small (str "Thread · " (get threads scope))]
         (picker emit :thread "Thread" thread (apply dissoc threads archived)))
     [:small "创建后，任务在后台使用执行时 Thread 的模型和账号。若选择 ChatGPT，将消耗该账号的套餐额度。"]
     (picker emit :kind "触发条件" kind kinds)
     (case kind
       "interval"
       [:div.tr-period
        [:label "每隔" [c/input (merge (sx/recipe-attrs :fieldControl)
                                     {:type "number" :name "period" :min 1 :step 1 :required true :default-value 30})]]
        (picker emit :unit "单位" unit [["minutes" "分钟"] ["hours" "小时"] ["days" "天"]])]
       "at" [:label (str "时间 · " zone)
             [c/input (merge (sx/recipe-attrs :fieldControl) {:name "time" :type "datetime-local" :required true})]]
       (picker emit :target (if question? "问题" "工单") target choices))
     [:small (case kind
               "interval" "恢复后重新计时，不补跑暂停期间的任务。"
               "at" "到时只投递一次。时间已过则立即投递。"
               "question_answered" "问题已回答时立即投递一次。"
               "item_closed" "工单已关闭时立即投递一次。"
               "只监听之后的新评论，不包括编辑。")]
     [:label "触发后要做什么"
      [component/ime-safe-textarea (merge (sx/recipe-attrs :fieldControl)
                                         {:required true :rows 3 :value instruction :placeholder "例如：检查灰度错误率，把异常写到工单。"
                                          :on-value #(emit [:field :instruction %])})]]
     [:div.tr-actions
      (action emit "取消" [:cancel])
      [c/button {:type "submit" :class "tr-action" :data-variant "primary"
                 :disabled (or (some? pending) (not (get threads thread)) (contains? archived thread) (str/blank? instruction)
                               (and (not (#{"interval" "at"} kind)) (not (get choices target))))}
       "创建"]]]))

(defn- details [{:keys [emit deleting]} {:keys [id creator created deliveries last-at error preset archived? status]}]
  [:div.tr-details
   [:div (str creator (when created (str " 创建于 " created)))]
   (when (some? deliveries) [:div (str "已投递 " deliveries " 次" (when last-at (str " · 最近 " last-at)))])
   (when error [c/notice {:class "tr-error"} error])
   (when archived?
     [:div (if (= status :archived) "取消归档后自动恢复。" "Thread 已归档，取消归档后仍保留此状态。")])
   (cond
     preset [:div.tr-actions "系统预设，只读" (action emit "查看来源设置" [:settings id])]
     (= deleting id)
     [:<> [c/notice {} "删除后不再触发。已经投递的消息不会撤回。"]
      [:div.tr-actions (action emit "取消" [:confirm nil]) (action emit "确认删除" [:delete id] "danger")]]
     :else
     [:div.tr-actions
      (when-not archived?
        (case status
          :running (action emit "暂停" [:pause id])
          (:paused :failed) (action emit "恢复" [:resume id])
          nil))
      (action emit "删除" [:confirm id] "danger")])])

(defn- row [{:keys [threads scope emit expanded] :as props}
            {:keys [id thread instruction condition status next-at] :as record}]
  [component/disclosure
   {:open? (= expanded id) :on-open-change #(emit [:expand (when % id)])
    :attrs {:class "tr-row" :data-state (name status)}
    :button-attrs {:class "tr-summary"}
    :trigger-children [[:span.tr-dot]
                       [:span.tr-copy [:strong instruction]
                        [:small (str/join " · " (remove nil? [(when-not scope (threads thread)) condition
                                                            (when (and (= :running status) next-at) (str "下次 " next-at))]))]]
                       [:span.tr-state (states status)]]
    :panel-children [[details props record]]}])

(defn render [{:keys [rows emit draft scope filter-by archived? settings load error mobile? pending] :as props}]
  [:div.ma-triggers {:data-scoped (boolean scope) :data-mobile (boolean mobile?) :aria-busy (boolean pending)}
   [:link {:rel "stylesheet" :href "/minimal-chat/triggers.css"}]
   [:div.tr-sheet
    (when mobile? (action emit "‹ 返回" [:back]))
    (when error [c/notice {:class "tr-error"} error])
    (cond
      (and (contains? props :load) (not= load :success))
      [c/notice {} (if (#{:error :failure} load) "无法加载 Triggers" "正在加载…")]
      draft [editor props]
      settings [:<> [:h3 "Bot 设置"] [:p (:name settings)] [:small (:description settings)]
                [:div.tr-actions (action emit "返回 Triggers" [:settings nil])]]
      :else
      [:<>
       [:div.tr-head
        (if scope [:strong "Triggers"]
            [component/segmented-control
             {:id "triggers-filter" :value filter-by :attrs {:aria-label "筛选触发器" :class "tr-filter"}
              :items [{:value "all" :label "全部"} {:value "running" :label "运行中"}
                      {:value "paused" :label "暂停"} {:value "failed" :label "失败"}]
              :on-change #(emit [:filter %])}])
        (when (and (not archived?) (seq (remove (:archived props) (keys (:threads props)))))
          [c/button {:class "tr-action" :data-action "new" :aria-label "新建 Trigger" :on-click #(emit [:new])}
           (icon :plus {:size 15}) "新建"])]
       (if (seq rows)
         (for [record rows] ^{:key (:id record)} [row props record])
         [c/notice {:class "tr-empty"} (if (= "all" filter-by) "暂无 Trigger" "没有符合条件的 Trigger")])])]])
