(ns com.zihao.my-agent-missionary.legacy-business
  "Host-owned records in a frozen Server database. No runtime services."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [com.zihao.agent-graph.interface.datalevin :as graph]
            [com.zihao.agent-session.interface.datalevin :as threads]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.my-agent-missionary.items.datalevin :as item-db]
            [datalevin.core :as d]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(def opts {:builder-fn rs/as-unqualified-lower-maps})
(defn- rows [source sql] (jdbc/execute! source [sql] opts))
(defn- present [m] (into {} (remove (comp nil? val)) m))

(defn import-images! [conn source]
  (let [blobs (transduce
               (comp (map (fn [{:keys [user_id sha256 bytes]}]
                            {:blob/owner [:user/id user_id] :blob/sha256 sha256 :blob/bytes bytes}))
                     (partition-all 16))
               (completing (fn [n batch] (d/transact! conn batch) (+ n (count batch)))) 0
               (jdbc/plan source ["SELECT * FROM product_image_blobs"] opts))
        images (rows source "SELECT * FROM product_images")]
    (d/transact! conn (mapv (fn [{:keys [id user_id name media_type sha256]}]
                              {:image/id id :image/owner [:user/id user_id] :image/name name
                               :image/media-type media_type :image/blob [:blob/key [(d/entid @conn [:user/id user_id]) sha256]]})
                            images))
    {:blobs blobs :images (count images)}))

