(ns com.zihao.agent-rf2-chat-surface.session.model
  "Session resource reconstruction and pure projections for the shared chat UI.

   Folding is not owned here: session deltas and row patches are folded by
   `com.zihao.agent-session-state.interface`, the same brick the Server
   publishes them from, so a reader cannot drift from the writer.
   Projections are derived at read time, never stored as a second conversation."
  (:require [clojure.string :as str]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.agent-session-state.interface :as state]))

(def index-key [:rf.scope/global :session/index {}])
(def runners-key [:rf.scope/global :runner/catalogue {}])
(def turn-events-key [:rf.scope/global :agent/turn-events {}])

(defn session-key
  "Resource key for one thread. The administrator form carries the target
   account: another account's session is addressed explicitly, and the Server
   authorizes every subscribe, so an ordinary reader can never reach it."
  ([id] [:rf.scope/global :agent/session {:session-id id}])
  ([id user-id]
   (if (str/blank? (str user-id))
     (session-key id)
     [:rf.scope/global :agent/session {:session-id id :user-id user-id}])))

(defn enabled?
  "Whether this app is Missionary-backed. Read from the host config, which lives
   at the root of app-db."
  [db]
  (= :missionary (get-in db [:rf2/host :kind])))

(defn resource-surface?
  "Whether this surface reads live session resources.

   Broader than `enabled?` on purpose: a scoped surface that hosts another
   account's session declares `:session-resource?` directly, because the host
   config is not inside the scoped state. Keep the two separate — the selector
   derives its rows from the owner's session index, so treating a scoped surface
   as `enabled?` would replace the administrator's rows with that empty index."
  [db]
  (or (enabled? db) (true? (:session-resource? db))))

(defn chat-key [id] [:rf.scope/global :agent/chat {:session-id id}])
(defn message-index-key [id before]
  [:rf.scope/global :agent/user-message-index (cond-> {:session-id id} before (assoc :before before))])

(defn chat-window [anchor]
  {:anchor (or anchor :tail) :limit chat/default-limit})

(defn read-key [db id]
  (let [key (chat-key id)]
    (if (contains? (:resources db) key) key (session-key id))))

(defn resource [db key] (get-in db [:resources key]))
(defn data [db key] (:data (resource db key)))
(defn current [db] (data db (read-key db (:active-thread-id db))))

(defn connection-status
  "Shell-level connection status for a session-backed host.

   The session index resource is the one request every mounted surface makes, so
   its status is the transport truth: `:open` once it has loaded, `:closed` when
   the request failed, `:connecting` while in flight, and `:unknown` before the
   host config or the resource exists (Playbook scenes, first render)."
  [db]
  (case (:status (resource db index-key))
    :success :open
    :error :closed
    :connecting :connecting
    :unknown))

;; ---------------------------------------------------------------------------
;; Inbound folding. The rules live in the shared brick: the Server publishes
;; every session delta and row patch, so the browser folds them with the same
;; code instead of keeping a second, drifting interpretation.

(def ^:private rows-field
  "Which payload key carries the row map for a row-shaped resource."
  {:session/index :sessions
   :runner/catalogue :runners})

(defn ingest
  "Fold one resource payload for `key` into the reader's baseline.

   A snapshot replaces the baseline. A delta folds through
   `com.zihao.agent-session-state.interface`: sessions merge through
   `ingest-session`, while an index or catalogue payload only replaces its row
   map through `ingest-rows`, where a nil row deletes that entity and a nil
   field inside a row only clears that field."
  [key old value]
  (case (second key)
    (:session/index :runner/catalogue)
    (let [field (get rows-field (second key))]
      (if (= :snapshot (:kind value))
        (dissoc value :kind)
        (assoc old field (state/ingest-rows (get old field) field value))))
    :agent/user-message-index (dissoc value :kind)
    :agent/chat
    (let [cache (if (= :snapshot (:kind value)) {} (:row-cache old))
          cache (reduce (fn [rows [op id payload]]
                          (assoc rows id (case op
                                           :snapshot payload
                                           :patch (chat/apply-patch (get rows id) payload))))
                        cache (:batch value))]
      (assoc (if (contains? value :session) (:session value) old)
             :row-cache (reduce dissoc cache (:evicted value))
             :window (get value :window (:window old))))
    :agent/session
    (state/ingest-session old value)))

(defn current-turn [session]
  (or (:current-turn session)
      (last (sort-by key (filter #(contains? #{:running :paused} (:status (val %)))
                                (:turns session))))))

