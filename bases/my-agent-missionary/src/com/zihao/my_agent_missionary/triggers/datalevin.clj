(ns com.zihao.my-agent-missionary.triggers.datalevin
  "Explicit clock and activity inputs. No worker runs when a candidate opens."
  (:require [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.my-agent-missionary.agent-definition.datalevin :as definitions]
            [com.zihao.my-agent-missionary.items.model :refer [check text]]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.thread-runtime :as runtime]
            [com.zihao.my-agent-missionary.triggers :as triggers]
            [datalevin.core :as d]))

(defn- recipient! [db uid sid]
  (let [t (d/entity db [:thread/id sid]) owner (:thread/owner t) config (:config (:thread/metadata t))]
    (check (and (:user/active? owner) (= uid (:user/id owner))) 404 :unknown_thread)
    (check (inbox/trigger-admitted? db uid t) 403 :private_items_only)
    (check (and (runtime/supports? config :supports-triggers?) (not (:read-only? config))
                (not (:thread/stopping? t)) (not (#{:stopped :cancelled :failed} (:thread/status t)))) 409 :thread_unavailable)
    t))

(defn- authorize-agent! [tx uid t creator tool]
  (let [metadata (:thread/metadata t) config (:config metadata)
        bot-id (get-in config [:collaboration :bot])
        bot (:thread/bot t)
        agent-id (or (:agent-id metadata) (get-in config [:agent-definition :id]))
        directory (definitions/directory tx)]
    (check (and (= :agent (:type creator)) agent-id (= agent-id (:agent creator))
                (= bot-id (:bot creator)))
           403 :trigger_revoked)
    (let [settings (cond-> (:bot/settings bot)
                     (some? (:bot/tool-ids bot)) (assoc :tool-ids (:bot/tool-ids bot)))
          agent (work/resolve-agent! {:resolve-definition! (:resolve! directory)
                                      :resolve-behavior! (:resolve-behavior! directory)}
                                     uid (when bot {:id bot-id :settings settings}) agent-id)]
      (check (some #{tool} (:tool-ids agent)) 403 :trigger_revoked))))

(defn- target! [db {:keys [owner target kind]}]
  (when target
    (if (= kind "question_answered")
      (let [q (d/entity db [:activity/id target]) item (:activity/item q)]
        (check (and (= owner (:user/id (:item/owner item))) (= :ask (:activity/kind q))) 404 :question_not_found)
        {:id target :item (:item/id item) :state (name (:activity/question-state q))})
      (let [item (d/entity db [:item/id target])]
        (check (= owner (:user/id (:item/owner item))) 404 :item_not_found)
        {:id target :status (name (:item/status item))}))))

(def ^:dynamic *wake-after-commit* nil)

(defn- advance! [tx now row event request]
  (let [[updated message]
        (try
          (let [t (recipient! @tx (:owner row) (:thread row))]
            (when-not (= :user (get-in row [:creator :type]))
              (authorize-agent! tx (:owner row) t (:creator row) "create_trigger"))
            (triggers/advance now row event (:thread/archived? t) (target! @tx row)))
          (catch clojure.lang.ExceptionInfo e
            (if (or request (nil? (:status (ex-data e)))) (throw e)
              [(assoc row :status :failed :next-at nil :error (name (:code (ex-data e))))])))]
    ;; Do not catch storage failures: roll back the enclosing Item transaction too.
    (inbox/save-trigger! tx updated request message)
    (when (and message *wake-after-commit*)
      (vswap! *wake-after-commit* conj (:thread row)))))

(defn- execute! [conn uid now agent {:keys [op thread request id] :as data}]
  (d/with-transaction [tx conn]
    (check (:user/active? (d/entity @tx [:user/id uid])) 403 :account_disabled)
    (when agent
      (let [tool ({"create" "create_trigger" "list" "list_triggers" "delete" "delete_trigger"} op)
            recipient (recipient! @tx uid thread)]
        (check tool 403 :trigger_read_only)
        (check (= (:writer-generation data) (:writer-generation (:thread/control recipient))) 409 :stale_writer)
        (authorize-agent! tx uid recipient agent tool)))
    (cond
      (and agent (= op "list"))
      {:rows (mapv #(dissoc (:trigger/record (d/entity @tx (:e %))) :owner)
                   (d/datoms @tx :ave :trigger/thread (d/entid @tx [:thread/id thread])))}
      (= op "create")
      (let [sid (text thread 128) creator (or agent {:type :user})
            key (pr-str (cond-> [creator (if agent request (text request 128))]
                          (and agent (:writer-generation data)) (conj (:writer-generation data))))]
        (recipient! @tx uid sid)
        (if-let [prior (d/entity @tx [:trigger-receipt/key [sid key]])]
          {:id (:trigger-receipt/trigger-id prior)}
          (let [row (triggers/definition uid creator now (assoc data :thread sid))]
            (advance! tx now row nil key)
            {:id (:id row)})))
      :else
      (let [row (:trigger/record (d/entity @tx [:trigger/id (text id 128)]))]
        (check (= uid (:owner row)) 404 :unknown_trigger)
        (check (or (nil? agent) (and (= thread (:thread row)) (= agent (:creator row)))) 403 :trigger_read_only)
        (case op
          "delete" (inbox/delete-trigger! tx id)
          "pause" (do (check (= :running (:status row)) 409 :trigger_conflict)
                      (inbox/save-trigger! tx (assoc row :status :paused :next-at nil) nil nil))
          "resume" (do (check (#{:paused :failed} (:status row)) 409 :trigger_conflict)
                       (advance! tx now (-> row (assoc :status :running) (dissoc :error)) nil nil))
          (check false 422 :invalid_trigger))
        {:id id}))))

(defn command! [conn uid now data] (execute! conn uid now nil data))

(defn agent! [conn now uid creator data]
  (check (= :agent (:type creator)) 403 :trigger_revoked)
  (execute! conn uid now creator data))

(defn activity! [tx uid now item {:keys [op ref] :as event}]
  (when-let [kind ({"answer" "question_answered" "close" "item_closed" "comment" "item_commented"} op)]
    (doseq [dt (d/datoms @tx :ave :trigger/target (or ref item))
            :let [row (:trigger/record (d/entity @tx (:e dt)))]
            :when (= [uid kind :running] ((juxt :owner :kind :status) row))]
      (advance! tx now row event nil))))

(defn advance-thread! [tx now eid]
  (doseq [dt (d/datoms @tx :ave :trigger/thread eid)
          :let [row (:trigger/record (d/entity @tx (:e dt)))] :when (= :running (:status row))]
    (advance! tx now row nil nil)))

(defn scan! [conn now scope]
  (d/with-transaction [tx conn]
    (doseq [dt (case scope
                 :tick (take-while #(<= (:v %) now) (d/datoms @tx :ave :trigger/due-at))
                 :recover (d/datoms @tx :ave :trigger/state :running))
            :let [row (:trigger/record (d/entity @tx (:e dt)))]
            :when (= :running (:status row))]
      (advance! tx now row (when (= scope :tick) :tick) nil))))
