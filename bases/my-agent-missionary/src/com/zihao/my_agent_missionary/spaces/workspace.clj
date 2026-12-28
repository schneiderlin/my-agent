(ns com.zihao.my-agent-missionary.spaces.workspace
  "Browser read model. A link grants a summary and a filtered conversation, never Session metadata."
  (:require [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.spaces.observation :as observation]
            [com.zihao.my-agent-missionary.spaces.sandbox :as sandbox]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [missionary.core :as m]))

(defn- row [summary]
  (select-keys summary [:id :title :handle :status :activity-at :created-at]))

(defn- group [db sessions uid id]
  (let [{:keys [space members bots threads]} (store/view db uid id)
        owners (into {} (map (juxt :id :owner)) bots)]
    (assoc space :members members :bots bots
           :threads (mapv (fn [{:keys [thread bot generation]}]
                            (let [owner (owners bot)]
                              (assoc (row (:summary ((:metadata-for sessions) owner thread)))
                                     :owner owner :generation generation :bot bot))) threads))))

(defn directory [{:keys [db sessions] :as host} uid]
  (sqlite/with-write-lock db
    (let [{:keys [bots spaces]} (store/directory db uid)
          identities (into {} (map (juxt :thread identity))
                           (store/rows db "SELECT t.* FROM space_bot_threads t JOIN sessions s ON s.id=t.thread WHERE s.user_id=?" uid))]
      {:user-id uid :bots bots :sandboxes (sandbox/personal-offers host uid)
       :spaces (mapv #(group db sessions uid (:id %)) spaces)
       :threads (->> (session/summaries db uid) vals (remove :archived?)
                     (sort-by :created-at >)
                     (mapv #(merge (row %) (select-keys (identities (:id %)) [:bot :kind]))))})))

(defn options [{:keys [agent-directory models]} uid]
  (let [{:keys [agents tools]} ((:list! agent-directory) uid)
        stored-models (dissoc models :chatgpt-models :chatgpt-token!)]
    {:definitions (mapv #(select-keys % [:id :name :prompt :tool_ids]) agents)
     :tools tools
     :models (mapv #(select-keys % [:id :name]) (models/list-models stored-models uid))}))

(defn- directory-snapshot [{:keys [db active?] :as host} uid shared]
  (store/require! (active? uid) :account_disabled)
  ;; Register the shared Thread ids under the same gate as the read, so a
  ;; commit between the snapshot and its delivery cannot miss this observer.
  (let [data (sqlite/with-write-lock db
               (let [data (directory host uid)]
                 (reset! shared (into #{} (comp (mapcat :threads) (remove #(= uid (:owner %))) (map :id))
                                      (:spaces data)))
                 data))]
    (merge {:kind :snapshot} data (options host uid))))

(defn directory-flow [{:keys [sessions revision] :as host} uid]
  (let [shared (atom #{})
        changes (observation/changes revision
                  #(or (= :directory %) (= [:options uid] %)
                       (and (vector? %) (#{:revoked :deleted} (first %)))
                       (contains? @shared %)))
        index ((:index-signal-for sessions) uid)
        updates (m/relieve (fn [_ latest] latest)
                  (m/ap (m/?> (m/?> 2 (m/seed [changes index])))))]
    (m/eduction (dedupe)
      (m/ap
        (m/?> updates)
        (m/? (m/via m/blk (directory-snapshot host uid shared)))))))

(defn detail [{:keys [db sessions]} uid {:keys [space thread generation bot after]}]
  (sqlite/with-write-lock db
    (cond
      (and space thread)
      (let [link (store/visible! db space uid thread)]
        (store/require! (= generation (:generation link)) :unknown_thread)
        (observation/snapshot db thread))

      space
      (do (store/member! db space uid)
          (store/require! (nat-int? (or after 0)) :invalid_request)
          {:posts (store/history db space (or after 0))})

      (and bot thread)
      (let [scope (get-in ((:metadata-for sessions) uid thread) [:metadata :config :collaboration])]
        (store/require! (and (= :private (:kind scope)) (= bot (:bot scope))) :unknown_thread)
        (observation/snapshot db thread))

      :else (store/reject! :invalid_request))))
