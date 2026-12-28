(ns com.zihao.agent-graph.interface.datalevin
  (:require [clojure.string :as str]
            [com.zihao.agent-db.interface :as db]
            [com.zihao.agent-graph.coverage :as coverage]
            [com.zihao.agent-graph.fold :as fold]
            [com.zihao.agent-graph.merge :as merge]
            [com.zihao.agent-graph.store :as store]
            [datalevin.core :as d])
  (:import [java.time Instant]
           [java.util UUID]))

(defn- stable-id [& parts]
  (str (UUID/nameUUIDFromBytes (.getBytes (pr-str parts) "UTF-8"))))

(defn- epoch [s] (.toEpochMilli (Instant/parse s)))

(defn- resolve-coverage [messages entries]
  (let [slots (group-by :fp
                        (for [{:keys [row-id content id]} messages
                              :let [row (coverage/message-slot row-id [content])] :when row
                              fp [(:fp row) (coverage/legacy-fingerprint row)]]
                          (assoc row :fp fp :stable (coverage/message-slot id [content]))))]
    (mapv (fn [entry]
            (let [[hit & more] (slots (:fp entry))]
              (cond-> entry
                (and hit (empty? more)) (assoc :matched hit)))) entries)))

(defn- check-derivations! [ids chains]
  (let [graph (reduce (fn [m {:keys [premises conclusion]}]
                        (when-not (and (seq premises) (ids conclusion) (every? ids premises))
                          (throw (ex-info "Invalid derivation endpoints" {})))
                        (update m conclusion (fnil into #{}) premises)) {} chains)]
    (loop [edges graph]
      (when (seq edges)
        (let [remaining (into {} (filter (fn [[_ deps]] (some #(contains? edges %) deps))) edges)]
          (when (= (count edges) (count remaining)) (throw (ex-info "Cyclic derivations" {})))
          (recur remaining))))))

(defn- ensure! [ok code]
  (when-not ok (throw (ex-info (name code) {:code code :status 422}))))

(defn- records [db attr eid]
  (map #(d/entity db (:e %)) (d/datoms db :ave attr eid)))

(defn- check-links! [db owner]
  (let [concepts (records db :concept/owner owner)
        ids (set (map :db/id concepts))]
    (doseq [attr [:concept/is-a :concept/part-of :concept/prerequisite]]
      (check-derivations! ids (for [node concepts :when (seq (attr node))]
                                {:conclusion (:db/id node) :premises (map :db/id (attr node))}))))
  (check-derivations! (set (map :db/id (records db :proposition/owner owner)))
                      (for [chain (records db :derivation/owner owner)]
                        {:conclusion (:db/id (:derivation/conclusion chain))
                         :premises (map :db/id (:derivation/premises chain))})))

(defn- target! [db owner kind id]
  (ensure! (and (#{:concept :proposition} kind) (string? id) (not (str/blank? id))) :invalid_target)
  (or (d/entid db [(keyword (name kind) "key") [owner id]])
      (throw (ex-info "Unknown target" {:code :unknown_target :status 404}))))

(defn edit! [conn uid now commands]
  (d/with-transaction [tx conn]
    (let [user (d/entity @tx [:user/id uid]) owner (:db/id user)
          concept #(target! @tx owner :concept %) prop #(target! @tx owner :proposition %)]
      (ensure! (:user/active? user) :account_disabled)
      (doseq [{:keys [op kind id title statement revision relation target premises conclusion text]} commands]
        (case op
          :save
          (do
            (ensure! (and (#{:concept :proposition} kind) (string? id) (not (str/blank? id))
                          (string? title) (not (str/blank? title))
                          (or (= kind :concept) (and (string? statement) (not (str/blank? statement))))) :invalid_node)
            (let [attr #(keyword (name kind) %) old (d/entity @tx [(attr "key") [owner id]])]
              (ensure! (= revision (if old ((attr "revision") old) 0)) :revision_conflict)
              (d/transact! tx [(cond-> {(attr "name") title (attr "revision") (inc revision)}
                                 old (assoc :db/id (:db/id old))
                                 (not old) (assoc (attr "owner") owner (attr "id") id (attr "created-at") now)
                                 (= kind :proposition) (assoc :proposition/statement statement))])))
          (:link :unlink)
          (let [attr ({:is-a :concept/is-a :part-of :concept/part-of :prerequisite :concept/prerequisite
                       :related :concept/related :about :proposition/concepts} relation)
                _ (ensure! (and attr (or (= :about relation) (not= id target))) :invalid_link)
                [a b] (if (= :related relation) (sort [id target]) [id target])]
            (d/transact! tx [[(if (= op :link) :db/add :db/retract)
                              (if (= :about relation) (prop a) (concept a)) attr (concept b)]]))
          :derive
          (let [ps (vec (sort (set premises))) key (stable-id uid :derive ps conclusion)]
            (ensure! (seq ps) :empty_premises)
            (when-not (d/entid @tx [:derivation/id key])
              (d/transact! tx [{:derivation/id key :derivation/owner owner :derivation/created-at now
                                :derivation/premises (mapv prop ps) :derivation/conclusion (prop conclusion)}])))
          :wording
          (let [eid (target! @tx owner kind id)]
            (ensure! (and (#{:alias :paraphrase} relation) (string? text) (not (str/blank? text))) :invalid_wording)
            (d/transact! tx [{:wording/id (stable-id uid kind id relation text) :wording/text text :wording/kind relation
                              (keyword "wording" (name kind)) eid}]))
          :delete-concept
          (let [eid (concept id)]
            (ensure! (= revision (:concept/revision (d/entity @tx eid))) :revision_conflict)
            (db/retract-targets! tx (cons eid (for [attr [:wording/concept :evidence/concept]
                                                    record (records @tx attr eid)] (:db/id record)))))
          (ensure! false :unknown_graph_command)))
      (check-links! @tx owner)
      {:ok true})))

(defn prepare-chat! [tx uid thread-id]
  (let [db @tx user (d/entity db [:user/id uid]) owner (:db/id user)
        thread (d/entity db [:thread/id thread-id]) key [:source/key [owner :chat thread-id]]]
    (ensure! (and (:user/active? user) (= owner (:db/id (:thread/owner thread)))
                  (not (:thread/hidden? thread)) (#{:personal :native :sandbox} (:thread/kind thread))) :unknown_thread)
    (when-not (d/entid db key)
      (d/transact! tx [{:source/id thread-id :source/kind :chat :source/thread (:db/id thread) :source/owner owner}]))
    (let [source (d/entity @tx key) sid (:db/id source)
          _ (ensure! (= (:db/id thread) (:db/id (:source/thread source))) :stale_source)
          slots (for [m (sort-by (juxt #(-> % :message/turn :turn/number) :message/position)
                                 (records @tx :message/thread (:db/id thread)))
                      :let [text (:message/content m)]
                      :when (and (= :assistant (:message/role m)) (string? text)
                                 (not (and (str/starts-with? text "<think>") (not (str/includes? text "</think>")))))
                      :let [slot (coverage/message-slot (:message/id m) [text])]
                      :when slot] slot)
          covered (map #(hash-map :fp (:coverage/fingerprint %)) (records @tx :coverage/source sid))]
      {:source sid :batch (first (coverage/batch (:uncovered (coverage/coverage slots covered))))})))

(defn graph-data [db uid]
  (let [user (d/entity db [:user/id uid]) owner (:db/id user)
        provenance (fn [attr node]
                     (vec (for [point (records db attr (:db/id node))
                                :let [source (:evidence/source point)]
                                :when (= owner (:db/id (:source/owner source)))]
                            {:chat-id (:source/id source)})))]
    (ensure! (:user/active? user) :account_disabled)
    {:nodes (mapv (fn [p] {:id (:proposition/id p) :name (:proposition/name p) :statement (:proposition/statement p)
                           :aliases (vec (for [w (records db :wording/proposition (:db/id p))
                                               :when (= :alias (:wording/kind w))] (:wording/text w)))
                           :provenance (provenance :evidence/proposition p)}) (records db :proposition/owner owner))
     :chains (mapv (fn [c] {:id (:derivation/id c) :premises (mapv :proposition/id (:derivation/premises c))
                            :conclusion (:proposition/id (:derivation/conclusion c))
                            :provenance (provenance :evidence/derivation c)}) (records db :derivation/owner owner))}))

(defn merge-chat! [tx uid now source batch findings verdicts]
  (let [db @tx owner (d/entid db [:user/id uid]) thread-id (:source/id (d/entity db source))
        _ (ensure! (and (seq batch) (= {:source source :batch batch} (prepare-chat! tx uid thread-id))) :stale_source)
        ids (set (map :message-id batch))
        existing (graph-data db uid)
        {:keys [nodes chains stats]} (merge/plan existing {:source-id thread-id :now (str (Instant/ofEpochMilli now))
                                                    :findings findings :verdicts verdicts :new-id #(str % (random-uuid))})]
    (doseq [{:keys [id name statement aliases provenance]} nodes]
      (let [message (:message-id (first provenance)) key [:proposition/key [owner id]]
            old (d/entity @tx key) evidence (stable-id uid :proposition id thread-id message)]
        (ensure! (ids message) :unknown_evidence)
        (ensure! (and (not (str/blank? name)) (not (str/blank? statement))) :invalid_node)
        (when-not old
          (d/transact! tx [{:proposition/owner owner :proposition/id id :proposition/name name :proposition/statement statement
                            :proposition/revision 1 :proposition/created-at now}]))
        (d/transact! tx [{:evidence/id evidence :evidence/source source :evidence/proposition key
                          :evidence/message [:message/id message] :evidence/message-id message}])
        (doseq [[kind text] (concat (map #(vector :alias %) aliases)
                                    (when (and old (not= statement (:proposition/statement old))) [[:paraphrase statement]]))
                :when (not (str/blank? text))]
          (d/transact! tx [{:wording/id (stable-id uid :proposition id kind text) :wording/proposition key
                            :wording/kind kind :wording/text text :wording/evidence [[:evidence/id evidence]]}]))))
    (doseq [{:keys [id premises conclusion]} chains]
      (let [prop #(target! @tx owner :proposition %)]
        (when-not (d/entid @tx [:derivation/id id])
          (d/transact! tx [{:derivation/id id :derivation/owner owner :derivation/created-at now
                            :derivation/premises (mapv prop premises) :derivation/conclusion (prop conclusion)}]))
        (d/transact! tx [{:evidence/id (stable-id uid :derivation id thread-id) :evidence/source source
                          :evidence/derivation [:derivation/id id]}])))
    (check-links! @tx owner)
    (d/transact! tx (mapv (fn [{:keys [message-id fp tokens]}]
                            (cond-> {:coverage/source source :coverage/unit message-id :coverage/fingerprint fp
                                     :coverage/tokens tokens :coverage/processed-at now}
                              (d/entid @tx [:coverage/key [source message-id]])
                              (assoc :db/id [:coverage/key [source message-id]]))) batch))
    stats))

(defn import-account!
  "Resolve only evidence whose original row and same-source coverage agree.
   source-rows returns nil when the account cannot resolve the original Thread."
  [conn root uid source-rows run-sources]
  (let [ledger (store/service root)
        _ (when (> (store/format-version ledger uid) 1) (throw (ex-info "Unsupported graph version" {})))
        owner (d/entid @conn [:user/id uid])
        _ (when-not owner (throw (ex-info "Missing graph owner" {})))
        lines (store/nodes ledger uid)
        assertions (group-by :id lines)
        raw-chains (store/chains ledger uid)
        {:keys [nodes chains]} (fold/fold-lines lines raw-chains)
        _ (check-derivations! (set (keys assertions)) chains)
        sources (store/sources ledger uid)
        by-source (group-by :chat-id (store/coverage ledger uid))
        ids (set (concat (keys sources) (keys by-source) (keys run-sources)
                         (map :chat-id (mapcat :provenance (concat nodes chains)))))
        rows (into {} (for [id ids :when (not (:file-path (sources id)))] [id (source-rows uid id)]))
        resolved (mapcat (fn [[id entries]] (resolve-coverage (rows id) entries)) by-source)
        proven (into {} (for [{:keys [chat-id matched]} resolved :when matched]
                          [[chat-id (:message-id matched)] (get-in matched [:stable :message-id])]))
        src #(str "source/" %)
        prop #(str "prop/" %)
        evidence-id (fn [target point] (stable-id uid target (:chat-id point) (:message-id point)))
        evidence (fn [target attr points]
                   (for [{:keys [chat-id message-id] :as point} points
                         :let [id (evidence-id target point) verified (proven [chat-id message-id])]]
                     (cond-> {:db/id id :evidence/id id attr target :evidence/source (src chat-id)
                              :evidence/locator point}
                       verified (assoc :evidence/message [:message/id verified] :evidence/message-id verified))))
        entities
        (concat
         (for [id ids :let [path (:file-path (sources id)) label (or path (run-sources id))]]
           (cond-> {:db/id (src id) :source/owner owner :source/id id :source/kind (if path :file :chat)}
             label (assoc :source/label label)
             (rows id) (assoc :source/thread [:thread/id id])
             (sources id) (assoc :source/metadata (sources id))))
         (for [{:keys [chat-id fp folded-at tokens matched]} resolved :let [stable (:stable matched)]]
           {:coverage/source (src chat-id) :coverage/unit (or (:message-id stable) (str "legacy:" fp))
            :coverage/fingerprint (or (:fp stable) fp) :coverage/tokens (or (:tokens stable) tokens)
            :coverage/processed-at (epoch folded-at)})
         (mapcat
          (fn [{:keys [id name statement created-at provenance]}]
            (let [target (prop id)
                  wordings (for [[n line] (map-indexed vector (assertions id))
                                 [kind text] (concat (map #(vector :alias %) (:aliases line))
                                                     (when (pos? n) [[:paraphrase (:statement line)]]))
                                 :when (not (str/blank? text))]
                             [[kind text] (:provenance line)])]
              (concat [{:db/id target :proposition/owner owner :proposition/id id :proposition/name name
                        :proposition/statement statement :proposition/created-at (epoch created-at)
                        :proposition/revision 1}]
                      (evidence target :evidence/proposition provenance)
                      (for [[[kind text] entries] (group-by first wordings)]
                        {:wording/id (stable-id uid id kind text) :wording/proposition target
                         :wording/kind kind :wording/text text
                         :wording/evidence (mapv #(evidence-id target %) (mapcat second entries))})))) nodes)
         (mapcat (fn [{:keys [id premises conclusion created-at provenance]}]
                   (let [target (str "derivation/" id)]
                     (concat [{:db/id target :derivation/id (stable-id uid id) :derivation/owner owner
                               :derivation/premises (mapv prop premises) :derivation/conclusion (prop conclusion)
                               :derivation/created-at (epoch created-at)}]
                             (evidence target :evidence/derivation provenance)))) chains))]
    (when (seq (store/session-checkpoints ledger uid))
      (throw (ex-info "Unmapped legacy extraction checkpoints" {})))
    (d/transact! conn (vec entities))
    {:assertions (count lines) :propositions (count nodes) :derivations (count chains)
     :matched (count (filter :matched resolved)) :historical (count (remove :matched resolved))}))
