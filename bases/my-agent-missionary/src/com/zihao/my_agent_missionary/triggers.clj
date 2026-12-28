(ns com.zihao.my-agent-missionary.triggers
  (:require [clojure.edn :as edn]
            [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.items :as items]
            [com.zihao.my-agent-missionary.items.model :refer [check text]]
            [com.zihao.my-agent-missionary.spaces.conversation :as chat]
            [com.zihao.my-agent-missionary.spaces.observation :as observation]
            [com.zihao.my-agent-missionary.spaces.store :as spaces :refer [one rows]]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [missionary.core :as m]
            [next.jdbc :as jdbc])
  (:import [java.time OffsetDateTime]
           [java.util.concurrent Executors TimeUnit]
           [java.util.logging Level Logger]))

(defn- recipient! [tx {:keys [active?] :as host} uid thread creator]
  (check (active? uid) 403 :account_disabled)
  (let [{:keys [summary_edn metadata_edn]}
        (one tx "SELECT summary_edn,metadata_edn FROM session_summaries i JOIN sessions s ON s.id=i.id
                 WHERE i.id=? AND i.user_id=? AND s.user_id=?" thread uid uid)
        summary (edn/read-string summary_edn)
        {:keys [config]} (edn/read-string metadata_edn)]
    (check summary 404 :unknown_thread)
    (items/source! tx uid thread (:collaboration config))
    (when (= :agent (:type creator))
      (let [bot-id (get-in config [:collaboration :bot])
            bot (when bot-id (spaces/owned! tx uid bot-id))
            agent (work/resolve-agent! host uid bot (:agent creator))]
        (check (and (= bot-id (:bot creator))
                    (some #{"create_trigger"} (:tool-ids agent))) 403 :trigger_revoked)))
    (check (not (or (:read-only? config) (not (thread-runtime/supports? config :supports-triggers?))
                    (:stopping? summary) (#{:stopped :cancelled :failed} (:status summary)))) 409 :thread_unavailable)
    summary))

(defn- target! [tx {:keys [kind target owner]}]
  (case kind
    "question_answered"
    (let [{:keys [entry_edn item]} (one tx "SELECT a.entry_edn,a.item FROM item_activity a JOIN items i ON i.id=a.item
                                           WHERE i.owner=? AND a.id=?" owner target)
          question (edn/read-string entry_edn)]
      (check (= "ask" (:op question)) 404 :question_not_found)
      (assoc question :item item))
    ("item_closed" "item_commented")
    (let [item (some-> (one tx "SELECT content_edn FROM items WHERE id=? AND owner=?" target owner) :content_edn edn/read-string)]
      (check item 404 :item_not_found)
      item)
    nil))

(defn definition [uid creator now {:keys [thread kind instruction at seconds target]}]
  (merge {:id (str (random-uuid)) :thread thread :owner uid :creator creator :created now
          :status :running :deliveries 0 :kind kind :instruction (text instruction 8192)}
         (case kind
           "at" {:at (try (-> (text at 80) OffsetDateTime/parse .toInstant .toEpochMilli)
                          (catch Exception _ (throw (ex-info "Invalid timestamp" {:status 422 :code :invalid_time}))))}
           "interval" (do (check (and (pos-int? seconds) (<= seconds (quot (- Long/MAX_VALUE now) 1000))) 422 :invalid_interval)
                          {:seconds seconds})
           ("question_answered" "item_closed" "item_commented") {:target (text target 128)}
           (throw (ex-info "Invalid trigger" {:status 422 :code :invalid_trigger})))))

(defn- ready? [{:keys [kind next-at thread]} target event now]
  (case kind
    ("at" "interval") (<= next-at now)
    "question_answered" (= "answered" (:state target))
    "item_closed" (= "closed" (:status target))
    "item_commented" (and (= "comment" (:op event)) (not= thread (get-in event [:source :thread])))))

(defn advance [now {:keys [kind seconds at id instruction] :as row} event archived? target]
  (if archived?
    [(dissoc row :next-at)]
    (let [current (cond-> row
                      (and (= kind "interval") (nil? event)) (assoc :next-at (+ now (* seconds 1000)))
                      (= kind "at") (assoc :next-at at))]
        (if (ready? current target event now)
          (let [fact (cond-> {:kind kind :time now}
                       target (assoc :item (or (:item target) (:id target)))
                       (= kind "question_answered") (assoc :question (:id target))
                       (:id event) (assoc :activity (:id event)))
                advanced (cond-> (-> current (update :deliveries inc) (assoc :last-at now))
                           (= kind "interval") (assoc :next-at (+ now (* seconds 1000)))
                           (not (#{"interval" "item_commented"} kind)) (assoc :status :completed :next-at nil))]
            [advanced {:time now :source {:kind :trigger :id id :creator (:creator row)}
                       :text (str "[Trigger " id "] Created by: " (pr-str (:creator row))
                                  "\nEvent: " (pr-str fact) "\nSaved instruction: " instruction)}])
          [current]))))

(defn- advance! [tx host now {:keys [owner thread] :as row} event]
  (try
    (let [archived? (:archived? (recipient! tx host owner thread (:creator row)))
          [updated message] (advance now row event archived? (when-not archived? (target! tx row)))]
      (if message
        (when (inbox/deliver-trigger! tx row updated message) thread)
        (do (when (not= updated row) (inbox/save-trigger! tx updated)) nil)))
    (catch Exception e
      (inbox/save-trigger! tx (assoc row :status :failed :next-at nil :error (name (or (:code (ex-data e)) :delivery_failed))))
      nil)))

(defn- records [{:keys [session-ref]} threads stored]
  (let [presets (get-in @session-ref [:triggers :list-for])]
    (into (mapv #(dissoc % :owner) stored)
          (when presets
            (for [thread threads {:keys [id source status]} (presets thread)]
              {:id (str "preset:" thread ":" id) :thread thread :preset true :kind (name source)
               :status status :instruction (str id) :creator {:type :system}})))))

(defn- command! [tx {:keys [clock active?] :as host} uid agent {:keys [op thread id request] :as data}]
  (check (active? uid) 403 :account_disabled)
  (let [now (clock)
        creator (or agent {:type :user})
        existing (when id (first (inbox/trigger-records tx :id (text id 128))))]
    (when (and agent (not= "create" op)) (recipient! tx host uid thread nil))
    (case op
      "list" (do (check agent 403 :agent_only)
                 [{:rows (records host [thread] (inbox/trigger-records tx :thread thread))}])
      "create"
      (let [thread (text thread 128)
            key (pr-str [creator (if agent request (text request 128))])]
        (recipient! tx host uid thread creator)
        (if-let [prior (inbox/trigger-receipt tx thread key)]
          [{:id prior}]
          (let [row (definition uid creator now (assoc data :thread thread))]
            (target! tx row)
            (inbox/register-trigger! tx row key)
            [{:id (:id row)} (advance! tx host now row nil)])))
      ("pause" "resume" "delete")
      (do
        (check (and existing (= uid (:owner existing))) 404 :unknown_trigger)
        (check (or (nil? agent) (and (= op "delete") (= thread (:thread existing)) (= agent (:creator existing))))
               403 :trigger_read_only)
        [{:id id}
         (case op
           "delete" (do (inbox/delete-trigger! tx id) nil)
           "pause" (do (check (= :running (:status existing)) 409 :trigger_conflict)
                       (inbox/save-trigger! tx (assoc existing :status :paused :next-at nil)) nil)
           "resume" (do (check (#{:paused :failed} (:status existing)) 409 :trigger_conflict)
                        (advance! tx host now (inbox/save-trigger! tx (-> existing (assoc :status :running) (dissoc :error))) nil)))])
      (throw (ex-info "Invalid operation" {:status 422 :code :invalid_trigger})))))

(defn- snapshot [tx {:keys [active?] :as host} uid]
  (check (active? uid) 403 :account_disabled)
  (let [threads (mapv (comp edn/read-string :summary_edn)
                      (rows tx "SELECT summary_edn FROM session_summaries WHERE user_id=? ORDER BY rowid DESC" uid))]
    {:kind :snapshot
     :threads (mapv #(select-keys % [:id :title :handle :archived? :status]) threads)
     :rows (records host (map :id threads) (inbox/trigger-records tx :owner uid))
     :items (mapv #(select-keys (edn/read-string (:content_edn %)) [:id :title])
                  (rows tx "SELECT content_edn FROM items WHERE owner=? ORDER BY updated DESC" uid))
     :questions (into [] (comp (map #(edn/read-string (:entry_edn %)))
                               (filter #(and (= "ask" (:op %)) (not= "cancelled" (:state %))))
                               (map #(select-keys % [:id :body :state])))
                      (rows tx "SELECT entry_edn FROM item_activity a JOIN items i ON i.id=a.item WHERE owner=? ORDER BY position DESC" uid))}))

(defn open! [{:keys [db session-ref clock] :as host}]
  (inbox/ensure-triggers! db)
  (let [revision (atom nil)
        committed! (fn [uid wake]
                     (reset! revision uid)
                     (doseq [thread (distinct (remove nil? wake)) :when @session-ref]
                       (chat/wake! @session-ref thread)))
        run! (fn [scope value]
               (let [changes (sqlite/with-write-transaction [tx db]
                               (let [now (clock)]
                                 (into [] (for [row (inbox/trigger-records tx scope value) :when (= :running (:status row))]
                                            [(:owner row) (advance! tx host now row (when (= scope :due) :tick))]))))]
                 (doseq [[uid group] (group-by first changes)] (committed! uid (map second group)))))
        execute! (fn [uid agent data]
                   (let [[result wake] (sqlite/with-write-transaction [tx db] (command! tx host uid agent data))]
                     (when-not (= "list" (:op data)) (committed! uid [wake]))
                     result))]
    {:command! #(execute! %1 nil %2) :agent! execute!
     :activity! (fn [tx uid item {:keys [op ref] :as event}]
                  (when-let [kind ({"answer" "question_answered" "close" "item_closed" "comment" "item_commented"} op)]
                    (into [] (for [row (inbox/trigger-records tx :target (or ref item))
                                   :when (and (= uid (:owner row)) (= kind (:kind row)) (= :running (:status row)))]
                               (advance! tx host (clock) row event)))))
     :committed! committed!
     :index! (fn [uid patch]
               (doseq [[thread delta] patch :when (contains? delta :archived?)] (run! :thread thread))
               (when (some #(or (nil? %) (:id %) (contains? % :title) (contains? % :archived?)) (vals patch))
                 (reset! revision uid)))
     :delete! inbox/delete-triggers!
     :recover! #(run! :startup 1)
     :tick! #(let [now (clock)]
               (when (one db "SELECT 1 FROM inbox_triggers WHERE due<=? LIMIT 1" now) (run! :due now)))
     :flow (fn [uid]
             (m/eduction (dedupe)
               (m/ap (m/?> (observation/changes revision #{uid}))
                     (m/? (m/via m/blk (jdbc/with-transaction [tx db] (snapshot tx host uid)))))))}))

(defn start! [{:keys [recover! tick!]}]
  (recover!)
  (let [timer (Executors/newSingleThreadScheduledExecutor)]
    (.scheduleWithFixedDelay timer
      ^Runnable (fn [] (try (tick!) (catch Exception e (.log (Logger/getLogger "triggers") Level/WARNING "Timer failed" e))))
      1 1 TimeUnit/SECONDS)
    #(do (.shutdownNow timer)
         (when-not (.awaitTermination timer 30 TimeUnit/SECONDS)
           (throw (ex-info "Trigger scheduler still running" {:code :maintenance}))))))
