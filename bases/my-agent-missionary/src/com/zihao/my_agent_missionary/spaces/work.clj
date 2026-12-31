(ns com.zihao.my-agent-missionary.spaces.work
  (:require [clojure.string :as str]
            [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.spaces.conversation :as chat]
            [com.zihao.my-agent-missionary.spaces.sandbox :as sandbox]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [com.zihao.my-agent-missionary.threads :as threads]
            [missionary.core :as m]))

;; A hidden conversation has no user-addressable handle, index, or owner flow.
;; Only the model and Definition resolvers use the actual billing account.
(defn account [uid] (if (str/starts-with? uid "space:") (subs uid 6) uid))

(defn- check-parent! [tx bot parent]
  (let [row (store/one tx "SELECT kind FROM space_bot_threads WHERE thread=? AND bot=? AND kind IN ('private','native')"
                       parent bot)]
    (store/require! row :unknown_thread)
    ;; A private chat can coordinate unrelated tasks for its entire lifetime.
    (when-not (= "private" (:kind row))
      (store/require! (not (store/one tx "SELECT 1 FROM space_private_work p JOIN space_private_work g ON g.child=p.parent
                                         JOIN session_summaries mid ON mid.id=p.parent
                                         JOIN session_summaries root ON root.id=g.parent WHERE p.child=?" parent))
                      :delegation_depth_limit)
      (store/require! (< (:n (store/one tx "SELECT count(*) AS n FROM space_private_work w
                                           JOIN session_summaries s ON s.id=w.child WHERE w.parent=?" parent)) 4)
                      :delegation_child_limit))))

(defn on-delete! [tx id]
  (store/one tx "DELETE FROM space_private_work WHERE child=? OR parent=?" id id)
  (store/one tx "DELETE FROM space_bot_threads WHERE thread=?" id))

(defn on-create! [tx id {:keys [config assignment parent-session-id]}]
  (let [{:keys [kind owner bot space]} (:collaboration config)]
    (when (and bot (#{:sandbox :native :private} kind))
      (store/one tx "INSERT INTO space_bot_threads VALUES (?,?,?)" id bot (name kind)))
    (when (and bot parent-session-id (#{:native :sandbox} kind))
      (check-parent! tx bot parent-session-id)
      (store/one tx "INSERT INTO space_private_work VALUES (?,?)" id parent-session-id))
    (when (= :conversation kind)
      (store/member! tx space owner)
      (store/owned! tx owner bot)
      (store/subscribe! tx space bot id))
    (when assignment
      (let [{:keys [actor task time]} assignment
            sub (store/active! tx actor)]
        (store/attach! tx (:space sub) owner id bot)
        (inbox/enqueue! tx id chat/delivery :agent
                        {:text task :time time
                         :source (state/thread-source (state/thread-reference {:id (:session sub)
                                                                                :handle (:name (store/bot tx bot))}) nil)})))))

(defn admit-mail! [tx {:keys [actor session-id from-thread link-generation kind]}]
  (when (and (= :agent kind) (not actor))
    (when (store/one tx "SELECT 1 FROM space_bot_threads WHERE thread=? OR (kind='private' AND thread=?)"
                     from-thread session-id)
      (store/require! (store/one tx "SELECT 1 FROM space_private_work WHERE (parent=? AND child=?) OR (parent=? AND child=?)"
                                 session-id from-thread from-thread session-id) :unknown_thread)))
  (when actor
    (let [link (store/addressed! tx actor session-id)]
      (store/require! (and (= from-thread (:session (store/active! tx actor)))
                           (= link-generation (:generation link))) :unknown_thread))))

(defn send-task [{:keys [db sessions]} actor handle text]
  (m/sp
    (let [owner (:owner (store/bot db (:bot actor)))
          target ((:session-by-handle sessions) owner handle)
          link (store/addressed! db actor (:id target))]
      (m/? ((:send-message! sessions) {:kind :agent :user-id owner :actor actor
                                       :link-generation (:generation link) :session-id (:id target)
                                       :from-thread (:session actor) :text text}))
      {:ref (state/thread-display (state/thread-reference target))})))

(defn resolve-agent! [{:keys [resolve-definition! resolve-behavior!]} owner bot agent]
  (if (and bot (= agent (str "bot:" (:id bot))) (contains? (:settings bot) :tool-ids))
    (assoc (resolve-behavior! (:settings bot)) :id agent :name (:name bot) :skills (get-in bot [:settings :skills]))
    (resolve-definition! owner agent)))

(defn validate-agent! [{:keys [db] :as host} owner agent]
  (resolve-agent! host owner (when (str/starts-with? agent "bot:") (store/owned! db owner (subs agent 4))) agent))

(defn metadata [{:keys [freeze-model!] :as host} owner bot kind space request]
  (let [agent (or (:agent-id request) (:definition bot))
        model (or (:model-id request) (get-in bot [:settings :model-id]))
        definition (resolve-agent! host owner bot agent)
        uid (if (= kind :conversation) (str "space:" owner) owner)
        frozen (freeze-model! owner model (:effort request))]
    {:user-id uid :title (:title request) :handle (:handle request)
     :agent-id (:id definition) :model-id (:model-id frozen) :model-label (threads/frozen-model-label frozen)
     :config {:user-id uid :model-id (:model-id frozen) :effort (:effort frozen)
              :runtime {:kind :builtin}
              :workflow-kind (or (:workflow-kind definition) "default")
              :agent-definition {:id (:id definition) :tools []}
              :collaboration {:kind kind :bot (:id bot) :space space :owner owner}}}))

(defn invite! [{:keys [db sessions] :as host} uid space bot-id]
  (sqlite/with-write-lock db
    (store/member! db space uid)
    (let [bot (store/owned! db uid bot-id)]
      (if-let [prior (store/one db "SELECT session FROM space_subscriptions WHERE space=? AND bot=?" space bot-id)]
        (store/subscribe! db space bot-id (:session prior))
        ((:create! sessions) (store/new-id) (metadata host uid bot :conversation space {:handle (:name bot)})))
      (select-keys bot [:id :name :owner]))))

(defn create! [{:keys [db sessions clock] :as host} uid actor {:keys [bot-id machine title task] :as request}]
  (when actor (store/active! db actor) (store/text! task 16384))
  (store/text! title 256)
  (let [bot (when-let [id (or (:bot actor) bot-id)] (store/owned! db uid id))
        row (assoc (metadata host uid bot :sandbox nil request) :parent-session-id (:parent request))
        id (store/new-id)
        created (sandbox/create! host {:owner uid :thread id :actor actor :machine machine}
                  (fn [thread shell-instructions]
                    ((:create! sessions) thread
                     (cond-> (assoc-in row [:config :collaboration :work-id] thread)
                       shell-instructions (assoc-in [:config :creation-context :shell-instructions] shell-instructions)
                       actor (assoc :assignment {:actor actor :task task :time (clock)})))
                    {:thread thread}))]
    (when actor
      (reset! (:revision host) :directory)
      (chat/wake! sessions id))
    (assoc created :handle (get-in ((:metadata-for sessions) uid id) [:summary :handle]))))

(defn directories [catalogue owner]
  (vec (for [[runner {:keys [online? directories display-name]}] ((:snapshot ((:for-user catalogue) owner)))
             :when online? path directories]
         {:runner runner :name display-name :workdir path})))

(defn create-task [{:keys [native sessions db active? owned-bot! create-work!] :as host} owner
                   {:keys [runner_id workdir machine title bot_id agent_id model_id
                           parent_session_id effort handle runtime] :as request}]
  (m/sp
    (store/require! (active? owner) :account_disabled)
    (store/require! (every? #(or (nil? %) (string? %))
                            [bot_id agent_id model_id title handle runner_id workdir machine effort runtime])
                    :invalid_request)
    (let [bot (when bot_id (if owned-bot! (owned-bot! owner bot_id) (store/owned! db owner bot_id)))
          agent (or agent_id (:definition bot))
          model (or model_id (get-in bot [:settings :model-id]))
          runtime-kind (thread-runtime/parse-kind runtime)]
      (store/require! (some? runtime-kind) :unsupported_execution)
      (when (or bot_id machine)
        (store/require! (= :builtin runtime-kind) :unsupported_execution))
      (store/require! (if machine (not (or runner_id workdir)) (and runner_id workdir)) :invalid_request)
      (when title (store/text! title 256))
      (when handle (store/text! handle 256))
      (if machine
        (let [opts {:title (or title "New Thread") :handle handle :parent parent_session_id :reserve! (:reserve! sessions)
                    :bot-id bot_id :model-id model :agent-id agent :machine machine :effort effort}
              work (m/? (m/via m/blk (if create-work! (create-work! owner opts) (create! host owner nil opts))))]
          {:thread-id (:thread work) :handle (:handle work)})
        (let [scope {:kind :native :bot bot_id :owner owner :runner runner_id :workdir workdir}
              bound (if-let [reserve! (:reserve! sessions)]
                      (assoc sessions :reserve! #(reserve! (assoc-in % [:config :collaboration] scope)))
                      (assoc sessions :create!
                             (fn [id row]
                               ((:create! sessions) id (assoc-in row [:config :collaboration] (assoc scope :work-id id))))))]
          (store/require! (some #(and (= runner_id (:runner %)) (= workdir (:workdir %))) (directories (:catalogue native) owner))
                          :invalid_directory)
          (m/? (threads/create! (if bot
                                  (assoc native :sessions bound :resolve-agent! #(resolve-agent! host %1 bot %2))
                                  (assoc native :sessions sessions))
                                {:user-id owner :request (assoc request :agent_id agent :model_id model)})))))))

(defn spawn-task [{:keys [sessions] :as host} {:keys [owner bot]} parent
                  {:keys [title task] :as request}]
  (m/sp
    (store/text! title 256)
    (store/text! task 16384)
    (let [{:keys [thread-id handle]} (m/? (create-task host owner (assoc request :bot_id bot :parent_session_id parent)))]
      (when-not (:reserve! sessions)
        (m/? ((:send-message! sessions) {:kind :agent :user-id owner :session-id thread-id :from-thread parent :text task})))
      (cond-> {:ref (state/thread-display (state/thread-reference {:id thread-id :handle handle :title title}))}
        (:reserve! sessions) (assoc :status "creating")))))

(defn private-task [{:keys [db sessions active?] :as host} uid bot-id]
  (m/via m/blk
    (store/require! (active? uid) :account_disabled)
    (sqlite/with-write-lock db
      (let [bot (store/owned! db uid bot-id)
            prior (->> (store/private-chats db bot-id) (remove :archived?) (sort-by :created-at >) first)
            id (or (:id prior) (store/new-id))]
        (when-not prior
          ((:create! sessions) id (assoc (metadata host uid bot :private nil {:title (:name bot)}) :hidden? true)))
        {:thread-id id :handle (get-in ((:metadata-for sessions) uid id) [:summary :handle])}))))
