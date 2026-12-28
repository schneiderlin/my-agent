(ns com.zihao.my-agent-missionary.items.datalevin
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session.interface.datalevin :as threads]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.my-agent-missionary.items.model :as model]
            [com.zihao.my-agent-missionary.triggers.datalevin :as triggers]
            [datalevin.core :as d]))

(defn header [owner updated {:keys [id title description labels links status version]}]
  {:item/id id :item/owner [:user/id owner] :item/title title :item/description description
   :item/labels labels :item/links links :item/status (keyword status)
   :item/version version :item/updated-at updated})

(defn activity [item position target {:keys [id op time author body source version state] :as entry}]
  (into {} (remove (comp nil? val))
        {:db/id (str "activity/" id) :activity/id id :activity/item item
         :activity/kind (keyword op) :activity/position position :activity/created-at time
         :activity/author [:user/id author] :activity/body body :activity/version version
         :activity/source-thread-id (:thread source) :activity/question-state (keyword state)
         :activity/target target
         :activity/details (not-empty (dissoc entry :id :op :ref :time :author :body :version :state))}))

(defn- original [e]
  (when e
    {:id (:activity/id e) :op (name (:activity/kind e)) :body (:activity/body e)
     :version (:activity/version e) :state (some-> (:activity/question-state e) name)}))

(defn- item-data [row]
  (when row
    {:id (:item/id row) :title (:item/title row) :description (:item/description row)
     :labels (:item/labels row) :links (:item/links row) :status (name (:item/status row))
     :version (:item/version row)}))

