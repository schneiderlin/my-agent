(ns com.zihao.my-agent-minimal-ui.spaces.view
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface.thread-selector :as selector]
            [com.zihao.design-system.interface.controls :as primitives]
            [com.zihao.design-system.interface.stylex :as stylex]
            [com.zihao.my-agent-minimal-ui.composer.view :as composer]
            [com.zihao.my-agent-minimal-ui.controls :as controls]
            [com.zihao.my-agent-minimal-ui.conversation.render :as history]
            [com.zihao.my-agent-minimal-ui.icons :refer [icon]]
            [com.zihao.my-agent-minimal-ui.shared-attrs :refer [recipe-attrs]]
            [com.zihao.my-agent-minimal-ui.thread-attention.view :as attention]
            [com.zihao.my-agent-minimal-ui.thread-selector.view :as index]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.re-frame-component.interface.controls :as c]
            [reagent.core :as r]))

(defn- action [emit intent label & [style glyph]]
  (let [props {:label label :attrs {:data-action (name (first intent)) :title label}
               :on-click #(emit intent)}
        graphic (when glyph (icon glyph {:size 16}))]
    (if (= "icon" style)
      [primitives/icon-button (assoc props :content graphic)]
      [primitives/button (assoc props :variant (case style "text" :ghost "primary" :primary "danger" :danger :secondary)
                                :content (when graphic [:<> graphic label]))])))

(defn- avatar [{:keys [name tone owner members avatar]}]
  [:span.face {:data-tone tone :aria-hidden true}
   (cond
     avatar [:img {:src avatar :alt ""}]
     members [:svg {:width 22 :height 22 :viewBox "0 0 24 24" :fill "none" :stroke "currentColor" :stroke-width 1.7}
              [:circle {:cx 12 :cy 12 :r 8.5}] [:circle {:cx 12 :cy 12 :r 3}]
              [:circle {:cx 18 :cy 6 :r 2.6 :fill "currentColor"}]]
     owner (icon :bot {:size 25})
     :else (subs name 0 1))])

(defn- avatar-editor [{:keys [pending emit]} kind id record]
  (r/with-let [draft (r/atom nil) error (r/atom nil)]
    (let [src (or @draft (:avatar record))
          change! (fn [data]
                    (reset! error nil)
                    (if id (emit [:avatar [kind id] data]) (reset! draft data)))]
      [:div
       (when @draft [c/input {:type "hidden" :name "avatar" :value @draft}])
       [primitives/avatar-cropper
        {:label "裁剪头像" :hint "拖动或用方向键调整位置，滚轮或双指缩放。"
         :reset-label "重置" :cancel-label "取消" :confirm-label (if id "保存头像" "使用头像")
         :zoom-in-label "放大" :zoom-out-label "缩小" :disabled? (boolean pending)
         :on-change change! :on-error #(reset! error %)
         :render-trigger
         (fn [choose!]
           [:div.line.avatar-editor
            [c/button {:class "avatar-trigger" :aria-label "选择头像" :disabled (boolean pending) :on-click choose!}
             (avatar (assoc record :avatar src))]
            [:div.grow
             [:div.line
              [controls/button {:label (if src "更换头像" "上传头像") :disabled? (boolean pending) :on-click choose!}]
              (when src [controls/button {:variant :ghost :label "移除" :disabled? (boolean pending)
                                          :on-click #(change! nil)}])]
             [:small "JPG、PNG 或 WebP，最大 10 MB"]]])}]
       (when @error [:span (assoc (stylex/recipe-attrs :fieldError) :role "alert")
                     (if (= :too-large @error) "图片超过 10 MB，请选择更小的图片。" "无法读取图片，请换一张。")])])))

(defn- section [label emit panel title glyph content]
  [component/disclosure
   {:default-open? true :attrs {:class "directory-section" :data-section label}
    :button-attrs {:class "directory-heading"}
    :trigger-children [(component/disclosure-chevron {:width 14 :height 14}) label]
    :body-children [(when emit (action emit [:panel panel] title "icon" glyph))]
    :panel-children [content]}])

(defn- nav-row [{:keys [page emit]} target face label detail]
  [c/button {:class "nav-row" :data-action "visit" :data-target (name (second target))
             :aria-current (when (= page target) "page") :on-click #(emit [:visit target])}
   face [:span.grow [:span.cut label] (when detail [:small.cut detail])]])

(defn- thread-row [state id {:keys [name status summary]}]
  (nav-row state [:thread id] [:span.mark {:data-status status} (icon :box {:size 16})] name summary))

(defn- personal-rows [{:keys [personal threads] :as state}]
  (if (seq personal)
    (for [id personal] ^{:key id} [thread-row state id (threads id)])
    [:small "没有匹配的 Thread"]))

(defn- bot-row [{:keys [emit private page row-options open-work!]} opts id bot]
  (let [{:keys [rows counts] :as work} (get-in row-options [:bot-work id])
        priority (first (selector/ordered-attention counts))
        session-id (get private id)
        session (get-in row-options [:private-rows id])
        visit! #(emit [:visit [:bot id]])
        contact {:bot-id id :session-id session-id :avatar (avatar bot)
                 :summary (when priority
                            [:span.bot-count [attention/indicator false (:copy opts) priority] (get counts priority)])
                 :actions [{:action "visit" :label "打开私聊" :run visit!}
                           {:action "bot-settings" :label "Bot 设置" :run #(emit [:bot-settings id])}]}
        row (assoc session :thread {:id (or session-id (str "bot:" (name id))) :title (:name bot)}
                   :active? (= page [:bot id]) :contact contact :status (or (:status session) :idle)
                   :thread-preview (merge (:thread-preview session)
                                          {:agent (:name bot) :runner "Server"
                                           :model (or (get-in session [:thread-preview :model]) (:model bot))}))
        chat [index/directory-tree opts {:rows [row]} visit!]]
    (if (empty? rows)
      [:div.bot-empty chat]
      [component/disclosure
       {:attrs {:class "bot-group"} :default-open? (boolean (some :active? (selector/rows-in-order rows)))
        :button-attrs {:class "directory-heading" :aria-label (str (:name bot) " 工作 Thread")}
        :trigger-children [(component/disclosure-chevron {:width 14 :height 14})]
        :body-children [chat]
        :panel-children [[index/directory-tree opts work open-work!]]}])))

(defn navigation [{:keys [emit owned spaces threads page error] :as state} selector]
  (let [loading? (= [:loading] page)
        ready-emit (when-not loading? emit)]
    [:div.ma-spaces.directory {:aria-label "工作区" :role "navigation"}
     [:link {:rel "stylesheet" :href "/minimal-chat/spaces.css"}]
     (:items-navigation state)
     (section "Spaces" ready-emit :new-space "创建 Space" :plus
              (cond
                loading? (if error (action emit [:retry-load] "重试加载目录" "text") [:small "正在加载…"])
                (empty? spaces) [:small "暂无 Space"]
                :else (for [[sid space] spaces]
                        ^{:key sid}
                        [:div.group
                         (nav-row state [:space sid] (avatar space) (:name space) nil)
                         [:div.branch
                          (for [[id t] threads :when (= sid (:space t))]
                            ^{:key id} [thread-row state id t])]])))
     (section "Bots" ready-emit :new-bot "创建 Bot" :plus
              (if (seq owned)
                [index/directory (assoc (:row-options state) :t (:t state))
                 (fn [opts]
                   (for [[id bot] owned]
                     ^{:key id} [bot-row state opts id bot]))]
                (when-not loading? [:small "暂无 Bot"])))
     (section "Threads" ready-emit :filters "筛选我的 Thread" :sliders
              (or selector (personal-rows state)))]))

(defn- member-row [{:keys [authors owned emit spaces sid]} id adding?]
  (let [{:keys [name owner] :as member} (authors id)]
    [:div.line.person (avatar member)
     [:div.grow [:strong name] (when owner [:small (str "Bot · " (:name (authors owner)) " 所有")])]
     (cond adding? (action emit [:add id] "添加")
           (owned id) [:<> (action emit [:visit [:bot id]] "私聊" "text")
                       (action emit [:panel [:leave id]] "移出" "text")]
           (= id :me) [:small "我"]
           (get-in spaces [sid :admin?]) (action emit [:panel [:leave id]] "移出" "text"))]))

(defn- picker [label field current items]
  [controls/form-select {:field field :label label :default-value current
                         :options (mapv (fn [item] (if (map? item) {:value (:id item) :label (:name item)}
                                                      {:value item :label item})) items)}])

(defn- value [data k] (str/trim (.get data (name k))))

(defn- field [label attrs]
  [:label (recipe-attrs :fieldGroup)
   [:span (recipe-attrs :fieldLabel) label]
   [(if (:rows attrs) c/textarea c/input)
    (merge (stylex/recipe-attrs :fieldControl (when (:rows attrs) :textArea)) attrs)]])

(defn- name-input [label initial]
  (field label {:name "name" :required true :pattern ".*\\S.*" :max-length 36
                :placeholder label :default-value initial}))

(defn- behavior-fields [t tools {:keys [prompt skills tool-ids]}]
  (let [selected (set tool-ids)]
    [:div.stack
     (field (t :spaces/instructions) {:name "prompt" :rows 7 :required true :default-value prompt
                                     :placeholder (t :spaces/instructions-hint)})
     (field "Skills" {:name "skills" :default-value skills :placeholder (t :spaces/skills-hint)})
     [:fieldset.bot-tools
      [:legend (recipe-attrs :fieldLabel) (t :agents/tools)]
      (if (seq tools)
        (for [{:keys [id description]} tools]
          ^{:key id}
          [:label.line
           [c/input {:type "checkbox" :name "tool" :value id :default-checked (contains? selected id)}]
           [:span.grow [:strong id] [:small description]
            (when (= id "memory") [:small (t :spaces/memory-hint)])]])
        [:small (t :agents/no-tools)])]]))

(defn- behavior-editor [{:keys [t definitions owned tools pending]} id bot]
  ;; Copy remounts only the browser-owned behavior draft, never the identity fields.
  (r/with-let [source (r/atom nil) draft (r/atom [0 bot])]
    (let [options (into (mapv #(assoc % :value (str "definition:" (:id %)) :label (:name %)) definitions)
                        (for [[bid record] owned :when (not= bid id)]
                          (assoc record :value (str "bot:" bid) :label (str "Bot · " (:name record)))))
          choice (if @source (some #(when (= @source (:value %)) %) options) (first options))
          [revision seed] @draft]
      [:div.stack
       (when (seq options)
         [:div
          [:div.line.bot-copy
           [:div.grow
            [controls/settings-select {:label (t :spaces/copy-from) :show-label? true
                                       :value (:value choice) :options options :on-select #(reset! source %)}]]
           [controls/button {:type "button" :label (t :spaces/copy) :data-action "copy-behavior"
                             :disabled? (or pending (nil? choice))
                             :on-click #(reset! draft [(inc revision) (select-keys choice [:prompt :tool-ids :skills])])}]]
          [:small (t :spaces/copy-hint)]])
       ^{:key revision} [behavior-fields t tools seed]])))

(defn- bot-form [{:keys [emit t models live? pending] :as state} id bot]
  [c/form {:class "stack" :on-data (fn [data]
                                    (emit [:save (or id (str (random-uuid)))
                                           (into {:tool-ids (vec (array-seq (.getAll data "tool")))
                                                  :prompt (.get data "prompt")}
                                                 (for [k [:name :model :soul :skills :trigger]]
                                                      [k (value data k)])) (.get data "avatar")]))}
   [avatar-editor state :bot id (or bot {:owner :me})]
   (name-input (t :spaces/bot-name) (:name bot))
   (field (t :spaces/soul) {:name "soul" :rows 3 :default-value (:soul bot) :placeholder (t :spaces/soul-hint)})
   (picker (t :spaces/model) :model (:model bot) (or models ["Claude Sonnet 4.6" "DeepSeek V4"]))
   (when (and live? (empty? models)) (action emit [:providers] (t :spaces/configure-model) "text"))
   (picker (t :spaces/trigger) :trigger (:trigger bot) [{:id "mentions" :name (t :spaces/mentions)}
                                                       {:id "all" :name (t :spaces/all)}
                                                       {:id "off" :name (t :spaces/off)}])
   [behavior-editor state id bot]
   [:small (t :spaces/usage)]
   [controls/button {:type "submit" :variant :primary :label (t (if bot :common/save :spaces/create-chat))
                     :disabled? (or pending (and live? (empty? models)))}]])

(defn- filters [{:keys [emit spaces owned bot-filter space-filter] :as state}]
  [:div.stack
   (for [[field label choices selected] [[:bot-filter "Bot" owned bot-filter] [:space-filter "Space" spaces space-filter]]]
     ^{:key field}
     [controls/combobox {:id (str "threads-" (name field)) :label label :show-label? true
                         :show-trigger? true :empty-label "无匹配项" :value (if selected (name selected) "")
                         :on-select #(emit [:filter field (some (fn [id] (when (= % (name id)) id)) (keys choices))])
                         :items (into [{:value "" :label "全部"}]
                                      (for [[id record] choices] {:value (name id) :label (:name record)}))}])
   (when (or bot-filter space-filter) (action emit [:filter :clear nil] "清除筛选" "text"))
   (personal-rows state)])

(def ^:private titles
  {:members "成员" :add "添加 Bot" :invite "添加成员" :leave "确认退出" :link "关联 Thread"
   :share "确认关联" :unlink "解除关联" :new-space "创建 Space" :new-bot "创建 Bot"
   :settings "Bot 设置" :filters "筛选我的 Thread"})

(defn- panel-view [{:keys [panel sid spaces emit eligible threads authors available invitees page owned] :as state}]
  (let [[mode target] (if (vector? panel) panel [panel])
        space (spaces sid)
        id (second page)
        back (case mode (:add :invite :leave) :members :share :link nil)]
    [:aside {:data-panel mode}
     [:div.line.bar [:strong.grow (titles mode)] (action emit [:panel back] "关闭" "icon" :x)]
     [:div.stack.body
      (case mode
        :filters [filters state]
        :new-space [c/form {:class "stack" :on-data #(emit [:space (str (random-uuid)) (value % :name) (.get % "avatar")])}
                    [avatar-editor state :space nil {:members []}]
                    (name-input "Space 名称" nil)
                    [controls/button {:type "submit" :variant :primary :label "创建群聊" :disabled? (:pending state)}]]
        :new-bot [bot-form state nil nil]
        :settings [bot-form state id (owned id)]
        :members [:<> (when (or (not (:live? state)) (:admin? space)) [avatar-editor state :space sid space])
                  [:div.line (when (or (not (:live? state)) (:admin? space)) (action emit [:panel :invite] "添加成员" nil :plus))
                       (action emit [:panel :add] "添加 Bot" nil :plus)]
                  (when (:user-id state) [:small (str "我的账号 ID：" (:user-id state))])
                  (for [mid (:members space)] ^{:key mid} [member-row state mid false])
                  (action emit [:panel [:leave :me]] "退出 Space" "danger")]
        (:invite :add)
        (let [ids (if (= mode :add) available invitees)]
          [:<> [:small "加入后可查看全部群聊历史和当前关联的 Thread。"]
           (when (= mode :add) [:small "只能添加自己的 Bot。它只会被入群后的新消息唤醒。"])
           (if (and (:live? state) (= mode :invite))
             [c/form {:class "stack" :on-data #(emit [:invite (value % :member)])}
              (field "对方的账号 ID" {:name "member" :required true :pattern ".*\\S.*"})
              [controls/button {:type "submit" :variant :primary :label "添加成员"}]]
             (if (seq ids) (for [mid ids] ^{:key mid} [member-row state mid true])
                 [:p (if (= mode :add) "没有其他可添加的 Bot。" "没有其他可添加的成员。")]))
           (when (= mode :add) (action emit [:panel :new-bot] "创建 Bot" "text" :plus))])
        :leave [:<> [:p (if (= target :me) "你和你的 Bot 将一起退出，无法再旁观其他成员的工作。"
                            (str (:name (authors target)) " 将不再接收群消息。"))]
                [:p "相关 Thread 会立即解除关联，群里已发出的消息保留。"]
                (action emit [:leave target] (if (= target :me) "确认退出" "确认移出") "danger")]
        :link [:<> [:small "仅显示你在 Sandbox 中运行、尚未关联的工作 Thread。对应 Bot 必须已在群里。"]
               (if (seq eligible)
                 (for [tid eligible :let [t (threads tid)]]
                   ^{:key tid} [c/button {:class "nav-row" :data-action "choose-thread" :on-click #(emit [:panel [:share tid]])}
                                (icon :box) [:span.grow (:name t) [:small (str (:name (authors (:bot t))) " · Sandbox")]]])
                 [:p "没有符合条件的 Thread。"])
               (action emit [:panel :add] "添加 Bot" "text" :plus)]
        :share [:<> [:strong (:name (threads target))]
                [:p (str "「" (:name space) "」现在及以后加入的成员都能查看从头至今的对话、工具调用、过滤后的结果、Diff 和后续更新。")]
                [:p "只有你能直接操作。群成员可通过 Bot 提出要求。解除关联后，群成员立即失去访问权。"]
                (action emit [:link target] "确认共享历史并关联" "primary")]
        :unlink [:<> [:p "成员将立即失去旁观权限，群内旧链接失效。你仍可在 Threads 中继续工作。"]
                 (action emit [:unlink] "确认解除关联" "danger")])]]))

(defn directory-dialog [{:keys [panel emit error] :as state}]
  (component/popup-frame
   [:div.ma-spaces.directory-dialog
    [panel-view state]
    (when error [:div.feedback {:role "alert"} error])]
   :overlay-attrs (recipe-attrs :dialogOverlay)
   :panel-attrs (assoc (recipe-attrs :dialogPanel) :aria-label (titles panel))
   :on-dismiss #(emit [:panel nil])))

(defn- message [{:keys [authors threads emit sid]} [author time text tid] item]
  (let [who (or (authors author) {:name (str author)}) t (threads tid)]
    [:article (avatar who)
     [:div.grow [:div.line [:strong (:name who)] (when (:owner who) [:span.tag "Bot"]) [:small time]]
      (if (:owner who)
        [:div {:data-module "conversation"} (history/assistant-content-node item nil)]
        [:div.copy text])
      (when tid
        (if (= sid (:space t))
          [c/button {:class "work" :data-action "open-work" :on-click #(emit [:visit [:thread tid]])}
           (icon :box {:size 18}) [:span.grow (:name t) [:small (:summary t)]]
           [:span.text (if (= :me (:owner t)) "打开" "旁观")]]
          [:small "已解除关联"]))]]))

(defn- opening-chat [{:keys [page owned emit error mobile? private]}]
  (let [id (second page)]
    [:section.chat
     [:header.line.bar
      (when mobile? (action emit [:menu true] "工作区导航" "icon" :chevron-left))
      (avatar (owned id)) [:strong.grow.cut (:name (owned id))]
      (action emit [:panel :settings] "Bot 设置" nil :settings)]
     [:div.body.stack
      (cond
        (get private id) (action emit [:visit page] "打开私聊" "primary")
        error (action emit [:start-private] "重试" "primary")
        :else [:small {:role "status"} "正在打开私聊…"])]]))

(defn- conversation [{:keys [page emit spaces threads messages sid translate editor history chat-dispatch] :as state}]
  (let [[kind id] page
        space (spaces sid)
        t (threads id)
        readonly? (and t (not= :me (:owner t)))
        title (:name (or t space))
        items (messages page)]
    [:section.chat {:data-page kind}
     [:header.line.bar
      (when (:mobile? state) (action emit [:menu true] "工作区导航" "icon" :chevron-left))
      (when (and t space) (action emit [:visit [:space sid]] (:name space) "text" :chevron-left))
      (when (= kind :space) (avatar space))
      [:strong.grow.cut title]
      (case kind
        :space [:<> (action emit [:panel :link] "关联 Thread" nil :git-branch)
                (action emit [:panel :members] (str "成员 " (count (:members space))))]
        :thread (when (and space (not readonly?)) (action emit [:panel :unlink] "解除关联")))]
     (if (= kind :space)
       [:div.history
        [:div.stream
         (if (seq items)
           [:<> (when-not (:live? state) [:div.context "今天"])
            (for [[i item] (map-indexed vector items)] ^{:key i} [message state item (get (:items history) i)])]
           [:p.context "从成员面板添加伙伴，或直接发送第一条消息。"])]]
       [:<>
        [:div.line.context (icon :box)
           [:span (str (if (:sandbox? t) "Sandbox" "Native Runner")
                       (when (:bot t) (str " · " (:name (get-in state [:bots (:bot t)]))))
                       " · " (:name (get-in state [:people (:owner t)])) " 所有")]
           [:span.tag ({:running "执行中" :done "已完成" :waiting "等待输入" :failed "失败" :stopped "已中断"}
                       (or (keyword (get-in state [:detail :status])) (:status t)))]]
        [history/render (assoc history :dispatch chat-dispatch)]])
     (if readonly?
       [:footer.line [:small.grow "旁观中 · 只有所有者能操作"] (action emit [:visit [:space sid]] "回群聊提要求" "primary")]
       [:<>
        (when (if (:live? state) (some-> state :detail :turns peek :rounds peek :retryable)
                  (and t (not (:running? editor))))
          [:div.line (action emit [:status :running] "重试" "text" :rotate-ccw)])
        [composer/thread-input translate {:thread-id (name id)} chat-dispatch editor]])]))

(defn render [{:keys [page panel emit live? error pending mobile?] :as state}]
  [:div.ma-spaces {:data-live live? :aria-busy (boolean pending)}
   [:link {:rel "stylesheet" :href "/minimal-chat/spaces.css"}]
   (cond
      panel ^{:key (str page panel)} [panel-view state]
      (= :bot (first page)) [opening-chat state]
      (= [:loading] page)
      [:section.chat [:div.bar.line (action emit [:exit] "My Agent" "text" :chevron-left)
                      (if error (action emit [:retry-load] "重试") "正在加载工作区…")]]
      (= [:home] page)
      [:section.chat [:div.bar.line (when mobile? (action emit [:menu true] "工作区导航" "icon" :chevron-left)) "Bots & Spaces"]
       [:div.body.stack [:div.line (action emit [:panel :new-space] "创建 Space" "primary" :plus)
                         (action emit [:panel :new-bot] "创建 Bot" nil :plus)]
        (when (:user-id state) [:small (str "我的账号 ID：" (:user-id state))])]]
      :else
      ^{:key (str page)} [conversation state])
   (when error [:div.feedback {:role "alert"} error])])
