(ns com.zihao.agent-graph.prober
  "The tutor sees titles and counts, never the source messages.")

(defn- origin [node] (get-in node [:provenance 0 :chat-id]))

(defn propositions [nodes source-id]
  (mapv :name (sort-by :id (get (group-by origin nodes) source-id))))

(defn sessions [nodes chats files]
  (let [rows (for [[id claims] (group-by origin nodes) :when id
                   :let [thread (get chats id) doc (get files id)]]
               {:id id :kind (if thread "chat" "file") :propositions (count claims)
                :name (or (:title thread) (:file-path doc) id)
                :created-at (or (:created-at thread) (:imported-at doc))
                :updated-at (or (:activity-at thread) (:imported-at doc))})]
    (vec (sort-by (juxt :updated-at :created-at) #(compare %2 %1) (sort-by :id rows)))))