(defn import-spaces! [conn source]
  (let [bots (rows source "SELECT * FROM space_bots")
        spaces (rows source "SELECT * FROM spaces")
        assignments (rows source "SELECT b.*,s.user_id,d.id AS deleted FROM space_bot_threads b
                                  LEFT JOIN sessions s ON s.id=b.thread LEFT JOIN deleted_sessions d ON d.id=b.thread")
        private (rows source "SELECT w.*,c.user_id AS u,p.user_id AS v,dc.id AS dc,dp.id AS dp FROM space_private_work w
                              LEFT JOIN sessions c ON c.id=w.child LEFT JOIN sessions p ON p.id=w.parent
                              LEFT JOIN deleted_sessions dc ON dc.id=w.child LEFT JOIN deleted_sessions dp ON dp.id=w.parent")
        owners (into {} (map (juxt :id :owner)) bots)
        posts (rows source "SELECT * FROM space_posts ORDER BY seq")]
    (when (or (some #(and (not (:deleted %)) (not= (:user_id %) (owners (:bot %)))) assignments)
              (some #(not (or (:dc %) (:dp %) (and (:u %) (= (:u %) (:v %))))) private))
      (throw (ex-info "Unresolved private ownership" {})))
    (d/transact!
     conn (vec (concat
                (for [{:keys [id owner name definition settings]} bots :let [cfg (edn/read-string settings)]]
                  (cond-> {:bot/id id :bot/owner [:user/id owner] :bot/name name
                           :bot/definition-id definition :bot/settings (dissoc cfg :tool-ids)}
                    (contains? cfg :tool-ids) (assoc :bot/tool-ids (:tool-ids cfg))))
                (for [{:keys [id name creator]} spaces]
                  {:space/id id :space/name name :space/creator [:user/id creator]})
                (for [{:keys [user_id id name prompt tool_ids]} (rows source "SELECT * FROM agent_definitions")]
                  {:definition/owner [:user/id user_id] :definition/id id :definition/name name
                   :definition/prompt prompt :definition/tool-ids (edn/read-string tool_ids)})
                (for [{:keys [user_id] :as row} (rows source "SELECT * FROM product_preferences")]
                  {:db/id [:user/id user_id] :user/preferences (dissoc row :user_id)}))))
    (d/transact!
     conn (into [{:counter/key "posts" :counter/last (or (:seq (last posts)) 0)}]
                (concat
                 (for [{:keys [thread bot deleted kind]} assignments :when (not deleted)]
                   {:db/id [:thread/id thread] :thread/bot [:bot/id bot] :thread/kind (keyword kind)})
                 (for [{:keys [child parent dc dp]} private :when (not (or dc dp))]
                   {:db/id [:thread/id child] :thread/private-parent [:thread/id parent]})
                 (for [{:keys [thread]} (rows source "SELECT thread FROM space_shared_history UNION SELECT thread FROM space_links")]
                   {:db/id [:thread/id thread] :thread/ever-shared? true})
                 (for [{:keys [space member generation]} (rows source "SELECT * FROM space_members")]
                   {:membership/space [:space/id space] :membership/user [:user/id member] :membership/generation generation})
                 (for [{:keys [space bot session generation]} (rows source "SELECT * FROM space_subscriptions")]
                   (present {:subscription/space [:space/id space] :subscription/bot [:bot/id bot]
                             :subscription/session-id session :subscription/generation generation}))
                 (for [{:keys [thread space bot generation]} (rows source "SELECT * FROM space_links")]
                   {:link/thread [:thread/id thread] :link/space [:space/id space] :link/bot [:bot/id bot]
                    :link/generation generation})
                 (for [{:keys [seq space author kind body created]} posts]
                   {:post/seq seq :post/space [:space/id space] :post/author-id author :post/kind (keyword kind)
                    :post/body body :post/created-at created})
                 (for [{:keys [space bot created]} (rows source "SELECT * FROM space_wakes")]
                   {:wake/space [:space/id space] :wake/bot [:bot/id bot] :wake/created-at created})
                 (for [{:keys [space provider machine quota generation]} (rows source "SELECT * FROM space_compute")]
                   {:compute/scope-id space :compute/provider [:user/id provider] :compute/machine machine
                    :compute/quota quota :compute/generation generation})
                 (for [{:keys [thread owner machine provider grant_id state touched]} (rows source "SELECT * FROM space_sandboxes")]
                   {:sandbox/thread [:thread/id thread] :sandbox/owner [:user/id owner] :sandbox/machine machine
                    :sandbox/provider provider :sandbox/grant-id grant_id :sandbox/state (keyword state) :sandbox/touched-at touched})
                 (for [{:keys [kind target version image]} (rows source "SELECT * FROM space_avatars")]
                   {:avatar/target [(case kind "bot" :bot/id "space" :space/id) target]
                    :avatar/version version :avatar/image image}))))
    {:bots (count bots) :spaces (count spaces) :posts (count posts)
     :deleted-assignments (count (filter :deleted assignments))
     :deleted-private-links (count (filter #(or (:dc %) (:dp %)) private))
     :isolated-memories (if (seq (rows source "SELECT 1 FROM sqlite_master WHERE type='table' AND name='space_memories'"))
                          (:n (first (rows source "SELECT count(*) n FROM space_memories")))
                          0)}))

(defn import-items! [conn source]
  (let [items (rows source "SELECT * FROM items")
        activity (rows source "SELECT * FROM item_activity ORDER BY position")
        receipts (rows source "SELECT * FROM item_receipts")
        owners (into {} (map (juxt :id :owner)) items)
        targets (into {} (map (juxt :id :item)) activity)]
    (d/transact! conn (mapv (fn [{:keys [id owner updated content_edn]}]
                              (let [item (edn/read-string content_edn)]
                                (when-not (= id (:id item)) (throw (ex-info "Item identity conflict" {})))
                                (item-db/header owner updated item))) items))
    (d/transact!
     conn (into [{:counter/key "activity" :counter/last (or (:position (last activity)) 0)}]
                (concat
                 (for [{:keys [position item id pending entry_edn]} activity
                       :let [{:keys [ref author state] :as entry} (edn/read-string entry_edn)
                             _ (when-not (and (= id (:id entry)) (= author (owners item)) (= (= pending 1) (= state "pending"))
                                              (or (nil? ref) (= item (targets ref))))
                                 (throw (ex-info "Inconsistent item activity" {})))]]
                   (item-db/activity [:item/id item] position (when ref (str "activity/" ref)) entry))
                 (for [{:keys [owner request item entry command_edn]} receipts
                       :let [_ (when-not (and (= owner (owners item)) (= item (targets entry)))
                                 (throw (ex-info "Foreign item receipt" {})))]]
                   {:item-receipt/owner [:user/id owner] :item-receipt/request request
                    :item-receipt/command (edn/read-string command_edn) :item-receipt/item-id item
                    :item-receipt/entry-id entry}))))
    {:items (count items) :activity (count activity) :receipts (count receipts)}))

(defn import-graphs! [conn source root]
  (let [users (io/file root "server-users")
        runs (rows source "SELECT * FROM graph_run_history ORDER BY recorded_at,id")
        _ (when-not (every? #(= "chat" (:kind %)) runs)
            (throw (ex-info "Unknown extraction source kind" {})))
        accounts (set (concat (map :user_id runs)
                              (for [dir (.listFiles users) :when (.isDirectory (io/file dir "graph"))] (.getName dir))))
        read-rows (fn [uid thread]
                    (when-let [messages (threads/messages @conn uid thread)]
                      (for [m messages :let [turn (get-in m [:message/turn :turn/number])
                                             round (:message/round m)]
                            :when (and (= :assistant (:message/role m)) (= :completed (:round/status round)))]
                        {:row-id (chat/assistant-id thread turn (:round/number round))
                         :content (:message/content m) :id (:message/id m)})))
        totals (reduce (fn [counts uid]
                         (let [labels (into {} (for [r runs :when (= uid (:user_id r))] [(:source_id r) (:label r)]))]
                           (merge-with + counts (graph/import-account! conn users uid read-rows labels))))
                       {:assertions 0 :propositions 0 :derivations 0 :matched 0 :historical 0} accounts)]
    (d/transact!
     conn (vec (concat
                (for [{:keys [id user_id source_id status started_at recorded_at duration_ms retryable stages_edn] :as row} runs]
                  {:extraction/id id :extraction/source [:source/key [(d/entid @conn [:user/id user_id]) :chat source_id]]
                   :extraction/status (keyword status) :extraction/started-at started_at :extraction/recorded-at recorded_at
                   :extraction/duration-ms duration_ms :extraction/retryable? (case retryable 0 false 1 true)
                   :extraction/details (assoc (select-keys row [:kind :label :error :code]) :stages (edn/read-string stages_edn))})
                (for [{:keys [user_id extractor_model_id auditor_model_id updated_at]} (rows source "SELECT * FROM graph_model_slots")]
                  (present {:db/id [:user/id user_id] :user/extractor-model-id extractor_model_id
                            :user/auditor-model-id auditor_model_id :user/graph-settings-at updated_at})))))
    (assoc totals :runs (count runs))))
