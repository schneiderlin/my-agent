(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.scenes
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.fixtures :as fixtures]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.model :as model]
   [com.zihao.my-agent-web.rf2.ui.knowledge-graph.view :as view]
   [com.zihao.re-frame-playbook.interface :as pb]))

(def scene-id ::workspace)

(defn- dense-snapshot []
  (let [topics ["进程调度与虚拟内存" "索引、事务与持久化" "复制与分布式共识" "TCP、HTTP 与网络分层"
                "排序、查找与图论" "全文搜索与向量检索" "神经网络与注意力" "缓存与服务容错"]
        clusters (mapv (fn [g label size]
                         {:id (str "sample-" g) :label label
                          :members (mapv #(str "sample-" g "-" %) (range size))})
                       (range) topics [175 140 107 92 102 95 66 51])
        nodes (vec (for [{:keys [id label members]} clusters
                         [i member] (map-indexed vector members)]
                     {:id member :name (str label " · " (inc i)) :statement label
                      :provenance [{:chat-id id}]}))
        links (vec (concat
                    ;; Exclude isolated nodes from both endpoints, including shortcuts.
                    (for [{:keys [members]} clusters
                          :let [linked (vec (keep-indexed #(when-not (= 17 (mod %1 23)) %2) members))]
                          i (range 1 (count linked))
                          parent (distinct (cond-> [(quot (dec i) 2)]
                                             (zero? (mod i 3)) (conj (mod 37 i))))]
                      {:from (linked parent) :to (linked i)})
                    (for [[a b] (partition 2 1 clusters)]
                      {:from (first (:members a)) :to (first (:members b))})))]
    (assoc fixtures/empty-snapshot :nodes nodes :propositions nodes :clusters clusters
           :edges links :logical-edges links :sessions (into {} (map (juxt :id :label) clusters))
           :chains (mapv (fn [i {:keys [from to]}]
                           {:id (str "chain-" i) :premises [from] :conclusion to}) (range) links))))

(defn preview-panel [{:keys [extractions] :as props}]
  (let [activity (model/activity-model {:extractions (or extractions [])})]
    [view/workspace (assoc props :snapshot (or (:snapshot props) fixtures/snapshot)
                           :on-open-source (fn [_])
                           :active-count (count (:runs activity))
                           :activity-panel (fn [close!]
                                             [view/extractions-panel activity close!
                                              (fn [_]) (fn [_])]))]))

(rf/reg-view*
 scene-id
 (fn [{:keys [preview-theme] :as props}]
   [ds/theme preview-theme [preview-panel props]]))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web"
    :module-id :knowledge-graph
    :scope :page
    :component scene-id
    :title "Knowledge graph"
    :states
    [[:desktop {:snapshot fixtures/snapshot}]
     [:dense {:snapshot (dense-snapshot)}]
     [:embedded {:snapshot fixtures/snapshot :embedded? true :display-mode :tab}]
     [:node-details {:snapshot fixtures/snapshot :initial-node-id "n_01" :locale :zh}]
     [:extractions-active {:snapshot fixtures/snapshot
                           :extractions (into [(assoc (first fixtures/active-extractions)
                                                      :started-at (- (js/Date.now) 92000))]
                                              fixtures/extraction-history)}]
     [:extractions-failed {:snapshot fixtures/snapshot
                           :initial-panel :extractions
                           :extractions fixtures/extraction-history}]
     [:extractions-empty {:snapshot fixtures/snapshot
                          :initial-panel :extractions
                          :extractions [(first fixtures/extraction-history)
                                        (last fixtures/extraction-history)]}]
     [:display-settings {:snapshot fixtures/snapshot :initial-panel :settings}]
     [:chains {:snapshot fixtures/snapshot :initial-panel :chains}]
     [:mobile {:snapshot fixtures/snapshot :mobile? true}]
     [:empty {:snapshot fixtures/empty-snapshot}]]}))
