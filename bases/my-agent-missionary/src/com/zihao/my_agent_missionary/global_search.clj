(ns com.zihao.my-agent-missionary.global-search
  "Server-local, rebuildable projection. Never index arbitrary entity maps."
  (:require [clojure.string :as str]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.my-agent-missionary.literal-search :as literal]
            [com.zihao.my-agent-missionary.semantic-search :as semantic]
            [datalevin.core :as d]))

(defn- refs [db attr eid]
  (map #(d/entity db (:e %)) (d/datoms db :ave attr eid)))

(defn- prose [m]
  (case (:message/role m)
    :user (:message/content m)
    :assistant (let [s (:message/content m)]
                 (when-not (and (str/starts-with? (or s "") "<think>") (not (str/includes? s "</think>")))
                   (first (graph/prose [s]))))
    nil))

(defn- document [db kind eid]
  (let [e (d/entity db eid)
        field literal/field]
    (case kind
      :thread (when (and (:thread/id e) (#{:personal :native :sandbox} (:thread/kind e))
                         (not (:thread/hidden? e)))
                {:owner (:db/id (:thread/owner e)) :kind (:thread/kind e) :id (:thread/id e)
                 :tags (set (map :tag/id (:thread/tags e)))
                 :fields [(field :title (:thread/title e))] :time (:thread/activity-at e) :type :thread})
      :message (when-let [body (field :body (prose e))]
                 (when-let [id (:message/id e)]
                   {:parent (:db/id (:message/thread e)) :type :thread :message id
                    :shared? (and (not (:message/external-id e))
                                  (or (= :user (:message/role e)) (some? (:message/round e))))
                    :origin (or (:message/origin e) id) :time (:message/created-at e)
                    :author (when (= :human (:message/source-kind e)) (:user-id (:message/source-details e)))
                    :fields [body]}))
      :post (when-let [id (:post/seq e)]
              {:type :post :id id :room (:db/id (:post/space e)) :time (:post/created-at e)
               :author (when (= :human (:post/kind e)) (:post/author-id e)) :fields [(field :body (:post/body e))]})
      :item (when-let [id (:item/id e)]
              {:type :item :id id :owner (:db/id (:item/owner e)) :time (:item/updated-at e)
               :fields (into [(field :title (:item/title e)) (field :description (:item/description e))]
                             (map #(field :label %)) (:item/labels e))})
      :activity (when (= :comment (:activity/kind e))
                  {:type :item :parent (:db/id (:activity/item e)) :time (:activity/created-at e)
                   :comment (:activity/id e) :fields [(field :comment (:activity/body e))]})
      (:concept :proposition)
      (let [attr #(keyword (name kind) %)]
        (when-let [id (get e (attr "id"))]
          {:type kind :id id :owner (:db/id (get e (attr "owner"))) :time (get e (attr "created-at"))
           :fields [(field :name (get e (attr "name"))) (field :statement (:proposition/statement e))]}))
      :wording (when-let [text (:wording/text e)]
                 (let [p (:wording/proposition e)]
                   {:type (if p :proposition :concept) :parent (:db/id (or p (:wording/concept e)))
                    :fields [(field (:wording/kind e) text)]})))))

(def markers {:thread :thread/id :message :message/id :post :post/seq :item :item/id
              :activity :activity/id :concept :concept/id :proposition :proposition/id :wording :wording/id})

(defn- refresh [db docs [kind eid]]
  (if-let [doc (document db kind eid)]
    (assoc-in docs [kind eid] (update doc :fields #(filterv some? %)))
    (update docs kind dissoc eid)))

(defn- access [db uid {:keys [mine? space]}]
  (let [user (d/entity db [:user/id uid]) owner (:db/id user)]
    (when (:user/active? user)
      (let [rooms (when-not mine?
                    (into {} (for [m (refs db :membership/user owner)
                                   :let [s (:membership/space m)]
                                   :when (and (:membership/generation m) (:space/id s)
                                              (or (nil? space) (= space (:space/id s))))]
                               [(:db/id s) [(:space/id s) (:membership/generation m) (:db/id m)]])))
            links (into {} (for [[room [id]] rooms link (refs db :link/space room)
                                 :when (:link/generation link)]
                             [(:db/id (:link/thread link)) [id (:link/generation link) (:db/id link)]]))]
        (when (or (nil? space) (seq rooms))
          {:owner owner :rooms rooms :links links :personal? (nil? space)})))))

(defn- visible [docs {:keys [owner rooms links personal?]} uid {:keys [types sent? tag from until]}]
  (let [threads (into {} (for [[eid t] (:thread docs)
                               :let [own? (and personal? (= owner (:owner t)))
                                     room (first (get links eid))]
                               :when (and (or own? (and room (= :sandbox (:kind t))))
                                          (or (nil? tag) (and own? ((:tags t) tag))))]
                           [eid (if own? t (assoc t :space room))]))]
    (for [[kind entries] docs [eid doc] entries
          :when (and (or (nil? types) (contains? types (:type doc)))
                     (or (not sent?) (= uid (:author doc)))
                     (or (not tag) (= :thread (:type doc))))
          :let [parent (case kind
                         :message (threads (:parent doc))
                         :thread (threads eid)
                         (:wording :activity) (get-in docs [(:type doc) (:parent doc)])
                         doc)
                room (if (= kind :post) (first (get rooms (:room doc))) (:space parent))
                time (when-not (and room (= kind :message))
                       (if (= kind :wording) (:time parent) (:time doc)))]
          :when (and parent (or (not from) (and time (<= from time))) (or (not until) (and time (< time until)))
                     (case kind
                       :post room
                       :message (or (not room) (and (:shared? doc) (not sent?)))
                       :thread (not room)
                       (and personal? (= owner (:owner parent)))))]
      (cond-> (assoc (with-meta (select-keys doc [:type :fields :message :origin :comment])
                       {:eid eid :prefix (when (#{:item :proposition} (:type doc))
                                           (some #(when (#{:name :title} (:field %)) (:text %)) (:fields parent)))})
                     :id (:id parent) :time time)
        room (assoc :space room)))))

(defn- evidence [db owner words {:keys [type id] :as row}]
  (if-not (#{:concept :proposition} type) row
    (let [target (d/entid db [(keyword (name type) "key") [owner id]])
          attr (keyword "evidence" (name type))
          points (if (#{:alias :paraphrase} (:field row))
                   (filter #(= target (:db/id (attr %))) (:wording/evidence (d/entity db (:eid (meta row)))))
                   (refs db attr target))]
      (assoc row :sources
             (vec (for [point points
                        :let [source (:evidence/source point) thread (:source/thread source)
                              msg (:evidence/message point)
                              live? (and (= owner (:db/id (:thread/owner thread)))
                                         (not (:thread/hidden? thread)) (#{:personal :native :sandbox} (:thread/kind thread)))
                              label (or (:source/label source) (when live? (:thread/title thread)))]
                        :when (and (= owner (:db/id (:source/owner source))) (or live? label))]
                    (cond-> {:label label}
                      live? (assoc :thread (:thread/id thread))
                      (and live? msg (= (:db/id thread) (:db/id (:message/thread msg)))
                           (= (:message/id msg) (:evidence/message-id point)))
                      (assoc :message (:message/id msg)
                             :ranges (some->> (literal/field :body (prose msg))
                                              (literal/match-field words :tab) :ranges)))))))))

(defn- address [id m]
  (when-let [n (:turn/number (:message/turn m))]
    (let [round (:round/number (:message/round m)) external (:message/external-id m)]
      (cond external (str id ":external:" n ":" external)
            round (chat/assistant-id id n round)
            (= :user (:message/role m)) (chat/user-id id n (:message/position m))))))

(defn- conversation [db docs scope uid opts id message]
  (let [t (d/entity db [:thread/id id]) tid (:db/id t)
        local {:thread (select-keys (:thread docs) [tid])
               :message (when tid (select-keys (:message docs) (map :e (d/datoms db :ave :message/thread tid))))}
        rows (visible local scope uid {})
        words (literal/terms (:query opts))
        messages (->> (for [row rows :when (:message row)
                            :let [m (d/entity db (:eid (meta row))) f (first (:fields row))]]
                        {:message (:message row) :row (address id m) :role (:message/role m)
                         :order [(:turn/number (:message/turn m)) (:message/position m)]
                         :text (:text f) :ranges (:ranges (literal/match-field words :tab f))})
                      (sort-by :order) (mapv #(dissoc % :order)))
        selected (some #(when (= message (:message %)) %) messages)
        title (some #(when-not (:message %) (get-in % [:fields 0 :text])) rows)]
    (when (if message selected (or title (seq messages)))
      {:id id :title title :conversation messages :row (:row selected) :message message})))

(defn- knowledge [db owner kind id]
  (let [node (d/entity db [(keyword (name kind) "key") [owner id]]) eid (:db/id node)
        relations (if (= kind :concept)
                    [[:is-a :concept/is-a] [:part-of :concept/part-of] [:prerequisite :concept/prerequisite]
                     [:related :concept/related] [:related :concept/related true] [:proposition :proposition/concepts true]]
                    [[:concept :proposition/concepts]])
        label (fn [p] (when (= owner (:db/id (:proposition/owner p))) (:proposition/name p)))
        endpoint (fn [p] {:id (:proposition/id p) :label (label p)})]
    {:id id :type kind :title (get node (keyword (name kind) "name"))
     :fields (vec
               (concat
                 (when-let [s (:proposition/statement node)] [{:field :statement :text s}])
                 (for [w (refs db (keyword "wording" (name kind)) eid)]
                   {:field (:wording/kind w) :text (:wording/text w)})
                 (for [[k a reverse?] relations
                       other (if reverse? (refs db a eid) (a node))
                       :let [text (if (= k :proposition) (label other)
                                      (when (= owner (:db/id (:concept/owner other))) (:concept/name other)))]
                       :when text]
                   {:field k :text text})
                 (when (= kind :proposition)
                   (for [chain (distinct (concat (refs db :derivation/conclusion eid) (refs db :derivation/premises eid)))
                         :let [ps (:derivation/premises chain) c (:derivation/conclusion chain)]
                         :when (and (= owner (:db/id (:derivation/owner chain))) (label c) (every? label ps))]
                     (let [premises (mapv endpoint (sort-by (juxt label :proposition/id) ps))]
                       {:field :derivation :premises premises :conclusion (endpoint c)
                        :text (str (str/join " + " (map :label premises)) " → " (label c))})))))}))

(defn- message-preview [db docs scope uid opts id message]
  (let [thread (d/entity db [:thread/id id])
        m (d/entity db [:message/id message])
        turn (:message/turn m)
        ids (if turn (map :e (d/datoms db :ave :message/turn (:db/id turn))) [(:db/id m)])
        local {:thread (select-keys (:thread docs) [(:db/id thread)])
               :message (select-keys (:message docs) ids)}
        ;; A graph filter must not exclude the cited answer. Keep the access scope.
        rows (filter :message (visible local scope uid {}))
        allowed (some #(when (= message (:message %)) %) rows)]
    (when (and allowed m thread (= (:db/id thread) (:db/id (:message/thread m))))
      (let [position #(or (:message/position (d/entity db [:message/id (:message %)])) 0)
            context (sort-by position rows)
            [before after] (split-with #(not= message (:message %)) context)
            body #(get-in % [:fields 0 :text])]
        (assoc (select-keys allowed [:id :message :space]) :text (body allowed)
               :before (some-> (last before) body) :after (some-> (second after) body)
               :generation (when (:space allowed) (second (get (:links scope) (:db/id thread))))
               :ranges (:ranges (literal/match-field (literal/terms (:query opts)) :tab (first (:fields allowed))))
               :row (address id m))))))

(defn- preview [db docs scope uid opts hits {:keys [id message type space comment full]}]
  (cond
    (and (= "thread" type) (true? full)) (conversation db docs scope uid opts id message)
    message (message-preview db docs scope uid opts id message)
    :else
    (when-let [doc (some #(when (and (= id (:id %)) (= type (name (:type %)))
                                     (= space (:space %)) (= comment (:comment %))) %)
                         (visible docs scope uid {}))]
      (if (#{:concept :proposition} (:type doc))
        (when-let [hit (or (some #(when (and (= (:type doc) (:type %)) (= id (:id %))) %) hits)
                           (when (and (true? full) (= :proposition (:type doc))) doc))]
          (assoc (knowledge db (:owner scope) (:type doc) id)
                 :sources (:sources (evidence db (:owner scope) (literal/terms (:query opts)) hit))))
        {:id id :fields (mapv #(select-keys % [:field :text]) (:fields doc))}))))

(defn personal-fields [uid db]
  (when-let [scope (access db uid {:mine? true})]
    (let [docs (reduce (partial refresh db) {} (for [[kind attr] markers dt (d/datoms db :ave attr)] [kind (:e dt)]))]
      (visible docs scope uid {}))))

(defn- snapshot [db projection scope uid opts words encoder current?]
  (let [docs (visible projection scope uid opts)
        literal (literal/results docs words {:mode (:mode opts) :limit Integer/MAX_VALUE})
        extra (when encoder
                (try (semantic/supplement db encoder (:query opts) docs literal true current?)
                     (catch Exception _ nil)))]
    {:hits (into literal (:rows extra)) :scope scope :coverage (:coverage extra)}))

(defn- restrict-scope [scope current]
  (let [unchanged (fn [k] (into {} (filter (fn [[id grant]] (= grant (get-in current [k id]))) (k scope))))
        rooms (unchanged :rooms) names (set (map first (vals rooms)))]
    (assoc scope :rooms rooms :links (into {} (filter (fn [[_ [room]]] (names room)) (unchanged :links))))))

(defn- page [db projection current uid {:keys [token hits scope coverage]}
             {:keys [query offset limit locate] :or {offset 0 limit 30} :as opts}]
  (let [allowed (restrict-scope scope current)]
    (cond
      (not= (:owner scope) (:owner current)) {:status :unavailable}
      locate (if-let [p (preview db projection allowed uid opts hits locate)]
               {:status :ready :preview p}
               {:status :unavailable})
      :else
      ;; Offsets refer to the original ranking. A new document cannot fill a slot.
      (let [docs (into {} (map (juxt #(-> % meta :eid) identity)) (visible projection allowed uid opts))
            readable? (fn [{:keys [id space field text semantic] :as hit}]
                        (let [doc (docs (:eid (meta hit)))]
                          (and (= id (:id doc)) (= space (:space doc))
                               (some #(and (= field (:field %))
                                           (if semantic (str/includes? (:text %) text) (= text (:text %)))) (:fields doc)))))
            at (fn [i]
                 (let [hit (hits i)]
                   (if-let [ranked (:ranked (meta hit))]
                     (literal/surviving-hit ranked readable?)
                     (when (readable? hit) hit))))
            end (min (count hits) (+ offset limit))
            words (literal/terms query)]
        (cond-> {:status :ready :revision token
                 :rows (mapv (fn [{:keys [id type message space] :as hit}]
                               (if (and (= :quick (:mode opts)) (= :thread type) message (not space))
                                 (assoc hit :row (address id (d/entity db (:eid (meta hit)))))
                                 (evidence db (:owner scope) words hit)))
                             (keep at (range offset end)))}
          coverage (assoc :coverage coverage)
          (some at (range end (count hits))) (assoc :next end))))))

(defn service [conn worker]
  (let [changes (atom #{}) docs (atom nil) pages (atom {})
        projection! (fn [db]
                      (let [pending (first (reset-vals! changes #{}))
                            work (if @docs pending (for [[k attr] markers dt (d/datoms db :ave attr)] [k (:e dt)]))]
                        (try (swap! docs #(reduce (partial refresh db) (or % {}) work))
                             (catch Throwable e (reset! docs nil) (throw e)))))]
    (d/listen! conn ::projection
      (fn [{:keys [tx-data]}]
        (swap! changes into (for [dt tx-data :let [kind (keyword (namespace (:a dt)))]
                                  :when (markers kind)] [kind (:e dt)]))))
    (fn search [uid {:keys [query revision offset locate mode] :or {offset 0} :as opts}]
      (let [words (literal/terms query) key [uid mode]
            criteria (dissoc opts :revision :offset :limit :locate)
            serve (fn [entry original]
                    (d/with-transaction [tx conn]
                      (let [db @tx projection (projection! db) scope (access db uid opts)]
                        ;; Coverage describes only the authorized inputs to this inference.
                        (page db projection scope uid
                              (if (and (identical? original projection) (= scope (:scope entry)))
                                entry (dissoc entry :coverage)) opts))))
            run (fn [encoder current?]
                  (let [[projection scope] (d/with-transaction [tx conn] [(projection! @tx) (access @tx uid opts)])]
                    (if-not scope {:status :unavailable}
                      (let [entry (assoc (snapshot @conn projection scope uid opts words encoder current?)
                                         :token (str (random-uuid)) :criteria criteria)]
                        (swap! pages update key #(into [(dissoc entry :coverage)] (take 31 %)))
                        (serve entry projection)))))]
        (cond
          (empty? words) {:status :empty :rows []}
          (or revision locate (pos? offset))
          (if-let [entry (some #(when (and (= revision (:token %)) (= criteria (:criteria %))) %) (get @pages key))]
            (serve entry nil) {:status :stale})
          (= :tab mode) (semantic/foreground worker uid run)
          :else (run nil (constantly true)))))))
