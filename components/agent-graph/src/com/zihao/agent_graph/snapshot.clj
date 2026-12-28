(ns com.zihao.agent-graph.snapshot
  "Project account records into the graph API, leaving camera and layout to the client."
  (:require [clojure.string :as str]
            [clojure.walk :as walk]))

(defn chain-statement [{:keys [premises conclusion]} names]
  (let [label #(get names % %)]
    (if (seq premises)
      (str (str/join ", " (map label (sort premises))) " → " (label conclusion))
      (str (label conclusion) " (no premises)"))))

(defn- links [inputs output]
  (mapv #(hash-map :from % :to output) inputs))

(defn- regions [nodes joints labels]
  (let [origin #(get-in % [:provenance 0 :chat-id])
        connectors (group-by origin joints)]
    (->> (for [[source group] (group-by origin nodes) :when (and source (>= (count group) 3))]
           {:id source :label (labels source)
            :members (vec (sort (map :id (concat group (connectors source)))))})
         (sort-by (juxt (comp - count :members) :id)) vec)))

(defn model [{:keys [nodes chains]} {:keys [thread-labels sources]}]
  (let [names (into {} (map (juxt :id :name)) nodes)
        valid (filterv (fn [{:keys [premises conclusion]}]
                         (and (seq premises) (every? #(contains? names %) (cons conclusion premises)))) chains)
        joint? #(next (:premises %))
        joints (filterv joint? valid)
        displayed (into (vec nodes)
                        (map #(assoc (select-keys % [:id :created-at :provenance])
                                     :name "⟹" :statement (chain-statement % names) :aliases [])) joints)
        citations (into {} (for [{:keys [id provenance]} displayed]
                             [id (distinct (keep :chat-id provenance))]))
        used (set (mapcat val citations))
        chats (select-keys thread-labels used)
        files (into {} (for [[id source] (select-keys sources used) :when (:file-path source)]
                         [id (:file-path source)]))
        labels (merge files chats)]
    {:nodes displayed :propositions (vec nodes) :chains (vec chains)
     :sessions chats :file-sources files
     :node-sessions (into {} (for [[id refs] citations :let [known (filterv labels refs)] :when (seq known)]
                               [id known]))
     :clusters (regions nodes joints labels)
     :imp-links (mapv #(select-keys % [:id :premises :conclusion]) joints)
     :logical-edges (into [] (mapcat #(links (:premises %) (:conclusion %))) valid)
     :edges (into [] (mapcat (fn [{:keys [id premises conclusion] :as rule}]
                              (if (joint? rule)
                                (conj (links premises id) {:from id :to conclusion})
                                (links premises conclusion)))) valid)}))

(defn wire [snapshot]
  ;; Only field names are keywords. Source and node ids are strings, including dashes.
  (walk/postwalk #(if (keyword? %) (str/replace (name %) "-" "_") %) snapshot))
