(ns com.zihao.my-agent-minimal-ui.items.view
  (:require [clojure.string :as str]
            [com.zihao.design-system.interface.stylex :as sx]
            [com.zihao.markdown-rendering.interface :as markdown]
            [com.zihao.my-agent-minimal-ui.controls :as controls]
            [com.zihao.my-agent-minimal-ui.conversation.render :as history]
            [com.zihao.my-agent-minimal-ui.icons :refer [icon]]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.re-frame-component.interface.controls :as c]))

(def stylesheet [:link {:rel "stylesheet" :href "/minimal-chat/items.css"}])

(defn- action [{:keys [emit pending]} label intent & [variant]]
  [c/button {:class "item-action" :data-variant variant :data-action (name (first intent))
             :disabled (and (some? pending) (not= :visit (first intent)))
             :on-click #(emit intent)} label])

(defn navigation [{:keys [emit page total triggers?]}]
  [:div.ma-item-nav stylesheet
   (for [[target label glyph] (cond-> [[:items "Items" :file] [:needs "Needs me" :circle-question-mark]]
                                triggers? (conj [:triggers "Triggers" :rotate-ccw]))]
     ^{:key target}
     [c/button {:aria-current (when (= page target) "page") :on-click #(emit [:visit target])}
      (icon glyph {:size 16}) label
      (when (and (= target :needs) (pos? (or total 0))) [:strong total])])])

(defn- date-label [time]
  [:time {:title (.toLocaleString (js/Date. time))}
   (.toLocaleString (js/Date. time) "zh-CN" #js {:month "numeric" :day "numeric" :hour "2-digit" :minute "2-digit"})])

(defn- prose [s]
  (when-not (str/blank? s)
    (let [styles (history/markdown-presentation)]
      [:div (:markdown-content styles)
       (markdown/render (markdown/parse s) {:presentation styles :render-image :alt
                                            :render-link #(history/markdown-link-node % {})})])))

(defn- labels [values]
  (for [v values] ^{:key v} [:span.tag v]))

(defn- field [{:keys [emit] :as state} path label attrs]
  (let [props (merge (when (= :editor (first path)) (sx/recipe-attrs :fieldControl)) attrs
                     {:aria-label label :value (or (get-in state path) "")
                      :on-value #(emit [:set path %])})]
    (if (:rows attrs) [component/ime-safe-textarea props] [component/ime-safe-input props])))

(defn- picker [{:keys [emit pending] :as state} path label options]
  (let [value (get-in state path)]
    [controls/settings-select
     {:label label :disabled? (boolean pending)
      :options (mapv #(update % :value (partial str "v:")) options)
      :value (str "v:" (some #(when (= value (:value %)) value) options))
      :on-select #(emit [:set path (subs % 2)])}]))

(defn- split-values [s delimiter]
  (into [] (comp (map str/trim) (remove str/blank?)) (str/split (or s "") delimiter)))

(defn- command [{:keys [op tags options recommended] :as editor}]
  (case op
    ("create" "edit") (-> editor (dissoc :tags) (assoc :labels (split-values tags #"[,，]")))
    "ask" (let [choices (split-values options #"\n")]
            (assoc (dissoc editor :options) :choices choices :recommended (some #{recommended} choices)))
    editor))

(defn- link-form [{:keys [editor emit targets threads page pending] :as state}]
  (let [kind (:kind editor)]
    [:<>
     [controls/settings-select {:label "关联类型" :value kind :disabled? (boolean pending)
                                :options [{:label "网页" :value "url"} {:label "Item" :value "item"} {:label "Thread" :value "thread"}]
                                :on-select #(emit [:editor (assoc editor :kind % :target "")])}]
     (if (= kind "url")
       (field state [:editor :target] "链接" {:type "url" :required true :placeholder "https://…"})
       [controls/combobox {:id (str "item-target-" page) :label "选择关联目标" :disabled? (boolean pending)
                           :placeholder "搜索关联目标…" :empty-label "没有匹配的目标" :show-trigger? true
                           :value (not-empty (:target editor)) :on-select #(emit [:set [:editor :target] %])
                           :items (for [{:keys [id title name]} (if (= kind "item") targets threads) :when (not= id page)]
                                    {:value id :label (or title name id)})}])]))

(defn- editor-form [{:keys [emit editor pending item activity] :as state}]
  (let [{:keys [op ref version options]} editor
        current (case op "edit" item "edit-comment" (some #(when (= ref (:id %)) %) activity) nil)
        stale? (and current (not= version (:version current)))
        label ({"edit" "保存修改" "create" "创建工单" "ask" "发布问题" "comment" "发表评论"
                "edit-comment" "保存评论" "link" "添加关联"} op)]
    [c/form {:class "editor" :on-data #(when-not stale? (emit [:submit (command editor)]))}
     [c/field-group {:busy? pending}
      (case op
        ("create" "edit")
        [:<>
         (field state [:editor :title] "标题" {:required true :max-length 240 :placeholder "工单标题"})
         (field state [:editor :description] "描述" {:rows 6 :placeholder "描述目标和当前进展，支持 Markdown"})
         (field state [:editor :tags] "标签" {:placeholder "标签，用逗号分隔"})]
        "link" (link-form state)
        "ask" [:<>
               (field state [:editor :body] "问题" {:required true :rows 2 :placeholder "需要决定什么？"})
               (field state [:editor :options] "选项" {:rows 3 :placeholder "可选，每行一个选项。始终允许自由回答。"})
               (when (seq (split-values options #"\n"))
                 (picker state [:editor :recommended] "推荐选项"
                         (into [{:label "不指定推荐项" :value ""}]
                               (map #(hash-map :value % :label (str "推荐：" %)) (distinct (split-values options #"\n"))))))]
        (field state [:editor :body] "评论" {:required true :rows 3 :placeholder "添加评论，支持 Markdown"}))
      (when stale?
        [:div.warning "已有新版本。对照下方内容修改草稿，再确认使用新版本。"
         [:pre (or (:body current) (str (:title current) "\n" (:description current) "\n" (str/join ", " (:labels current))))]
         (action state "已核对，保留草稿" [:set [:editor :version] (:version current)] :secondary)])
      [:div.line.end (action state "取消" [:editor nil])
       [c/button {:class "item-action" :data-variant "primary" :type "submit"
                  :disabled (or stale? (and (= op "link") (str/blank? (:target editor))))} label]]]]))

(defn- listing [{:keys [emit rows status editor] :as state}]
  [:<>
   (when editor (editor-form state))
   [:div.line.filters
    [component/segmented-control {:id "items-status" :value (or status "open")
                                  :attrs {:aria-label "工单状态" :class "status-filter"}
                                  :items [{:value "open" :label "Open"} {:value "closed" :label "Closed"} {:value "all" :label "全部"}]
                                  :on-change #(emit [:set [:status] %])}]
    [:div.line.search (icon :search) (field state [:search] "搜索工单" {:placeholder "搜索标题或标签" :type "search"})]
    [:div.tags-filter (picker state [:label] "筛选标签" (into [{:value "" :label "全部标签"}] (map #(hash-map :value % :label %) (:labels state))))]]
   (if (seq rows)
     (for [{:keys [id title updated pending status] :as row} rows]
       ^{:key id}
       [c/button {:class "ticket" :on-click #(emit [:visit id])}
        [:span.status {:data-status status :title status} (when (= status "closed") (icon :check {:size 13}))]
        [:span.grow [:strong title] (labels (:labels row))]
        (when (pos? pending) [:span.wait (str pending " 待回答")]) (date-label updated)])
     [:p.quiet "没有符合条件的工单。"] )])

(defn- question [{:keys [emit answers pending] :as state} item {:keys [id body choices recommended]}]
  (let [answer #(emit [:submit {:op "answer" :item item :ref id :body %}])]
    [:section.question
     (if (= :needs (:page state))
       [c/button {:class "question-link" :title "查看原问题" :on-click #(emit [:visit item id])} body " ↗"]
       [:strong body])
     (when (seq choices)
       [:div.line (for [choice choices]
                    ^{:key choice} [c/button {:class "choice" :disabled (boolean pending) :on-click #(answer choice)}
                                    choice (when (= choice recommended) [:small "推荐"])])])
     [c/form {:class "line answer" :on-data #(answer (get answers id))}
      [:div.grow (field state [:answers id] "自由回答" {:required true :disabled (boolean pending) :placeholder "写下你的回答…"})]
      [c/button {:type "submit" :class "item-action" :aria-label "回答" :title "回答"
                 :disabled (or (some? pending) (str/blank? (get answers id)))} (icon :send {:size 16})]]
     (when-not (= :needs (:page state))
       (action state "撤销问题" [:submit {:op "cancel" :item item :ref id}]))]))

(defn- needs [{:keys [rows emit] :as state}]
  [:<>
   (if (seq rows)
     (for [{:keys [id title questions]} rows]
       ^{:key id} [:section.group
                   [c/button {:class "jump" :on-click #(emit [:visit id])} title]
                   (for [q questions] ^{:key (:id q)} [question state id q])])
     [:p.quiet "当前没有待回答的问题。"])])

(defn- revision [value]
  [:pre (if (string? value) value (str (:title value) "\n" (str/join ", " (:labels value)) "\n" (:description value)))])

(defn- author [{:keys [bot-name thread handle]}]
  (cond
    (and bot-name handle (not= bot-name handle)) (str bot-name " / " handle)
    bot-name bot-name
    thread (or handle thread)
    :else "我"))

(defn- entry [{:keys [page editor emit] :as state} {:keys [op time body previous current version id thread-ref] :as row}]
  [:article.activity
   [:div.line
    [:small.line
     (if-let [{:keys [handle title thread-id row-id]} thread-ref]
       [component/thread-ref {:thread (or handle thread-id) :title title
                              :attrs {:title (or title handle thread-id)}
                              :on-open (fn [_] (emit [:source thread-id row-id]))}]
       (str (author (:source row)) " ·"))
     ({"create" "创建了工单" "edit" "修改了工单" "close" "关闭了工单" "reopen" "重新打开工单"
                                 "comment" (if (> (or version 1) 1) "评论 · 已编辑" "评论") "edit-comment" "修改了评论"
                                 "ask" (if (= "pending" (:state row)) "提问 · 待回答" "提问") "cancel" "撤销了问题" "answer" "回答" "link" "添加了关联" "unlink" "移除了关联"} op)]
    (date-label time)]
   (when-let [q (:question row)] [:blockquote q])
   (when-let [link (:link row)] [:small (:target link)])
   (when previous
     [component/disclosure {:trigger-children ["查看变更"] :button-attrs {:class "jump"}
                            :panel-children [[:div [:small "修改前"] (revision previous) [:small "修改后"] (revision current)]]}])
   (case op
     "ask" (if (= "pending" (:state row)) [question state page row]
               [:p body " · " (if (= "answered" (:state row)) "已回答" "已撤销")])
     "comment" [:<> [prose body]
                (when-not editor (action state "编辑评论" [:editor {:op "edit-comment" :item page :ref id :version version :body body}]))
                (when (= id (:ref editor)) (editor-form state))]
     "answer" [prose body]
     nil)])

(defn- detail [{:keys [item page editor activity more emit focused-question] :as state}]
  (let [{:keys [title description status links version]} item
        open? (= status "open")]
    [:<>
     [:div.line.meta
      (when (:mobile? state)
        [c/button {:class "item-action" :aria-label "返回工单列表" :on-click #(emit [:visit :items])}
         (icon :chevron-left {:size 18})])
      [:span.status {:data-status status} (when-not open? (icon :check {:size 12}))]
      (if open? "Open" "Closed") (labels (:labels item)) [:span.grow]
      (when-not editor
        [component/disclosure
         {:attrs {:class "manage"} :button-attrs {:class "item-action" :aria-label "工单操作" :title "工单操作"}
          :trigger-children [(icon :more-horizontal {:size 18})]
          :panel-children [[:div.line
                            (action state "编辑" [:editor {:op "edit" :item page :title title :description description :version version
                                                        :tags (str/join ", " (:labels item))}])
                            (action state "添加关联" [:editor {:op "link" :item page :kind "url"}])
                            (action state (if open? "关闭工单" "重新打开") [:submit {:item page :op (if open? "close" "reopen")}])]]}])]
     (when focused-question
       [:section.group [:div.line [:strong.grow "原问题"] (action state "返回动态" [:visit page])]
        [entry state focused-question]])
     (if (= "edit" (:op editor)) (editor-form state)
         [:<> [:h2 title] [prose description]])
     (for [{:keys [target title kind] :as link} links]
       ^{:key (str kind target)} [:div.line [:small kind]
        (cond (not title) [:small "关联已不可用"]
              (= kind "url") [c/link {:href target :target "_blank"} target]
              :else [c/button {:class "jump" :on-click #(emit [(if (= kind "item") :visit :thread) target])} title])
        (action state "移除" [:submit (assoc (dissoc link :title) :op "unlink" :item page)])])
     [:div.line.actions [:h3.grow "动态"]
      (when more (action state "加载更早记录" [:more]))
      (when-not editor (action state "评论" [:editor {:op "comment" :item page}]))
      (when (and open? (not editor)) (action state "提问" [:editor {:op "ask" :item page}]))]
     (when (#{"link" "comment" "ask"} (:op editor)) (editor-form state))
     (for [row activity]
       (if (= (:id row) (:id focused-question))
         ^{:key (:id row)} [:article.activity [:small "提问 · 见上方原问题"] (date-label (:time row))]
         ^{:key (:id row)} [entry state row]))]))

(defn render [{:keys [page mobile? total error missing load] :as state}]
  [:div.ma-items {:data-region "items" :data-mobile (boolean mobile?)} stylesheet
   [:div.sheet
    (when (or (not (string? page)) missing (= :error load))
      [:div.line.toolbar (when mobile? (action state "返回" [:visit nil]))
       (action state "Items" [:visit :items] (when (= page :items) :active))
       (action state (str "Needs me" (when (pos? (or total 0)) (str " · " total))) [:visit :needs] (when (= page :needs) :active))
       [:span.grow]
       (when (and (= page :items) (not (:editor state)))
         (action state [:<> (icon :plus) "新建"] [:editor {:op "create" :title "" :description ""}] :primary))])
    (when error [:div.warning {:role "alert"} error (action state "关闭" [:set [:error] nil])])
    (cond (nil? page) [:p.quiet "打开 Items，选择一张工单放到这里。"]
          missing [:p.quiet "工单不存在或无权访问。"]
          (= :error load) [:p.quiet "无法加载工单，请检查连接。"]
          (not= :success load) [:p.quiet "正在加载…"]
          (= page :items) (listing state)
          (= page :needs) (needs state)
          :else (detail state))]])
