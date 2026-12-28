(ns com.zihao.my-agent-missionary.spaces.sandbox
  "The selected provider owns the workspace. Thread ID is its idempotency key.
   Blocking provider operations run outside SQLite transactions."
  (:require [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.cell.interface :as cell :refer [hint]]
            [com.zihao.my-agent-missionary.spaces.store :as store]))

(defn grant! [tx uid space machine quota]
  (when space (store/member! tx space uid))
  (store/require! (nat-int? quota) :invalid_quota)
  (let [scope (or space (str "private:" uid))]
    (if (zero? quota)
      (store/one tx "DELETE FROM space_compute WHERE provider=? AND space=? AND machine=?" uid scope machine)
      (store/one tx "INSERT INTO space_compute VALUES (?,?,?,?,?) ON CONFLICT(space,machine)
                     DO UPDATE SET quota=excluded.quota WHERE provider=excluded.provider"
                 scope uid machine quota (store/new-id)))))

(defn- current! [tx {:keys [grant_id provider machine]}]
  (store/require! (store/one tx "SELECT 1 FROM space_compute WHERE generation=? AND provider=? AND machine=?"
                            grant_id provider machine) :compute_revoked))

(defn- available [{:keys [db sandbox]} scope]
  (let [rows (store/rows db "SELECT machine,provider,quota-(SELECT count(*) FROM space_sandboxes s
                              WHERE s.machine=c.machine AND s.provider=c.provider) AS remaining
                              FROM space_compute c WHERE space=? ORDER BY machine" scope)]
    (vec (for [{:keys [provider machine remaining]} rows :when (pos? remaining)
               :let [info ((:available? sandbox) provider machine)] :when info]
           (merge {:machine machine :remaining remaining}
                  (when (map? info) (select-keys info [:name :type :isolated])))))))

(defn offers [{:keys [db] :as host} actor]
  (store/active! db actor)
  (available host (:space actor)))

(defn personal-offers [host owner]
  (available host (str "private:" owner)))

(defn- reserve! [{:keys [db sandbox clock]} {:keys [actor owner machine thread]}]
  (store/require! sandbox :sandbox_unavailable)
  (when (:runner? sandbox)
    ;; Do not reserve a slot that an already offline Runner cannot release.
    (when actor (store/active! db actor))
    (let [scope (or (:space actor) (str "private:" owner))
          grant (store/one db "SELECT provider FROM space_compute WHERE space=? AND machine=?" scope machine)]
      (store/require! (and grant ((:available? sandbox) (:provider grant) machine)) :sandbox_unavailable)))
  (sqlite/with-write-transaction [tx db]
    (when actor (store/active! tx actor))
    (let [scope (or (:space actor) (str "private:" owner))
          offer (store/one tx "SELECT * FROM space_compute c WHERE space=? AND (? IS NULL OR machine=?)
                               AND (SELECT count(*) FROM space_sandboxes s WHERE s.machine=c.machine
                                    AND s.provider=c.provider) < quota ORDER BY machine LIMIT 1"
                           scope machine machine)]
      (store/require! offer :compute_unavailable)
      (store/one tx "INSERT INTO space_sandboxes VALUES (?,?,?,?,?,'allocating',?) RETURNING *"
                 thread owner (:machine offer) (:provider offer) (:generation offer) (clock)))))

(defn- state! [db thread state]
  (store/one db "UPDATE space_sandboxes SET state=? WHERE thread=?" state thread))

(defn- with-lease [{:keys [lease-gates]} thread f]
  (let [gate (nth lease-gates (mod (hash thread) (count lease-gates)))]
    (locking gate (f))))

(defn release! [{:keys [db sandbox] :as host} {:keys [thread] :as lease}]
  ;; A failed destroy remains counted and recoverable; never reuse an uncertain slot.
  (with-lease host thread
    (fn []
      (sqlite/with-write-lock db (state! db thread "releasing"))
      (when sandbox
        ((:destroy! sandbox) lease)
        (sqlite/with-write-lock db (store/one db "DELETE FROM space_sandboxes WHERE thread=?" thread))))))

(def allocate
  {:id :space/allocate-work
   :doc "先占配额，再创建指定环境。提交前复查授权；失败时按线程 ID 回收，绝不自动换机器。"
   :requires [:reserve! :provision! :commit! :release!]
   :schema {:input [:map [:owner :string] [:thread :string]] :output [:map [:thread :string]]}
   :impl (fn [{:keys [reserve! provision! commit! release!]} request]
           (let [lease (hint "确认成员关系和可用算力。" (reserve! request))]
             (try
               (let [workspace (hint "为工作线程准备专属目录。" (provision! lease))]
                 (hint "授权仍有效时注册工作线程。" (commit! lease workspace)))
               (catch Exception failure
                 (try (release! lease) (catch Exception cleanup (.addSuppressed failure cleanup)))
                 (throw failure)))))})

(defn create! [{:keys [db sandbox] :as host} request register!]
  (cell/invoke allocate
    {:reserve! (partial reserve! host)
     :provision! (:create! sandbox)
     :release! (partial release! host)
     :commit! (fn [{:keys [thread] :as lease} workspace]
                (sqlite/with-write-lock db
                  (current! db lease)
                  (when-let [actor (:actor request)] (store/active! db actor))
                  (state! db thread "ready")
                  (register! thread (:shell-instructions workspace))))} request))

(defn- retry-releases! [{:keys [db] :as host}]
  (doseq [lease (store/rows db "SELECT * FROM space_sandboxes WHERE state='releasing'")]
    ;; At startup no Runner has connected yet. Keep the slot until confirmed.
    (try (release! host lease)
         (catch clojure.lang.ExceptionInfo error
           (when-not (#{:sandbox_unavailable :runner_offline :runner_query_failed :runner_disconnected}
                        (:code (ex-data error)))
             (throw error))))))

(defn recover! [{:keys [db sandbox] :as host}]
  (when sandbox
    (sqlite/with-write-lock db
      (store/one db "UPDATE space_sandboxes SET state='releasing' WHERE state='allocating'
                     OR NOT EXISTS (SELECT 1 FROM sessions WHERE id=thread)"))
    (retry-releases! host)))

(defn- admit! [{:keys [db active?]} {:keys [thread owner provider] :as lease} issue!]
  ;; Delivery may have waited for reconnection since the original lookup.
  (sqlite/with-write-lock db
    (store/require! (and (active? owner) (active? provider)) :account_disabled)
    (current! db lease)
    (store/require! (store/one db "SELECT 1 FROM space_sandboxes WHERE thread=? AND state='ready'" thread)
                    :sandbox_unavailable)
    (issue!)))

(defn operate! [{:keys [db sandbox clock active?] :as host} thread operation args]
  (store/require! sandbox :sandbox_unavailable)
  (with-lease host thread
    #(let [lease (store/one db "SELECT * FROM space_sandboxes WHERE thread=?" thread)]
      (if (= :sleep operation)
        (when (and (= "ready" (:state lease)) (or (nil? args) (<= (:touched lease) (:before args))))
          ((:sleep! sandbox) lease)
          (sqlite/with-write-lock db (state! db thread "asleep")))
        (do (store/require! (#{"ready" "asleep"} (:state lease)) :sandbox_unavailable)
            (store/require! (and (active? (:owner lease)) (active? (:provider lease))) :account_disabled)
            (current! db lease)
            (when (= "asleep" (:state lease))
              ((:resume! sandbox) lease)
              (sqlite/with-write-lock db (state! db thread "ready")))
            (current! db lease)
            (try (cond-> ((:execute! sandbox) lease operation args)
                   (:runner? sandbox) (assoc :admit! (partial admit! host lease)))
                 (finally
                   (sqlite/with-write-lock db
                     (store/one db "UPDATE space_sandboxes SET touched=? WHERE thread=?" (clock) thread)))))))))

(defn sleep-idle! [{:keys [db clock sandbox] :as host}]
  (retry-releases! host)
  (let [before (- (clock) (:idle-ms sandbox 1200000))]
    (doseq [{:keys [thread]} (store/rows db "SELECT thread FROM space_sandboxes WHERE state='ready' AND touched<=?" before)]
      (try (operate! host thread :sleep {:before before})
           (catch clojure.lang.ExceptionInfo error
             (when-not (#{:sandbox_unavailable :runner_offline :runner_disconnected} (:code (ex-data error)))
               (throw error)))))))
