(ns com.zihao.my-agent-missionary.thread-create.workflow
  (:require [com.zihao.cell.interface :refer [hint]]
            [com.zihao.my-agent-missionary.thread-create.accept :as accept]
            [com.zihao.my-agent-missionary.thread-create.bind-runner :as runner]
            [com.zihao.my-agent-missionary.thread-create.freeze-config :as config]
            [com.zihao.my-agent-missionary.thread-create.freeze-model :as model]
            [com.zihao.my-agent-missionary.thread-create.prepare-tools :as tools]
            [com.zihao.my-agent-missionary.thread-create.read-runner-context :as context]
            [com.zihao.my-agent-missionary.thread-create.register :as register]
            [com.zihao.my-agent-missionary.thread-create.resolve-agent :as agent]
            [missionary.core :as m]))

(def admission
  {:id :thread/admit-native
   :doc "按请求、Agent、目录和模型的顺序检查，返回首个拒绝或完整创建依据。"
   :execution :missionary/task
   :schema {:input [:map [:request :map] [:presets [:vector :map]]]
            :output [:or [:map [:binding :map] [:definition :map]] [:map [:refusal :map]]]}
   :impl (fn [{:keys [call]} request]
           (m/sp
             (let [fields (m/? (call :accept accept/cell request))
                   resolved (if (:refusal fields) fields (m/? (call :resolve-agent agent/cell fields)))
                   bound (if (:refusal resolved) resolved
                           (m/? (call :bind-runner runner/cell (assoc fields :presets (:presets request)))))]
               (if (:refusal bound) bound
                 (let [data (merge fields resolved bound)]
                   (merge data (m/? (call :freeze-model model/cell data))))))))})

(def cell
  {:id :thread-create
   :execution :missionary/task
   :doc "创建线程：浏览器和工具共用同一套检查。Runner 和目录非空时，服务先查上下文；指定预设才另查列表。离线返回 409，查询失败返回 502。创建本身不启动对话。"
   :requires []
   :schema {:input (get-in accept/cell [:schema :input])
            :output (get-in register/cell [:schema :output])}
   :impl
   (fn [{:keys [call]} request]
     (m/sp
       (let [report (hint "先取得工作目录的上下文和需要的预设。"
                      (m/? (call :environment context/cell (:request request))))
             checked (if (:refusal report) report
                       (hint "确认请求、Agent、执行环境与模型兼容。"
                         (m/? (call :admit admission (assoc request :presets (:presets report))))))]
         (if (:refusal checked) checked
           (let [data (assoc checked :context (:context report))
                 frozen (hint {:label "按权限准备工具，固定创建时的上下文。" :opaque true}
                          (let [prepared (m/? (call :prepare-tools tools/cell data))]
                            (m/? (call :freeze-config config/cell (merge data prepared)))))]
             (hint "确认目录仍可用，注册线程并返回实际名称。"
               (m/? (call :register register/cell (merge data frozen)))))))))})