(defn- entries [db row]
  (for [a (sort-by :activity/position (map #(d/entity db (:e %)) (d/datoms db :ave :activity/item (:db/id row))))]
    (into {} (remove (comp nil? val))
          (merge (:activity/details a) (original a)
                 {:ref (:activity/id (:activity/target a)) :time (:activity/created-at a)
                  :author (:user/id (:activity/author a))}))))

(defn- source-row [db owner item entry thread]
  ;; The idempotency receipt records [thread [turn round call]]. A truncated
  ;; Thread can retain the receipt after losing the original call.
  (first
   (for [dt (d/datoms db :ave :item-receipt/entry-id entry)
         :let [r (d/entity db (:e dt)) request (:item-receipt/request r)]
         :when (and (= owner (:db/id (:item-receipt/owner r)))
                    (= item (:item-receipt/item-id r)) (str/starts-with? (or request "") "agent:"))
         :let [address (try (edn/read-string (subs request 6)) (catch Exception _ nil))]
         :when (and (vector? address) (= (:thread/id thread) (first address)) (vector? (second address)))
         :let [[turn round call] (second address)]
         :when (and (nat-int? turn) (nat-int? round) (string? call))
         :let [tid (d/entid db [:turn/key [(:db/id thread) turn]])
               rid (when tid (d/entid db [:round/key [tid round]]))
               c (when rid (d/entity db [:call/key [rid call]]))]
         :when (and (= "item_write" (:call/name c))
                    (= entry (get-in (d/entity db [:result/call (:db/id c)]) [:result/output :value :entry])))]
     (chat/origin-id {:thread-id (:thread/id thread)
                      :origin {:turn turn :round round :tool-call-id call}}))))

(defn- with-source [db owner item {:keys [source id] :as entry}]
  (let [thread (when-let [tid (:thread source)] (d/entity db [:thread/id tid]))]
    (if (= owner (:db/id (:thread/owner thread)))
      (assoc entry :thread-ref {:thread-id (:thread/id thread)
                                :handle (or (second (:thread/handle-key thread)) (:handle source))
                                :title (:thread/title thread)
                                :row-id (source-row db owner item id thread)})
      entry)))

(defn snapshot [db uid resource {:keys [limit id question]}]
  (let [u (d/entity db [:user/id uid]) owner (:db/id u)
        _ (model/check (:user/active? u) 403 :account_disabled)
        _ (model/valid! (or (nil? limit) (and (pos-int? limit) (< limit Integer/MAX_VALUE))))
        rows (delay (sort-by (juxt (comp - :item/updated-at) :item/id)
                             (map #(d/entity db (:e %)) (d/datoms db :ave :item/owner owner))))
        pending #(filterv (fn [a] (= "pending" (:state a))) (entries db %))
        title (fn [{:keys [kind target]}]
                (case kind
                  "url" target
                  "item" (let [t (d/entity db [:item/id target])]
                           (when (= owner (:db/id (:item/owner t))) (:item/title t)))
                  "thread" (let [t (d/entity db [:thread/id target])]
                             (when (= owner (:db/id (:thread/owner t))) (or (:thread/title t) target)))))]
    (assoc
     (case resource
       :items/count {:total (reduce + 0 (map (comp count pending) @rows))}
       :items/list {:rows (mapv #(assoc (dissoc (item-data %) :links :description)
                                        :updated (:item/updated-at %) :pending (count (pending %)))
                                (if limit (take limit @rows) @rows))}
       :items/needs {:rows (vec (for [row @rows :let [qs (pending row)] :when (seq qs)]
                                  {:id (:item/id row) :title (:item/title row) :questions qs}))}
       :items/detail
       (let [row (d/entity db [:item/id (model/text id 128)]) n (or limit 40)]
         (if-not (= owner (:db/id (:item/owner row))) {:missing true}
           (let [history (entries db row) enrich #(with-source db owner id %)]
             {:item (update (item-data row) :links #(mapv (fn [l] (assoc l :title (title l))) %))
              :focused-question (when question (some #(when (and (= question (:id %)) (= "ask" (:op %))) (enrich %)) history))
              :more (> (count history) n) :activity (mapv enrich (take-last n history))})))
       :triggers/list
       {:threads (mapv #(select-keys % [:id :title :handle :archived? :status])
                       (sort-by :created-at > (vals (threads/summaries db uid))))
        :rows (mapv #(dissoc (:trigger/record (d/entity db (:e %))) :owner) (d/datoms db :ave :trigger/owner owner))
        :items (mapv #(select-keys (item-data %) [:id :title]) @rows)
        :questions (vec (for [row @rows a (entries db row) :when (and (= "ask" (:op a)) (not= "cancelled" (:state a)))]
                          (select-keys a [:id :body :state])))})
     :kind :snapshot)))

(defn- change! [tx uid owner now source {:keys [op request item ref] :as command}]
  (let [db @tx create? (= op "create") id (if create? (str (random-uuid)) (model/text item 128))
        row (d/entity db [:item/id id])
        _ (model/check (if create? (nil? row) (= owner (:db/id (:item/owner row)))) 404 :item_not_found)
        old (item-data row)
        target (when (#{"answer" "cancel" "edit-comment"} op)
                 (let [e (d/entity db [:activity/id (model/text ref 128)])]
                   (model/check (= id (:item/id (:activity/item e))) 404 :target_not_found) e))
        {patch :header :keys [event replacement]} (model/change old (original target) command)
        _ (when (= op "link")
            (let [{:keys [kind target]} (:link event)]
              (model/check (case kind
                             "item" (= owner (:db/id (:item/owner (d/entity db [:item/id target]))))
                             "thread" (= owner (:db/id (:thread/owner (d/entity db [:thread/id target]))))
                             "url" true) 404 :target_not_found)))
        pending (when (= op "close")
                  (for [a (d/datoms db :ave :activity/item (:db/id row))
                        :let [e (d/entity db (:e a))] :when (= :pending (:activity/question-state e))] e))
        changes (conj (mapv (fn [e] [(str (random-uuid)) "cancel" e (model/change old (original e) {:op "cancel"})])
                            (sort-by :activity/position pending))
                      [(str (random-uuid)) op target {:event event :replacement replacement}])
        entry (first (peek changes))
        high (or (:counter/last (d/entity db [:counter/key "activity"])) 0)
        item-ref (or (:db/id row) "new-item")]
    (d/transact!
     tx (into [(assoc (header uid now (merge {:id id} old patch)) :db/id item-ref)
               {:counter/key "activity" :counter/last (+ high (count changes))}
               {:item-receipt/owner owner :item-receipt/request request :item-receipt/command command
                :item-receipt/item-id id :item-receipt/entry-id entry}]
              (mapcat (fn [pos [aid action related {:keys [event replacement]}]]
                        (cond-> [(activity item-ref pos (:db/id related)
                                           (assoc event :author uid :source source :time now :id aid :op action))]
                          (:state replacement) (conj {:db/id (:db/id related) :activity/question-state (keyword (:state replacement))})
                          (:version replacement) (conj {:db/id (:db/id related) :activity/version (:version replacement)
                                                        :activity/body (:body replacement)})))
                      (iterate inc (inc high)) changes)))
    (triggers/activity! tx uid now id {:op op :ref ref :id entry})
    {:item id :entry entry}))

(defn- write! [conn uid now source {:keys [request] :as command}]
  (d/with-transaction [tx conn]
    (let [user (d/entity @tx [:user/id uid]) owner (:db/id user)]
      (model/check (:user/active? user) 403 :account_disabled)
      (when source
        (model/check (and (not= "answer" (:op command))
                          (inbox/trigger-admitted? @tx uid (d/entity @tx [:thread/id (:thread source)])))
                     403 :private_items_only))
      (if-let [receipt (d/entity @tx [:item-receipt/key [owner request]])]
        (do (model/check (= command (:item-receipt/command receipt)) 409 :duplicate_request)
            {:item (:item-receipt/item-id receipt) :entry (:item-receipt/entry-id receipt)})
        (change! tx uid owner now source command)))))

(defn command! [conn uid now {:keys [request] :as command}]
  (model/valid! (not (str/starts-with? (model/text request 128) "agent:")))
  (write! conn uid now nil command))

(defn agent! [conn now uid thread scope handle request {:keys [op item] :as data}]
  (if (#{"list" "read"} op)
    (d/with-transaction [tx conn]
      (model/check (inbox/trigger-admitted? @tx uid (d/entity @tx [:thread/id thread])) 403 :private_items_only)
      (if (= op "list") (snapshot @tx uid :items/list {:limit 40})
          (snapshot @tx uid :items/detail {:id item :limit 20})))
    (write! conn uid now (cond-> {:thread thread :handle handle} (:bot scope) (assoc :bot (:bot scope)))
            (assoc data :request (str "agent:" (pr-str [thread request]))))))
