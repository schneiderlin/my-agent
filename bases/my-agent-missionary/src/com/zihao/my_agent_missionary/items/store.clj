(ns com.zihao.my-agent-missionary.items.store
  (:require [clojure.edn :as edn]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.items.model :as model]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(def opts {:builder-fn rs/as-unqualified-lower-maps})
(defn- one [tx sql & args] (jdbc/execute-one! tx (into [sql] args) opts))
(defn- entries [tx sql & args]
  (mapv #(edn/read-string (:entry_edn %)) (jdbc/execute! tx (into [sql] args) opts)))

(defn- header [tx uid id]
  (some-> (one tx "SELECT content_edn FROM items WHERE owner=? AND id=?" uid id)
          :content_edn edn/read-string))

(defn- target-title [tx uid {:keys [kind target]}]
  (case kind
    "item" (:title (header tx uid target))
    "thread" (when-let [s (one tx "SELECT summary_edn FROM session_summaries WHERE user_id=? AND id=?" uid target)]
               (or (:title (edn/read-string (:summary_edn s))) target))
    "url" target))

(defn- pending [tx id]
  (entries tx "SELECT entry_edn FROM item_activity WHERE item=? AND pending=1 ORDER BY position" id))

(defn- activity! [tx id original entry]
  (when original
    (jdbc/execute-one! tx ["UPDATE item_activity SET pending=0,entry_edn=? WHERE item=? AND id=?"
                           (pr-str original) id (:id original)]))
  (jdbc/execute-one! tx ["INSERT INTO item_activity(item,id,pending,entry_edn) VALUES (?,?,?,?)"
                         id (:id entry) (if (= "pending" (:state entry)) 1 0) (pr-str entry)]))

(defn- apply! [tx uid source {:keys [op item ref] :as command}]
  (let [create? (= op "create")
        id (if create? (str (random-uuid)) (model/text item 128))
        old (when-not create? (header tx uid id))
        _ (model/check (or create? old) 404 :item_not_found)
        original (when (#{"edit-comment" "answer" "cancel"} op)
                   (first (entries tx "SELECT entry_edn FROM item_activity WHERE item=? AND id=?" id (model/text ref 128))))
        {:keys [header event replacement]} (model/change old original command)
        now (System/currentTimeMillis)
        actor (cond-> {:author uid :time now} source (assoc :source source))
        entry (merge actor event {:id (str (random-uuid)) :op op})
        content (pr-str (merge {:id id} old header))]
    (when (= op "link")
      (model/check (target-title tx uid (:link event)) 404 :target_not_found))
    (if create?
      (jdbc/execute-one! tx ["INSERT INTO items(id,owner,updated,content_edn) VALUES (?,?,?,?)" id uid now content])
      (jdbc/execute-one! tx ["UPDATE items SET updated=?,content_edn=? WHERE id=? AND owner=?" now content id uid]))
    (when (= op "close")
      (doseq [question (pending tx id)]
        (let [{:keys [replacement event]} (model/change old question {:op "cancel"})]
          (activity! tx id replacement (merge actor event {:id (str (random-uuid)) :op "cancel"})))))
    (activity! tx id replacement entry)
    {:item id :entry (:id entry) :activity entry}))

(defn write! [db uid source {:keys [request] :as command} on-activity!]
  (sqlite/with-write-transaction [tx db]
    (if-let [receipt (one tx "SELECT * FROM item_receipts WHERE owner=? AND request=?" uid request)]
      (do (model/check (= command (edn/read-string (:command_edn receipt))) 409 :duplicate_request)
          (select-keys receipt [:item :entry]))
      (let [{:keys [item entry activity]} (apply! tx uid source command)]
        (jdbc/execute-one! tx ["INSERT INTO item_receipts VALUES (?,?,?,?,?)" uid request (pr-str command) item entry])
        {:item item :entry entry :wake (on-activity! tx uid item activity)}))))

(defn snapshot [db uid resource {:keys [id limit question] :as params :or {limit 40}}]
  (jdbc/with-transaction [tx db]
    (case resource
      :items/count
      {:total (:n (one tx "SELECT count(*) AS n FROM items i JOIN item_activity a ON a.item=i.id WHERE i.owner=? AND a.pending=1" uid))}
      :items/list
      {:rows (mapv (fn [{:keys [content_edn updated n]}]
                     (assoc (dissoc (edn/read-string content_edn) :links :description) :updated updated :pending n))
                   (jdbc/execute! tx ["SELECT content_edn,updated,(SELECT count(*) FROM item_activity WHERE item=i.id AND pending=1) AS n FROM items i WHERE owner=? ORDER BY updated DESC,id LIMIT ?"
                                      uid (or (:limit params) -1)] opts))}
      :items/needs
      {:rows (mapv (fn [{:keys [id content_edn]}]
                     {:id id :title (:title (edn/read-string content_edn)) :questions (pending tx id)})
                   (jdbc/execute! tx ["SELECT id,content_edn FROM items i WHERE owner=? AND EXISTS (SELECT 1 FROM item_activity WHERE item=i.id AND pending=1) ORDER BY updated DESC,id" uid] opts))}
      :items/detail
      (if-let [item (header tx uid id)]
        (let [rows (entries tx "SELECT entry_edn FROM item_activity WHERE item=? ORDER BY position DESC LIMIT ?" id (inc limit))
              focus (when question
                      (first (entries tx "SELECT entry_edn FROM item_activity WHERE item=? AND id=?" id question)))]
          {:item (update item :links #(mapv (fn [l] (assoc l :title (target-title tx uid l))) %))
           :focused-question (when (= "ask" (:op focus)) focus)
           :more (> (count rows) limit) :activity (vec (reverse (take limit rows)))})
        {:missing true}))))
