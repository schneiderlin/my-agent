(ns com.zihao.my-agent-web.rf2.ui.spaces.source
  (:require [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as live]
            [com.zihao.re-frame-runtime.interface.flow :as flow]))

(defmethod flow/ingest :spaces/directory [_ _ value]
  (live/directory (dissoc value :kind)))

(defmethod flow/ingest :spaces/posts [_ old value]
  (live/ingest-posts old value))

(defmethod flow/ingest :spaces/work [_ _ value]
  (dissoc value :kind))

;; A failed or reconnecting resource still contains its old cache. Never display
;; it or use it to select another subscription before a fresh snapshot arrives.
(defn- ready [{:keys [status data]}]
  (when (= :success status) data))

(defn directory [db] (ready (flow/resource db live/directory-key)))

(defn route-query [db]
  (let [current (route/route db)]
    (when (= route/spaces-page-id (:page-id current)) (:query current))))

(defn selection [db query]
  (let [entry (flow/resource db live/directory-key)
        directory (ready entry)
        page (when directory (live/page directory query))]
    {:directory directory :page page :key (when-not (:panel query) (live/detail-key directory page))
     :error (cond (= :error (:status entry)) "工作区连接中断，正在重连。"
                  (and directory (not page)) "当前对话已不可用。")}))

(defn local-path [query] (conj live/root :views query))

(defn state [db query]
  (let [{:keys [directory page key error]} (selection db query)
        entry (when key (flow/resource db key))
        data (ready entry)
        local (get-in db (local-path query))]
    (assoc local :page (or page [:home])
           :panel (when page (or (:panel local) (live/panel-for query)))
           :directory directory
           :error (or error (when (= :error (:status entry)) "对话连接中断，正在重连。") (:error local))
           :posts (when (= :space (first page)) data)
           :detail (when (= :thread (first page)) data))))
