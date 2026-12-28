(ns com.zihao.my-agent-web.rf2.ui.spaces.fixtures)

(def workspace
  {:page [:space :site]
   :people {:me {:name "子豪" :tone :green} :wang {:name "小王" :tone :blue}
            :lin {:name "林夏" :tone :rose} :chen {:name "陈宇" :tone :purple}}
   :definitions [{:id "normal" :name "Normal" :prompt "完成用户交代的任务。" :tool-ids ["bash" "memory"]}
                 {:id "review" :name "Reviewer" :prompt "审查改动并列出风险。" :tool-ids ["read"]}]
   :tools [{:id "bash" :description "运行命令"} {:id "read" :description "读取文件"}
           {:id "memory" :description "读写长期记忆"}]
   :bots {:bob {:name "Bob" :owner :me :tone :blue :prompt "排查线上故障。" :tool-ids ["bash" "memory"]
                :model "Claude Sonnet 4.6" :soul "主动排查线上故障，先在群里同步计划，再开始修改。"
                :skills "frontend, debugging" :trigger "all"}
          :momo {:name "Momo" :owner :me :tone :purple :prompt "审查无障碍体验。" :tool-ids ["read"]
                 :model "DeepSeek V4" :soul "检查边界情况，给出可以复现的步骤。"
                 :skills "review" :trigger "mentions"}
          :echo {:name "Echo" :tone :amber :owner :wang}}
   :spaces {:site {:name "官网改版" :tone :green :members [:me :wang :lin :bob :echo]}
            :agent {:name "My Agent" :tone :purple :members [:me :bob :lin]}
            :design {:name "设计周报" :tone :blue :members [:me :lin]}}
   :threads {:login {:name "排查移动端登录" :space :site :owner :wang :bot :echo
                     :sandbox? true :status :running :summary "验证弱网下的重试"}
             :nav {:name "调整导航栏间距" :space :site :owner :me :bot :bob
                   :sandbox? true :status :done :summary "已更新移动端样式"}
             :review {:name "评估上下文压缩" :space :agent :owner :me :bot :bob
                      :sandbox? true :status :running :summary "对比三组样本"}
             :retry {:name "登录失败回归测试" :owner :me :bot :bob :sandbox? true
                     :status :done :summary "已覆盖超时和重复点击"}
             :audit {:name "检查表单可访问性" :owner :me :bot :momo :sandbox? true
                     :status :done :summary "已检查键盘导航"}
             :local {:name "本机构建分析" :owner :me :bot :bob :status :done :summary "已整理构建耗时"}
             :notes {:name "整理发布说明" :owner :me :status :done :summary "已汇总本周改动"}}
   :messages {[:space :site] [[:wang "10:12" "昨天上线后，手机上点登录偶尔没反应。"]
                              [:me "10:13" "我也遇到了，刷新后又好了。@Echo 能帮忙看看吗？"]
                              [:echo "10:14" "我去对比一下昨天的改动，先从登录请求查起。" :login]
                              [:lin "10:16" "我在地铁上试了几次，网络不稳定的时候更容易出现。"]
                              [:bob "10:18" "上周的回归测试覆盖了请求超时。我可以把用例补到这次验证里。"]
                              [:echo "10:21" "找到了。请求失败后，按钮一直处于禁用状态。我在验证重试和连续点击。"]]
              [:space :agent] [[:bob "09:40" "我在比较压缩前后的任务完成率。" :review]]
              [:space :design] [[:lin "周五" "下周一一起过新版组件。"]]
              [:thread :login] [[:wang "10:14" "复现手机端登录无响应，检查失败后的按钮状态。"]
                                {:type :tool :step-id "read-login" :tool "read" :status :completed
                                 :arg {:path "src/login.ts"} :result "提交前设置 busy，原来仅成功分支会重置。"}
                                [:echo "10:17" "模拟请求超时后可以稳定复现。把恢复按钮的操作移到 finally，成功和失败都会执行。"]]
              [:thread :nav] [[:me "09:30" "缩小手机端导航栏的间距。"]
                              [:bob "09:36" "已将间距从 24px 调整为 16px，并检查了 390px 视口。"]]
              [:thread :retry] [[:me "昨天" "补上登录失败后的重试用例。"]
                                [:bob "昨天" "请求超时和连续点击都已覆盖。"]]}})