(defn- path-segment
  "One opaque id as a URL path segment. The Server decodes the same way, so a
   literal + inside an id survives the round trip."
  [id]
  #?(:clj (str/replace (java.net.URLEncoder/encode (str id) "UTF-8") "+" "%20")
     :cljs (js/encodeURIComponent (str id))))

(defn session-url [id action]
  (str "/api/sessions/" (path-segment id) (when action (str "/" action))))

(defn request [id action body]
  {:url (session-url id action)
   :method :post :body body})

(defn tags-url
  "The account's own tag vocabulary."
  [] "/api/tags")

(defn tag-url [id]
  (str (tags-url) "/" (path-segment id)))

(defn- round-action
  "Declare one action a round offers. The surface owns the icon and the
   localized label, so this projection carries no user-facing text."
  [id turn round kind]
  (let [op (str "session/" (name kind))
        mode (case kind :regenerate "regenerate" :branch "branch" nil)]
    {:id op :kind kind
     :event [:com.zihao.agent-rf2-chat-surface.command/execute
             {:intent {:source :conversation :action op :op op :thread-id id
                       :request (request id (if mode "fork" "retry")
                                         (cond-> {:turn-id turn :round-id round}
                                           mode (assoc :mode mode)))}}]}))

(defn decorate-item [id image-src {:keys [type turn-id round-id] :as item}]
  (cond-> item
    (contains? item :images) (chat/image-urls image-src)
    (= :assistant type) (update :actions #(mapv (partial round-action id turn-id round-id) %))))

(defn thread-id-by-handle
  "The id of the account's Thread named `handle`, or nil.

   Reads the same index the Thread list reads, and does not filter it: a
   reference names a Thread, so an archived Thread the list hides must
   still open when something points at it."
  [db handle]
  (when-not (str/blank? (str handle))
    (some (fn [[id row]] (when (= handle (:handle row)) id))
          (:sessions (data db index-key)))))

(defn turn-items
  [id turn-id turn image-src]
  (mapv (partial decorate-item id image-src) (chat/turn-items id turn-id turn)))

(defn pending-items
  [id inputs image-src]
  (mapv (partial decorate-item id image-src) (chat/pending-items id inputs)))

(defn items
  ([id session] (items id session nil))
  ([id session image-src]
   (into
    (into []
          (mapcat (fn [[turn-id turn]]
                    (turn-items id turn-id turn image-src)))
          (sort-by key (:turns session)))
    (pending-items id (:pending-inputs session) image-src))))

(defn- newest-created-first
  "Thread rows list in creation order, newest first.

   Creation is the stable list order: a thread must keep its position while its
   activity advances, otherwise working in several threads at once keeps
   reshuffling the selector. `:id` breaks creation-time ties so equal
   millisecond stamps still order deterministically."
  [rows]
  (->> rows
       (sort-by :id)
       (sort-by #(or (:created-at %) 0) >)))

(defn agent-display-name [agent-id agent-name]
  (if (= "normal" agent-id) "Normal" agent-name))

(defn presentation-state
  "Derive the selector/title/shell input without changing the resource cache."
  [db]
  (if-not (enabled? db)
    db
    (let [rows (:sessions (data db index-key))
          runners (vec (vals (:runners (data db runners-key))))
          workdirs (vec (for [runner runners path (:directories runner)]
                         {:id (pr-str [(:id runner) path]) :runner-id (:id runner) :path path :name path}))
          thread-row (fn [row] (assoc row :workdir-id (when (seq (:workdir row))
                                                        (pr-str [(:runner-id row) (:workdir row)]))
                                         :parent-thread-id (:parent-session-id row)
                                         :updated-at (:activity-at row)
                                         :workdir-path (:workdir row)))
          id (:active-thread-id db)
          session (current db)
          metadata (:metadata session)
          row (merge (get rows id) (:binding metadata))]
      (assoc db
             :threads (->> (vals rows)
                           (remove #(or (:archived? %) (:hidden? %)))
                           (map thread-row)
                           newest-created-first
                           vec)
             :runners runners :workdirs workdirs
             :model-options (mapv (fn [model]
                                    {:value (:id model)
                                     :label (if (= "chatgpt-plan" (some-> model :provider-source name))
                                              (str (:name model) " · ChatGPT · " (:provider-label model))
                                              (:name model))
                                     :reasoning-efforts (:effort-options model)
                                     :default-reasoning-effort (:default-effort model)
                                     :default? (= (:id model) (:id (first (:models db))))})
                                  (:models db))
             :running-thread-ids (into #{} (keep (fn [[id row]] (when (= :running (:status row)) id))) rows)
             :thread-details-by-id
             {id (merge (thread-row row) {:id id :config (:config metadata)
                                         :execution-available? true})}))))
