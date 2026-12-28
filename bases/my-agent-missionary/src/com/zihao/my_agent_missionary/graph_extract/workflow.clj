(ns com.zihao.my-agent-missionary.graph-extract.workflow
  (:require [com.zihao.agent-graph.interface :as graph]
            [com.zihao.cell.interface :refer [hint]]
            [com.zihao.my-agent-missionary.graph-extract.audit :as audit]
            [com.zihao.my-agent-missionary.graph-extract.extract :as extract]
            [com.zihao.my-agent-missionary.graph-extract.merge :as store]
            [com.zihao.my-agent-missionary.graph-extract.read-source :as source]
            [com.zihao.my-agent-missionary.graph-extract.select-batch :as batch]
            [missionary.core :as m]))

(def cell
  {:id :graph-extract
   :execution :missionary/task
   :doc "提取教学知识：一次只处理一批。批次之间和审核工具轮次之间可取消，重试从未覆盖的回答继续。"
   :requires []
   :schema {:input (get-in source/cell [:schema :input])
            :output [:or [:map [:refusal graph/refusal-schema]]
                     (get-in store/cell [:schema :output])]}
   :impl
   (fn [{:keys [call]} input]
     (m/sp
       (let [readable (hint "只读已完成的教学回答。没有可读正文时停止。"
                        (m/? (call :read source/cell input)))
             selected (if (:refusal readable) readable
                        (hint "按消息指纹跳过已覆盖的回答。全部覆盖时返回统计，不调用模型。"
                          (let [data (merge input readable)]
                            (merge data (m/? (call :select-batch batch/cell data))))))
             audited (if (:refusal selected) selected
                       (hint "提取和审核都通过才写入图谱。"
                         (let [proposal (hint "基于同源已有命题和推导提取本批新知识。提案无效则停止。"
                                          (m/? (call :extract extract/cell selected)))]
                           (cond
                             (:refusal proposal) proposal
                             (empty? (get-in proposal [:findings :propositions]))
                             (assoc (merge selected proposal) :verdicts {})
                             :else
                             (hint "审核模型只看命题，可持续只读检索已有节点，直到提交裁决或取消。裁决无效则停止。"
                               (let [data (merge selected proposal)]
                                 (merge data (m/? (call :audit audit/cell data)))))))))]
         (if (:refusal audited) audited
           (hint "一次写入合并知识和覆盖记录，返回是否还有下一批。"
             (merge audited (m/? (call :merge store/cell audited))))))))})
