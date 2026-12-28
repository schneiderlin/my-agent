(ns com.zihao.my-agent-missionary.graph-extract.datalevin
  (:require [com.zihao.agent-graph.interface :as api]
            [com.zihao.agent-graph.interface.datalevin :as graph]
            [com.zihao.agent-model.interface :as model]
            [com.zihao.agent-session.interface.datalevin :as threads]
            [com.zihao.my-agent-missionary.graph-extract.audit :as audit]
            [com.zihao.my-agent-missionary.graph-extract.extract :as extract]
            [com.zihao.my-agent-missionary.graph-extraction :as extraction]
            [com.zihao.my-agent-missionary.graph-settings :as settings]
            [com.zihao.my-agent-missionary.graph-transport :as transport]
            [com.zihao.my-agent-missionary.service :as product]
            [datalevin.core :as d]))

(defn- tools [conn]
  (transport/graph-tools {:store {:graph-data #(graph/graph-data @conn %)}
                          :titles #(product/thread-labels (threads/summaries @conn %))}))

(defn- related [db attr id]
  (map #(d/entity db (:e %)) (d/datoms db :ave attr id)))

(defn- sources [db uid]
  (let [user (d/entity db [:user/id uid])]
    (when-not (:user/active? user) (throw (ex-info "Inactive account" {:code :account_disabled})))
    (related db :source/owner (:db/id user))))

(defn- source-labels [db uid]
  (into {} (for [s (sources db uid) :when (:source/metadata s)]
             [(:source/id s) (:source/metadata s)])))

(defn- configuration [conn catalogue clock]
  (let [slots (fn [db uid]
                (let [user (d/entity db [:user/id uid])]
                  (when-not (:user/active? user) (throw (ex-info "Inactive account" {:code :account_disabled})))
                  {:extractor (:user/extractor-model-id user) :auditor (:user/auditor-model-id user)}))]
    {:slots #(slots @conn %)
     :require-slots! (fn [uid]
                       (let [selection (slots @conn uid)]
                         (when-not (every? some? (vals selection))
                           (throw (ex-info "Missing graph models" {:status 422 :code :graph_models_missing})))
                         selection))
     :save-slots!
     (fn [uid selection]
       (d/with-transaction [tx conn]
         (let [prior (slots @tx uid) known (set (map :id (model/list-models catalogue uid)))
               user [:user/id uid]]
           (d/transact! tx (into [[:db/add user :user/graph-settings-at (clock)]]
                             (for [role (keys prior) :let [id (get selection role) attr (keyword "user" (str (name role) "-model-id"))]]
                               (cond (or (nil? id) (= "" id)) [:db/retract user attr]
                                     (known id) [:db/add user attr id]
                                     :else (throw (ex-info "Unknown model" {:status 422 :code :model_not_found}))))))
           (slots @tx uid))))
     :history
     (fn [uid]
       (let [db @conn]
         (->> (for [s (sources db uid) r (related db :extraction/source (:db/id s))] [s r])
              (sort-by (comp (juxt :extraction/recorded-at :db/id) second) #(compare %2 %1))
              (take settings/history-limit)
              (mapv (fn [[s r]]
                      (merge (:extraction/details r)
                             {:id (:extraction/id r) :kind (name (:source/kind s)) :source-id (:source/id s)
                              :status (name (:extraction/status r)) :started-at (:extraction/started-at r)
                              :duration-ms (:extraction/duration-ms r) :retryable (:extraction/retryable? r)}))))))
     :append-history!
     (fn [uid {:keys [id source-id status started-at duration-ms retryable] :as run}]
       (d/with-transaction [tx conn]
         (let [owner (d/entid @tx [:user/id uid]) key [:source/key [owner :chat source-id]]]
           (when-not (d/entid @tx key)
             (let [thread (d/entity @tx [:thread/id source-id])]
               (d/transact! tx [(cond-> {:source/owner owner :source/id source-id :source/kind :chat}
                                  (= owner (:db/id (:thread/owner thread))) (assoc :source/thread (:db/id thread)))])))
           (d/transact! tx [{:extraction/id id :extraction/source key :extraction/status (keyword status)
                             :extraction/started-at started-at :extraction/recorded-at (clock)
                             :extraction/retryable? retryable :extraction/duration-ms duration-ms
                             :extraction/details (select-keys run [:label :code :error :stages])}]))))}))

(defn product-resources [conn catalogue clock {:keys [graph-transport execute-graph!]}]
  (let [settings (configuration conn catalogue clock)
        read-graph #(graph/graph-data @conn %)
        version (fn [data] (str (java.util.UUID/nameUUIDFromBytes (.getBytes (pr-str data) "UTF-8"))))
        snapshot (fn [uid]
                   (d/with-transaction [tx conn]
                     (let [db @tx data (graph/graph-data db uid)
                           labels {:thread-labels (product/thread-labels (threads/summaries db uid))
                                   :sources (source-labels db uid)}]
                       (assoc (api/snapshot-wire (api/snapshot data labels)) :graph_revision (version data)))))
        resource {:graph-data read-graph :revision (fn [_ uid] (version (read-graph uid)))
                  :coverage (fn [_ uid]
                              (let [db @conn]
                                (vec (for [s (sources db uid) :when (= :chat (:source/kind s))
                                           c (related db :coverage/source (:db/id s))]
                                       {:chat-id (:source/id s) :fp (:coverage/fingerprint c) :tokens (:coverage/tokens c)}))))
                  :merge-findings!
                  (fn [_ uid id findings verdicts {:keys [coverage]}]
                    (d/with-transaction [tx conn]
                      (let [{:keys [source batch]} (graph/prepare-chat! tx uid id)]
                        (when-not (= (mapv :fp batch) (mapv :fp coverage))
                          (throw (ex-info "Source changed" {:code :stale_source})))
                        (graph/merge-chat! tx uid (clock) source batch findings verdicts))))}
        transcript (fn [uid id]
                     (let [db @conn t (d/entity db [:thread/id id])]
                       (when (and (not (:thread/hidden? t)) (#{:personal :native :sandbox} (:thread/kind t)))
                         (when-let [rows (threads/messages db uid id)]
                           {:title (:thread/title t)
                            :items (mapv #(hash-map :type (:message/role %) :id (:message/id %) :content (:message/content %)) rows)}))))]
    {:graph-settings settings :graph-snapshot snapshot
     :graph-extraction (when graph-transport
                         (extraction/service {:sources transcript :store conn :graph-resource resource :clock clock
                                              :settings settings :transport graph-transport :execute! execute-graph!
                                              :graph-tools-for (tools conn)}))}))

(defn- command! [conn runs uid now {:keys [op thread run findings verdicts stages]}]
  ;; Only terminal rows survive a restart. Coverage, not an old run ID, determines retry work.
  (locking runs
    (if (= op :start)
      (let [{:keys [source batch]} (d/with-transaction [tx conn] (graph/prepare-chat! tx uid thread))
            id (str (random-uuid))]
        (when (some #(= source (:source %)) (vals @runs))
          (throw (ex-info "Extraction already running" {:code :busy})))
        (if-not (seq batch) {:status :already-covered}
          (do (swap! runs assoc id {:uid uid :source source :thread thread :started now :fps (mapv :fp batch)})
              {:status :running :run id :batch batch})))
      (let [{:keys [source started fps] :as record} (get @runs run)
            status (case op :complete :completed :cancel :cancelled :fail :failed)]
        (when-not (and record (= uid (:uid record)))
          (throw (ex-info "Extraction not active" {:code :inactive_run})))
        (d/with-transaction [tx conn]
          (when (= op :complete)
            (let [{:keys [batch]} (graph/prepare-chat! tx uid (:thread record))]
              (when-not (= (mapv :fp batch) fps)
                (throw (ex-info "Extraction source changed" {:code :stale_source})))
              (graph/merge-chat! tx uid now source batch findings (or verdicts {}))))
          (d/transact! tx [{:extraction/id run :extraction/source source :extraction/status status
                            :extraction/started-at started :extraction/recorded-at now
                            :extraction/duration-ms (max 0 (- now started)) :extraction/details {:stages (vec stages)}
                            :extraction/retryable? (not= status :completed)}]))
        (swap! runs dissoc run)
        {:status status :run run}))))

(defn service [conn clock]
  (let [runs (atom {}) command (partial command! conn runs) audit-gate (Object.)
        read-graph #(graph/graph-data @conn %)]
    {:graph-store {:graph-data read-graph :read-sources #(source-labels @conn %)}
     :extract! command
     :extract-chat!
     (fn [uid thread {:keys [extractor auditor cancelled?] :or {cancelled? (atom false)}}]
       (loop [completed 0]
         (if @cancelled? {:status :cancelled :batches completed}
           (let [{:keys [run batch]} (command uid (clock) {:op :start :thread thread})]
             (if-not run {:status (if (pos? completed) :completed :already-covered) :batches completed}
               (let [resources {:graph {:graph-data read-graph} :graph-tools ((tools conn) uid) :extractor extractor :auditor auditor
                                :extractions (constantly nil) :cancelled? cancelled?}
                     data {:run-id run :user-id uid :source {:id thread} :batch batch :coverage {:next-batch (inc completed)}}
                     finish #(command uid (clock) (assoc % :run run))
                     result (try
                              (let [{:keys [findings extractor-stage] :as proposal} (extract/extract resources data)]
                                (locking audit-gate
                                  (let [review (when (and (not @cancelled?) (seq (:propositions findings)))
                                                 (audit/audit resources (assoc data :findings findings)))
                                        refusal (or (:refusal proposal) (:refusal review))]
                                    (cond @cancelled? (finish {:op :cancel})
                                          refusal (assoc (finish {:op :fail}) :code (:code refusal))
                                          :else (finish {:op :complete :findings findings :verdicts (:verdicts review)
                                                         :stages (keep identity [extractor-stage (:auditor-stage review)])})))))
                              (catch Exception e
                                (finish {:op :fail})
                                (throw e)))]
                 (if (= :completed (:status result)) (recur (inc completed))
                   (assoc result :batches completed))))))))}))
